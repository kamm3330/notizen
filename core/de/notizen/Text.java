package de.notizen;

import org.json.*;

/**
 * EN: Converts between formatted blocks and plain text.
 * DE: Wandelt zwischen formatierten Absätzen und reinem Text um.
 * FR: Convertit entre blocs mis en forme et texte brut.
 */
public final class Text {
    /**
     * EN: Escapes the HTML special characters.
     * DE: Maskiert die HTML-Sonderzeichen.
     * FR: Échappe les caractères spéciaux HTML.
     */
    public static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    /**
     * EN: Removes tags and resolves entities.
     * DE: Entfernt Auszeichnungen und löst Sonderzeichen auf.
     * FR: Supprime les balises et résout les entités.
     */
    public static String plain(String h) {
        if (h == null) return "";
        return h.replaceAll("(?i)<br\\s*/?>", "\n").replaceAll("<[^>]*>", "").replace("&nbsp;", " ").replace("&lt;", "<")
                .replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&").replace("\u200b", "");
    }

    /**
     * EN: Blocks to plain text; check boxes become "[ ] " / "[x] ", lists "- ", pictures "[Bild]".
     * DE: Absätze zu reinem Text; Kästchen werden "[ ] " / "[x] ", Listen "- ", Bilder "[Bild]".
     * FR: Blocs en texte brut ; les cases deviennent « [ ] » / « [x] », les listes « - », les images « [Bild] ».
     */
    public static String of(JSONArray blocks) {
        StringBuilder b = new StringBuilder();
        int num = 0;
        for (int i = 0; blocks != null && i < blocks.length(); i++) {
            JSONObject o = blocks.optJSONObject(i);
            if (o == null) continue;
            String t = o.optString("t", "p");
            num = t.equals("n") ? num + 1 : 0;
            if (b.length() > 0) b.append('\n');
            for (int k = 0; k < o.optInt("in"); k++) b.append("  ");
            if (t.equals("img")) b.append("[Bild]");
            else {
                if (t.equals("k")) b.append(o.optBoolean("done") ? "[x] " : "[ ] ");
                if (t.equals("l")) b.append("- ");
                if (t.equals("n")) b.append(num).append(". ");
                b.append(plain(o.optString("h")));
            }
        }
        return b.toString();
    }

    /**
     * EN: Plain text to blocks; "[ ] " / "[x] " become check boxes, "- " a list.
     * DE: Reiner Text zu Absätzen; "[ ] " / "[x] " werden Kästchen, "- " wird Aufzählung.
     * FR: Texte brut en blocs ; « [ ] » / « [x] » deviennent des cases, « - » une liste.
     */
    public static JSONArray blocks(String text) {
        JSONArray a = new JSONArray();
        try {
            for (String z : text.replace("\r", "").split("\n", -1)) {
                JSONObject o = new JSONObject();
                String s = z.replaceFirst("^\\s*[-*] (?=\\[[ xX]\\] )", "").replaceFirst("^\\s+(?=\\[[ xX]\\] |[-*] )", "");
                if (s.startsWith("[ ] ") || s.startsWith("[x] ") || s.startsWith("[X] ")) {
                    o.put("t", "k").put("h", esc(s.substring(4)));
                    if (s.charAt(1) != ' ') o.put("done", true);
                } else if (s.startsWith("- ") || s.startsWith("* ")) o.put("t", "l").put("h", esc(s.substring(2)));
                else o.put("t", "p").put("h", esc(z));
                a.put(o);
            }
        } catch (JSONException e) { throw new RuntimeException(e); }
        return a;
    }
}
