package de.notizen;

import org.json.*;
import java.util.*;

/**
 * EN: Appointments with reminders. The appointment is in part "m" of the note and is synced; whether it has rung is remembered by each
 *     device itself (state "rung").
 * DE: Termine mit Erinnerung. Der Termin steht im Teil "m" der Notiz und wird abgeglichen; ob schon geklingelt wurde, merkt sich jedes
 *     Gerät selbst (state "rung").
 * FR: Rendez-vous avec rappel. Le rendez-vous est dans la partie « m » de la note et il est synchronisé ; chaque appareil retient
 *     lui-même s'il a déjà sonné (state « rung »).
 */
public final class Reminders {
    static final long WEEK = 7L * 86400000;

    /**
     * EN: Sort key: open appointments by time, then past entries of imported calendars, finished ones last.
     * DE: Sortierschlüssel: offene Termine nach Zeit, dann vergangene Einträge eingelesener Kalender, erledigte ans Ende.
     * FR: Clé de tri : rendez-vous ouverts par heure, puis entrées passées des agendas importés, terminés à la fin.
     */
    static long[] key(JSONObject n) {
        JSONObject m = n.optJSONObject("m");
        long t = next(m), end = t + Math.max(0, m.optLong("end") - m.optLong("due"));
        boolean past = end < today() && (!m.optString("cal").isEmpty() || !m.optString("repeat").isEmpty() || m.optBoolean("cancelled"));
        return new long[]{m.optBoolean("dueDone") ? 2 : past ? 1 : 0, t};
    }

    static final String[] FIELDS = {"due", "end", "allday", "lead", "silent", "repeat", "every", "until", "place", "cal", "ical", "iseq", "isig", "guests", "org", "me", "stat", "cancelled", "dueDone"};
    /** EN: would f change the appointment? DE: ändert f den Termin? FR: f modifie-t-il le rendez-vous ? */
    static boolean differs(JSONObject m, JSONObject f) {
        for (String k : FIELDS) if (f.has(k) && !plain(k, m).equals(plain(k, f))) return true;
        return false;
    }
    private static String plain(String k, JSONObject o) { String s = o.isNull(k) ? "" : String.valueOf(o.opt(k)); return s.matches("0|false|\\[\\]") || k.equals("every") && s.equals("1") ? "" : s; }
    private static void set(JSONObject m, String k, Object v) throws JSONException { if (v == null || v.equals("") || v.equals(0) || v.equals(0L) || v.equals(false)) m.remove(k); else m.put(k, v); }

    /** EN: guests with a usable address. DE: Gäste mit brauchbarer Adresse. FR: invités avec une adresse utilisable. */
    static JSONArray people(JSONArray a) throws JSONException {
        JSONArray r = new JSONArray(); Set<String> seen = new HashSet<>();
        for (int i = 0; a != null && i < a.length() && r.length() < 200; i++) {
            JSONObject p = a.optJSONObject(i);
            if (p == null) continue;
            String mail = p.optString("mail").trim(), st = p.optString("stat");
            if (mail.length() > 200 || !mail.matches("[^\\s@,;:<>\"]+@[^\\s@,;:<>\"]+") || !seen.add(mail.toLowerCase(Locale.ROOT))) continue;
            r.put(new JSONObject().put("mail", mail).put("name", Core.cut(p.optString("name").trim(), 80)).put("stat", st.matches("ACCEPTED|TENTATIVE|DECLINED") ? st : ""));
        }
        return r;
    }

    /**
     * EN: Takes over the fields of an appointment (see docs/API.en.md). due = 0 removes it. Finishing a repeating one moves it to the next
     *     date; doneOcc names the date meant.
     * DE: Übernimmt die Felder eines Termins (siehe docs/API.de.md). due = 0 entfernt ihn. Erledigen eines wiederholten Termins rückt ihn
     *     weiter; doneOcc nennt das gemeinte Datum.
     * FR: Reprend les champs d'un rendez-vous (voir docs/API.fr.md). due = 0 le supprime. Terminer un rendez-vous répété le déplace à la date
     *     suivante ; doneOcc indique la date visée.
     */
    static void edit(JSONObject m, JSONObject f, long now) throws JSONException {
        long old = m.optLong("due");
        if (f.has("due")) { m.put("due", Math.max(0, f.optLong("due"))).put("dueDone", false); if (m.optLong("due") == 0) { for (String k : FIELDS) if (!k.equals("due") && !k.equals("dueDone")) m.remove(k); m.remove("rsvp"); } }
        long due = m.optLong("due");
        if (due == 0) return;
        // EN: 1 day after to 30 days before | DE: 1 Tag danach bis 30 Tage vorher | FR: de 1 jour après à 30 jours avant
        if (f.has("lead")) m.put("lead", Math.max(-1440, Math.min(43200, f.optInt("lead"))));
        if (f.has("repeat")) m.put("repeat", f.optString("repeat").matches("day|week|month|year") ? f.optString("repeat") : "");
        if (f.has("every")) set(m, "every", f.optInt("every") < 2 ? 0 : Math.min(99, f.optInt("every")));
        if (f.has("until")) set(m, "until", Math.max(0, f.optLong("until")));
        if (m.optString("repeat").isEmpty()) { m.remove("every"); m.remove("until"); }
        for (String k : new String[]{"allday", "silent", "cancelled"}) if (f.has(k)) set(m, k, f.optBoolean(k));
        for (String k : new String[]{"place", "cal", "ical", "isig", "me"}) if (f.has(k)) set(m, k, Core.cut(f.optString(k).trim(), k.equals("cal") ? 60 : 400));
        if (f.has("iseq")) set(m, "iseq", Math.max(0, f.optInt("iseq")));
        if (f.has("stat")) set(m, "stat", f.optString("stat").matches("ACCEPTED|TENTATIVE|DECLINED") ? f.optString("stat") : "");
        if (f.has("guests")) { JSONArray g = people(f.optJSONArray("guests")); set(m, "guests", g.length() == 0 ? null : g); }
        if (f.has("org")) { JSONArray g = people(new JSONArray().put(f.optJSONObject("org"))); if (g.length() == 0) m.remove("org"); else { g.getJSONObject(0).remove("stat"); m.put("org", g.getJSONObject(0)); } }
        if (f.has("end")) m.put("end", f.optLong("end")); else if (old > 0 && due != old && m.has("end")) m.put("end", m.optLong("end") + due - old);
        if (m.optLong("end") <= due) m.remove("end");
        if (f.has("dueDone")) {
            boolean done = f.optBoolean("dueDone");
            long n = done && !m.optString("repeat").isEmpty() ? after(m, Math.max(Math.max(now, due), f.optLong("doneOcc")) + 1) : 0;
            if (n > 0) { if (m.has("end")) m.put("end", m.optLong("end") + n - due); m.put("due", n).put("dueDone", false); }
            else m.put("dueDone", done);
        }
    }

    /**
     * EN: Date number k of a repetition. The time of day survives daylight saving; the 31st becomes the last day of shorter months.
     * DE: Termin Nummer k einer Wiederholung. Die Uhrzeit bleibt auch über die Zeitumstellung; der 31. wird in kürzeren Monaten zum letzten
     *     Tag.
     * FR: Date numéro k d'une répétition. L'heure reste la même malgré le changement d'heure ; le 31 devient le dernier jour des mois plus
     *     courts.
     */
    static long nth(long due, String repeat, int every, int k) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(due);
        c.add(repeat.equals("day") ? Calendar.DAY_OF_MONTH : repeat.equals("week") ? Calendar.WEEK_OF_YEAR : repeat.equals("month") ? Calendar.MONTH : Calendar.YEAR, k * Math.max(1, every));
        return c.getTimeInMillis();
    }
    private static long unit(JSONObject m) { String r = m.optString("repeat"); return (r.equals("day") ? 25L : r.equals("week") ? 169L : r.equals("month") ? 745L : 8785L) * 3600000 * Math.max(1, m.optInt("every")); }

    /** EN: first date from t on, 0 = none. DE: erster Termin ab t, 0 = keiner. FR: première date à partir de t, 0 = aucune. */
    public static long after(JSONObject m, long t) {
        long due = m.optLong("due"), until = m.optLong("until"); String rep = m.optString("repeat");
        if (due >= t) return due;
        if (rep.isEmpty()) return 0;
        for (int k = (int) Math.max(1, (t - due) / unit(m)); ; k++) { long x = nth(due, rep, m.optInt("every"), k); if (until > 0 && x > until) return 0; if (x >= t) return x; }
    }
    static long today() { Calendar c = Calendar.getInstance(); c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0); return c.getTimeInMillis(); }
    /** EN: date to show: today's or the next one. DE: anzuzeigender Termin: der heutige oder der nächste. FR: date à afficher : celle du jour ou la suivante. */
    static long next(JSONObject m) { long due = m.optLong("due"), a = m.optString("repeat").isEmpty() ? due : after(m, today()); return a == 0 ? due : a; }

    private static JSONObject rung(Core c) throws JSONException {
        if (!c.state.has("rung")) c.state.put("rung", new JSONObject());
        return c.obj("rung");
    }

    /**
     * EN: A changed appointment has a different signature and therefore rings again.
     * DE: Ein geänderter Termin hat eine andere Kennung und klingelt deshalb erneut.
     * FR: Un rendez-vous modifié a une autre signature et sonne donc à nouveau.
     */
    private static String sign(JSONObject m) { return m.optLong("due") + "|" + m.optInt("lead"); }

    /**
     * EN: Appointment exists and is not finished?
     * DE: Termin vorhanden und nicht erledigt?
     * FR: Rendez-vous présent et non terminé ?
     */
    private static boolean open(Core c, JSONObject n) {
        return !c.gone(n) && !Core.trashed(n) && n.optJSONObject("m").optLong("due") > 0 && !n.optJSONObject("m").optBoolean("dueDone");
    }

    /**
     * EN: Time of the next reminder of this note on this device, 0 = none.
     * DE: Zeitpunkt der nächsten Erinnerung dieser Notiz auf diesem Gerät, 0 = keine.
     * FR: Heure du prochain rappel de cette note sur cet appareil, 0 = aucun.
     */
    private static long at(Core c, JSONObject n) throws JSONException {
        if (!open(c, n) || n.getJSONObject("m").optBoolean("silent") || n.getJSONObject("m").optBoolean("cancelled")) return 0;
        JSONObject m = n.getJSONObject("m"), r = rung(c).optJSONObject(n.getString("id"));
        long off = m.optInt("lead") * 60000L;
        if (r == null || !r.optString("sign").equals(sign(m))) {
            // EN: importing a calendar must not ring for what was already over
            // DE: das Einlesen eines Kalenders darf nicht für schon Vergangenes klingeln
            // FR: l'import d'un agenda ne doit pas sonner pour ce qui est déjà passé
            if (m.optString("cal").isEmpty()) return m.optLong("due") - off;
            long o = after(m, m.optLong("t") + off);
            return o == 0 ? 0 : o - off;
        }
        long again = r.optLong("again"), o = m.optString("repeat").isEmpty() ? 0 : after(m, r.optLong("occ", m.optLong("due")) + 1);
        return o == 0 ? again : again > 0 ? Math.min(again, o - off) : o - off;
    }
    /** EN: the date that is ringing at "now". DE: der Termin, der zur Zeit „now“ klingelt. FR: la date qui sonne à « now ». */
    private static long occ(JSONObject m, long now) {
        if (m.optString("repeat").isEmpty()) return m.optLong("due");
        long lim = now + m.optInt("lead") * 60000L, r = m.optLong("due");
        for (long x = after(m, lim - 2 * unit(m)); x > 0 && x <= lim; x = after(m, x + 1)) r = x;
        return r;
    }

    /**
     * EN: Next alarm over all notes, 0 = none. Android sets its alarm clock to it.
     * DE: Nächster Weckzeitpunkt über alle Notizen, 0 = keiner. Android stellt darauf den Wecker.
     * FR: Prochaine alarme pour toutes les notes, 0 = aucune. Android règle son alarme dessus.
     */
    public static long nextAlarm(Core c) throws JSONException {
        synchronized (c) {
            long best = 0;
            for (JSONObject n : c.notes.values()) { long t = at(c, n); if (t > 0 && (best == 0 || t < best)) best = t; }
            return best;
        }
    }

    /**
     * EN: Due reminders, each delivered once per device. Anything missed for more than a week stays silent.
     * DE: Fällige Erinnerungen, jede wird je Gerät einmal geliefert. Länger als eine Woche Verpasstes bleibt still.
     * FR: Rappels échus, chacun livré une fois par appareil. Ce qui est manqué depuis plus d'une semaine reste silencieux.
     */
    public static List<JSONObject> take(Core c, long now) throws JSONException {
        List<JSONObject> r = new ArrayList<>();
        synchronized (c) {
            boolean ch = false;
            for (JSONObject n : c.notes.values()) {
                long t = at(c, n);
                if (t == 0 || t > now) continue;
                JSONObject m = n.getJSONObject("m"), was = rung(c).optJSONObject(n.getString("id"));
                boolean later = was != null && was.optLong("again") == t && was.optString("sign").equals(sign(m));
                long o = later ? was.optLong("occ", m.optLong("due")) : occ(m, now);
                boolean show = now - (later ? t : o - m.optInt("lead") * 60000L) < WEEK;
                rung(c).put(n.getString("id"), new JSONObject().put("sign", sign(m)).put("show", show).put("occ", o));
                ch = true;
                if (show) r.add(c.flat(n, false).put("due", o));
            }
            if (ch) { c.saveState(); c.changed(false); }
        }
        return r;
    }

    /**
     * EN: Is this note ringing here (shown, but neither finished nor postponed)?
     * DE: Klingelt diese Notiz hier gerade (gemeldet, aber weder erledigt noch verschoben)?
     * FR: Cette note sonne-t-elle ici (affichée, mais ni terminée ni reportée) ?
     */
    public static boolean ringing(Core c, String id) throws JSONException {
        synchronized (c) {
            JSONObject n = c.notes.get(id), r = rung(c).optJSONObject(id);
            return r != null && r.optBoolean("show") && open(c, n) && r.optString("sign").equals(sign(n.getJSONObject("m")));
        }
    }

    /**
     * EN: All notes ringing right now.
     * DE: Alle gerade klingelnden Notizen.
     * FR: Toutes les notes qui sonnent en ce moment.
     */
    static JSONArray ringing(Core c) throws JSONException {
        JSONArray a = new JSONArray();
        for (String id : Core.names(rung(c))) if (ringing(c, id)) { JSONObject f = c.flat(c.notes.get(id), false); a.put(f.put("due", rung(c).getJSONObject(id).optLong("occ", f.getLong("due")))); }
        return a;
    }

    /**
     * EN: minutes > 0: remind again later; 0: close the message, the appointment stays open.
     * DE: minutes > 0: später noch einmal; 0: Meldung schließen, der Termin bleibt offen.
     * FR: minutes > 0 : rappeler plus tard ; 0 : fermer le message, le rendez-vous reste ouvert.
     */
    public static void snooze(Core c, String id, int minutes) throws JSONException {
        synchronized (c) {
            JSONObject n = c.notes.get(id);
            if (!open(c, n)) return;
            JSONObject m = n.getJSONObject("m"), was = rung(c).optJSONObject(id), r = new JSONObject().put("sign", sign(m)).put("show", false).put("occ", was == null ? m.optLong("due") : was.optLong("occ", m.optLong("due")));
            if (minutes > 0) r.put("again", System.currentTimeMillis() + Math.min(minutes, 43200) * 60000L);
            rung(c).put(id, r);
            c.saveState();
            c.changed(false);
        }
    }

    /**
     * EN: Marks the appointment as finished.
     * DE: Erledigt den Termin.
     * FR: Marque le rendez-vous comme terminé.
     */
    public static void done(Core c, String id) throws JSONException { JSONObject r; synchronized (c) { r = rung(c).optJSONObject(id); } c.edit(id, new JSONObject().put("dueDone", true).put("doneOcc", r == null ? 0 : r.optLong("occ"))); }

    /**
     * EN: Text of the notification in the chosen language.
     * DE: Text der Benachrichtigung in der gewählten Sprache.
     * FR: Texte de la notification dans la langue choisie.
     */
    public static String text(JSONObject flat, Lang l) {
        Date d = new Date(flat.optLong("due"));
        String when = (flat.optBoolean("allday") ? java.text.DateFormat.getDateInstance(java.text.DateFormat.FULL, l.locale()) : java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, l.locale())).format(d);
        if (!flat.optString("place").isEmpty()) when += " · " + flat.optString("place");
        String t = flat.optString("text").replace("[Bild]", "").replaceAll("\\s*\n\\s*", " · ").trim();
        return t.isEmpty() || flat.optString("title").isEmpty() ? when : when + " · " + Core.cut(t, 200);
    }

    /**
     * EN: Title of the notification, otherwise the first line.
     * DE: Titel der Benachrichtigung, sonst die erste Zeile.
     * FR: Titre de la notification, sinon la première ligne.
     */
    public static String title(JSONObject flat, Lang l) {
        String t = flat.optString("title");
        if (t.isEmpty()) t = Core.cut(flat.optString("text").trim().split("\n")[0], 80);
        return t.isEmpty() ? l.t("Erinnerung") : t;
    }
}
