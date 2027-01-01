package de.notizen;

import org.json.*;
import java.io.*;
import java.math.BigInteger;
import java.net.*;
import java.security.*;
import java.security.interfaces.ECPublicKey;
import java.security.spec.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;
import javax.crypto.*;
import javax.crypto.spec.*;

/**
 * EN: Sync between paired devices. Any device can start, none is "the server". Every message is encrypted with a key per pairing
 *     (AES-256-GCM). See docs/ARCHITECTURE.en.md.
 * DE: Abgleich zwischen gekoppelten Geräten. Jedes Gerät kann anfangen, keines ist "der Server". Jede Nachricht ist mit einem Schlüssel
 *     je Kopplung verschlüsselt (AES-256-GCM). Siehe docs/ARCHITEKTUR.de.md.
 * FR: Synchronisation entre appareils associés. Chaque appareil peut commencer, aucun n'est « le serveur ». Chaque message est chiffré
 *     avec une clé par association (AES-256-GCM). Voir docs/ARCHITECTURE.fr.md.
 */
public class Sync {
    public static final int PORT = 47800;
    final Core core;
    public int port = PORT;
    /**
     * EN: Tells whether syncing is allowed right now; Android: only on Wi-Fi.
     * DE: Sagt, ob der Abgleich gerade erlaubt ist; Android: nur im WLAN.
     * FR: Indique si la synchronisation est permise ; Android : seulement en Wi-Fi.
     */
    public interface Net { boolean ok(); }
    // EN: Android: only on Wi-Fi
    // DE: Android: nur im WLAN
    // FR: Android : seulement en Wi-Fi
    public Net net = () -> true;
    /**
     * EN: This is the server (Docker or PC); phones look for it at their first start.
     * DE: Das hier ist der Server (Docker oder PC); Handys suchen ihn beim ersten Start.
     * FR: Ceci est le serveur (Docker ou PC) ; les téléphones le cherchent au premier démarrage.
     */
    public boolean server;
    /**
     * EN: Used on this device only: nothing is sent and nothing answered. Pairings stay.
     * DE: Nur auf diesem Gerät benutzt: nichts wird gesendet, nichts beantwortet. Kopplungen bleiben.
     * FR: Utilisé seulement sur cet appareil : rien n'est envoyé, rien n'est répondu. Les associations restent.
     */
    public boolean solo() { return !server && core.settings().optBoolean("solo"); }
    boolean on() { return !solo() && net.ok(); }
    /** EN: pairing ends the use on one device. DE: Koppeln beendet die Nutzung auf nur einem Gerät. FR: l'association met fin à l'usage sur un seul appareil. */
    void together() throws JSONException { synchronized (core) { if (!server) { core.settings().put("solo", false); core.saveState(); } } }
    final ScheduledExecutorService timer = Executors.newScheduledThreadPool(2, r -> { Thread t = new Thread(r, "sync-timer"); t.setDaemon(true); return t; });
    final ExecutorService pool = Executors.newCachedThreadPool(r -> { Thread t = new Thread(r, "sync"); t.setDaemon(true); return t; });
    final Map<String, JSONObject> status = new ConcurrentHashMap<>();
    final Map<String, Object> locks = new ConcurrentHashMap<>();
    DatagramSocket udp;
    ScheduledFuture<?> pending;

    /**
     * EN: Connects the sync with the note store.
     * DE: Verbindet den Abgleich mit dem Notizspeicher.
     * FR: Relie la synchronisation au stockage.
     */
    public Sync(Core core) {
        this.core = core;
        core.onChange = () -> soon(1200);
    }

    // ---------- EN: Encryption | DE: Verschlüsselung | FR: Chiffrement
    /**
     * EN: HMAC-SHA-256 over several pieces.
     * DE: HMAC-SHA-256 über mehrere Stücke.
     * FR: HMAC-SHA-256 sur plusieurs morceaux.
     */
    static byte[] hmac(byte[] k, byte[]... d) throws GeneralSecurityException {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(k, "HmacSHA256"));
        for (byte[] x : d) m.update(x);
        return m.doFinal();
    }

    /**
     * EN: Encrypts with AES-256-GCM; "aad" binds the message to its purpose.
     * DE: Verschlüsselt mit AES-256-GCM; "aad" bindet die Nachricht an ihren Zweck.
     * FR: Chiffre avec AES-256-GCM ; « aad » lie le message à son usage.
     */
    static byte[] seal(byte[] key, byte[] nonce, String aad, byte[] plain) throws GeneralSecurityException {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        c.updateAAD(aad.getBytes());
        return c.doFinal(plain);
    }

    /**
     * EN: Decrypts and checks; throws if anything was changed.
     * DE: Entschlüsselt und prüft; wirft einen Fehler, wenn etwas verändert wurde.
     * FR: Déchiffre et vérifie ; lève une erreur si quelque chose a été modifié.
     */
    static byte[] open(byte[] key, byte[] nonce, String aad, byte[] ct, int off) throws GeneralSecurityException {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        c.updateAAD(aad.getBytes());
        return c.doFinal(ct, off, ct.length - off);
    }

    /**
     * EN: Message = compressed JSON plus optionally one picture.
     * DE: Nachricht = gepacktes JSON plus wahlweise ein Bild.
     * FR: Message = JSON compressé plus éventuellement une image.
     */
    static byte[] pack(JSONObject j, byte[] bin) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ByteArrayOutputStream zb = new ByteArrayOutputStream();
        try (GZIPOutputStream z = new GZIPOutputStream(zb)) { z.write(j.toString().getBytes("UTF-8")); }
        DataOutputStream d = new DataOutputStream(o);
        d.writeInt(zb.size()); zb.writeTo(d);
        if (bin != null) d.write(bin);
        return o.toByteArray();
    }

    static class Msg { JSONObject j; byte[] bin; }

    /**
     * EN: Reverse of pack, with size limits.
     * DE: Umkehrung von pack, mit Größengrenzen.
     * FR: Inverse de pack, avec limites de taille.
     */
    static Msg unpack(byte[] b) throws IOException, JSONException {
        DataInputStream d = new DataInputStream(new ByteArrayInputStream(b));
        int n = d.readInt();
        if (n < 0 || n > b.length - 4) throw new IOException("Nachricht beschaedigt");
        InputStream z = new GZIPInputStream(new ByteArrayInputStream(b, 4, n));
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        for (int k; (k = z.read(buf)) > 0; ) { o.write(buf, 0, k); if (o.size() > 200000000) throw new IOException("Nachricht zu gross"); }
        Msg m = new Msg();
        m.j = new JSONObject(o.toString("UTF-8"));
        m.bin = Arrays.copyOfRange(b, 4 + n, b.length);
        return m;
    }

    static String b64(byte[] b) { return Base64.getEncoder().encodeToString(b); }
    static byte[] unb64(String s) { return Base64.getDecoder().decode(s); }

    // ---------- EN: HTTP to the other device | DE: HTTP zum anderen Gerät | FR: HTTP vers l'autre appareil
    /**
     * EN: HTTP POST to another device.
     * DE: HTTP-POST an ein anderes Gerät.
     * FR: HTTP POST vers un autre appareil.
     */
    static byte[] post(String host, int port, String path, String dev, byte[] body, int connect, int read) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL("http://" + host + ":" + port + path).openConnection(Proxy.NO_PROXY);
        c.setConnectTimeout(connect); c.setReadTimeout(read);
        c.setInstanceFollowRedirects(false);
        c.setDoOutput(true); c.setUseCaches(false);
        c.setRequestProperty("Content-Type", "application/octet-stream");
        c.setRequestProperty("Connection", "close");
        if (dev != null) c.setRequestProperty("X-Dev", dev);
        c.setFixedLengthStreamingMode(body.length);
        try {
            try (OutputStream o = c.getOutputStream()) { o.write(body); }
            int r = c.getResponseCode();
            InputStream in = r < 400 ? c.getInputStream() : c.getErrorStream();
            byte[] d = in == null ? new byte[0] : Core.readAll(in);
            if (r != 200) {
                String m = new String(d, "UTF-8");
                try { m = new JSONObject(m).optString("error", m); } catch (JSONException e) { /* plain text | reiner Text | texte brut */ }
                throw new Refused(r, m);
            }
            return d;
        } finally { c.disconnect(); }
    }

    public static class Refused extends IOException {
        public final int code;
        Refused(int c, String m) { super(m); code = c; }
    }

    /**
     * EN: Sends an encrypted request and returns the answer, which is bound to exactly this request.
     * DE: Schickt eine verschlüsselte Anfrage und liefert die Antwort, die an genau diese Anfrage gebunden ist.
     * FR: Envoie une requête chiffrée et renvoie la réponse, liée à cette requête précise.
     */
    Msg call(JSONObject peer, JSONObject req, byte[] bin) throws Exception {
        byte[] key = unb64(peer.getString("key")), nonce = new byte[12];
        Core.RND.nextBytes(nonce);
        String to = peer.getString("dev"), me = core.dev();
        byte[] ct = seal(key, nonce, "q|" + me + "|" + to, pack(req, bin));
        byte[] body = new byte[12 + ct.length];
        System.arraycopy(nonce, 0, body, 0, 12); System.arraycopy(ct, 0, body, 12, ct.length);
        byte[] r = post(peer.getString("host"), peer.optInt("port", PORT), "/peer", me, body, 2500, 60000);
        // EN: The answer is bound to exactly this request
        // DE: Die Antwort ist an genau diese Anfrage gebunden
        // FR: La réponse est liée à cette requête précise
        return unpack(open(key, Arrays.copyOf(r, 12), "r|" + to + "|" + me + "|" + b64(nonce), r, 12));
    }

    /**
     * EN: Handles an incoming encrypted request.
     * DE: Bearbeitet eine eingehende verschlüsselte Anfrage.
     * FR: Traite une requête chiffrée entrante.
     */
    byte[] serve(String dev, byte[] body, String host) throws Exception {
        JSONObject peer;
        synchronized (core) { peer = Merge.copy(core.obj("peers").optJSONObject(dev == null ? "" : dev)); }
        if (peer == null) throw new Refused(403, "nicht gekoppelt");
        if (body.length < 40) throw new Refused(400, "zu kurz");
        byte[] key = unb64(peer.getString("key")), nonce = Arrays.copyOf(body, 12);
        Msg m;
        try { m = unpack(open(key, nonce, "q|" + dev + "|" + core.dev(), body, 12)); }
        catch (GeneralSecurityException e) { throw new Refused(403, "nicht gekoppelt"); }
        byte[][] bin = new byte[1][];
        JSONObject r = answer(peer, m, bin, host);
        byte[] n2 = new byte[12];
        Core.RND.nextBytes(n2);
        byte[] ct = seal(key, n2, "r|" + core.dev() + "|" + dev + "|" + b64(nonce), pack(r, bin[0])), out = new byte[12 + ct.length];
        System.arraycopy(n2, 0, out, 0, 12); System.arraycopy(ct, 0, out, 12, ct.length);
        return out;
    }

    // ---------- EN: What may the other side see | DE: Was darf der andere sehen | FR: Ce que l'autre peut voir
    /**
     * EN: Does the device belong to the same user?
     * DE: Gehört das Gerät demselben Benutzer?
     * FR: L'appareil appartient-il au même utilisateur ?
     */
    boolean own(JSONObject peer) { return core.uid().equals(peer.optString("uid")); }
    /**
     * EN: This partner may see everything of mine: own device or the managing computer.
     * DE: Dieser Partner darf alles, was mir gehört: eigenes Gerät oder der verwaltende Rechner.
     * FR: Ce partenaire peut tout voir de moi : appareil personnel ou ordinateur gestionnaire.
     */
    boolean trusted(JSONObject peer) { return own(peer) || peer.optBoolean("hub"); }
    /**
     * EN: Whose notes travel on this connection.
     * DE: Wessen Notizen auf dieser Leitung laufen.
     * FR: De qui sont les notes qui passent par cette liaison.
     */
    String audience(JSONObject peer) { return trusted(peer) ? core.uid() : peer.optString("uid"); }
    /**
     * EN: Do we manage the user of this device?
     * DE: Verwalten wir den Benutzer dieses Geräts?
     * FR: Gérons-nous l'utilisateur de cet appareil ?
     */
    boolean serves(JSONObject peer) { return !own(peer) && core.managed(peer.optString("uid")); }

    /**
     * EN: Parts of a note this device may receive; null = nothing. All permission checks for sending are here.
     * DE: Teile einer Notiz, die dieses Gerät bekommen darf; null = nichts. Hier sitzt die Rechteprüfung beim Senden.
     * FR: Parties d'une note que cet appareil peut recevoir ; null = rien. Le contrôle des droits à l'envoi se fait ici.
     */
    JSONObject view(JSONObject n, JSONObject peer) throws JSONException {
        JSONObject r = new JSONObject().put("id", n.getString("id")).put("created", n.optLong("created")), s = n.optJSONObject("s");
        String u = audience(peer);
        // EN: only the message "sharing ended" remains
        // DE: nur noch die Nachricht "Freigabe beendet"
        // FR: il ne reste que le message « partage terminé »
        if (!Core.visible(n, u))
            return s != null && Core.has(s.optJSONArray("former"), u) ? r.put("s", s) : null;
        for (String w : new String[]{"c", "m", "s"}) if (n.has(w)) r.put(w, n.get(w));
        if (trusted(peer)) { if (n.has("p")) r.put("p", n.get("p")); }
        else if (serves(peer) && n.has("q") && n.getJSONObject("q").has(u)) r.put("p", n.getJSONObject("q").get(u));
        return r;
    }

    /**
     * EN: Version vectors of all visible notes, the table of contents of a sync.
     * DE: Versionsvektoren aller sichtbaren Notizen, das Inhaltsverzeichnis des Abgleichs.
     * FR: Vecteurs de version de toutes les notes visibles, le sommaire de la synchronisation.
     */
    JSONObject heads(JSONObject peer) throws JSONException {
        JSONObject r = new JSONObject();
        synchronized (core) {
            for (JSONObject n : core.notes.values()) {
                JSONObject v = view(n, peer);
                if (v == null) continue;
                JSONObject h = new JSONObject();
                for (String w : Merge.PARTS) if (v.has(w)) h.put(w, new JSONObject().put("v", v.getJSONObject(w).optJSONObject("vv")).put("h", Merge.hash(v.getJSONObject(w))));
                if (v.has("m") && v.getJSONObject("m").optLong("deleted") > 0) h.put("del", v.getJSONObject("m").optLong("deleted"));
                if (v.has("c")) h.put("t", Core.ct(v));
                r.put(n.getString("id"), h);
            }
        }
        return r;
    }

    /**
     * EN: Checksum of the table of contents; if equal there is nothing to do.
     * DE: Prüfsumme des Verzeichnisses; bei Gleichheit gibt es nichts zu tun.
     * FR: Somme de contrôle du sommaire ; si elle est égale, rien à faire.
     */
    static String digest(JSONObject heads) {
        StringBuilder b = new StringBuilder();
        Merge.canon(heads, b, false);
        return Merge.hex(Merge.sha(b.toString()));
    }

    /**
     * EN: Notes with those parts the other side lacks or has only in an older version.
     * DE: Notizen mit den Teilen, die der andere nicht oder nur älter hat.
     * FR: Notes avec les parties que l'autre n'a pas ou seulement en version plus ancienne.
     */
    JSONArray missing(JSONObject peer, JSONObject theirs) throws JSONException {
        JSONArray out = new JSONArray();
        synchronized (core) {
            for (JSONObject n : core.notes.values()) {
                JSONObject v = view(n, peer);
                if (v == null) continue;
                JSONObject h = theirs.optJSONObject(n.getString("id")), o = new JSONObject();
                for (String w : Merge.PARTS) if (v.has(w)) {
                    JSONObject hp = h == null ? null : h.optJSONObject(w);
                    if (w.equals("c") && hp == null && h != null && h.optLong("del") >= Core.ct(v)
                            && (h.optJSONObject("m") == null || Merge.cmp(v.getJSONObject("m").optJSONObject("vv"), h.getJSONObject("m").optJSONObject("v")) != 1)) continue;   // EN: deleted there, not restored here | DE: drüben gelöscht, hier nicht wiederhergestellt | FR: supprimée en face, non restaurée ici
                    int k = hp == null ? 1 : Merge.cmp(v.getJSONObject(w).optJSONObject("vv"), hp.optJSONObject("v"));
                    if (k > 0 || k == 0 && !Merge.hash(v.getJSONObject(w)).equals(hp.optString("h"))) o.put(w, v.get(w));
                }
                if (o.length() > 0) out.put(o.put("id", n.getString("id")).put("created", n.optLong("created")));
            }
        }
        return new JSONArray(out.toString());
    }

    /**
     * EN: Accepts foreign parts after checking permissions and merges them. Returns the number of changed notes.
     * DE: Nimmt fremde Teile nach Rechteprüfung an und führt zusammen. Liefert die Zahl geänderter Notizen.
     * FR: Accepte les parties reçues après contrôle des droits et les fusionne. Renvoie le nombre de notes modifiées.
     */
    int accept(JSONObject peer, JSONArray in) throws JSONException {
        boolean own = trusted(peer), serves = serves(peer);
        String pu = peer.optString("uid"), me = core.uid();
        int count = 0;
        synchronized (core) {
            for (int i = 0; i < in.length(); i++) {
                JSONObject f = in.optJSONObject(i);
                if (f == null || !Core.okId(f.optString("id"))) continue;
                JSONObject cur = core.notes.get(f.getString("id")), fs = f.optJSONObject("s");
                boolean onlyRevoke = false;
                if (!own) {
                    if (cur == null) {
                        if (fs == null || me.equals(fs.optString("owner")) || !Core.has(fs.optJSONArray("shared"), me) && !(serves && Core.visible(f, pu))) continue;
                    } else {
                        JSONObject cs = cur.optJSONObject("s");
                        if (cs == null) continue;
                        String owner = cs.optString("owner");
                        if (fs != null) {
                            if (!owner.equals(fs.optString("owner"))) continue;
                            if (me.equals(owner) && Merge.cmp(fs.optJSONObject("vv"), cs.optJSONObject("vv")) != -1) {
                                // EN: Others may only remove themselves from my note
                                // DE: Andere dürfen an meiner Notiz nur sich selbst austragen
                                // FR: Les autres ne peuvent que se retirer eux-mêmes de ma note
                                JSONArray rest = fs.optJSONArray("shared"), was = cs.optJSONArray("shared");
                                JSONObject clean = Merge.copy(cs);
                                if (Core.has(was, pu) && !Core.has(rest, pu)) clean.put("shared", Core.without(was, pu)).put("former", Core.without(cs.optJSONArray("former"), pu).put(pu));
                                clean.put("vv", Merge.join(cs.optJSONObject("vv"), fs.optJSONObject("vv")));
                                if (!Merge.hash(clean).equals(Merge.hash(fs))) clean.put("vv", Merge.bump(clean.getJSONObject("vv"), core.dev()));
                                f.put("s", clean); fs = clean;
                            }
                        }
                        boolean may = Core.visible(cur, pu) || fs != null && pu.equals(owner);
                        if (!may) continue;
                        if (fs != null && !serves && !Core.has(fs.optJSONArray("shared"), me) && !me.equals(owner)) onlyRevoke = true;
                        JSONObject fm = f.optJSONObject("m"), cm = cur.optJSONObject("m");
                        // EN: only the owner may delete
                        // DE: löschen darf nur der Besitzer
                        // FR: seul le propriétaire peut supprimer
                        if (me.equals(owner) && fm != null && cm != null) {
                            boolean ch = fm.optLong("deleted") != cm.optLong("deleted") || fm.optLong("trashed") != cm.optLong("trashed");
                            if (ch && Merge.cmp(fm.optJSONObject("vv"), cm.optJSONObject("vv")) != -1) {
                                fm.put("deleted", cm.optLong("deleted")).put("trashed", cm.optLong("trashed"));
                                fm.put("vv", Merge.bump(Merge.join(fm.optJSONObject("vv"), cm.optJSONObject("vv")), core.dev()));
                            }
                        }
                    }
                    if (!serves) f.remove("p");
                }
                JSONObject n = cur == null ? new JSONObject().put("id", f.getString("id")).put("created", f.optLong("created")) : Merge.copy(cur);
                boolean ch = cur == null;
                // EN: store personal data of a managed user separately
                // DE: Persönliches eines verwalteten Benutzers getrennt ablegen
                // FR: stocker séparément les données personnelles d'un utilisateur géré
                if (!own && f.optJSONObject("p") != null) {
                    JSONObject q = n.optJSONObject("q");
                    if (q == null) n.put("q", q = new JSONObject());
                    JSONObject old = q.optJSONObject(pu), r = Merge.part("p", old, f.getJSONObject("p"));
                    if (r != old) { q.put(pu, r); ch = true; }
                    f.remove("p");
                }
                for (String w : Merge.PARTS) {
                    if (f.optJSONObject(w) == null || onlyRevoke && !w.equals("s")) continue;
                    if (w.equals("c") && f.getJSONObject("c").optJSONArray("blocks") == null) continue;
                    JSONObject old = n.optJSONObject(w), r = Merge.part(w, old, f.getJSONObject(w));
                    if (r != old && (old == null || !r.toString().equals(old.toString()))) { n.put(w, r); ch = true; }
                }
                ch |= core.tidy(n);
                if (cur != null && Merge.hash(cur).equals(Merge.hash(n))) ch = false;
                if (ch) { core.store(n); count++; }
            }
        }
        return count;
    }

    /**
     * EN: Pictures that are still missing here.
     * DE: Bilder, die hier noch fehlen.
     * FR: Images encore manquantes ici.
     */
    JSONArray missingImages(JSONObject peer) {
        JSONArray r = new JSONArray();
        synchronized (core) {
            for (JSONObject n : core.notes.values()) {
                if (!Core.visible(n, audience(peer))) continue;
                for (String i : Core.images(n)) if (!core.image(i).exists()) r.put(i);
            }
        }
        return r;
    }

    /**
     * EN: May the device fetch this picture? Only if it can see a note containing it.
     * DE: Darf das Gerät dieses Bild holen? Nur wenn es eine Notiz damit sehen darf.
     * FR: L'appareil peut-il prendre cette image ? Seulement s'il voit une note qui la contient.
     */
    boolean mayImage(JSONObject peer, String id) {
        synchronized (core) {
            for (JSONObject n : core.notes.values()) if (Core.visible(n, audience(peer)) && Core.images(n).contains(id)) return true;
        }
        return false;
    }

    // ---------- EN: User directory | DE: Benutzerverzeichnis | FR: Répertoire des utilisateurs
    /**
     * EN: User names this device may know.
     * DE: Benutzernamen, die dieses Gerät kennen darf.
     * FR: Noms d'utilisateurs que cet appareil peut connaître.
     */
    JSONObject usersFor(JSONObject peer) throws JSONException {
        synchronized (core) {
            JSONObject all = core.obj("users"), r = new JSONObject();
            if (own(peer) || serves(peer)) r = Merge.copy(all);
            else {
                Set<String> ids = new HashSet<>();
                for (JSONObject n : core.notes.values()) if (Core.visible(n, peer.optString("uid"))) {
                    ids.add(n.getJSONObject("s").optString("owner"));
                    if (n.has("c")) ids.add(n.getJSONObject("c").optString("by"));
                }
                for (String u : ids) if (all.has(u)) r.put(u, all.get(u));
            }
            return Merge.copy(r.put(core.uid(), new JSONObject().put("name", core.state.optString("uname")).put("t", core.state.optLong("unameT"))));
        }
    }

    /**
     * EN: Takes over newer user names and links.
     * DE: Übernimmt neuere Benutzernamen und Zuordnungen.
     * FR: Reprend les noms et liens d'utilisateurs plus récents.
     */
    void takeUsers(JSONObject peer, JSONObject in) throws JSONException {
        if (in == null) return;
        boolean ch = false;
        synchronized (core) {
            JSONObject us = core.obj("users");
            for (Iterator<String> i = in.keys(); i.hasNext(); ) {
                String u = i.next();
                JSONObject f = in.optJSONObject(u), o = us.optJSONObject(u);
                if (f == null) continue;
                if (u.equals(core.uid())) {
                    if (trusted(peer) && f.optLong("t") > core.state.optLong("unameT")) { core.state.put("uname", f.optString("name")).put("unameT", f.optLong("t")); ch = true; }
                } else if (trusted(peer)) {
                    if (o == null || f.optLong("t") > o.optLong("t")) {
                        us.put(u, f); ch = true;
                        if (f.optBoolean("gone") && !u.equals(peer.optString("uid"))) dropPeersOf(u);
                    }
                } else if (u.equals(peer.optString("uid"))) {
                    if (o != null && !o.optString("name").equals(f.optString("name")) && f.optLong("t") > o.optLong("t")) { o.put("name", f.optString("name")).put("t", f.optLong("t")); ch = true; }
                // EN: the name only, no contact
                // DE: nur der Name, kein Kontakt
                // FR: seulement le nom, pas un contact
                } else if (o == null) { us.put(u, f.put("gone", true)); ch = true; }
            }
            if (ch) core.saveState();
        }
        if (ch) core.changed(false);
    }

    /**
     * EN: Forgets all devices of a user.
     * DE: Vergisst alle Geräte eines Benutzers.
     * FR: Oublie tous les appareils d'un utilisateur.
     */
    void dropPeersOf(String uid) {
        JSONObject ps = core.obj("peers");
        List<String> l = new ArrayList<>();
        for (Iterator<String> i = ps.keys(); i.hasNext(); ) { String k = i.next(); if (ps.optJSONObject(k).optString("uid").equals(uid)) l.add(k); }
        for (String k : l) ps.remove(k);
    }

    // ---------- EN: Answers | DE: Antworten | FR: Réponses
    /**
     * EN: Answers a decrypted request: "sync", "push", "image", "putimage", "bye" and so on.
     * DE: Beantwortet eine entschlüsselte Anfrage: "sync", "push", "image", "putimage", "bye" usw.
     * FR: Répond à une requête déchiffrée : « sync », « push », « image », « putimage », « bye », etc.
     */
    JSONObject answer(JSONObject peer, Msg m, byte[][] bin, String host) throws Exception {
        String dev = peer.getString("dev");
        touch(dev, m.j.optString("name"), host, m.j.optInt("port"));
        JSONObject r = new JSONObject().put("name", core.state.optString("name"));
        switch (m.j.optString("op")) {
            case "digest":
                takeUsers(peer, m.j.optJSONObject("users"));
                state(dev, true, null);
                return r.put("same", digest(heads(peer)).equals(m.j.optString("digest"))).put("users", usersFor(peer)).put("images", missingImages(peer));
            case "heads":
                return r.put("notes", missing(peer, m.j.getJSONObject("heads"))).put("heads", heads(peer));
            case "push": {
                int c = accept(peer, m.j.getJSONArray("notes"));
                if (c > 0) { core.changed(true); }
                return r.put("changed", c).put("images", missingImages(peer));
            }
            case "getimage": {
                String id = m.j.optString("id");
                if (!mayImage(peer, id) || !core.image(id).exists()) return r.put("none", true);
                bin[0] = Core.bytes(core.image(id));
                return r;
            }
            case "putimage":
                if (mayImage(peer, m.j.optString("id")) && Core.blobId(m.bin).equals(m.j.optString("id"))) { core.putBlob(m.bin); core.changed(true); }
                return r;
            case "bye":
                synchronized (core) { core.obj("peers").remove(dev); core.saveState(); }
                core.changed(false);
                return r;
            default: throw new Refused(400, "unbekannt");
        }
    }

    /**
     * EN: Remembers address and name of a device that has just been in contact.
     * DE: Merkt sich Adresse und Namen eines Geräts, das sich gerade gemeldet hat.
     * FR: Mémorise l'adresse et le nom d'un appareil qui vient de se manifester.
     */
    void touch(String dev, String name, String host, int port) throws JSONException {
        synchronized (core) {
            JSONObject p = core.obj("peers").optJSONObject(dev);
            if (p == null) return;
            boolean ch = false;
            if (host != null && !host.equals("127.0.0.1") && !host.equals(p.optString("host")) || host != null && p.optString("host").isEmpty()) { p.put("host", host); ch = true; }
            if (port > 0 && port != p.optInt("port")) { p.put("port", port); ch = true; }
            if (name != null && !name.isEmpty() && !name.equals(p.optString("name"))) { p.put("name", name); ch = true; }
            if (ch) core.saveState();
        }
    }

    /**
     * EN: Sets the display state (online, error, last sync).
     * DE: Setzt den Anzeigezustand (erreichbar, Fehler, letzter Abgleich).
     * FR: Définit l'état affiché (en ligne, erreur, dernière synchronisation).
     */
    void state(String dev, boolean online, String err) {
        JSONObject o = status.get(dev);
        boolean was = o != null && o.optBoolean("online");
        String we = o == null ? "" : o.optString("error");
        try {
            JSONObject n = new JSONObject().put("online", online).put("error", err == null ? "" : err).put("last", online ? System.currentTimeMillis() : o == null ? lastSync(dev) : o.optLong("last"));
            status.put(dev, n);
            if (online) { synchronized (core) { JSONObject p = core.obj("peers").optJSONObject(dev); if (p != null) p.put("last", n.optLong("last")); } }
        } catch (JSONException e) { throw new RuntimeException(e); }
        if (was != online || !we.equals(err == null ? "" : err)) core.changed(false);
    }

    long lastSync(String dev) { JSONObject p = core.obj("peers").optJSONObject(dev); return p == null ? 0 : p.optLong("last"); }

    // ---------- EN: Starting a sync | DE: Abgleich anstoßen | FR: Lancer la synchronisation
    /**
     * EN: Starts a sync after ms; several requests become one.
     * DE: Stößt nach ms einen Abgleich an; mehrere Wünsche werden einer.
     * FR: Lance une synchronisation après ms ; plusieurs demandes n'en font qu'une.
     */
    public synchronized void soon(long ms) {
        if (pending != null) pending.cancel(false);
        pending = timer.schedule(() -> { pool.execute(this::syncAll); }, ms, TimeUnit.MILLISECONDS);
    }

    /**
     * EN: Paired devices with their state.
     * DE: Gekoppelte Geräte mit Zustand.
     * FR: Appareils associés avec leur état.
     */
    public List<JSONObject> peers() {
        List<JSONObject> l = new ArrayList<>();
        synchronized (core) {
            JSONObject ps = core.obj("peers");
            for (Iterator<String> i = ps.keys(); i.hasNext(); ) l.add(Merge.copy(ps.optJSONObject(i.next())));
        }
        return l;
    }

    /**
     * EN: Syncs with all reachable devices and waits. Returns how many were reached.
     * DE: Gleicht mit allen erreichbaren Geräten ab und wartet darauf. Liefert die Zahl der erreichten.
     * FR: Synchronise avec tous les appareils joignables et attend. Renvoie leur nombre.
     */
    public int syncAll() {
        if (!on()) return 0;
        List<Future<Boolean>> fs = new ArrayList<>();
        for (JSONObject p : peers()) fs.add(pool.submit(() -> syncWith(p.getString("dev"))));
        int n = 0;
        for (Future<Boolean> f : fs) try { if (f.get()) n++; } catch (Exception e) { /* shown in the state | steht im Status | visible dans l'état */ }
        return n;
    }

    /**
     * EN: Syncs with one device; if its address has changed it is searched for first.
     * DE: Gleicht mit einem Gerät ab; hat sich die Adresse geändert, wird es erst gesucht.
     * FR: Synchronise avec un appareil ; si son adresse a changé, il est d'abord recherché.
     */
    public boolean syncWith(String dev) {
        synchronized (locks.computeIfAbsent(dev, k -> new Object())) {
            for (int versuch = 0; ; versuch++) {
                JSONObject p;
                synchronized (core) { p = Merge.copy(core.obj("peers").optJSONObject(dev)); }
                if (p == null) return false;
                try {
                    if (p.optString("host").isEmpty()) throw new ConnectException();
                    exchange(p);
                    state(dev, true, null);
                    return true;
                } catch (Refused e) {
                    // EN: Another device may have this address by now
                    // DE: Unter der Adresse kann inzwischen ein anderes Gerät wohnen
                    // FR: Un autre appareil peut désormais avoir cette adresse
                    if (versuch == 0 && find(dev, 1200) && moved(dev, p)) continue;
                    state(dev, false, e.code == 403 ? "Kopplung wurde am anderen Gerät aufgehoben" : e.getMessage());
                    return false;
                } catch (IOException e) {
                    if (versuch == 0 && find(dev, 1200)) continue;
                    state(dev, false, null);
                    return false;
                } catch (GeneralSecurityException e) {
                    state(dev, false, "Schlüssel passt nicht, bitte neu koppeln");
                    return false;
                } catch (Exception e) {
                    e.printStackTrace();
                    state(dev, false, String.valueOf(e.getMessage()));
                    return false;
                }
            }
        }
    }

    /**
     * EN: Has the device got a new address meanwhile?
     * DE: Hat das Gerät inzwischen eine neue Adresse?
     * FR: L'appareil a-t-il une nouvelle adresse entre-temps ?
     */
    boolean moved(String dev, JSONObject old) {
        synchronized (core) {
            JSONObject p = core.obj("peers").optJSONObject(dev);
            return p != null && !(p.optString("host") + p.optInt("port")).equals(old.optString("host") + old.optInt("port"));
        }
    }

    JSONObject req(String op) throws JSONException {
        return new JSONObject().put("op", op).put("name", core.state.optString("name")).put("port", port);
    }

    /**
     * EN: The sync itself: compare tables of contents, fetch, merge, send the rest, then pictures.
     * DE: Der eigentliche Abgleich: Verzeichnisse vergleichen, holen, zusammenführen, Rest senden, dann Bilder.
     * FR: La synchronisation même : comparer les sommaires, récupérer, fusionner, envoyer le reste, puis les images.
     */
    void exchange(JSONObject p) throws Exception {
        JSONObject mine = heads(p);
        JSONObject a = call(p, req("digest").put("digest", digest(mine)).put("users", usersFor(p)), null).j;
        touch(p.getString("dev"), a.optString("name"), null, 0);
        takeUsers(p, a.optJSONObject("users"));
        JSONArray want = a.optJSONArray("images");
        if (!a.optBoolean("same")) {
            JSONObject h = call(p, req("heads").put("heads", mine), null).j;
            int c = accept(p, h.getJSONArray("notes"));
            if (c > 0) core.changed(peers().size() > 1);
            // EN: After merging: everything missing or older over there
            // DE: Nach dem Zusammenführen: alles, was drüben fehlt oder älter ist
            // FR: Après la fusion : tout ce qui manque ou est plus ancien en face
            JSONArray up = missing(p, h.getJSONObject("heads"));
            if (up.length() > 0) want = call(p, req("push").put("notes", up), null).j.optJSONArray("images");
        }
        boolean got = false;
        JSONArray need = missingImages(p);
        for (int i = 0; i < need.length(); i++) {
            Msg m = call(p, req("getimage").put("id", need.getString(i)), null);
            if (!m.j.optBoolean("none") && m.bin.length > 0 && Core.blobId(m.bin).equals(need.getString(i))) { core.putBlob(m.bin); got = true; }
        }
        if (got) core.changed(peers().size() > 1);
        for (int i = 0; want != null && i < want.length(); i++) {
            String id = want.optString(i);
            if (mayImage(p, id) && core.image(id).exists()) call(p, req("putimage").put("id", id), Core.bytes(core.image(id)));
        }
    }

    // ---------- EN: Search on the Wi-Fi (UDP broadcast) | DE: Suche im WLAN (UDP-Rundruf) | FR: Recherche en Wi-Fi (diffusion UDP)
    /**
     * EN: Starts search answers (UDP) and the regular sync.
     * DE: Startet die Antwort auf die Suche (UDP) und den regelmäßigen Abgleich.
     * FR: Démarre la réponse à la recherche (UDP) et la synchronisation régulière.
     */
    public void start(int udpPort) {
        try {
            udp = new DatagramSocket(null);
            udp.setReuseAddress(true); udp.setBroadcast(true);
            udp.bind(new InetSocketAddress("0.0.0.0", udpPort));
            Thread t = new Thread(this::listen, "suche");
            t.setDaemon(true); t.start();
        } catch (IOException e) { System.err.println("Suche im WLAN nicht möglich: " + e); }
        pool.execute(this::hello);
        timer.scheduleWithFixedDelay(() -> pool.execute(this::syncAll), 1, 30, TimeUnit.SECONDS);
        timer.scheduleWithFixedDelay(() -> { try { core.housekeeping(); core.autoBackup(); } catch (Exception e) { System.err.println("Sicherung: " + e); } }, 20, 3600, TimeUnit.SECONDS);
    }

    JSONObject me(String kind) throws JSONException {
        JSONObject j = new JSONObject().put("app", "notizen").put("k", kind).put("dev", core.dev()).put("name", core.state.optString("name")).put("port", port);
        if (server) j.put("server", true);
        if (pairOpen()) j.put("pair", pairFor.equals("own") || pairFor.equals("other") ? pairFor : "managed").put("uname", core.state.optString("uname")).put("forName", pairFor.length() > 5 ? core.userName(pairFor) : "");
        return j;
    }

    /**
     * EN: Broadcast addresses of all networks.
     * DE: Rundrufadressen aller Netze.
     * FR: Adresses de diffusion de tous les réseaux.
     */
    static List<InetAddress> broadcasts() {
        Set<InetAddress> r = new LinkedHashSet<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces()))
                if (n.isUp() && !n.isLoopback()) for (InterfaceAddress a : n.getInterfaceAddresses()) if (a.getBroadcast() != null) r.add(a.getBroadcast());
            r.add(InetAddress.getByName("255.255.255.255"));
        } catch (Exception e) { /* no network | kein Netz | pas de réseau */ }
        return new ArrayList<>(r);
    }

    void send(DatagramSocket s, JSONObject j) throws IOException {
        byte[] d = j.toString().getBytes("UTF-8");
        for (InetAddress a : broadcasts()) try { s.send(new DatagramPacket(d, d.length, a, PORT)); } catch (IOException e) { /* next interface | nächste Schnittstelle | interface suivante */ }
    }

    /**
     * EN: "I am here": whoever knows me syncs at once.
     * DE: "Ich bin da": wer mich kennt, gleicht sofort ab.
     * FR: « Je suis là » : ceux qui me connaissent synchronisent aussitôt.
     */
    public void hello() {
        if (udp == null || !on()) return;
        try { send(udp, me("hello")); } catch (Exception e) { /* does not matter | egal | sans importance */ }
    }

    /**
     * EN: Answers search calls and reacts to "I am here".
     * DE: Beantwortet Suchrufe und reagiert auf "Ich bin da".
     * FR: Répond aux recherches et réagit à « Je suis là ».
     */
    void listen() {
        byte[] b = new byte[2048];
        while (!udp.isClosed()) {
            try {
                DatagramPacket p = new DatagramPacket(b, b.length);
                udp.receive(p);
                JSONObject j = new JSONObject(new String(b, 0, p.getLength(), "UTF-8"));
                if (!j.optString("app").equals("notizen") || j.optString("dev").equals(core.dev())) continue;
                String k = j.optString("k");
                if (k.equals("who") && !solo() && (j.optString("for").isEmpty() || j.optString("for").equals(core.dev()))) {
                    byte[] d = me("here").toString().getBytes("UTF-8");
                    udp.send(new DatagramPacket(d, d.length, p.getSocketAddress()));
                } else if (k.equals("hello")) {
                    boolean known;
                    String dev = j.optString("dev");
                    synchronized (core) { known = core.obj("peers").has(dev); }
                    if (known && on()) { touch(dev, null, p.getAddress().getHostAddress(), j.optInt("port")); pool.execute(() -> syncWith(dev)); }
                }
            } catch (IOException e) { if (udp.isClosed()) return; try { Thread.sleep(200); } catch (InterruptedException x) { return; } }
            catch (Exception e) { /* foreign packet | fremdes Paket | paquet étranger */ }
        }
    }

    /**
     * EN: Searches for devices; dev != null: only this one, and remembers its new address.
     * DE: Sucht Geräte; dev != null: nur dieses, und merkt sich die neue Adresse.
     * FR: Recherche des appareils ; dev != null : seulement celui-ci, en mémorisant sa nouvelle adresse.
     */
    public JSONArray scan(String dev, int ms) throws Exception {
        Map<String, JSONObject> r = new LinkedHashMap<>();
        try (DatagramSocket s = new DatagramSocket()) {
            s.setBroadcast(true);
            JSONObject q = new JSONObject().put("app", "notizen").put("k", "who").put("dev", core.dev());
            if (dev != null) q.put("for", dev);
            long end = System.currentTimeMillis() + ms, again = 0;
            byte[] b = new byte[2048];
            while (System.currentTimeMillis() < end) {
                if (System.currentTimeMillis() > again) { send(s, q); again = System.currentTimeMillis() + 400; }
                s.setSoTimeout(150);
                try {
                    DatagramPacket p = new DatagramPacket(b, b.length);
                    s.receive(p);
                    JSONObject j = new JSONObject(new String(b, 0, p.getLength(), "UTF-8"));
                    if (!j.optString("app").equals("notizen") || j.optString("dev").equals(core.dev())) continue;
                    r.put(j.optString("dev"), j.put("host", p.getAddress().getHostAddress()));
                    if (dev != null) break;
                } catch (SocketTimeoutException e) { /* go on | weiter | continuer */ } catch (JSONException e) { /* foreign | fremd | étranger */ }
            }
        }
        return new JSONArray(r.values());
    }

    boolean find(String dev, int ms) {
        try {
            JSONArray a = scan(dev, ms);
            for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optString("dev").equals(dev)) {
                touch(dev, null, a.getJSONObject(i).optString("host"), a.getJSONObject(i).optInt("port"));
                return true;
            }
        } catch (Exception e) { /* not there | nicht da | absent */ }
        return false;
    }

    // ---------- EN: Pairing | DE: Koppeln | FR: Association
    static final int ITER = 150000;
    String pairCode;
    long pairUntil;
    int pairTries;
    // EN: Whom the pairing is for: "own" myself, "other" somebody else, otherwise the id of a managed user
    // DE: Für wen gekoppelt wird: "own" ich selbst, "other" jemand anderes, sonst Kennung eines verwalteten Benutzers
    // FR: Pour qui est l'association : « own » moi-même, « other » quelqu'un d'autre, sinon l'identifiant d'un utilisateur géré
    String pairFor = "own";
    final Map<String, Object[]> pairing = new LinkedHashMap<>();
    // EN: Last paired, so that the display of the waiting device moves on
    // DE: Zuletzt gekoppelt, damit die Anzeige am wartenden Gerät weiterschaltet
    // FR: Dernière association, pour que l'affichage de l'appareil en attente avance
    public String lastPaired = "";

    /**
     * EN: Is a pairing code being shown?
     * DE: Wird gerade ein Kopplungscode angezeigt?
     * FR: Un code d'association est-il affiché ?
     */
    public synchronized boolean pairOpen() { return pairCode != null && System.currentTimeMillis() < pairUntil; }

    /**
     * EN: Shows a new 8-digit code: valid 5 minutes, at most 5 attempts.
     * DE: Zeigt einen neuen 8-stelligen Code: 5 Minuten gültig, höchstens 5 Versuche.
     * FR: Affiche un nouveau code à 8 chiffres : valable 5 minutes, 5 essais au plus.
     */
    public synchronized JSONObject openPairing(String target) throws JSONException {
        if (!target.equals("own") && !target.equals("other") && !core.managed(target)) throw new NoSuchElementException("Benutzer gibt es nicht");
        pairCode = String.format(Locale.ROOT, "%08d", Core.RND.nextInt(100000000));
        pairUntil = System.currentTimeMillis() + 300000; pairTries = 0; pairFor = target; lastPaired = "";
        pairing.clear(); together();
        return new JSONObject().put("code", pairCode).put("until", pairUntil).put("addr", new JSONArray(addresses())).put("port", port);
    }

    /**
     * EN: Ends the pairing.
     * DE: Beendet das Koppeln.
     * FR: Termine l'association.
     */
    public synchronized void closePairing() { pairCode = null; pairing.clear(); }

    /**
     * EN: Own addresses in the home network.
     * DE: Eigene Adressen im Heimnetz.
     * FR: Adresses propres dans le réseau domestique.
     */
    public static List<String> addresses() {
        List<String> r = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback() || n.getName().startsWith("docker") || n.getName().startsWith("br-") || n.getName().startsWith("veth")) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) if (a instanceof Inet4Address) r.add(a.getHostAddress());
            }
        } catch (Exception e) { /* no network | kein Netz | pas de réseau */ }
        return r;
    }

    static KeyPair keys() throws GeneralSecurityException {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"));
        return g.generateKeyPair();
    }

    /**
     * EN: Key agreement on P-256; the foreign point is checked first.
     * DE: Schlüsselvereinbarung auf P-256; der fremde Punkt wird erst geprüft.
     * FR: Accord de clé sur P-256 ; le point reçu est d'abord vérifié.
     */
    static byte[] ecdh(PrivateKey k, byte[] pub) throws GeneralSecurityException {
        ECPublicKey p = (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(pub));
        // EN: The point must lie on P-256
        // DE: Der Punkt muss auf P-256 liegen
        // FR: Le point doit appartenir à P-256
        BigInteger q = new BigInteger("FFFFFFFF00000001000000000000000000000000FFFFFFFFFFFFFFFFFFFFFFFF", 16);
        BigInteger b = new BigInteger("5AC635D8AA3A93E7B3EBBD55769886BC651D06B0CC53B0F63BCE3C3E27D2604B", 16);
        BigInteger x = p.getW().getAffineX(), y = p.getW().getAffineY();
        EllipticCurve cu = p.getParams().getCurve();
        if (!((ECFieldFp) cu.getField()).getP().equals(q) || !cu.getB().equals(b)
                || !y.multiply(y).mod(q).equals(x.pow(3).subtract(x.multiply(BigInteger.valueOf(3))).add(b).mod(q))) throw new InvalidKeyException("Kurve");
        KeyAgreement a = KeyAgreement.getInstance("ECDH");
        a.init(k); a.doPhase(p, true);
        return a.generateSecret();
    }

    /**
     * EN: From code and ECDH: key, proof of the joining and proof of the showing device (PBKDF2, 150000 rounds).
     * DE: Aus Code und ECDH: Schlüssel, Nachweis des Anfragers, Nachweis des Gastgebers (PBKDF2, 150000 Runden).
     * FR: À partir du code et d'ECDH : clé, preuve du demandeur et preuve de l'hôte (PBKDF2, 150000 tours).
     */
    static byte[][] derive(String code, byte[] z, byte[] pubJ, byte[] pubH) throws GeneralSecurityException {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        d.update(pubJ); d.update(pubH);
        byte[] c = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(new PBEKeySpec(code.toCharArray(), d.digest(), ITER, 256)).getEncoded();
        return new byte[][]{hmac(c, z, "key".getBytes()), hmac(c, z, "J".getBytes()), hmac(c, z, "H".getBytes())};
    }

    /**
     * EN: Device showing the code: steps 1 and 2 of the pairing.
     * DE: Gerät, das den Code zeigt: Schritt 1 und 2 der Kopplung.
     * FR: Appareil qui affiche le code : étapes 1 et 2 de l'association.
     */
    byte[] servePair(int step, byte[] body, String host) throws Exception {
        JSONObject q = new JSONObject(new String(body, "UTF-8"));
        String dev = q.getString("dev"), code, target;
        Object[] s;
        synchronized (this) {
            if (!pairOpen()) throw new Refused(403, "Am anderen Gerät ist kein Koppeln geöffnet");
            code = pairCode; target = pairFor;
            if (step == 1) {
                if (!Core.okId(dev)) throw new Refused(400, "Kennung");
                KeyPair k = keys();
                if (pairing.size() > 20) pairing.clear();
                pairing.put(dev, new Object[]{k, unb64(q.getString("pub"))});
                return new JSONObject().put("pub", b64(k.getPublic().getEncoded())).put("dev", core.dev()).put("name", core.state.optString("name")).toString().getBytes("UTF-8");
            }
            s = pairing.remove(dev);
            if (s == null) throw new Refused(400, "Bitte noch einmal versuchen");
            if (++pairTries > 5) { closePairing(); throw new Refused(403, "Zu viele Versuche, bitte neuen Code anzeigen"); }
        }
        KeyPair k = (KeyPair) s[0];
        byte[] pubJ = (byte[]) s[1];
        byte[][] d = derive(code, ecdh(k.getPrivate(), pubJ), pubJ, k.getPublic().getEncoded());
        if (!MessageDigest.isEqual(d[1], unb64(q.getString("mac")))) throw new Refused(403, "Der Code stimmt nicht");
        byte[] in = unb64(q.getString("info"));
        JSONObject i = unpack(open(d[0], Arrays.copyOf(in, 12), "pj", in, 12)).j;
        boolean own = target.equals("own"), other = target.equals("other"), hub = !own && !other;
        JSONObject r = new JSONObject().put("own", own).put("hub", hub);
        synchronized (core) {
            String theirs = i.getString("uid"), uname = i.optString("uname");
            long ut = i.optLong("unameT");
            if (own) {
                if (!theirs.equals(core.uid())) {
                    // EN: the other side takes over my identity
                    // DE: der andere übernimmt meine Identität
                    // FR: l'autre reprend mon identité
                    if (!i.optBoolean("paired")) r.put("be", core.uid());
                    else if (core.obj("peers").length() == 0) adopt(theirs, uname, ut);
                    else throw new Refused(409, "Beide Geräte gehören schon zu verschiedenen Benutzern. Bitte zuerst am Handy die alte Kopplung entfernen.");
                }
                theirs = core.uid();
            } else if (hub) {
                if (theirs.equals(core.uid()) && i.optBoolean("paired")) throw new Refused(409, "Dieses Gerät ist schon als dein eigenes Gerät gekoppelt.");
                if (!theirs.equals(target)) {
                    boolean used = false;
                    for (JSONObject p : peers()) used |= p.optString("uid").equals(target);
                    if (!i.optBoolean("paired")) r.put("be", target);
                    // EN: the user already has an id from elsewhere
                    // DE: der Benutzer hat schon eine Kennung von woanders
                    // FR: l'utilisateur a déjà un identifiant venu d'ailleurs
                    else if (!used) replaceUser(target, theirs);
                    else throw new Refused(409, "Dieses Gerät gehört schon zu einem anderen Benutzer. Bitte zuerst dort die alte Kopplung entfernen.");
                    if (r.has("be")) theirs = target;
                }
                uname = core.userName(theirs); ut = core.obj("users").getJSONObject(theirs).optLong("t");
                r.put("beName", uname).put("beT", ut);
            } else if (theirs.equals(core.uid())) throw new Refused(409, "Das ist schon dein eigenes Gerät. Bitte als eigenes Gerät koppeln.");
            addPeer(dev, i.optString("name"), theirs, uname, ut, d[0], host, i.optInt("port", PORT));
            r.put("uid", core.uid()).put("uname", core.state.optString("uname")).put("unameT", core.state.optLong("unameT")).put("name", core.state.optString("name"));
        }
        synchronized (this) { closePairing(); lastPaired = i.optString("name"); }
        core.changed(false);
        soon(2500);
        byte[] n = new byte[12];
        Core.RND.nextBytes(n);
        byte[] ct = seal(d[0], n, "ph", pack(r, null)), out = new byte[12 + ct.length];
        System.arraycopy(n, 0, out, 0, 12); System.arraycopy(ct, 0, out, 12, ct.length);
        return new JSONObject().put("mac", b64(d[2])).put("info", b64(out)).toString().getBytes("UTF-8");
    }

    /**
     * EN: Device where the code was typed in.
     * DE: Gerät, an dem der Code eingegeben wurde.
     * FR: Appareil où le code a été saisi.
     */
    public JSONObject join(String host, int port, String code) throws Exception {
        code = code.replaceAll("\\D", "");
        if (code.length() != 8) throw new IllegalArgumentException("Der Code hat 8 Ziffern");
        KeyPair k = keys();
        byte[] pubJ = k.getPublic().getEncoded();
        JSONObject a = new JSONObject(new String(post(host, port, "/pair/1", null, new JSONObject().put("dev", core.dev()).put("pub", b64(pubJ)).toString().getBytes("UTF-8"), 4000, 15000), "UTF-8"));
        byte[] pubH = unb64(a.getString("pub"));
        byte[][] d = derive(code, ecdh(k.getPrivate(), pubH), pubJ, pubH);
        JSONObject i;
        synchronized (core) {
            i = new JSONObject().put("uid", core.uid()).put("uname", core.state.optString("uname")).put("unameT", core.state.optLong("unameT")).put("name", core.state.optString("name"))
                    .put("port", this.port).put("paired", core.obj("peers").length() > 0);
        }
        byte[] n = new byte[12];
        Core.RND.nextBytes(n);
        byte[] ct = seal(d[0], n, "pj", pack(i, null)), info = new byte[12 + ct.length];
        System.arraycopy(n, 0, info, 0, 12); System.arraycopy(ct, 0, info, 12, ct.length);
        JSONObject r = new JSONObject(new String(post(host, port, "/pair/2", null, new JSONObject().put("dev", core.dev()).put("mac", b64(d[1])).put("info", b64(info)).toString().getBytes("UTF-8"), 4000, 30000), "UTF-8"));
        if (!MessageDigest.isEqual(d[2], unb64(r.getString("mac")))) throw new IOException("Das andere Gerät konnte den Code nicht nachweisen");
        byte[] in = unb64(r.getString("info"));
        JSONObject h = unpack(open(d[0], Arrays.copyOf(in, 12), "ph", in, 12)).j;
        synchronized (core) {
            if (h.has("be")) adopt(h.getString("be"), h.optBoolean("own") ? h.optString("uname") : h.optString("beName"), h.optBoolean("own") ? h.optLong("unameT") : h.optLong("beT"));
            addPeer(a.getString("dev"), h.optString("name"), h.getString("uid"), h.optString("uname"), h.optLong("unameT"), d[0], host, port);
            if (h.optBoolean("hub")) { core.obj("peers").getJSONObject(a.getString("dev")).put("hub", true); core.saveState(); }
        }
        together();
        core.changed(false);
        String dev = a.getString("dev");
        pool.execute(() -> syncWith(dev));
        return new JSONObject().put("name", h.optString("name")).put("uname", h.optString("uname")).put("own", h.optBoolean("own")).put("hub", h.optBoolean("hub"));
    }

    /**
     * EN: Stores a new pairing.
     * DE: Speichert eine neue Kopplung.
     * FR: Enregistre une nouvelle association.
     */
    void addPeer(String dev, String name, String uid, String uname, long ut, byte[] key, String host, int port) throws JSONException {
        core.obj("peers").put(dev, new JSONObject().put("dev", dev).put("name", name).put("uid", uid).put("key", b64(key)).put("host", host).put("port", port));
        if (!uid.equals(core.uid())) core.obj("users").put(uid, new JSONObject().put("name", uname.isEmpty() ? name : uname).put("t", Math.max(ut, 1)));
        status.remove(dev);
        core.saveState();
    }

    /**
     * EN: This device had no pairing yet and from now on belongs to user uid.
     * DE: Dieses Gerät hatte noch keine Kopplung und gehört ab jetzt dem Benutzer uid.
     * FR: Cet appareil n'avait pas d'association et appartient désormais à l'utilisateur uid.
     */
    void adopt(String uid, String uname, long ut) throws JSONException {
        String old = core.uid();
        for (JSONObject x : new ArrayList<>(core.notes.values())) {
            JSONObject n = new JSONObject(x.toString().replace("\"" + old + "\"", "\"" + uid + "\""));
            core.store(n);
        }
        core.state.put("uid", uid);
        if (!uname.isEmpty()) core.state.put("uname", uname).put("unameT", ut);
        core.obj("users").remove(uid);
        core.saveState();
    }

    /**
     * EN: Replaces a user id in all notes.
     * DE: Ersetzt eine Benutzerkennung in allen Notizen.
     * FR: Remplace un identifiant d'utilisateur dans toutes les notes.
     */
    void replaceUser(String old, String neu) throws JSONException {
        for (JSONObject x : new ArrayList<>(core.notes.values()))
            if (x.toString().contains("\"" + old + "\"")) core.store(new JSONObject(x.toString().replace("\"" + old + "\"", "\"" + neu + "\"")));
        core.obj("users").put(neu, core.obj("users").get(old));
        core.obj("users").remove(old);
        core.manage(old, false); core.manage(neu, true);
    }

    /**
     * EN: Removes a user and the devices from the administration. The private notes vanish from this computer, not from the user's own
     *     devices.
     * DE: Nimmt einen Benutzer samt Geräten aus der Verwaltung. Seine privaten Notizen verschwinden von diesem Rechner, nicht von seinen
     *     Geräten.
     * FR: Retire un utilisateur et ses appareils de l'administration. Ses notes privées disparaissent de cet ordinateur, pas de ses
     *     appareils.
     */
    public void removeUser(String u) throws JSONException {
        if (u.equals(core.uid())) throw new IllegalArgumentException("Das bist du selbst");
        for (JSONObject p : peers()) if (p.optString("uid").equals(u)) removePeer(p.getString("dev"));
        synchronized (core) {
            JSONObject o = core.obj("users").optJSONObject(u);
            if (o != null) o.put("gone", true).put("t", Math.max(System.currentTimeMillis(), o.optLong("t") + 1));
            core.manage(u, false);
            for (JSONObject x : new ArrayList<>(core.notes.values())) { JSONObject n = Merge.copy(x); if (core.tidy(n)) core.store(n); }
        }
        core.changed(true);
    }

    /**
     * EN: Removes a pairing on both sides, if the other device can be reached.
     * DE: Hebt eine Kopplung auf beiden Seiten auf, sofern das andere Gerät erreichbar ist.
     * FR: Supprime une association des deux côtés si l'autre appareil est joignable.
     */
    public void removePeer(String dev) throws JSONException {
        JSONObject p;
        synchronized (core) {
            p = Merge.copy(core.obj("peers").optJSONObject(dev));
            if (p == null) return;
            core.obj("peers").remove(dev);
            boolean more = false;
            JSONObject ps = core.obj("peers");
            for (Iterator<String> i = ps.keys(); i.hasNext(); ) more |= ps.getJSONObject(i.next()).optString("uid").equals(p.optString("uid"));
            JSONObject u = core.obj("users").optJSONObject(p.optString("uid"));
            if (!more && u != null && !core.managed(p.optString("uid"))) u.put("gone", true).put("t", System.currentTimeMillis());
            core.saveState();
        }
        status.remove(dev);
        core.changed(true);
        pool.execute(() -> { try { call(p, req("bye"), null); } catch (Exception e) { /* will notice next time | merkt es beim nächsten Mal | le remarquera la prochaine fois */ } });
    }

    /**
     * EN: Stops search and timer.
     * DE: Beendet Suche und Zeitgeber.
     * FR: Arrête la recherche et la minuterie.
     */
    public void stop() { if (udp != null) udp.close(); timer.shutdownNow(); }
}
