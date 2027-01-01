package de.notizen;

import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.zip.*;

/**
 * EN: Note store: one file per note, pictures named by checksum, plus state.json (identity, pairings, settings). Methods that change
 *     something are synchronized.
 * DE: Notizspeicher: eine Datei je Notiz, Bilder nach Prüfsumme benannt, dazu state.json (Identität, Kopplungen, Einstellungen).
 *     Ändernde Methoden sind synchronisiert.
 * FR: Stockage des notes : un fichier par note, images nommées par somme de contrôle, plus state.json (identité, associations,
 *     réglages). Les méthodes qui modifient sont synchronisées.
 */
public class Core {
    public static final String VERSION = "1.5.0", DATE = "2027-01-01";
    public final File dir, notesDir, blobDir;
    public final Map<String, JSONObject> notes = new HashMap<>();
    public JSONObject state;
    public long seq = System.currentTimeMillis();
    public Runnable onChange = () -> { };
    /**
     * EN: Runs after every change, also if it came from another device.
     * DE: Läuft nach jeder Änderung, auch wenn sie von einem anderen Gerät kam.
     * FR: S'exécute après chaque modification, même venue d'un autre appareil.
     */
    public Runnable onAny = () -> { };
    static final SecureRandom RND = new SecureRandom();
    public final Lock lock = new Lock(this);

    /**
     * EN: Opens the data folder or sets up a new one with its own device and user id.
     * DE: Öffnet den Datenordner oder richtet einen neuen mit eigener Geräte- und Benutzerkennung ein.
     * FR: Ouvre le dossier de données ou en crée un nouveau avec son propre identifiant d'appareil et d'utilisateur.
     */
    public Core(File dir, String deviceName) throws Exception {
        this.dir = dir;
        notesDir = new File(dir, "notes"); blobDir = new File(dir, "images");
        notesDir.mkdirs(); blobDir.mkdirs();
        File sf = new File(dir, "state.json");
        if (sf.exists()) state = new JSONObject(read(sf));
        else {
            state = new JSONObject().put("dev", rnd(5)).put("name", deviceName).put("uid", rnd(5)).put("uname", "")
                    .put("users", new JSONObject()).put("peers", new JSONObject()).put("settings", new JSONObject()).put("tokens", new JSONArray());
            saveState();
        }
        if (!state.has("ui")) { state.put("ui", rnd(24)); saveState(); }
        File[] fs = notesDir.listFiles();
        if (fs != null) for (File f : fs) if (f.getName().endsWith(".json")) {
            try { JSONObject n = new JSONObject(read(f)); notes.put(n.getString("id"), n); }
            catch (Exception e) { System.err.println("Notiz nicht lesbar: " + f + " " + e); }
        }
        housekeeping();
    }

    // ---------- EN: Helpers | DE: Hilfen | FR: Aides
    /**
     * EN: Random id as hexadecimal text.
     * DE: Zufällige Kennung als Hexadezimaltext.
     * FR: Identifiant aléatoire en hexadécimal.
     */
    public static String rnd(int bytes) { byte[] b = new byte[bytes]; RND.nextBytes(b); return Merge.hex(b); }

    public static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        copy(in, o);
        return o.toByteArray();
    }

    public static void copy(InputStream in, OutputStream o) throws IOException {
        byte[] b = new byte[65536];
        for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
    }

    public static byte[] bytes(File f) throws IOException { return Files.readAllBytes(f.toPath()); }
    public static String read(File f) throws IOException { return new String(bytes(f), "UTF-8"); }

    /**
     * EN: Writes safely: first a temporary file, then rename, so a power cut never leaves half a file.
     * DE: Schreibt sicher: erst eine Zwischendatei, dann umbenennen, damit ein Stromausfall nie eine halbe Datei hinterlässt.
     * FR: Écriture sûre : d'abord un fichier temporaire, puis renommage ; une coupure ne laisse jamais un fichier incomplet.
     */
    public static void write(File f, byte[] d) throws IOException { write(f, d, true); }
    static void write(File f, byte[] d, boolean sync) throws IOException {
        File t = new File(f.getPath() + "." + rnd(3) + ".tmp");
        try (FileOutputStream o = new FileOutputStream(t)) { o.write(d); if (sync) o.getFD().sync(); }
        Files.move(t.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /**
     * EN: Saves state.json.
     * DE: Speichert state.json.
     * FR: Enregistre state.json.
     */
    public synchronized void saveState() {
        File f = new File(dir, "state.json");
        try {
            write(f, state.toString(1).getBytes("UTF-8"));
            f.setReadable(false, false); f.setReadable(true, true);
        } catch (Exception e) { throw new RuntimeException("Speichern fehlgeschlagen: " + e.getMessage(), e); }
    }

    /**
     * EN: Id of this device.
     * DE: Kennung dieses Geräts.
     * FR: Identifiant de cet appareil.
     */
    public String dev() { return state.optString("dev"); }
    /**
     * EN: Id of the user of this device.
     * DE: Kennung des Benutzers dieses Geräts.
     * FR: Identifiant de l'utilisateur de cet appareil.
     */
    public String uid() { return state.optString("uid"); }
    public JSONObject obj(String k) { return state.optJSONObject(k); }
    public JSONObject settings() { return obj("settings"); }

    /**
     * EN: Raises "seq" and wakes waiting requests; trigger=true also starts a sync.
     * DE: Erhöht "seq" und weckt wartende Anfragen; trigger=true stößt auch den Abgleich an.
     * FR: Augmente « seq » et réveille les requêtes en attente ; trigger=true lance aussi la synchronisation.
     */
    public synchronized void changed(boolean trigger) {
        if (quiet) return;
        seq++;
        notifyAll();
        onAny.run();
        if (trigger) onChange.run();
    }

    private boolean quiet;
    /**
     * EN: Many changes at once (importing a calendar): report them only at the end. Only while holding the lock.
     * DE: Viele Änderungen auf einmal (Kalender einlesen): erst am Ende melden. Nur unter der Sperre benutzen.
     * FR: Beaucoup de modifications à la fois (import d'un agenda) : ne les signaler qu'à la fin. Seulement sous verrou.
     */
    synchronized void quiet(boolean on) { quiet = on; if (!on) changed(true); }

    /**
     * EN: Writes a note to disk and into memory.
     * DE: Schreibt eine Notiz auf die Platte und in den Speicher.
     * FR: Écrit une note sur le disque et en mémoire.
     */
    void store(JSONObject n) throws JSONException {
        String id = n.getString("id");
        if (!okId(id)) throw new IllegalArgumentException("Kennung");
        try { write(new File(notesDir, id + ".json"), n.toString().getBytes("UTF-8"), !quiet); }
        catch (IOException e) { throw new RuntimeException("Speichern fehlgeschlagen: " + e.getMessage(), e); }
        JSONObject was = notes.put(id, n);
        // EN: now protected, also from another device: the readable pictures must go at once
        // DE: jetzt geschützt, auch von einem anderen Gerät aus: die lesbaren Bilder müssen sofort weg
        // FR: protégée à présent, même depuis un autre appareil : les images lisibles doivent disparaître aussitôt
        if (was != null && Lock.locked(n.optJSONObject("c")) && !Lock.locked(was.optJSONObject("c"))) for (String i : images(was)) dropImage(i);
    }

    /**
     * EN: Deletes a picture at once if no note uses it.
     * DE: Löscht ein Bild sofort, wenn keine Notiz es benutzt.
     * FR: Supprime aussitôt une image qu'aucune note n'utilise.
     */
    public synchronized void dropImage(String id) {
        for (JSONObject n : notes.values()) if (images(n).contains(id)) return;
        if (okId(id)) image(id).delete();
    }

    /**
     * EN: Readable text of a note, empty if it is protected.
     * DE: Lesbarer Text einer Notiz, leer wenn sie geschützt ist.
     * FR: Texte lisible d'une note, vide si elle est protégée.
     */
    static String text(JSONObject n) { JSONObject c = n.optJSONObject("c"); return c == null || Lock.locked(c) ? "" : Text.of(c.optJSONArray("blocks")); }

    /**
     * EN: Allowed id? Also protects file names.
     * DE: Erlaubte Kennung? Schützt auch die Dateinamen.
     * FR: Identifiant autorisé ? Protège aussi les noms de fichiers.
     */
    static boolean okId(String s) { return s != null && s.matches("[0-9a-zA-Z_-]{6,64}"); }

    static boolean has(JSONArray a, String s) {
        for (int i = 0; a != null && i < a.length(); i++) if (s.equals(a.optString(i))) return true;
        return false;
    }

    static JSONArray without(JSONArray a, String s) {
        JSONArray r = new JSONArray();
        for (int i = 0; a != null && i < a.length(); i++) if (!s.equals(a.optString(i))) r.put(a.opt(i));
        return r;
    }

    // ---------- EN: State of a note | DE: Zustand einer Notiz | FR: État d'une note
    /**
     * EN: Time of the last content change.
     * DE: Zeit der letzten Inhaltsänderung.
     * FR: Heure de la dernière modification du contenu.
     */
    static long ct(JSONObject n) { JSONObject c = n.optJSONObject("c"); return c == null ? 0 : c.optLong("t"); }

    /**
     * EN: Permanently deleted, or not (any longer) shared with me.
     * DE: Endgültig gelöscht oder nicht (mehr) für mich freigegeben.
     * FR: Supprimée définitivement ou non (plus) partagée avec moi.
     */
    public boolean gone(JSONObject n) {
        if (n == null || n.optJSONObject("c") == null || n.optJSONObject("m") == null) return true;
        return n.optJSONObject("m").optLong("deleted") >= ct(n) || !visible(n, uid());
    }

    /**
     * EN: In the bin? If somebody kept writing after it was thrown away, the writing wins.
     * DE: Im Papierkorb? Wurde nach dem Wegwerfen noch weitergeschrieben, gewinnt das Geschriebene.
     * FR: Dans la corbeille ? Si quelqu'un a continué à écrire après la suppression, l'écriture l'emporte.
     */
    public static boolean trashed(JSONObject n) {
        JSONObject m = n.optJSONObject("m");
        return m != null && m.optLong("trashed") > 0 && m.optLong("trashed") >= ct(n);
    }

    /**
     * EN: May this user see the note (owner or shared)?
     * DE: Darf dieser Benutzer die Notiz sehen (Besitzer oder freigegeben)?
     * FR: Cet utilisateur peut-il voir la note (propriétaire ou partage) ?
     */
    public static boolean visible(JSONObject n, String uid) {
        JSONObject s = n.optJSONObject("s");
        return s != null && (uid.equals(s.optString("owner")) || has(s.optJSONArray("shared"), uid));
    }

    // ---------- EN: Changing | DE: Ändern | FR: Modification
    /**
     * EN: Returns the part ready to be changed: new version, time, user and device.
     * DE: Liefert den Teil bereit zum Ändern: neue Version, Zeit, Benutzer und Gerät.
     * FR: Renvoie la partie prête à modifier : nouvelle version, heure, utilisateur et appareil.
     */
    JSONObject editPart(JSONObject n, String which) throws JSONException {
        JSONObject p = n.optJSONObject(which);
        p = p == null ? new JSONObject() : Merge.copy(p);
        p.put("vv", Merge.bump(p.optJSONObject("vv"), dev()));
        p.put("t", Math.max(System.currentTimeMillis(), p.optLong("t") + 1));
        n.put(which, p);
        return p;
    }

    /**
     * EN: Creates (id == null) or changes a note. Fields as in the API; only fields that are present are changed.
     * DE: Legt an (id == null) oder ändert. Felder wie in der API; nur vorhandene Felder werden geändert.
     * FR: Crée (id == null) ou modifie une note. Champs comme dans l'API ; seuls les champs présents sont modifiés.
     */
    public JSONObject edit(String id, JSONObject f) throws JSONException { return edit(id, f, null); }
    /**
     * EN: The same with an opened protected note (see Lock).
     * DE: Dasselbe mit einer geöffneten geschützten Notiz (siehe Lock).
     * FR: Idem avec une note protégée ouverte (voir Lock).
     */
    public synchronized JSONObject edit(String id, JSONObject f, Lock.Session open) throws JSONException {
        JSONObject n;
        if (id == null) {
            id = f.optString("id");
            if (!okId(id) || notes.containsKey(id)) id = rnd(9);
            n = new JSONObject().put("id", id).put("created", System.currentTimeMillis());
            JSONObject c = editPart(n, "c");
            c.put("title", "").put("blocks", new JSONArray()).put("by", uid()).put("dev", state.optString("name"));
            editPart(n, "m").put("color", "").put("bg", "").put("size", "").put("font", "");
            editPart(n, "s").put("owner", uid()).put("shared", new JSONArray()).put("former", new JSONArray());
            editPart(n, "p").put("labels", new JSONArray());
        } else {
            n = notes.get(id);
            if (gone(n)) throw new NoSuchElementException("Notiz gibt es nicht");
            n = Merge.copy(n);
        }
        if (f.has("title") || f.has("blocks") || f.has("text")) {
            JSONObject stored = n.getJSONObject("c"), old = Lock.locked(stored) ? Lock.read(n, open) : stored, c = Merge.copy(old);
            if (f.has("title")) c.put("title", cut(f.optString("title"), 2000));
            if (f.has("text")) c.put("blocks", Text.blocks(f.optString("text")));
            if (f.has("blocks")) c.put("blocks", cleanBlocks(f.getJSONArray("blocks")));
            boolean diff = !Merge.hash(c).equals(Merge.hash(old));
            JSONObject base = f.optJSONObject("base");
            if (diff || base != null && Merge.cmp(base, old.optJSONObject("vv")) != 0) {
                c.put("by", uid()).put("dev", state.optString("name"));
                c.put("t", Math.max(System.currentTimeMillis(), old.optLong("t") + 1));
                if (base == null || Merge.cmp(base, old.optJSONObject("vv")) == 0) {
                    c.put("vv", Merge.bump(old.optJSONObject("vv"), dev()));
                    n.put("c", c);
                } else if (!f.optBoolean("same")) {
                    // EN: Another version arrived while writing: merge both
                    // DE: Während des Schreibens kam eine andere Fassung an: beide zusammenführen
                    // FR: Une autre version est arrivée pendant l'écriture : fusionner les deux
                    c.put("vv", new JSONObject().put("~", 1));
                    JSONObject r = Merge.part("c", old, c);
                    r.getJSONObject("vv").remove("~");
                    r.put("vv", Merge.bump(r.getJSONObject("vv"), dev()));
                    n.put("c", r);
                }
                if (old != stored && n.getJSONObject("c") != stored) n.put("c", lock.again(id, n.getJSONObject("c"), stored, open));
            }
        }
        boolean cm = false;
        for (String k : new String[]{"color", "bg", "size", "font"}) cm |= f.has(k) && !f.optString(k).equals(n.getJSONObject("m").optString(k));
        JSONObject m0 = n.getJSONObject("m");
        cm |= Reminders.differs(m0, f) || f.has("answer");
        if (f.has("trashed") && f.optBoolean("trashed") != trashed(n)) {
            if (uid().equals(n.getJSONObject("s").optString("owner"))) cm = true;
            else if (f.optBoolean("trashed")) leave(n);
        }
        if (cm) {
            boolean was = trashed(n);
            JSONObject m = editPart(n, "m");
            for (String k : new String[]{"color", "bg", "size", "font"}) if (f.has(k)) m.put(k, cut(f.optString(k), 40));
            Reminders.edit(m, f, System.currentTimeMillis());
            // EN: answer of a user at home to a shared appointment | DE: Antwort eines Benutzers im Haus auf einen geteilten Termin | FR: réponse d'un utilisateur de la maison à un rendez-vous partagé
            if (f.has("answer") && f.optString("answer").matches("ACCEPTED|TENTATIVE|DECLINED")) { JSONObject r = m.optJSONObject("rsvp"); m.put("rsvp", (r == null ? new JSONObject() : r).put(uid(), f.optString("answer"))); }
            boolean now = f.has("trashed") ? f.optBoolean("trashed") : was;
            m.put("trashed", now ? (was ? m.optLong("trashed") : Math.max(System.currentTimeMillis(), ct(n) + 1)) : 0);
        }
        if (f.has("pinned") || f.has("archived") || f.has("labels") || f.has("noask")) {
            JSONObject p = editPart(n, "p");
            for (String k : new String[]{"pinned", "archived", "noask"}) if (f.has(k)) p.put(k, f.optBoolean(k));
            if (f.has("labels")) p.put("labels", f.getJSONArray("labels"));
        }
        if (f.has("shared") && uid().equals(n.getJSONObject("s").optString("owner"))) {
            JSONArray neu = f.getJSONArray("shared"), alt = n.getJSONObject("s").optJSONArray("shared"), former = new JSONArray(), sh = new JSONArray();
            JSONArray altF = n.getJSONObject("s").optJSONArray("former");
            for (int i = 0; i < neu.length(); i++) if (!has(sh, neu.optString(i)) && !uid().equals(neu.optString(i))) sh.put(neu.optString(i));
            for (JSONArray q : new JSONArray[]{alt, altF}) for (int i = 0; q != null && i < q.length(); i++)
                if (!has(sh, q.optString(i)) && !has(former, q.optString(i))) former.put(q.optString(i));
            editPart(n, "s").put("shared", sh).put("former", former);
        }
        store(n);
        changed(true);
        return n;
    }

    /**
     * EN: The user removes a note shared by somebody else from the own list.
     * DE: Der Benutzer trägt sich aus einer fremden Notiz aus.
     * FR: L'utilisateur se retire d'une note partagée par quelqu'un d'autre.
     */
    void leave(JSONObject n) throws JSONException {
        JSONObject s = editPart(n, "s");
        s.put("shared", without(s.optJSONArray("shared"), uid())).put("former", without(s.optJSONArray("former"), uid()).put(uid()));
        tidy(n);
    }

    static String cut(String s, int n) { return s.length() > n ? s.substring(0, n) : s; }

    /**
     * EN: Accepts only known block fields and values.
     * DE: Übernimmt nur bekannte Felder und Werte der Absätze.
     * FR: N'accepte que les champs et valeurs de blocs connus.
     */
    static JSONArray cleanBlocks(JSONArray in) throws JSONException {
        JSONArray r = new JSONArray();
        for (int i = 0; i < in.length() && i < 20000; i++) {
            JSONObject b = in.optJSONObject(i);
            if (b == null) continue;
            JSONObject o = new JSONObject();
            String t = b.optString("t", "p");
            o.put("t", t.matches("p|h|k|l|n|q|img") ? t : "p");
            if (t.equals("img")) { if (!okId(b.optString("img"))) continue; o.put("img", b.optString("img")); if (b.optInt("w") > 0) o.put("w", Math.min(100, b.optInt("w"))); }
            else o.put("h", b.optString("h"));
            if (b.optBoolean("done")) o.put("done", true);
            if (b.optInt("in") > 0) o.put("in", Math.min(6, b.optInt("in")));
            if (b.optString("sz").matches("s|l|x")) o.put("sz", b.optString("sz"));
            if (b.optString("al").matches("c|r")) o.put("al", b.optString("al"));
            JSONObject v = b.optJSONObject("v");
            if (v != null) o.put("v", new JSONObject().put("u", v.optString("u")).put("d", v.optString("d")).put("t", v.optLong("t")));
            r.put(o);
        }
        return r;
    }

    /**
     * EN: Deletes permanently; a small marker remains so that other devices delete it too.
     * DE: Löscht endgültig; ein kleiner Löschvermerk bleibt, damit auch andere Geräte löschen.
     * FR: Supprime définitivement ; une petite marque reste pour que les autres appareils suppriment aussi.
     */
    public synchronized void destroy(String id) throws JSONException {
        JSONObject n = Merge.copy(notes.get(id));
        if (gone(n)) return;
        if (uid().equals(n.getJSONObject("s").optString("owner"))) {
            JSONObject m = editPart(n, "m");
            m.put("deleted", Math.max(System.currentTimeMillis(), ct(n) + 1));
            tidy(n);
        } else leave(n);
        store(n);
        changed(true);
    }

    /**
     * EN: Users whose notes this computer manages completely (administration on Linux).
     * DE: Benutzer, deren Notizen dieser Rechner vollständig verwaltet (Verwaltung unter Linux).
     * FR: Utilisateurs dont cet ordinateur gère toutes les notes (administration sous Linux).
     */
    public boolean managed(String u) { JSONObject m = obj("managed"); return m != null && m.optBoolean(u); }

    /**
     * EN: Removes contents that nobody here may see any longer. Returns true if something was removed.
     * DE: Entfernt Inhalte, die hier niemand mehr sehen darf. Liefert true, wenn etwas entfernt wurde.
     * FR: Supprime les contenus que personne ici ne peut plus voir. Renvoie true si quelque chose a été supprimé.
     */
    boolean tidy(JSONObject n) throws JSONException {
        int before = n.length();
        JSONObject m = n.optJSONObject("m"), q = n.optJSONObject("q");
        boolean dead = n.has("c") && m != null && m.optLong("deleted") >= ct(n), keep = visible(n, uid());
        if (!keep || dead) n.remove("p");
        if (q != null) {
            for (String u : names(q)) if (dead || !visible(n, u) || !managed(u)) q.remove(u);
            if (q.length() == 0) n.remove("q");
        }
        JSONObject s = n.optJSONObject("s"), mg = obj("managed");
        if (mg != null) for (String u : names(mg)) keep |= visible(n, u);
        if (dead) n.remove("c");
        if (!keep) { n.remove("c"); n.remove("m"); }
        return n.length() != before;
    }

    /**
     * EN: Keys of a JSON object as a list that may be changed while looping.
     * DE: Schlüssel eines JSON-Objekts als Liste, gefahrlos beim Durchlaufen änderbar.
     * FR: Clés d'un objet JSON en liste, modifiable sans risque pendant le parcours.
     */
    static List<String> names(JSONObject o) { List<String> l = new ArrayList<>(); for (Iterator<String> i = o.keys(); i.hasNext(); ) l.add(i.next()); return l; }

    // ---------- EN: Administration | DE: Verwaltung | FR: Administration
    /**
     * EN: Creates a managed user and returns the id.
     * DE: Legt einen verwalteten Benutzer an und liefert die Kennung.
     * FR: Crée un utilisateur géré et renvoie son identifiant.
     */
    public synchronized String addUser(String name) throws JSONException {
        name = cut(name.trim(), 40);
        if (name.isEmpty()) throw new IllegalArgumentException("Bitte einen Namen eingeben");
        String u = rnd(5);
        obj("users").put(u, new JSONObject().put("name", name).put("t", System.currentTimeMillis()));
        manage(u, true);
        return u;
    }

    /**
     * EN: Switches the full management of a user on or off.
     * DE: Schaltet die vollständige Verwaltung eines Benutzers ein oder aus.
     * FR: Active ou désactive la gestion complète d'un utilisateur.
     */
    public synchronized void manage(String u, boolean on) throws JSONException {
        if (!state.has("managed")) state.put("managed", new JSONObject());
        if (on) obj("managed").put(u, true); else obj("managed").remove(u);
        saveState();
    }

    /**
     * EN: Renames a user; the newest name spreads with the sync.
     * DE: Benennt einen Benutzer um; der neueste Name verbreitet sich beim Abgleich.
     * FR: Renomme un utilisateur ; le nom le plus récent se propage à la synchronisation.
     */
    public synchronized void renameUser(String u, String name) throws JSONException {
        name = cut(name.trim(), 40);
        if (name.isEmpty()) throw new IllegalArgumentException("Bitte einen Namen eingeben");
        if (u.equals(uid())) state.put("uname", name).put("unameT", System.currentTimeMillis());
        else {
            JSONObject o = obj("users").optJSONObject(u);
            if (o == null) throw new NoSuchElementException("Benutzer gibt es nicht");
            o.put("name", name).put("t", Math.max(System.currentTimeMillis(), o.optLong("t") + 1));
        }
        saveState();
    }

    /**
     * EN: Empties the bin after 30 days, removes unused pictures after 7 days and old reminder marks.
     * DE: Leert den Papierkorb nach 30 Tagen, entfernt unbenutzte Bilder nach 7 Tagen und alte Klingelvermerke.
     * FR: Vide la corbeille après 30 jours, supprime les images inutilisées après 7 jours et les anciennes marques de rappel.
     */
    public synchronized void housekeeping() throws JSONException {
        long now = System.currentTimeMillis();
        for (JSONObject n : new ArrayList<>(notes.values()))
            if (!gone(n) && trashed(n) && uid().equals(n.getJSONObject("s").optString("owner")) && n.getJSONObject("m").optLong("trashed") < now - 30L * 86400000) destroy(n.getString("id"));
        Set<String> used = new HashSet<>();
        for (JSONObject n : notes.values()) used.addAll(images(n));
        if (state.has("rung")) for (String id : names(obj("rung"))) if (gone(notes.get(id))) obj("rung").remove(id);
        File[] fs = blobDir.listFiles();
        if (fs != null) for (File f : fs) if (!used.contains(f.getName()) && f.lastModified() < now - 7L * 86400000) f.delete();
    }

    // ---------- EN: Pictures | DE: Bilder | FR: Images
    /**
     * EN: Ids of all pictures in a note.
     * DE: Kennungen aller Bilder einer Notiz.
     * FR: Identifiants de toutes les images d'une note.
     */
    public static Set<String> images(JSONObject n) {
        Set<String> r = new HashSet<>();
        JSONObject c = n.optJSONObject("c");
        JSONArray b = c == null ? null : c.optJSONArray("blocks");
        for (int i = 0; b != null && i < b.length(); i++) {
            JSONObject o = b.optJSONObject(i);
            if (o != null && okId(o.optString("img"))) r.add(o.optString("img"));
        }
        if (Lock.locked(c)) for (JSONObject e : Merge.list(c.optJSONArray("lock"))) {
            JSONArray l = e.optJSONArray("imgs");
            for (int i = 0; l != null && i < l.length(); i++) if (okId(l.optString(i))) r.add(l.optString(i));
        }
        return r;
    }

    /**
     * EN: Picture type from its first bytes, null if unknown.
     * DE: Bildtyp anhand der ersten Bytes, null wenn unbekannt.
     * FR: Type d'image d'après ses premiers octets, null si inconnu.
     */
    public static String mime(byte[] d) {
        if (d.length > 12) {
            if ((d[0] & 255) == 0xff && (d[1] & 255) == 0xd8) return "image/jpeg";
            if ((d[0] & 255) == 0x89 && d[1] == 'P') return "image/png";
            if (d[0] == 'G' && d[1] == 'I' && d[2] == 'F') return "image/gif";
            if (d[0] == 'R' && d[8] == 'W' && d[9] == 'E') return "image/webp";
        }
        return null;
    }

    static String blobId(byte[] d) {
        try { return Merge.hex(java.security.MessageDigest.getInstance("SHA-256").digest(d)).substring(0, 40); } catch (java.security.NoSuchAlgorithmException e) { throw new RuntimeException(e); }
    }

    /**
     * EN: Stores a picture and returns its id; equal pictures are stored once.
     * DE: Legt ein Bild ab und liefert die Kennung; gleiche Bilder liegen nur einmal vor.
     * FR: Enregistre une image et renvoie son identifiant ; les images identiques ne sont stockées qu'une fois.
     */
    public String putImage(byte[] d) throws Exception {
        if (mime(d) == null) throw new IllegalArgumentException("Nur JPEG, PNG, GIF oder WebP");
        return putBlob(d);
    }
    /** EN: also takes encrypted pictures. DE: nimmt auch verschlüsselte Bilder. FR: accepte aussi les images chiffrées. */
    String putBlob(byte[] d) throws IOException {
        if (mime(d) == null && !Lock.sealed(d)) throw new IllegalArgumentException("Nur JPEG, PNG, GIF oder WebP");
        String id = blobId(d);
        File f = new File(blobDir, id);
        if (!f.exists()) write(f, d); else f.setLastModified(System.currentTimeMillis());
        return id;
    }

    /**
     * EN: File of a picture; it may not exist yet.
     * DE: Datei eines Bildes; sie kann noch fehlen.
     * FR: Fichier d'une image ; il peut encore manquer.
     */
    public File image(String id) { return okId(id) ? new File(blobDir, id) : new File(blobDir, "-"); }

    // ---------- EN: View for interface and API | DE: Ansicht für Oberfläche und API | FR: Vue pour l'interface et l'API
    /**
     * EN: Name of a user, empty if unknown.
     * DE: Name eines Benutzers, leer wenn unbekannt.
     * FR: Nom d'un utilisateur, vide si inconnu.
     */
    public String userName(String u) {
        if (uid().equals(u)) return state.optString("uname").isEmpty() ? "Ich" : state.optString("uname");
        JSONObject o = obj("users").optJSONObject(u);
        return o == null ? "Unbekannt" : o.optString("name", "Unbekannt");
    }

    /**
     * EN: Note as the interface and the API see it; full=false leaves out the blocks and shortens the text.
     * DE: Notiz, wie Oberfläche und API sie sehen; full=false lässt die Absätze weg und kürzt den Text.
     * FR: Note telle que vue par l'interface et l'API ; full=false omet les blocs et raccourcit le texte.
     */
    public synchronized JSONObject flat(JSONObject n, boolean full) throws JSONException {
        // EN: e.g. just removed from the sharing
        // DE: z. B. gerade aus der Freigabe ausgetragen
        // FR: p. ex. partage quitté à l'instant
        if (gone(n)) return new JSONObject().put("id", n.optString("id")).put("gone", true);
        JSONObject c = n.getJSONObject("c"), m = n.getJSONObject("m"), s = n.getJSONObject("s"), p = n.optJSONObject("p");
        if (p == null) p = new JSONObject();
        boolean locked = Lock.locked(c);
        JSONArray bl = locked ? null : c.optJSONArray("blocks");
        String text = Text.of(bl);
        boolean conflict = false;
        String img = "";
        int open = 0, done = 0;
        for (int i = 0; bl != null && i < bl.length(); i++) {
            JSONObject b = bl.optJSONObject(i);
            if (b == null) continue;
            if (b.has("v")) conflict = true;
            if (img.isEmpty()) img = b.optString("img");
            if (b.optString("t").equals("k")) { if (b.optBoolean("done")) done++; else open++; }
        }
        JSONObject r = new JSONObject().put("id", n.getString("id")).put("created", n.optLong("created")).put("title", c.optString("title"))
                .put("text", full ? text : cut(text, 600)).put("modified", c.optLong("t")).put("by", c.optString("by")).put("byName", userName(c.optString("by")))
                .put("device", c.optString("dev")).put("color", m.optString("color")).put("bg", m.optString("bg")).put("size", m.optString("size")).put("font", m.optString("font"))
                .put("pinned", p.optBoolean("pinned")).put("archived", p.optBoolean("archived")).put("noask", p.optBoolean("noask"))
                .put("labels", p.optJSONArray("labels") == null ? new JSONArray() : p.optJSONArray("labels"))
                .put("due", m.optLong("due")).put("lead", m.optInt("lead")).put("repeat", m.optString("repeat")).put("dueDone", m.optBoolean("dueDone"))
                .put("next", m.optLong("due") == 0 ? 0 : Reminders.next(m)).put("end", m.optLong("end")).put("allday", m.optBoolean("allday")).put("silent", m.optBoolean("silent")).put("every", Math.max(1, m.optInt("every"))).put("until", m.optLong("until"))
                .put("place", m.optString("place")).put("cal", m.optString("cal")).put("cancelled", m.optBoolean("cancelled"))
                .put("trashed", trashed(n)).put("owner", s.optString("owner")).put("ownerName", userName(s.optString("owner")))
                .put("shared", s.optJSONArray("shared") == null ? new JSONArray() : s.optJSONArray("shared"))
                .put("conflict", conflict).put("image", img).put("open", open).put("done", done).put("locked", locked);
        for (String k : new String[]{"guests", "org", "stat", "me", "rsvp"}) if (m.has(k)) r.put(k, m.get(k));
        if (full) r.put("blocks", bl == null ? new JSONArray() : bl).put("base", c.optJSONObject("vv"));
        return r;
    }

    /**
     * EN: List of notes. view: notes, archive, trash, all (newest first) or due (next appointment first).
     * DE: Liste der Notizen. view: notes, archive, trash, all (neueste zuerst) oder due (nächster Termin zuerst).
     * FR: Liste des notes. view : notes, archive, trash, all (plus récentes d'abord) ou due (prochain rendez-vous d'abord).
     */
    public synchronized JSONArray list(String view, String q, String label, long since, boolean full) throws JSONException {
        List<JSONObject> l = new ArrayList<>();
        String[] words = q == null ? new String[0] : q.toLowerCase(Locale.GERMAN).trim().split("\\s+");
        for (JSONObject n : notes.values()) {
            if (gone(n) || ct(n) <= since) continue;
            JSONObject p = n.optJSONObject("p");
            boolean ar = p != null && p.optBoolean("archived"), tr = trashed(n);
            if (tr && !uid().equals(n.getJSONObject("s").optString("owner"))) continue;
            // EN: entries of imported calendars only appear in the calendar, the appointments and the search
            // DE: Einträge eingelesener Kalender erscheinen nur im Kalender, bei den Terminen und in der Suche
            // FR: les entrées des agendas importés n'apparaissent que dans l'agenda, les rendez-vous et la recherche
            if (view.equals("notes") && (label == null || label.isEmpty()) && !n.getJSONObject("m").optString("cal").isEmpty() && n.getJSONObject("m").optLong("due") > 0) continue;
            if (view.equals("notes") && (ar || tr) || view.equals("archive") && (!ar || tr) || view.equals("trash") && !tr || view.equals("all") && tr
                    || view.equals("due") && (tr || n.getJSONObject("m").optLong("due") == 0)) continue;
            if (label != null && !label.isEmpty() && (p == null || !has(p.optJSONArray("labels"), label))) continue;
            if (words.length > 0 && !words[0].isEmpty()) {
                String t = (n.getJSONObject("c").optString("title") + "\n" + text(n) + "\n" + n.getJSONObject("m").optString("place") + "\n"
                        + (p == null ? "" : String.valueOf(p.optJSONArray("labels")))).toLowerCase(Locale.GERMAN);
                boolean ok = true;
                for (String w : words) ok &= t.contains(w);
                if (!ok) continue;
            }
            l.add(n);
        }
        if (view.equals("due")) {
            Map<JSONObject, long[]> k = new IdentityHashMap<>();
            for (JSONObject n : l) k.put(n, Reminders.key(n));
            l.sort((a, b) -> { long[] x = k.get(a), y = k.get(b); return x[0] != y[0] ? Long.compare(x[0], y[0]) : Long.compare(x[1], y[1]); });
        } else l.sort((a, b) -> Long.compare(ct(b), ct(a)));
        JSONArray r = new JSONArray();
        for (JSONObject n : l) r.put(flat(n, full));
        return r;
    }

    /**
     * EN: All other users with whom notes can be shared.
     * DE: Alle anderen Benutzer, mit denen geteilt werden kann.
     * FR: Tous les autres utilisateurs avec qui partager.
     */
    public synchronized JSONArray contacts() throws JSONException {
        JSONArray r = new JSONArray();
        JSONObject u = obj("users");
        for (Iterator<String> i = u.keys(); i.hasNext(); ) {
            String k = i.next();
            if (!k.equals(uid()) && !u.getJSONObject(k).optBoolean("gone")) r.put(new JSONObject().put("uid", k).put("name", u.getJSONObject(k).optString("name")));
        }
        return r;
    }

    // ---------- EN: Backup | DE: Sicherung | FR: Sauvegarde
    /**
     * EN: Complete note that has not been deleted permanently?
     * DE: Vollständige, nicht endgültig gelöschte Notiz?
     * FR: Note complète et non supprimée définitivement ?
     */
    static boolean alive(JSONObject n) { return n != null && n.has("c") && n.has("m") && n.has("s") && n.optJSONObject("m").optLong("deleted") < ct(n); }

    /**
     * EN: Writes a ZIP with all notes and pictures.
     * DE: Schreibt eine ZIP-Datei mit allen Notizen und Bildern.
     * FR: Écrit un ZIP avec toutes les notes et images.
     */
    public void backup(OutputStream os) throws Exception {
        JSONObject j;
        StringBuilder txt = new StringBuilder();
        Set<String> imgs = new HashSet<>();
        synchronized (this) {
            JSONArray a = new JSONArray();
            for (JSONObject n : notes.values()) if (alive(n)) { a.put(n); imgs.addAll(images(n)); }
            j = new JSONObject().put("format", 1).put("app", "notizen").put("time", System.currentTimeMillis()).put("device", state.optString("name"))
                    .put("uid", uid()).put("uname", state.optString("uname")).put("users", Merge.copy(obj("users"))).put("notes", new JSONArray(a.toString()));
            JSONArray l = list("all", null, null, 0, true);
            java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMAN);
            for (int i = 0; i < l.length(); i++) {
                JSONObject o = l.getJSONObject(i);
                txt.append("=== ").append(o.optString("title")).append("  (").append(df.format(new Date(o.optLong("modified")))).append(")\n").append(o.optBoolean("locked") ? "(mit Passwort geschützt)" : o.optString("text")).append("\n\n");
            }
        }
        ZipOutputStream z = new ZipOutputStream(os);
        z.putNextEntry(new ZipEntry("notizen.json")); z.write(j.toString(1).getBytes("UTF-8")); z.closeEntry();
        z.putNextEntry(new ZipEntry("notizen-lesbar.txt")); z.write(txt.toString().getBytes("UTF-8")); z.closeEntry();
        for (String i : imgs) if (image(i).exists()) { z.putNextEntry(new ZipEntry("images/" + i)); z.write(bytes(image(i))); z.closeEntry(); }
        z.finish();
    }

    /**
     * EN: Restores from a ZIP. replace=false: only missing notes; true: changed notes also go back to the backup. New notes always stay.
     * DE: Stellt aus einer ZIP-Datei wieder her. replace=false: nur fehlende Notizen; true: auch geänderte auf den Stand der Sicherung
     *     setzen. Neue Notizen bleiben immer.
     * FR: Restaure depuis un ZIP. replace=false : seulement les notes manquantes ; true : les notes modifiées reviennent aussi à la
     *     sauvegarde. Les nouvelles notes restent toujours.
     */
    public JSONObject restore(InputStream is, boolean replace) throws Exception {
        JSONObject j = null;
        ZipInputStream z = new ZipInputStream(is);
        for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
            if (e.getName().equals("notizen.json")) j = new JSONObject(new String(readAll(z), "UTF-8"));
            else if (e.getName().startsWith("images/")) { byte[] d = readAll(z); if ((mime(d) != null || Lock.sealed(d)) && blobId(d).equals(e.getName().substring(7))) putBlob(d); }
        }
        if (j == null || !j.optString("app").equals("notizen")) throw new IllegalArgumentException("Das ist keine Sicherung dieser App");
        int neu = 0, alt = 0, same = 0;
        synchronized (this) {
            JSONArray a = j.getJSONArray("notes");
            JSONObject us = j.optJSONObject("users");
            for (int i = 0; i < a.length(); i++) {
                JSONObject b = a.getJSONObject(i);
                String id = b.getString("id");
                if (!okId(id) || b.optJSONObject("c") == null || b.optJSONObject("m") == null || b.optJSONObject("s") == null) continue;
                JSONObject cur = notes.get(id);
                // EN: Bring back private notes of other users only if this computer still manages them
                // DE: Private Notizen anderer Benutzer nur zurückholen, wenn dieser Rechner sie noch verwaltet
                // FR: Ne récupérer les notes privées d'autres utilisateurs que si cet ordinateur les gère encore
                String owner = b.getJSONObject("s").optString("owner");
                boolean mine = visible(b, j.optString("uid"));
                if (!mine && !managed(owner)) { same++; continue; }
                boolean miss = !alive(cur) || mine && gone(cur) || trashed(cur) && !trashed(b);
                if (!miss && (!replace || Merge.hash(cur.getJSONObject("c")).equals(Merge.hash(b.getJSONObject("c"))) && Merge.hash(cur.getJSONObject("m")).equals(Merge.hash(b.getJSONObject("m"))))) { same++; continue; }
                JSONObject n = new JSONObject().put("id", id).put("created", b.optLong("created"));
                for (String w : Merge.PARTS) {
                    JSONObject p = Merge.copy(b.optJSONObject(w)), old = cur == null ? null : cur.optJSONObject(w);
                    if (p == null) continue;
                    if (w.equals("s")) {
                        if (old != null && alive(cur) && (visible(cur, uid()) || !mine)) p = Merge.copy(old);
                        else if (managed(owner)) { if (!mine) p.put("former", new JSONArray()); }
                        else {
                            JSONArray sh = new JSONArray(), was = p.optJSONArray("shared");
                            for (int k = 0; was != null && k < was.length(); k++) { JSONObject u = obj("users").optJSONObject(was.optString(k)); if (u != null && !u.optBoolean("gone")) sh.put(was.optString(k)); }
                            p.put("owner", uid()).put("shared", sh).put("former", new JSONArray());
                        }
                    }
                    if (w.equals("m")) p.put("deleted", 0);
                    p.put("vv", Merge.bump(Merge.join(p.optJSONObject("vv"), old == null ? null : old.optJSONObject("vv")), dev()));
                    n.put(w, p);
                }
                if (!mine && b.has("q")) n.put("q", Merge.copy(b.getJSONObject("q")));
                String by = n.getJSONObject("c").optString("by");
                if (by.equals(j.optString("uid")) && !by.equals(uid())) n.getJSONObject("c").put("by", uid());
                else if (!by.equals(uid()) && !obj("users").has(by) && us != null && us.has(by)) obj("users").put(by, us.getJSONObject(by).put("gone", true));
                store(n);
                if (miss) neu++; else alt++;
            }
            saveState();
            changed(true);
        }
        return new JSONObject().put("restored", neu).put("replaced", alt).put("unchanged", same);
    }

    /**
     * EN: Folder for backups.
     * DE: Ordner für Sicherungen.
     * FR: Dossier des sauvegardes.
     */
    public File backupDir() {
        String d = settings().optString("backupDir");
        return new File(d.isEmpty() ? new File(dir, "backup").getPath() : d);
    }

    /**
     * EN: Makes a backup file now.
     * DE: Legt jetzt eine Sicherungsdatei an.
     * FR: Crée maintenant un fichier de sauvegarde.
     */
    public File backupNow(boolean auto) throws Exception {
        File d = backupDir();
        if (!d.isDirectory() && !d.mkdirs()) throw new IOException("Ordner nicht erreichbar: " + d);
        String name = "notizen-" + new java.text.SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.GERMAN).format(new Date()) + (auto ? "-auto" : "") + ".zip";
        File t = new File(d, "." + name + ".tmp"), f = new File(d, name);
        try (OutputStream o = new BufferedOutputStream(new FileOutputStream(t))) { backup(o); }
        if (!t.renameTo(f)) throw new IOException("Sicherung konnte nicht abgelegt werden: " + f);
        return f;
    }

    /**
     * EN: Daily if something changed; only own automatic backups are thinned out.
     * DE: Täglich, wenn sich etwas geändert hat; nur eigene automatische Sicherungen werden ausgedünnt.
     * FR: Chaque jour si quelque chose a changé ; seules les sauvegardes automatiques sont élaguées.
     */
    public void autoBackup() throws Exception {
        if (settings().optBoolean("noAutoBackup")) return;
        long newest = 0;
        synchronized (this) {
            for (JSONObject n : notes.values()) for (String w : Merge.PARTS) if (n.optJSONObject(w) != null) newest = Math.max(newest, n.optJSONObject(w).optLong("t"));
        }
        if (newest == 0 || newest <= state.optLong("backupOf") || System.currentTimeMillis() - state.optLong("backupAt") < 86400000L) return;
        backupNow(true);
        synchronized (this) { state.put("backupOf", newest).put("backupAt", System.currentTimeMillis()); saveState(); }
        File[] fs = backupDir().listFiles((x, s) -> s.matches("notizen-[\\d_-]+-auto\\.zip"));
        if (fs == null) return;
        Arrays.sort(fs);
        for (int i = 0; i < fs.length - Math.max(1, settings().optInt("backupKeep", 14)); i++) fs[i].delete();
    }
}
