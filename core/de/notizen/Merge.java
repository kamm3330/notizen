package de.notizen;

import org.json.*;
import java.security.MessageDigest;
import java.util.*;

/**
 * EN: Compares versions and merges notes. A note has four parts, each with its own version vector "vv" (one counter per device): c
 *     content (title, blocks), m look, bin and appointment, s owner and sharing, p personal (pinned, archived, labels). All functions
 *     are pure: two devices reach the same result independently.
 * DE: Vergleicht Versionen und führt Notizen zusammen. Eine Notiz hat vier Teile, jeder mit eigenem Versionsvektor "vv" (ein Zähler je
 *     Gerät): c Inhalt (Titel, Absätze), m Aussehen, Papierkorb und Termin, s Besitzer und Freigabe, p Persönliches (angepinnt, Archiv,
 *     Labels). Alle Funktionen sind rein: zwei Geräte kommen unabhängig zum gleichen Ergebnis.
 * FR: Compare les versions et fusionne les notes. Une note a quatre parties, chacune avec son vecteur de version « vv » (un compteur par
 *     appareil) : c contenu (titre, blocs), m aspect, corbeille et rendez-vous, s propriétaire et partage, p personnel (épinglé,
 *     archivé, étiquettes). Toutes les fonctions sont pures : deux appareils arrivent indépendamment au même résultat.
 */
public final class Merge {
    public static final String[] PARTS = {"c", "m", "s", "p"};

    /**
     * EN: Compares two version vectors: 0 equal, 1 a is newer, -1 b is newer, 2 both changed.
     * DE: Vergleicht zwei Versionsvektoren: 0 gleich, 1 a neuer, -1 b neuer, 2 beide geändert.
     * FR: Compare deux vecteurs de version : 0 égaux, 1 a plus récent, -1 b plus récent, 2 les deux modifiés.
     */
    public static int cmp(JSONObject a, JSONObject b) {
        boolean ga = false, gb = false;
        if (a == null) a = new JSONObject();
        if (b == null) b = new JSONObject();
        for (Iterator<String> i = a.keys(); i.hasNext(); ) { String k = i.next(); if (a.optLong(k) > b.optLong(k)) ga = true; }
        for (Iterator<String> i = b.keys(); i.hasNext(); ) { String k = i.next(); if (b.optLong(k) > a.optLong(k)) gb = true; }
        return ga ? (gb ? 2 : 1) : (gb ? -1 : 0);
    }

    /**
     * EN: Joins two version vectors (maximum per device).
     * DE: Vereinigt zwei Versionsvektoren (Maximum je Gerät).
     * FR: Réunit deux vecteurs de version (maximum par appareil).
     */
    public static JSONObject join(JSONObject a, JSONObject b) {
        try {
            JSONObject r = new JSONObject();
            if (a != null) for (Iterator<String> i = a.keys(); i.hasNext(); ) { String k = i.next(); r.put(k, a.optLong(k)); }
            if (b != null) for (Iterator<String> i = b.keys(); i.hasNext(); ) { String k = i.next(); r.put(k, Math.max(r.optLong(k), b.optLong(k))); }
            return r;
        } catch (JSONException e) { throw new RuntimeException(e); }
    }

    /**
     * EN: Copy of the vector with the counter of this device raised by one.
     * DE: Kopie des Vektors, Zähler dieses Geräts um eins erhöht.
     * FR: Copie du vecteur, compteur de cet appareil augmenté de un.
     */
    public static JSONObject bump(JSONObject vv, String dev) {
        try {
            JSONObject r = join(vv, null);
            r.put(dev, r.optLong(dev) + 1);
            return r;
        } catch (JSONException e) { throw new RuntimeException(e); }
    }

    /**
     * EN: Deep copy.
     * DE: Tiefe Kopie.
     * FR: Copie profonde.
     */
    public static JSONObject copy(JSONObject o) {
        try { return o == null ? null : new JSONObject(o.toString()); } catch (JSONException e) { throw new RuntimeException(e); }
    }

    /**
     * EN: Writes JSON with sorted keys so that equal contents give equal checksums.
     * DE: Schreibt JSON mit sortierten Schlüsseln, damit gleicher Inhalt die gleiche Prüfsumme ergibt.
     * FR: Écrit le JSON avec des clés triées : un contenu égal donne la même somme de contrôle.
     */
    static void canon(Object o, StringBuilder b, boolean top) {
        if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            TreeSet<String> ks = new TreeSet<>();
            for (Iterator<String> i = j.keys(); i.hasNext(); ) ks.add(i.next());
            b.append('{');
            for (String k : ks) if (!(top && k.equals("vv"))) { b.append(JSONObject.quote(k)).append(':'); canon(j.opt(k), b, false); b.append(','); }
            b.append('}');
        } else if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            b.append('[');
            for (int i = 0; i < a.length(); i++) { canon(a.opt(i), b, false); b.append(','); }
            b.append(']');
        } else if (o instanceof String) b.append(JSONObject.quote((String) o));
        else b.append(String.valueOf(o));
    }

    /**
     * EN: Checksum of a part without its version vector.
     * DE: Prüfsumme eines Teils ohne seinen Versionsvektor.
     * FR: Somme de contrôle d'une partie sans son vecteur de version.
     */
    public static String hash(JSONObject part) {
        if (part == null) return "";
        StringBuilder b = new StringBuilder();
        canon(part, b, true);
        return hex(sha(b.toString())).substring(0, 16);
    }

    /**
     * EN: SHA-256 of a text.
     * DE: SHA-256 eines Textes.
     * FR: SHA-256 d'un texte.
     */
    public static byte[] sha(String s) {
        try { return MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8")); } catch (Exception e) { throw new RuntimeException(e); }
    }

    /**
     * EN: Bytes as hexadecimal text.
     * DE: Bytes als Hexadezimaltext.
     * FR: Octets en texte hexadécimal.
     */
    public static String hex(byte[] d) {
        StringBuilder b = new StringBuilder();
        for (byte x : d) b.append(String.format(Locale.ROOT, "%02x", x & 255));
        return b.toString();
    }

    /**
     * EN: Merges one part ("c", "m", "s" or "p"). The newer one wins; for changes made at the same time, contents are merged and other
     *     parts use the later time.
     * DE: Führt einen Teil ("c", "m", "s" oder "p") zusammen. Der neuere gewinnt; bei Gleichzeitigkeit werden Inhalte zusammengeführt,
     *     bei den anderen Teilen zählt die spätere Zeit.
     * FR: Fusionne une partie (« c », « m », « s » ou « p »). La plus récente l'emporte ; en cas de modification simultanée, les
     *     contenus sont fusionnés et pour les autres parties l'heure la plus tardive compte.
     */
    public static JSONObject part(String which, JSONObject a, JSONObject b) {
        if (a == null) return copy(b);
        if (b == null) return a;
        int k = cmp(a.optJSONObject("vv"), b.optJSONObject("vv"));
        if (k == 1) return a;
        if (k == -1) return copy(b);
        String ha = hash(a), hb = hash(b);
        if (k == 0) return ha.compareTo(hb) >= 0 ? a : copy(b);
        try {
            long ta = a.optLong("t"), tb = b.optLong("t");
            boolean aFirst = ta != tb ? ta < tb : ha.compareTo(hb) <= 0;
            // EN: y is the later version
            // DE: y ist die spätere Fassung
            // FR: y est la version la plus tardive
            JSONObject x = aFirst ? a : b, y = aFirst ? b : a;
            JSONObject r = copy(y);
            if (which.equals("c") && !ha.equals(hb)) {
                String t1 = x.optString("title"), t2 = y.optString("title");
                r.put("title", t1.equals(t2) || t1.isEmpty() ? t2 : t2.isEmpty() ? t1 : t1 + " | " + t2);
                r.put("blocks", blocks(x, y));
                JSONArray l = Lock.join(x, y);
                if (l != null) r.put("lock", l);
            }
            r.put("vv", join(a.optJSONObject("vv"), b.optJSONObject("vv")));
            return r;
        } catch (JSONException e) { throw new RuntimeException(e); }
    }

    /**
     * EN: Comparison key of a block, without its origin mark.
     * DE: Vergleichsschlüssel eines Absatzes, ohne Herkunftsvermerk.
     * FR: Clé de comparaison d'un bloc, sans marque d'origine.
     */
    static String key(JSONObject b) {
        return b.optString("t", "p") + "\u0001" + b.optString("h").replace("&nbsp;", " ").trim() + "\u0001" + b.optString("img") + "\u0001" + b.optString("sz") + "\u0001" + b.optInt("in");
    }

    /**
     * EN: Is the block empty?
     * DE: Ist der Absatz leer?
     * FR: Le bloc est-il vide ?
     */
    static boolean blank(JSONObject b) { return b.optString("img").isEmpty() && Text.plain(b.optString("h")).trim().isEmpty(); }

    /**
     * EN: Equal lines stay once, differing places appear in both versions with their origin ("v" = user, device, time). Uses the longest
     *     common subsequence.
     * DE: Gleiche Zeilen bleiben einmal stehen, abweichende Stellen erscheinen in beiden Fassungen mit Herkunft ("v" = Benutzer, Gerät,
     *     Zeit). Grundlage ist die längste gemeinsame Teilfolge.
     * FR: Les lignes identiques restent une seule fois, les passages différents apparaissent dans les deux versions avec leur origine («
     *     v » = utilisateur, appareil, heure). Basé sur la plus longue sous-suite commune.
     */
    static JSONArray blocks(JSONObject x, JSONObject y) throws JSONException {
        List<JSONObject> a = list(x.optJSONArray("blocks")), b = list(y.optJSONArray("blocks"));
        int n = a.size(), m = b.size();
        String[] ka = new String[n], kb = new String[m];
        for (int i = 0; i < n; i++) ka[i] = key(a.get(i));
        for (int i = 0; i < m; i++) kb[i] = key(b.get(i));
        int p = 0, q = 0;
        while (p < n && p < m && ka[p].equals(kb[p])) p++;
        while (q < n - p && q < m - p && ka[n - 1 - q].equals(kb[m - 1 - q])) q++;
        int N = n - p - q, M = m - p - q;
        JSONArray out = new JSONArray();
        for (int i = 0; i < p; i++) out.put(same(a.get(i), b.get(i)));
        List<JSONObject> za = new ArrayList<>(), zb = new ArrayList<>();
        if ((long) N * M > 4000000L) {
            za.addAll(a.subList(p, p + N)); zb.addAll(b.subList(p, p + M));
        } else {
            int[][] l = new int[N + 1][M + 1];
            for (int i = N - 1; i >= 0; i--) for (int j = M - 1; j >= 0; j--)
                l[i][j] = ka[p + i].equals(kb[p + j]) ? l[i + 1][j + 1] + 1 : Math.max(l[i + 1][j], l[i][j + 1]);
            int i = 0, j = 0;
            while (i < N || j < M) {
                if (i < N && j < M && ka[p + i].equals(kb[p + j]) && !blank(a.get(p + i))) {
                    zone(out, za, zb, x, y);
                    out.put(same(a.get(p + i++), b.get(p + j++)));
                } else if (j >= M || (i < N && l[i + 1][j] >= l[i][j + 1])) za.add(a.get(p + i++));
                else zb.add(b.get(p + j++));
            }
        }
        zone(out, za, zb, x, y);
        for (int i = q; i > 0; i--) out.put(same(a.get(n - i), b.get(m - i)));
        return out;
    }

    /**
     * EN: Joins two equal blocks; a mark remains only if both have it.
     * DE: Vereint zwei gleiche Absätze; ein Vermerk bleibt nur, wenn beide ihn haben.
     * FR: Réunit deux blocs identiques ; une marque ne reste que si les deux l'ont.
     */
    static JSONObject same(JSONObject a, JSONObject b) throws JSONException {
        JSONObject r = copy(a);
        // EN: a ticked box stays ticked
        // DE: abgehakt bleibt abgehakt
        // FR: une case cochée reste cochée
        if (b.optBoolean("done")) r.put("done", true);
        if (r.has("v") && !b.has("v")) r.remove("v");
        return r;
    }

    /**
     * EN: Appends one differing place, both versions in a fixed order.
     * DE: Hängt eine abweichende Stelle an, beide Fassungen in fester Reihenfolge.
     * FR: Ajoute un passage différent, les deux versions dans un ordre fixe.
     */
    static void zone(JSONArray out, List<JSONObject> za, List<JSONObject> zb, JSONObject x, JSONObject y) throws JSONException {
        mark(out, za, x); mark(out, zb, y);
        za.clear(); zb.clear();
    }

    /**
     * EN: Appends blocks and notes where they come from.
     * DE: Hängt Absätze an und vermerkt ihre Herkunft.
     * FR: Ajoute des blocs en notant leur origine.
     */
    static void mark(JSONArray out, List<JSONObject> z, JSONObject src) throws JSONException {
        for (JSONObject o : z) {
            if (blank(o)) continue;
            JSONObject r = copy(o);
            if (!r.has("v")) r.put("v", new JSONObject().put("u", src.optString("by")).put("d", src.optString("dev")).put("t", src.optLong("t")));
            out.put(r);
        }
    }

    /**
     * EN: JSON array as a list.
     * DE: JSON-Feld als Liste.
     * FR: Tableau JSON en liste.
     */
    static List<JSONObject> list(JSONArray a) {
        List<JSONObject> l = new ArrayList<>();
        if (a != null) for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) l.add(a.optJSONObject(i));
        return l;
    }
}
