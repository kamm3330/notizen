package de.notizen;

import org.json.*;
import java.io.*;
import java.security.GeneralSecurityException;
import java.text.Normalizer;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;

/**
 * EN: Notes protected by a password. Text and pictures are encrypted with a random key per note (AES-256-GCM); that key is itself
 *     encrypted with the password (PBKDF2). Only the title stays readable. Part "c" then has empty "blocks" and "lock", a list of
 *     envelopes: normally one, several after changes at the same time. Without the password nobody can open the note, no device and
 *     no server. An opened note is known by a token that lives in memory only.
 * DE: Notizen mit Passwort. Text und Bilder sind mit einem zufälligen Schlüssel je Notiz verschlüsselt (AES-256-GCM), dieser Schlüssel
 *     wiederum mit dem Passwort (PBKDF2). Lesbar bleibt nur der Titel. Der Teil "c" hat dann leere "blocks" und "lock", eine Liste von
 *     Umschlägen: meist einer, nach gleichzeitigen Änderungen mehrere. Ohne Passwort kann niemand die Notiz öffnen, kein Gerät und kein
 *     Server. Eine geöffnete Notiz wird über eine Marke erkannt, die nur im Arbeitsspeicher steht.
 * FR: Notes protégées par mot de passe. Texte et images sont chiffrés avec une clé aléatoire par note (AES-256-GCM), elle-même chiffrée
 *     avec le mot de passe (PBKDF2). Seul le titre reste lisible. La partie « c » a alors des « blocks » vides et « lock », une liste
 *     d'enveloppes : en général une, plusieurs après des modifications simultanées. Sans le mot de passe, personne ne peut ouvrir la
 *     note, ni appareil ni serveur. Une note ouverte est reconnue par un jeton gardé uniquement en mémoire.
 */
public class Lock {
    static final int ROUNDS = 200000;
    static final long TTL = 10 * 60000;
    static final byte[] MAGIC = {'N', 'Z', 'L', '1'};
    final Core core;
    final Map<String, Session> open = new HashMap<>();
    final Map<String, long[]> bad = new HashMap<>();

    Lock(Core core) { this.core = core; }

    /**
     * EN: An opened note: its keys, in memory only.
     * DE: Eine geöffnete Notiz: ihre Schlüssel, nur im Arbeitsspeicher.
     * FR: Une note ouverte : ses clés, en mémoire uniquement.
     */
    public static class Session { public final String token = Core.rnd(20), note; final List<byte[]> keys = new ArrayList<>(); long used = System.currentTimeMillis(); Session(String note) { this.note = note; } }

    /**
     * EN: The note is locked and was not opened with the password.
     * DE: Die Notiz ist gesperrt und wurde nicht mit dem Passwort geöffnet.
     * FR: La note est verrouillée et n'a pas été ouverte avec le mot de passe.
     */
    public static class Closed extends IllegalStateException { Closed() { super("Diese Notiz ist mit einem Passwort geschützt"); } }

    // ---------- EN: Encryption | DE: Verschlüsselung | FR: Chiffrement
    static byte[] crypt(boolean enc, byte[] key, byte[] d, int from, String bind) throws GeneralSecurityException {
        byte[] iv = new byte[12];
        if (enc) Core.RND.nextBytes(iv); else { if (d.length < from + 28) throw new AEADBadTagException(); System.arraycopy(d, from, iv, 0, 12); }
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(enc ? Cipher.ENCRYPT_MODE : Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        c.updateAAD(bind.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if (!enc) return c.doFinal(d, from + 12, d.length - from - 12);
        byte[] x = c.doFinal(d), r = new byte[from + 12 + x.length];
        System.arraycopy(iv, 0, r, from, 12); System.arraycopy(x, 0, r, from + 12, x.length);
        return r;
    }

    static byte[] derive(String password, byte[] salt, int rounds) throws GeneralSecurityException {
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(new PBEKeySpec(Normalizer.normalize(password, Normalizer.Form.NFC).toCharArray(), salt, rounds, 256)).getEncoded();
    }

    static String b64(byte[] d) { return Base64.getEncoder().encodeToString(d); }
    static byte[] un64(String s) { return Base64.getDecoder().decode(s); }

    // ---------- EN: State | DE: Zustand | FR: État
    /**
     * EN: Is the content part protected?
     * DE: Ist der Inhaltsteil geschützt?
     * FR: La partie contenu est-elle protégée ?
     */
    public static boolean locked(JSONObject c) { JSONArray l = c == null ? null : c.optJSONArray("lock"); return l != null && l.length() > 0; }

    /**
     * EN: Is this picture file encrypted?
     * DE: Ist diese Bilddatei verschlüsselt?
     * FR: Ce fichier d'image est-il chiffré ?
     */
    public static boolean sealed(byte[] d) { if (d.length < 32) return false; for (int i = 0; i < 4; i++) if (d[i] != MAGIC[i]) return false; return true; }

    /**
     * EN: Envelopes of two versions changed at the same time: all stay, in a fixed order. null if neither is protected.
     * DE: Umschläge zweier gleichzeitig geänderter Fassungen: alle bleiben, in fester Reihenfolge. null, wenn keine geschützt ist.
     * FR: Enveloppes de deux versions modifiées en même temps : toutes restent, dans un ordre fixe. null si aucune n'est protégée.
     */
    static JSONArray join(JSONObject a, JSONObject b) {
        if (!locked(a) && !locked(b)) return null;
        TreeMap<String, JSONObject> m = new TreeMap<>();
        for (JSONObject c : new JSONObject[]{a, b}) for (JSONObject e : Merge.list(c.optJSONArray("lock"))) m.put(String.format(Locale.ROOT, "%020d", e.optLong("t")) + e.optString("data"), e);
        return new JSONArray(m.values());
    }

    /**
     * EN: Opened note for a token, null if it is unknown, too old or belongs to another note.
     * DE: Geöffnete Notiz zu einer Marke, null wenn sie unbekannt, zu alt oder für eine andere Notiz ist.
     * FR: Note ouverte pour un jeton, null s'il est inconnu, trop vieux ou pour une autre note.
     */
    public synchronized Session session(String token, String note) {
        long now = System.currentTimeMillis();
        open.values().removeIf(s -> now - s.used > TTL);
        Session s = token == null ? null : open.get(token);
        if (s == null || note != null && !s.note.equals(note)) return null;
        s.used = now;
        return s;
    }
    public synchronized void close(String token) { open.remove(token); }

    // ---------- EN: Open and seal | DE: Öffnen und verschließen | FR: Ouvrir et sceller
    /**
     * EN: Content part with readable blocks. Several envelopes are merged like two versions; "rest" keeps those with another password.
     * DE: Inhaltsteil mit lesbaren Absätzen. Mehrere Umschläge werden wie zwei Fassungen zusammengeführt; "rest" behält die mit anderem
     *     Passwort.
     * FR: Partie contenu avec des blocs lisibles. Plusieurs enveloppes sont fusionnées comme deux versions ; « rest » garde celles avec
     *     un autre mot de passe.
     */
    static JSONObject read(JSONObject n, Session s) throws JSONException {
        JSONObject c = Merge.copy(n.getJSONObject("c")), acc = null;
        if (s == null) throw new Closed();
        JSONArray rest = new JSONArray(), left = c.optJSONArray("blocks");
        for (JSONObject e : Merge.list(c.optJSONArray("lock"))) {
            byte[] d = null;
            for (byte[] k : s.keys) try { d = crypt(false, k, un64(e.optString("data")), 0, "note:" + s.note); break; } catch (GeneralSecurityException | IllegalArgumentException x) { /* other key | anderer Schlüssel | autre clé */ }
            if (d == null) { rest.put(e); continue; }
            JSONObject v = new JSONObject(new String(d, java.nio.charset.StandardCharsets.UTF_8)).put("by", e.optString("by")).put("dev", e.optString("dev")).put("t", e.optLong("t"));
            if (acc != null) v.put("blocks", Merge.blocks(acc, v));
            acc = v;
        }
        if (acc == null) throw new Closed();
        // EN: text that an unprotected version brought along | DE: Text, den eine ungeschützte Fassung mitgebracht hat | FR: texte apporté par une version non protégée
        c.put("blocks", left != null && left.length() > 0 ? Merge.blocks(acc, c) : acc.getJSONArray("blocks"));
        c.remove("lock");
        if (rest.length() > 0) c.put("rest", rest);
        return c;
    }

    /**
     * EN: Encrypts the blocks; "how" is the envelope whose salt and wrapped key are used. Pictures that are still readable are
     *     replaced by encrypted ones.
     * DE: Verschlüsselt die Absätze; "how" ist der Umschlag, dessen Salz und verpackter Schlüssel benutzt werden. Noch lesbare Bilder
     *     werden durch verschlüsselte ersetzt.
     * FR: Chiffre les blocs ; « how » est l'enveloppe dont on reprend le sel et la clé emballée. Les images encore lisibles sont
     *     remplacées par des images chiffrées.
     */
    JSONObject seal(String id, JSONObject c, byte[] key, JSONObject how) throws JSONException {
        try {
            JSONObject r = Merge.copy(c);
            Map<String, String> ids = new LinkedHashMap<>();
            for (JSONObject b : Merge.list(r.optJSONArray("blocks"))) {
                String i = b.optString("img");
                if (i.isEmpty()) continue;
                if (!ids.containsKey(i)) { File f = core.image(i); byte[] d = f.exists() ? Core.bytes(f) : null; ids.put(i, d == null || sealed(d) ? i : core.putBlob(image(key, d))); }
                b.put("img", ids.get(i));
            }
            byte[] d = crypt(true, key, new JSONObject().put("blocks", r.getJSONArray("blocks")).toString().getBytes("UTF-8"), 0, "note:" + id);
            JSONObject e = new JSONObject().put("salt", how.getString("salt")).put("iter", how.getInt("iter")).put("wrap", how.getString("wrap")).put("data", b64(d))
                    .put("imgs", new JSONArray(new LinkedHashSet<>(ids.values()))).put("by", c.optString("by")).put("dev", c.optString("dev")).put("t", c.optLong("t"));
            JSONArray l = new JSONArray().put(e);
            for (JSONObject x : Merge.list(r.optJSONArray("rest"))) l.put(x);
            r.remove("rest");
            return r.put("blocks", new JSONArray()).put("lock", l);
        } catch (GeneralSecurityException | IOException e) { throw new RuntimeException("Speichern fehlgeschlagen: " + e.getMessage(), e); }
    }

    /**
     * EN: Seals again after editing, with the same password as before.
     * DE: Verschließt nach dem Bearbeiten wieder, mit demselben Passwort wie vorher.
     * FR: Scelle à nouveau après modification, avec le même mot de passe.
     */
    JSONObject again(String id, JSONObject c, JSONObject was, Session s) throws JSONException {
        List<JSONObject> l = Merge.list(was.optJSONArray("lock"));
        for (int i = l.size() - 1; i >= 0; i--) for (byte[] k : s.keys)
            try { crypt(false, k, un64(l.get(i).optString("data")), 0, "note:" + id); return seal(id, c, k, l.get(i)); } catch (GeneralSecurityException | IllegalArgumentException x) { /* other key | anderer Schlüssel | autre clé */ }
        throw new Closed();
    }

    /**
     * EN: Encrypts a picture.
     * DE: Verschlüsselt ein Bild.
     * FR: Chiffre une image.
     */
    static byte[] image(byte[] key, byte[] d) throws GeneralSecurityException { byte[] r = crypt(true, key, d, 4, "image"); System.arraycopy(MAGIC, 0, r, 0, 4); return r; }
    public String addImage(Session s, byte[] d) throws Exception {
        if (Core.mime(d) == null) throw new IllegalArgumentException("Nur JPEG, PNG, GIF oder WebP");
        return core.putBlob(image(s.keys.get(0), d));
    }
    /**
     * EN: Readable picture; unprotected ones come back unchanged.
     * DE: Lesbares Bild; ungeschützte kommen unverändert zurück.
     * FR: Image lisible ; les non protégées reviennent telles quelles.
     */
    public static byte[] show(Session s, byte[] d) {
        if (!sealed(d)) return d;
        if (s != null) for (byte[] k : s.keys) try { return crypt(false, k, d, 4, "image"); } catch (GeneralSecurityException e) { /* other key | anderer Schlüssel | autre clé */ }
        throw new Closed();
    }

    // ---------- EN: Commands | DE: Befehle | FR: Commandes
    private JSONObject note(String id) { synchronized (core) { JSONObject n = core.notes.get(id); if (core.gone(n)) throw new NoSuchElementException("Notiz gibt es nicht"); return Merge.copy(n); } }

    /**
     * EN: Opens with the password. With a token, the key is added to the note already open. At most 8 wrong attempts per minute.
     * DE: Öffnet mit dem Passwort. Mit einer Marke kommt der Schlüssel zur schon geöffneten Notiz dazu. Höchstens 8 falsche Versuche je
     *     Minute.
     * FR: Ouvre avec le mot de passe. Avec un jeton, la clé s'ajoute à la note déjà ouverte. 8 essais erronés au plus par minute.
     */
    public Session unlock(String id, String password, Session s) throws Exception {
        JSONObject n = note(id);
        long now = System.currentTimeMillis();
        // EN: count first, so that attempts at the same time count too | DE: erst zählen, damit auch gleichzeitige Versuche zählen | FR: compter d'abord, pour que les essais simultanés comptent aussi
        synchronized (this) {
            long[] b = bad.computeIfAbsent(id, k -> new long[2]);
            if (now - b[1] > 60000) b[0] = 0;
            if (b[0] >= 8) throw new Http.Err(429, "Zu viele Versuche, bitte eine Minute warten");
            b[0]++; b[1] = now;
        }
        if (!locked(n.optJSONObject("c"))) throw new IllegalArgumentException("Diese Notiz hat kein Passwort");
        List<byte[]> found = new ArrayList<>();
        Map<String, byte[]> done = new HashMap<>();
        for (JSONObject e : Merge.list(n.getJSONObject("c").optJSONArray("lock"))) try {
            int iter = e.optInt("iter");
            if (iter < 1 || iter > 5000000 || done.size() > 8) continue;
            String k = e.optString("salt") + iter;
            if (!done.containsKey(k)) done.put(k, derive(password, un64(e.optString("salt")), iter));
            byte[] key = crypt(false, done.get(k), un64(e.optString("wrap")), 0, "key:" + id);
            boolean known = false; for (byte[] x : found) known |= Arrays.equals(x, key);
            if (!known) found.add(key);
        } catch (GeneralSecurityException | IllegalArgumentException x) { /* wrong password | falsches Passwort | mauvais mot de passe */ }
        if (found.isEmpty()) throw new Http.Err(403, "Das Passwort stimmt nicht.");
        synchronized (core) { synchronized (this) {
            bad.remove(id);
            if (s == null) open.put((s = new Session(id)).token, s);
            for (byte[] k : found) { boolean known = false; for (byte[] x : s.keys) known |= Arrays.equals(x, k); if (!known) s.keys.add(k); }
            return s;
        } }
    }

    private void owner(JSONObject n) throws JSONException, IOException { if (!core.uid().equals(n.getJSONObject("s").optString("owner"))) throw new Http.Err(403, "Nur der Besitzer kann das Passwort ändern"); }

    /**
     * EN: Protects a note, or changes the password of an opened one.
     * DE: Schützt eine Notiz oder ändert das Passwort einer geöffneten.
     * FR: Protège une note ou change le mot de passe d'une note ouverte.
     */
    public Session protect(String id, String password, Session s) throws Exception {
        if (password.length() < 4) throw new IllegalArgumentException("Das Passwort braucht mindestens 4 Zeichen");
        owner(note(id));
        byte[] salt = new byte[16], fresh = new byte[32]; Core.RND.nextBytes(salt); Core.RND.nextBytes(fresh);
        byte[] pk = derive(password, salt, ROUNDS);
        synchronized (core) {
            JSONObject n = note(id), c = n.getJSONObject("c");
            boolean was = locked(c);
            if (was) c = read(n, s);
            byte[] key = was ? s.keys.get(0) : fresh;
            JSONObject how = new JSONObject().put("salt", b64(salt)).put("iter", ROUNDS).put("wrap", b64(crypt(true, pk, key, 0, "key:" + id)));
            n.put("c", c); c = core.editPart(n, "c").put("by", core.uid()).put("dev", core.state.optString("name"));
            n.put("c", seal(id, c, key, how));
            core.store(n);
            synchronized (this) { if (!was) { s = new Session(id); s.keys.add(key); open.put(s.token, s); } }
        }
        core.changed(true);
        return s;
    }

    /**
     * EN: Removes the protection; text and pictures are readable again.
     * DE: Entfernt den Schutz; Text und Bilder sind wieder lesbar.
     * FR: Retire la protection ; texte et images redeviennent lisibles.
     */
    public void free(String id, Session s) throws Exception {
        synchronized (core) {
            JSONObject n = note(id); owner(n);
            if (!locked(n.optJSONObject("c"))) return;
            JSONObject c = read(n, s);
            if (c.has("rest")) throw new IllegalArgumentException("Ein Teil dieser Notiz hat ein anderes Passwort. Bitte zuerst damit öffnen.");
            for (JSONObject b : Merge.list(c.getJSONArray("blocks"))) {
                File f = core.image(b.optString("img"));
                if (b.optString("img").isEmpty()) continue;
                // EN: the picture is still on its way from another device | DE: das Bild ist noch von einem anderen Gerät unterwegs | FR: l'image est encore en route depuis un autre appareil
                if (!f.exists()) throw new IllegalArgumentException("Ein Bild dieser Notiz ist noch nicht da. Bitte später noch einmal versuchen.");
                b.put("img", core.putImage(show(s, Core.bytes(f))));
            }
            n.put("c", c); core.editPart(n, "c").put("by", core.uid()).put("dev", core.state.optString("name"));
            core.store(n);
        }
        core.changed(true);
    }

    /**
     * EN: Note for interface and API: readable if it was opened, otherwise only the title.
     * DE: Notiz für Oberfläche und API: lesbar, wenn sie geöffnet wurde, sonst nur der Titel.
     * FR: Note pour l'interface et l'API : lisible si elle a été ouverte, sinon seulement le titre.
     */
    public JSONObject flat(JSONObject n, Session s) throws JSONException {
        if (s == null || core.gone(n) || !locked(n.optJSONObject("c"))) return core.flat(n, true);
        JSONObject o = Merge.copy(n), c;
        try { c = read(n, s); } catch (Closed e) { return core.flat(n, true); }
        JSONObject r = core.flat(o.put("c", c), true).put("locked", true).put("unlocked", true);
        return c.has("rest") ? r.put("otherPassword", true) : r;
    }
}
