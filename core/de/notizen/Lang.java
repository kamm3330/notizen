package de.notizen;

import org.json.*;
import java.util.*;

/**
 * EN: Language of the interface. The German text is the key; web/lang/xx.json is made from i18n/xx.txt by i18n/build.py.
 * DE: Sprache der Oberfläche. Schlüssel ist der deutsche Text; web/lang/xx.json entsteht aus i18n/xx.txt durch i18n/build.py.
 * FR: Langue de l'interface. La clé est le texte allemand ; web/lang/xx.json est créé à partir de i18n/xx.txt par i18n/build.py.
 */
public final class Lang {
    /**
     * EN: The languages of the interface.
     * DE: Die Sprachen der Oberfläche.
     * FR: Les langues de l'interface.
     */
    public static final List<String> CODES = Arrays.asList("de", "en", "fr");
    public final String code;
    private final JSONObject words;

    private Lang(String code, JSONObject words) { this.code = code; this.words = words; }

    /**
     * EN: setting: chosen language or "" for automatic; prefer: "fr-FR,fr;q=0.9,en" or "fr_FR". Unknown languages get English.
     * DE: setting: gewählte Sprache oder "" für automatisch; prefer: "fr-FR,fr;q=0.9,en" oder "fr_FR". Unbekannte Sprachen bekommen
     *     Englisch.
     * FR: setting : langue choisie ou « » pour automatique ; prefer : « fr-FR,fr;q=0.9,en » ou « fr_FR ». Langue inconnue : anglais.
     */
    public static Lang load(Api.Assets web, String setting, String prefer) {
        String c = CODES.contains(setting) ? setting : null;
        if (c == null && prefer != null) for (String p : prefer.split(",")) {
            String x = p.trim().split("[-_;]")[0].toLowerCase(Locale.ROOT);
            if (CODES.contains(x)) { c = x; break; }
        }
        if (c == null) c = prefer == null || prefer.isEmpty() ? "de" : "en";
        JSONObject w = new JSONObject();
        if (!c.equals("de")) try { byte[] d = web.get("lang/" + c + ".json"); if (d != null) w = new JSONObject(new String(d, "UTF-8")); } catch (Exception e) { /* then German | dann eben deutsch | alors en allemand */ }
        return new Lang(c, w);
    }

    public Locale locale() { return new Locale(code); }
    /**
     * EN: Translates a German text.
     * DE: Übersetzt einen deutschen Text.
     * FR: Traduit un texte allemand.
     */
    public String t(String german) { return words.optString(german, german); }
    /**
     * EN: JavaScript with the words, delivered as lang.js.
     * DE: JavaScript mit den Texten, wird als lang.js ausgeliefert.
     * FR: JavaScript avec les textes, livré sous le nom lang.js.
     */
    String script() throws JSONException { return "window.LANG = " + new JSONObject().put("code", code).put("words", words) + ";"; }
}
