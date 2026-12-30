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
     * EN: Open appointments by time, finished ones last.
     * DE: Offene Termine nach Zeit, erledigte ans Ende.
     * FR: Rendez-vous ouverts par heure, terminés à la fin.
     */
    static final Comparator<JSONObject> ORDER = (a, b) -> {
        JSONObject x = a.optJSONObject("m"), y = b.optJSONObject("m");
        int d = Boolean.compare(x.optBoolean("dueDone"), y.optBoolean("dueDone"));
        return d != 0 ? d : Long.compare(x.optLong("due"), y.optLong("due"));
    };

    /**
     * EN: Takes over due (ms, 0 = none), lead (minutes before), repeat (day, week, month, year) and dueDone. Finishing a repeating one
     *     moves it to the next date.
     * DE: Übernimmt due (ms, 0 = kein Termin), lead (Minuten vorher), repeat (day, week, month, year) und dueDone. Erledigen eines
     *     wiederholten Termins rückt ihn weiter.
     * FR: Reprend due (ms, 0 = aucun), lead (minutes avant), repeat (day, week, month, year) et dueDone. Terminer un rendez-vous répété
     *     le déplace à la date suivante.
     */
    static void edit(JSONObject m, JSONObject f, long now) throws JSONException {
        if (f.has("due")) { m.put("due", Math.max(0, f.optLong("due"))).put("dueDone", false); if (m.optLong("due") == 0) { m.remove("lead"); m.remove("repeat"); } }
        if (m.optLong("due") == 0) return;
        if (f.has("lead")) m.put("lead", Math.max(0, Math.min(43200, f.optInt("lead"))));
        if (f.has("repeat")) m.put("repeat", f.optString("repeat").matches("day|week|month|year") ? f.optString("repeat") : "");
        if (f.has("dueDone")) {
            boolean done = f.optBoolean("dueDone");
            if (done && !m.optString("repeat").isEmpty()) m.put("due", next(m.optLong("due"), m.optString("repeat"), now)).put("dueDone", false);
            else m.put("dueDone", done);
        }
    }

    /**
     * EN: Next repetition after "now". The time of day survives daylight saving; the 31st becomes the last day of shorter months.
     * DE: Nächste Wiederholung nach "now". Die Uhrzeit bleibt auch über die Zeitumstellung; der 31. wird in kürzeren Monaten zum letzten
     *     Tag.
     * FR: Prochaine répétition après « now ». L'heure reste la même malgré le changement d'heure ; le 31 devient le dernier jour des
     *     mois plus courts.
     */
    static long next(long due, String repeat, long now) {
        int field = repeat.equals("day") ? Calendar.DAY_OF_MONTH : repeat.equals("week") ? Calendar.WEEK_OF_YEAR : repeat.equals("month") ? Calendar.MONTH : Calendar.YEAR;
        long r = due;
        for (int i = 1; r <= Math.max(now, due) && i < 40000; i++) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(due);
            c.add(field, i);
            r = c.getTimeInMillis();
        }
        return r;
    }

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
        if (!open(c, n)) return 0;
        JSONObject m = n.getJSONObject("m"), r = rung(c).optJSONObject(n.getString("id"));
        if (r == null || !r.optString("sign").equals(sign(m))) return m.optLong("due") - m.optInt("lead") * 60000L;
        return r.optLong("again");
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
                boolean show = now - t < WEEK;
                rung(c).put(n.getString("id"), new JSONObject().put("sign", sign(n.getJSONObject("m"))).put("show", show));
                ch = true;
                if (show) r.add(c.flat(n, false));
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
        for (String id : Core.names(rung(c))) if (ringing(c, id)) a.put(c.flat(c.notes.get(id), false));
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
            JSONObject r = new JSONObject().put("sign", sign(n.getJSONObject("m"))).put("show", false);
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
    public static void done(Core c, String id) throws JSONException { c.edit(id, new JSONObject().put("dueDone", true)); }

    /**
     * EN: Text of the notification in the chosen language.
     * DE: Text der Benachrichtigung in der gewählten Sprache.
     * FR: Texte de la notification dans la langue choisie.
     */
    public static String text(JSONObject flat, Lang l) {
        String when = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, l.locale()).format(new Date(flat.optLong("due")));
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
