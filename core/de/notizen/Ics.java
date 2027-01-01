package de.notizen;

import org.json.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.zone.*;
import java.util.*;

/**
 * EN: Calendar files: iCalendar (RFC 5545) and the messages REQUEST, REPLY and CANCEL of iTIP (RFC 5546). Sending is up to the share menu,
 *     so there is no mail server (iMIP) and no CalDAV. Repetitions the app cannot repeat itself become single entries.
 * DE: Kalenderdateien: iCalendar (RFC 5545) und die Nachrichten REQUEST, REPLY und CANCEL aus iTIP (RFC 5546). Das Verschicken übernimmt
 *     das Teilen-Menü, deshalb gibt es weder Mailserver (iMIP) noch CalDAV. Wiederholungen, die die App nicht selbst kann, werden zu
 *     einzelnen Einträgen.
 * FR: Fichiers d'agenda : iCalendar (RFC 5545) et les messages REQUEST, REPLY et CANCEL d'iTIP (RFC 5546). L'envoi passe par le menu de
 *     partage, donc ni serveur de courrier (iMIP) ni CalDAV. Les répétitions que l'application ne sait pas faire deviennent des entrées
 *     isolées.
 */
public final class Ics {
    static final int MAX = 3000;
    /** EN: separates the UID from a single date of a series. DE: trennt die UID von einem Einzeltermin der Serie. FR: sépare l'UID d'une date isolée de la série. */
    static final String REC = " #r";
    static final String[][] COLORS = {{"rot", "red"}, {"orange", "orange"}, {"gelb", "yellow"}, {"gruen", "green"}, {"tuerkis", "turquoise"}, {"blau", "blue"}, {"lila", "purple"}, {"rosa", "pink"}, {"braun", "brown"}, {"grau", "gray"},
        {"rot", "crimson"}, {"rot", "darkred"}, {"rot", "tomato"}, {"gelb", "gold"}, {"gruen", "lime"}, {"gruen", "darkgreen"}, {"gruen", "forestgreen"}, {"tuerkis", "teal"}, {"tuerkis", "cyan"}, {"blau", "navy"}, {"blau", "royalblue"}, {"lila", "violet"}, {"rosa", "magenta"}, {"braun", "saddlebrown"}, {"grau", "grey"}, {"grau", "black"}, {"grau", "silver"}};

    /** EN: one line "NAME;PARAM=x:value". DE: eine Zeile „NAME;PARAM=x:Wert“. FR: une ligne « NAME;PARAM=x:valeur ». */
    static final class Prop { String name, val; final Map<String, String> par = new HashMap<>(); }
    /** EN: BEGIN…END with its lines and inner parts. DE: BEGIN…END mit Zeilen und inneren Teilen. FR: BEGIN…END avec ses lignes et parties internes. */
    static final class Comp {
        String name = ""; final List<Prop> props = new ArrayList<>(); final List<Comp> kids = new ArrayList<>();
        Prop get(String n) { for (Prop p : props) if (p.name.equals(n)) return p; return null; }
        String text(String n) { Prop p = get(n); return p == null ? "" : unesc(p.val); }
        String raw(String n) { Prop p = get(n); return p == null ? "" : p.val.trim(); }
    }

    // ---------- EN: Reading | DE: Lesen | FR: Lecture
    /**
     * EN: Bytes to text: UTF-8 or UTF-16, otherwise Windows-1252 (common in files from waste collectors).
     * DE: Bytes zu Text: UTF-8 oder UTF-16, sonst Windows-1252 (bei Müllkalendern verbreitet).
     * FR: Octets en texte : UTF-8 ou UTF-16, sinon Windows-1252 (fréquent dans les calendriers de collecte).
     */
    public static String decode(byte[] d) {
        if (d.length > 1 && (d[0] == -1 && d[1] == -2 || d[0] == -2 && d[1] == -1)) return new String(d, StandardCharsets.UTF_16);
        String s;
        try { s = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(d)).toString(); }
        catch (CharacterCodingException e) { s = new String(d, Charset.forName("windows-1252")); }
        return s.startsWith("\ufeff") ? s.substring(1) : s;
    }

    static String unesc(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) { char x = s.charAt(++i); b.append(x == 'n' || x == 'N' ? '\n' : x); } else b.append(c);
        }
        return b.toString().trim();
    }

    static Prop line(String l) {
        Prop p = new Prop();
        int i = 0; boolean q = false;
        List<String> parts = new ArrayList<>(); StringBuilder b = new StringBuilder();
        for (; i < l.length(); i++) {
            char c = l.charAt(i);
            if (c == '"') { q = !q; continue; }
            if (!q && c == ':') break;
            if (!q && c == ';') { parts.add(b.toString()); b.setLength(0); } else b.append(c);
        }
        parts.add(b.toString());
        if (i >= l.length()) return null;
        p.name = parts.get(0).trim().toUpperCase(Locale.ROOT); p.name = p.name.substring(p.name.lastIndexOf('.') + 1); p.val = l.substring(i + 1);
        for (int k = 1; k < parts.size(); k++) { String[] x = parts.get(k).split("=", 2); if (x.length == 2) p.par.put(x[0].trim().toUpperCase(Locale.ROOT), x[1]); }
        return p;
    }

    static Comp tree(String s) {
        Comp root = new Comp(); Deque<Comp> st = new ArrayDeque<>(); st.push(root);
        for (String l : s.replace("\r\n", "\n").replace('\r', '\n').replaceAll("\n[ \t]", "").split("\n")) {
            Prop p = l.trim().isEmpty() ? null : line(l);
            if (p == null) continue;
            if (p.name.equals("BEGIN")) { if (st.size() > 20) throw new IllegalArgumentException("Das ist keine Kalenderdatei"); Comp c = new Comp(); c.name = p.val.trim().toUpperCase(Locale.ROOT); st.peek().kids.add(c); st.push(c); }
            else if (p.name.equals("END")) { if (st.size() > 1) st.pop(); }
            else st.peek().props.add(p);
        }
        return root;
    }

    /**
     * EN: Time zone of a TZID; also Windows names, paths, and unknown names by the offset given in the file.
     * DE: Zeitzone zu einer TZID; auch Windows-Namen, Pfade und unbekannte Namen über den Abstand in der Datei.
     * FR: Fuseau d'un TZID ; aussi noms Windows, chemins, et noms inconnus d'après le décalage du fichier.
     */
    static ZoneId zone(String id, Comp cal) {
        if (id == null || id.isEmpty()) return ZoneId.systemDefault();
        String[] w = {"W. Europe Standard Time", "Europe/Berlin", "Central Europe Standard Time", "Europe/Budapest", "Romance Standard Time", "Europe/Paris", "Central European Standard Time", "Europe/Warsaw", "GMT Standard Time", "Europe/London", "E. Europe Standard Time", "Europe/Chisinau", "FLE Standard Time", "Europe/Kiev", "Eastern Standard Time", "America/New_York", "Pacific Standard Time", "America/Los_Angeles", "UTC", "UTC"};
        for (int i = 0; i < w.length; i += 2) if (w[i].equalsIgnoreCase(id)) return ZoneId.of(w[i + 1]);
        String[] p = id.split("/");
        for (String x : new String[]{id, p.length > 1 ? p[p.length - 2] + "/" + p[p.length - 1] : id}) try { return ZoneId.of(x); } catch (DateTimeException e) { /* next | weiter | suivant */ }
        for (Comp z : cal.kids) if (z.name.equals("VTIMEZONE") && z.raw("TZID").equals(id)) {
            String off = ""; boolean summer = false;
            for (Comp k : z.kids) if (k.name.equals("STANDARD")) off = k.raw("TZOFFSETTO"); else summer |= k.name.equals("DAYLIGHT");
            if (summer && off.equals("+0100")) return ZoneId.of("Europe/Berlin");
            try { return ZoneOffset.of(off); } catch (DateTimeException e) { break; }
        }
        return ZoneId.systemDefault();
    }

    static boolean dateOnly(Prop p) { return p.val.trim().matches("\\d{8}"); }
    /** EN: local start; dates at midnight. DE: örtlicher Beginn, Tage um Mitternacht. FR: début local, dates à minuit. */
    static ZonedDateTime time(Prop p, Comp cal) { return time(p.val, zone(p.par.get("TZID"), cal)); }
    static ZonedDateTime time(String v, ZoneId z) {
        v = v.trim();
        try {
            if (v.matches("\\d{8}")) return LocalDate.parse(v, DateTimeFormatter.BASIC_ISO_DATE).atStartOfDay(ZoneId.systemDefault());
            if (v.matches("\\d{8}T\\d{4}Z?")) v = v.substring(0, 13) + "00" + v.substring(13);
            LocalDateTime t = LocalDateTime.parse(v.substring(0, 15), DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss"));
            return v.endsWith("Z") ? t.atZone(ZoneOffset.UTC).withZoneSameInstant(ZoneId.systemDefault()) : t.atZone(z);
        } catch (DateTimeException | StringIndexOutOfBoundsException e) { throw new IllegalArgumentException("Datum nicht lesbar: " + Core.cut(v, 30)); }
    }

    /** EN: "-P1DT2H" in minutes. DE: „-P1DT2H“ in Minuten. FR: « -P1DT2H » en minutes. */
    static long minutes(String d) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([+-]?)P(?:(\\d+)W)?(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?").matcher(d.trim());
        if (!m.matches()) throw new IllegalArgumentException("Dauer");
        long[] f = {10080, 1440, 60, 1}; long r = 0;
        for (int i = 0; i < 4; i++) if (m.group(i + 2) != null) r += Long.parseLong(m.group(i + 2)) * f[i];
        return "-".equals(m.group(1)) ? -r : r;
    }

    static JSONObject person(Prop p) throws JSONException {
        String v = p.val.trim(), cn = p.par.get("CN");
        if (v.toLowerCase(Locale.ROOT).startsWith("mailto:")) v = v.substring(7);
        return new JSONObject().put("mail", v).put("name", cn == null ? "" : cn).put("stat", p.par.getOrDefault("PARTSTAT", "NEEDS-ACTION").toUpperCase(Locale.ROOT));
    }

    /**
     * EN: Reads a calendar file: {method, name, events}. Every event has the fields of Core.edit; "x" marks dates made from a series.
     * DE: Liest eine Kalenderdatei: {method, name, events}. Jeder Eintrag hat die Felder von Core.edit; „x“ steht bei aufgelösten Serien.
     * FR: Lit un fichier d'agenda : {method, name, events}. Chaque entrée a les champs de Core.edit ; « x » marque les dates issues d'une série.
     */
    public static JSONObject parse(String s) throws JSONException {
        List<JSONObject> out = new ArrayList<>();
        String method = "", name = "";
        int bad = 0; boolean found = false;
        for (Comp cal : tree(s).kids) {
            if (!cal.name.equals("VCALENDAR")) continue;
            found = true;
            if (method.isEmpty()) method = cal.raw("METHOD").toUpperCase(Locale.ROOT);
            if (name.isEmpty()) name = cal.text("X-WR-CALNAME");
            if (name.isEmpty()) name = cal.text("NAME");
            // EN: changed or cancelled single dates of a series | DE: geänderte oder abgesagte Einzeltermine einer Serie | FR: dates modifiées ou annulées d'une série
            Map<String, Set<Long>> skip = new HashMap<>();
            for (Comp e : cal.kids) if (e.name.equals("VEVENT") && e.get("RECURRENCE-ID") != null) try { skip.computeIfAbsent(e.raw("UID"), k -> new HashSet<>()).add(time(e.get("RECURRENCE-ID"), cal).toInstant().toEpochMilli()); } catch (IllegalArgumentException x) { /* counted below | unten gezählt | compté plus bas */ }
            for (Comp e : cal.kids) if (e.name.equals("VEVENT")) {
                try { event(e, cal, skip.get(e.raw("UID")), !method.isEmpty() && !method.equals("PUBLISH"), out); } catch (IllegalArgumentException | ArithmeticException x) { bad++; }
                if (out.size() > MAX) throw new IllegalArgumentException("Zu viele Einträge in der Datei");
            }
        }
        if (!found) throw new IllegalArgumentException("Das ist keine Kalenderdatei");
        return new JSONObject().put("method", method).put("name", Core.cut(name, 60)).put("events", new JSONArray(out)).put("bad", bad);
    }

    private static void event(Comp e, Comp cal, Set<Long> skip, boolean msg, List<JSONObject> out) throws JSONException {
        Prop a = e.get("DTSTART"), z = e.get("DTEND"), rec = e.get("RECURRENCE-ID");
        boolean cancelled = e.raw("STATUS").equalsIgnoreCase("CANCELLED");
        if (a == null || cancelled && !msg) { if (a == null) throw new IllegalArgumentException("Beginn fehlt"); return; }
        ZonedDateTime st = time(a, cal);
        boolean all = dateOnly(a);
        long due = st.toInstant().toEpochMilli(), end = 0;
        if (z != null) end = time(z, cal).toInstant().toEpochMilli();
        else if (e.get("DURATION") != null) end = all ? st.plusDays(minutes(e.raw("DURATION")) / 1440).toInstant().toEpochMilli() : due + minutes(e.raw("DURATION")) * 60000;
        if (end <= due || all && end <= st.plusDays(1).toInstant().toEpochMilli()) end = 0;
        String text = e.text("DESCRIPTION"), url = e.raw("URL"), uid = e.raw("UID"), title = e.text("SUMMARY").replaceAll("\\s+", " ");
        if (!url.isEmpty() && !text.contains(url)) text += (text.isEmpty() ? "" : "\n") + url;
        if (uid.isEmpty()) uid = Merge.hex(Merge.sha(title + due)).substring(0, 24);
        JSONObject o = new JSONObject().put("title", title).put("text", text).put("place", e.text("LOCATION").replaceAll("\\s+", " ")).put("due", due).put("end", end).put("allday", all)
                .put("ical", Core.cut(uid, 300)).put("iseq", num(e.raw("SEQUENCE"), 0)).put("cancelled", cancelled).put("repeat", "").put("every", 1).put("until", 0);
        String col = e.raw("COLOR").toLowerCase(Locale.ROOT);
        for (String[] c : COLORS) if (c[1].equals(col)) { o.put("color", c[0]); break; }
        for (Comp k : e.kids) if (k.name.equals("VALARM") && !o.has("lead")) {
            Prop t = k.get("TRIGGER");
            if (t != null && !"END".equalsIgnoreCase(t.par.get("RELATED"))) try { o.put("lead", t.val.trim().matches("[+-]?P.*") ? -minutes(t.val) : (due - time(t, cal).toInstant().toEpochMilli()) / 60000); } catch (IllegalArgumentException x) { /* no reminder | keine Erinnerung | pas de rappel */ }
        }
        if (e.get("ORGANIZER") != null) { JSONObject p = person(e.get("ORGANIZER")); p.remove("stat"); o.put("org", p); }
        JSONArray g = new JSONArray();
        for (Prop p : e.props) if (p.name.equals("ATTENDEE")) g.put(person(p));
        if (g.length() > 0) o.put("guests", g);
        if (rec != null) { o.put("ical", o.getString("ical") + REC + stamp(time(rec, cal).toInstant().toEpochMilli(), dateOnly(rec))); out.add(o); return; }
        Set<Long> ex = skip == null ? new HashSet<>() : new HashSet<>(skip);
        boolean more = false;
        for (Prop p : e.props) {
            if (p.name.equals("EXDATE")) for (String v : p.val.split(",")) ex.add(time(v, zone(p.par.get("TZID"), cal)).toInstant().toEpochMilli());
            more |= p.name.equals("RDATE");
        }
        Prop rr = e.get("RRULE");
        if (rr == null && !more) { out.add(o); return; }
        Map<String, String> r = new HashMap<>();
        if (rr != null) for (String x : rr.val.trim().toUpperCase(Locale.ROOT).split(";")) { String[] kv = x.split("=", 2); if (kv.length == 2) r.put(kv[0], kv[1]); }
        if (rr != null && ex.isEmpty() && !more && simple(o, r, st)) { out.add(o); return; }
        // EN: Otherwise single dates: from one year back to two years ahead
        // DE: Sonst einzelne Termine: von vor einem Jahr bis in zwei Jahren
        // FR: Sinon des dates isolées : d'un an en arrière à deux ans en avant
        TreeSet<Long> ds = new TreeSet<>();
        if (rr != null) for (ZonedDateTime d : dates(r, st)) ds.add(d.toInstant().toEpochMilli()); else ds.add(due);
        for (Prop p : e.props) if (p.name.equals("RDATE")) for (String v : p.val.split(",")) ds.add(time(v.split("/")[0], zone(p.par.get("TZID"), cal)).toInstant().toEpochMilli());
        ds.removeAll(ex);
        long now = System.currentTimeMillis(), len = end == 0 ? 0 : end - due;
        for (long d : ds) if (d > now - 366L * 86400000) {
            JSONObject c = Merge.copy(o).put("due", d).put("ical", o.getString("ical") + REC + stamp(d, all)).put("x", true);
            if (len > 0) c.put("end", all ? Instant.ofEpochMilli(d).atZone(ZoneId.systemDefault()).plusDays(Math.round(len / 864e5)).toInstant().toEpochMilli() : d + len);
            out.add(c);
        }
    }

    static int num(String s, int def) { try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return def; } }

    /**
     * EN: Can the app repeat this itself (every n days, weeks, months, years)? Then sets repeat, every and until.
     * DE: Kann die App das selbst wiederholen (alle n Tage, Wochen, Monate, Jahre)? Dann werden repeat, every und until gesetzt.
     * FR: L'application sait-elle répéter cela (tous les n jours, semaines, mois, ans) ? Alors repeat, every et until sont définis.
     */
    private static boolean simple(JSONObject o, Map<String, String> r, ZonedDateTime st) throws JSONException {
        String f = r.getOrDefault("FREQ", ""), rep = f.equals("DAILY") ? "day" : f.equals("WEEKLY") ? "week" : f.equals("MONTHLY") ? "month" : f.equals("YEARLY") ? "year" : "";
        int dm = st.getDayOfMonth(); String wd = st.getDayOfWeek().name().substring(0, 2);
        boolean last = f.equals("MONTHLY") && dm > 28 && "-1".equals(r.get("BYSETPOS")) && lastDays(dm).equals(r.get("BYMONTHDAY"));
        if (rep.isEmpty() || dm > 28 && !last && (f.equals("MONTHLY") || f.equals("YEARLY") && st.getMonthValue() == 2)) return false;
        for (Map.Entry<String, String> e : r.entrySet()) {
            String k = e.getKey(), v = e.getValue();
            if (k.matches("FREQ|INTERVAL|UNTIL|COUNT|WKST") || last && k.matches("BYSETPOS|BYMONTHDAY")) continue;
            if (k.equals("BYDAY") && f.equals("WEEKLY") && v.equals(wd)) continue;
            if (k.equals("BYMONTHDAY") && f.matches("MONTHLY|YEARLY") && v.equals("" + dm)) { if (f.equals("YEARLY") && !r.containsKey("BYMONTH")) return false; continue; }
            if (k.equals("BYMONTH") && f.equals("YEARLY") && v.equals("" + st.getMonthValue())) continue;
            return false;
        }
        long until = 0;
        if (r.containsKey("UNTIL")) { ZonedDateTime u = time(r.get("UNTIL"), st.getZone()); until = (r.get("UNTIL").length() == 8 ? u.plusDays(1).minusSeconds(1) : u).toInstant().toEpochMilli(); }
        int n = num(r.get("INTERVAL") == null ? "1" : r.get("INTERVAL"), 1), c = r.containsKey("COUNT") ? num(r.get("COUNT"), 1) : 0;
        if (n < 1 || n > 99) return false;
        if (c == 1) return true;
        o.put("repeat", rep).put("every", n);
        if (c > 1) until = Reminders.nth(st.toInstant().toEpochMilli(), rep, n, Math.min(c, 100000) - 1);
        o.put("until", until);
        return true;
    }

    private static String lastDays(int dm) { StringBuilder b = new StringBuilder("28"); for (int i = 29; i <= dm; i++) b.append(',').append(i); return b.toString(); }

    /**
     * EN: Dates of a rule, up to two years from now. Day by day, so all BY… parts can be combined.
     * DE: Termine einer Regel, bis zwei Jahre ab jetzt. Tag für Tag, so lassen sich alle BY…-Teile verbinden.
     * FR: Dates d'une règle, jusqu'à deux ans. Jour par jour, ce qui permet de combiner toutes les parties BY….
     */
    private static List<ZonedDateTime> dates(Map<String, String> r, ZonedDateTime st) {
        for (String k : r.keySet()) if (!k.matches("FREQ|INTERVAL|UNTIL|COUNT|WKST|BYDAY|BYMONTHDAY|BYMONTH|BYSETPOS")) throw new IllegalArgumentException("Wiederholung");
        String f = r.getOrDefault("FREQ", "");
        if (!f.matches("DAILY|WEEKLY|MONTHLY|YEARLY")) throw new IllegalArgumentException("Wiederholung");
        int n = Math.max(1, num(r.getOrDefault("INTERVAL", "1"), 1)), count = num(r.getOrDefault("COUNT", "0"), 0);
        LocalDate a = st.toLocalDate(), stop = LocalDate.now().plusYears(2);
        if (a.isBefore(LocalDate.of(1900, 1, 1))) throw new IllegalArgumentException("Wiederholung");
        ZonedDateTime until = r.containsKey("UNTIL") ? time(r.get("UNTIL"), st.getZone()) : null;
        if (until != null && r.get("UNTIL").length() == 8) until = until.plusDays(1).minusSeconds(1);
        Set<String> wd = set(r.get("BYDAY")), md = set(r.get("BYMONTHDAY")), mo = set(r.get("BYMONTH")), sp = set(r.get("BYSETPOS"));
        if (wd.isEmpty() && f.equals("WEEKLY")) wd.add(a.getDayOfWeek().name().substring(0, 2));
        if (wd.isEmpty() && md.isEmpty() && f.matches("MONTHLY|YEARLY")) md.add("" + a.getDayOfMonth());
        if (f.equals("YEARLY") && mo.isEmpty() && r.get("BYDAY") == null && r.get("BYMONTHDAY") == null) mo.add("" + a.getMonthValue());
        boolean inYear = f.equals("YEARLY") && mo.isEmpty();
        LocalDate week = a.with(DayOfWeek.MONDAY);
        List<ZonedDateTime> out = new ArrayList<>(); List<LocalDate> per = new ArrayList<>(); long cur = -1;
        // EN: start with the whole first period, BYSETPOS counts in it | DE: mit der ganzen ersten Periode beginnen, BYSETPOS zählt darin | FR: commencer par la première période entière, BYSETPOS y compte
        LocalDate d = f.equals("WEEKLY") ? week : f.equals("MONTHLY") ? a.withDayOfMonth(1) : f.equals("YEARLY") ? a.withDayOfYear(1) : a;
        for (; ; d = d.plusDays(1)) {
            long k = f.equals("DAILY") ? ChronoUnit.DAYS.between(a, d) : f.equals("WEEKLY") ? ChronoUnit.WEEKS.between(week, d) : f.equals("MONTHLY") ? (d.getYear() - a.getYear()) * 12L + d.getMonthValue() - a.getMonthValue() : d.getYear() - a.getYear();
            if (k != cur) {
                List<LocalDate> pick = new ArrayList<>();
                if (sp.isEmpty()) pick = per; else for (int i = 0; i < per.size(); i++) if (sp.contains("" + (i + 1)) || sp.contains("" + (i - per.size()))) pick.add(per.get(i));
                for (LocalDate x : pick) if (!x.isBefore(a)) {
                    ZonedDateTime t = x.atTime(st.toLocalTime()).atZone(st.getZone());
                    if (until != null && t.isAfter(until) || count > 0 && out.size() >= count) return out;
                    out.add(t);
                }
                per = new ArrayList<>(); cur = k;
                if (d.isAfter(stop)) return out;
            }
            if (k % n != 0 || !mo.isEmpty() && !mo.contains("" + d.getMonthValue())) continue;
            int m = d.getDayOfMonth(), len = d.lengthOfMonth(), pos = inYear ? d.getDayOfYear() : m, tot = inYear ? d.lengthOfYear() : len;
            if (!md.isEmpty() && !md.contains("" + m) && !md.contains("" + (m - len - 1))) continue;
            String w = d.getDayOfWeek().name().substring(0, 2);
            if (!wd.isEmpty() && !wd.contains(w) && !wd.contains(((pos - 1) / 7 + 1) + w) && !wd.contains((-((tot - pos) / 7) - 1) + w)) continue;
            per.add(d);
        }
    }
    private static Set<String> set(String s) { Set<String> r = new HashSet<>(); if (s != null) for (String x : s.split(",")) r.add(x.trim().replaceFirst("^\\+", "")); return r; }

    // ---------- EN: Writing | DE: Schreiben | FR: Écriture
    public static String stamp(long t, boolean day) { return day ? Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.BASIC_ISO_DATE).substring(0, 8) : DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC).format(Instant.ofEpochMilli(t)); }
    static String esc(String s) { return s.replace("\\", "\\\\").replace("\r", "").replace("\n", "\\n").replace(";", "\\;").replace(",", "\\,"); }
    /** EN: folds after 75 bytes. DE: bricht nach 75 Bytes um. FR: replie après 75 octets. */
    static void put(StringBuilder b, String l) {
        int n = 0;
        for (int i = 0; i < l.length(); ) {
            int c = l.codePointAt(i), w = c < 128 ? 1 : c < 2048 ? 2 : c < 65536 ? 3 : 4;
            if (n + w > 74) { b.append("\r\n "); n = 1; }
            if (c >= 32 || c == 9) { b.appendCodePoint(c); n += w; }
            i += Character.charCount(c);
        }
        b.append("\r\n");
    }
    static String who(String prop, JSONObject p) { String n = p.optString("name").replaceAll("[\"\\p{Cntrl}]", "").trim(); return prop + (n.isEmpty() ? "" : ";CN=\"" + n + "\"") + ":mailto:" + p.optString("mail"); }

    /** EN: UID of a note. DE: UID einer Notiz. FR: UID d'une note. */
    static String uid(JSONObject n) { String u = n.optJSONObject("m").optString("ical"); return u.isEmpty() ? n.optString("id") + "@notizen" : u; }

    private static String when(String prop, long t, boolean all, boolean zone) {
        ZoneId z = ZoneId.systemDefault();
        return all ? prop + ";VALUE=DATE:" + stamp(t, true) : zone ? prop + ";TZID=" + z.getId() + ":" + DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss").withZone(z).format(Instant.ofEpochMilli(t)) : prop + ":" + stamp(t, false);
    }

    /**
     * EN: Writes notes as a calendar file. method: "" (plain file), PUBLISH, REQUEST, CANCEL or REPLY; me = own address as {mail, name}.
     * DE: Schreibt Notizen als Kalenderdatei. method: "" (einfache Datei), PUBLISH, REQUEST, CANCEL oder REPLY; me = eigene Adresse als
     *     {mail, name}.
     * FR: Écrit des notes en fichier d'agenda. method : "" (simple fichier), PUBLISH, REQUEST, CANCEL ou REPLY ; me = propre adresse
     *     {mail, name}.
     */
    public static String write(List<JSONObject> notes, String method, String name, JSONObject me) {
        StringBuilder b = new StringBuilder("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Notizen//Notizen " + Core.VERSION + "//DE\r\nCALSCALE:GREGORIAN\r\n");
        if (!method.isEmpty()) put(b, "METHOD:" + method);
        if (!name.isEmpty()) put(b, "X-WR-CALNAME:" + esc(name));
        boolean tz = false;
        for (JSONObject n : notes) { JSONObject m = n.optJSONObject("m"); tz |= !m.optString("repeat").isEmpty() && !m.optBoolean("allday"); }
        if (tz) timezone(b);
        String now = stamp(System.currentTimeMillis(), false);
        for (JSONObject n : notes) {
            JSONObject m = n.optJSONObject("m"), c = n.optJSONObject("c");
            boolean all = m.optBoolean("allday"), z = !m.optString("repeat").isEmpty();
            long due = m.optLong("due"), end = m.optLong("end");
            String u = uid(n), rec = "", title = c.optString("title"), text = Core.text(n).replace("[Bild]", "").trim(), rep = m.optString("repeat");
            int i = u.indexOf(REC);
            // EN: a single date of a foreign series: name it in messages, keep it apart in files | DE: Einzeltermin einer fremden Serie: in Nachrichten benennen, in Dateien getrennt halten | FR: date isolée d'une série externe : nommée dans les messages, distincte dans les fichiers
            if (i > 0) { rec = u.substring(i + REC.length()); u = method.equals("REPLY") ? u.substring(0, i) : u.replace(REC, "-"); }
            if (title.isEmpty() && !text.isEmpty()) title = Core.cut(text.split("\n")[0], 80);
            b.append("BEGIN:VEVENT\r\n"); put(b, "UID:" + u); put(b, "DTSTAMP:" + now);
            if (!rec.isEmpty() && method.equals("REPLY") && !m.optBoolean("x")) put(b, (rec.length() == 8 ? "RECURRENCE-ID;VALUE=DATE:" : "RECURRENCE-ID:") + rec);
            put(b, "SEQUENCE:" + m.optInt("iseq")); put(b, "SUMMARY:" + esc(title));
            put(b, when("DTSTART", due, all, z)); if (end > due) put(b, when("DTEND", end, all, z));
            if (!m.optString("place").isEmpty()) put(b, "LOCATION:" + esc(m.optString("place")));
            if (method.equals("REPLY")) {
                put(b, who("ORGANIZER", m.optJSONObject("org"))); put(b, who("ATTENDEE;PARTSTAT=" + m.optString("stat"), me));
                b.append("END:VEVENT\r\n"); continue;
            }
            if (!text.isEmpty() && !text.equals(title)) put(b, "DESCRIPTION:" + esc(text));
            if (!rep.isEmpty()) {
                int dm = Instant.ofEpochMilli(due).atZone(ZoneId.systemDefault()).getDayOfMonth();
                put(b, "RRULE:FREQ=" + (rep.equals("day") ? "DAILY" : rep.equals("week") ? "WEEKLY" : rep.equals("month") ? "MONTHLY" : "YEARLY") + (m.optInt("every", 1) > 1 ? ";INTERVAL=" + m.optInt("every") : "")
                        + (rep.equals("month") && dm > 28 ? ";BYMONTHDAY=" + lastDays(dm) + ";BYSETPOS=-1" : "") + (m.optLong("until") > 0 ? ";UNTIL=" + stamp(m.optLong("until"), all) : ""));
            }
            for (String[] k : COLORS) if (k[0].equals(m.optString("color"))) { put(b, "COLOR:" + k[1]); break; }
            put(b, "STATUS:" + (method.equals("CANCEL") || m.optBoolean("cancelled") ? "CANCELLED" : "CONFIRMED"));
            JSONArray g = m.optJSONArray("guests");
            if (method.matches("REQUEST|CANCEL")) {
                put(b, who("ORGANIZER", me));
                for (int k = 0; g != null && k < g.length(); k++) { JSONObject p = g.optJSONObject(k); if (!p.optString("mail").isEmpty()) put(b, who("ATTENDEE;CUTYPE=INDIVIDUAL;ROLE=REQ-PARTICIPANT;PARTSTAT=" + (p.optString("stat").isEmpty() ? "NEEDS-ACTION" : p.optString("stat")) + ";RSVP=TRUE", p)); }
            }
            if (method.isEmpty() && !m.optBoolean("silent")) { long l = m.optInt("lead"); put(b, "BEGIN:VALARM"); put(b, "ACTION:DISPLAY"); put(b, "DESCRIPTION:" + esc(title)); put(b, "TRIGGER:" + (l > 0 ? "-" : "") + "PT" + Math.abs(l) + "M"); put(b, "END:VALARM"); }
            b.append("END:VEVENT\r\n");
        }
        return b.append("END:VCALENDAR\r\n").toString();
    }

    /** EN: daylight saving rules of this device. DE: Zeitumstellung dieses Geräts. FR: règles d'heure d'été de cet appareil. */
    private static void timezone(StringBuilder b) {
        ZoneId z = ZoneId.systemDefault(); ZoneRules r = z.getRules();
        put(b, "BEGIN:VTIMEZONE"); put(b, "TZID:" + z.getId());
        List<ZoneOffsetTransitionRule> l = r.getTransitionRules();
        for (ZoneOffsetTransitionRule t : l) {
            ZoneOffsetTransition x = t.createTransition(1996); boolean su = r.isDaylightSavings(x.getInstant()); int d = t.getDayOfMonthIndicator(); String w = t.getDayOfWeek() == null ? "" : t.getDayOfWeek().name().substring(0, 2);
            part(b, su, x.getDateTimeBefore(), x.getOffsetBefore(), x.getOffsetAfter(), "RRULE:FREQ=YEARLY;BYMONTH=" + t.getMonth().getValue() + (w.isEmpty() ? ";BYMONTHDAY=" + d : ";BYDAY=" + (d < 0 || d > 22 ? -1 : (d - 1) / 7 + 1) + w));
        }
        if (l.isEmpty()) { ZoneOffset o = r.getOffset(Instant.now()); part(b, false, LocalDateTime.of(1970, 1, 1, 0, 0), o, o, null); }
        put(b, "END:VTIMEZONE");
    }
    private static void part(StringBuilder b, boolean su, LocalDateTime t, ZoneOffset from, ZoneOffset to, String rule) {
        String n = su ? "DAYLIGHT" : "STANDARD";
        put(b, "BEGIN:" + n); put(b, "DTSTART:" + t.format(DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss"))); put(b, "TZOFFSETFROM:" + off(from)); put(b, "TZOFFSETTO:" + off(to));
        if (rule != null) put(b, rule);
        put(b, "END:" + n);
    }
    private static String off(ZoneOffset o) { int s = o.getTotalSeconds() / 60; return String.format(Locale.ROOT, "%s%02d%02d", s < 0 ? "-" : "+", Math.abs(s) / 60, Math.abs(s) % 60); }

    // ---------- EN: Store | DE: Speicher | FR: Stockage
    /** EN: living notes with this UID, also single dates of the series. DE: vorhandene Notizen mit dieser UID, auch Einzeltermine der Serie. FR: notes existantes avec cet UID, aussi les dates isolées. */
    public static List<JSONObject> find(Core c, String uid, boolean series) {
        List<JSONObject> r = new ArrayList<>();
        for (JSONObject n : c.notes.values()) if (!c.gone(n) && !Core.trashed(n) && n.optJSONObject("m").optLong("due") > 0) { String u = uid(n); if (u.equals(uid) || series && u.startsWith(uid + REC)) r.add(n); }
        return r;
    }

    /** EN: living entries of a calendar; null = all appointments. DE: Einträge eines Kalenders; null = alle Termine. FR: entrées d'un agenda ; null = tous les rendez-vous. */
    public static List<JSONObject> entries(Core c, String cal) {
        List<JSONObject> r = new ArrayList<>();
        for (JSONObject n : c.notes.values()) if (!c.gone(n) && !Core.trashed(n) && n.optJSONObject("m").optLong("due") > 0 && (cal == null || cal.equals(n.optJSONObject("m").optString("cal")))) r.add(n);
        r.sort(Comparator.comparingLong(n -> n.optJSONObject("m").optLong("due")));
        return r;
    }

    /**
     * EN: Calendar files never change title and text of a protected note.
     * DE: Kalenderdateien ändern Titel und Text einer geschützten Notiz nie.
     * FR: Les fichiers d'agenda ne modifient jamais le titre et le texte d'une note protégée.
     */
    static void outer(JSONObject n, JSONObject f) { if (Lock.locked(n.optJSONObject("c"))) for (String k : new String[]{"title", "text", "blocks"}) f.remove(k); }

    /**
     * EN: Imports a file. o: cal (name of the calendar, "" = own appointments), color, silent, lead, keepLead (reminders of the file), shared.
     *     Importing again changes or skips known entries.
     * DE: Liest eine Datei ein. o: cal (Name des Kalenders, "" = eigene Termine), color, silent, lead, keepLead (Erinnerungen der Datei),
     *     shared. Erneutes Einlesen ändert oder überspringt bekannte Einträge.
     * FR: Importe un fichier. o : cal (nom de l'agenda, "" = propres rendez-vous), color, silent, lead, keepLead (rappels du fichier), shared.
     *     Un nouvel import modifie ou ignore les entrées connues.
     */
    public static JSONObject load(Core c, String text, JSONObject o) throws JSONException {
        JSONObject f = parse(text);
        JSONArray ev = f.getJSONArray("events");
        String cal = Core.cut(o.optString("cal").trim(), 60);
        int neu = 0, upd = 0, same = 0;
        synchronized (c) {
            Map<String, JSONObject> byUid = new HashMap<>(); Set<String> known = new HashSet<>();
            for (JSONObject n : entries(c, null)) { byUid.put(uid(n), n); if (n.getJSONObject("m").optString("cal").equals(cal)) known.add(n.getJSONObject("m").optLong("due") + "|" + n.getJSONObject("c").optString("title")); }
            c.quiet(true);
            try {
                for (int i = 0; i < ev.length(); i++) {
                    JSONObject e = ev.getJSONObject(i);
                    e.remove("x"); e.remove("org"); e.remove("guests"); if (e.optString("text").isEmpty()) e.remove("text");
                    JSONObject cur = byUid.get(e.getString("ical"));
                    if (cur != null) {
                        JSONObject m = cur.getJSONObject("m");
                        if (cal.isEmpty() || !m.optString("cal").equals(cal)) { same++; continue; }
                        e.remove("color"); e.remove("lead");
                        String t = cur.getJSONObject("c").optString("title"), x = Core.text(cur);
                        outer(cur, e); if (!e.has("title")) t = "";
                        if (t.equals(e.optString("title")) && (!e.has("text") || x.equals(e.optString("text"))) && !Reminders.differs(m, e)) { same++; continue; }
                        c.edit(cur.getString("id"), e); upd++;
                        continue;
                    }
                    if (!known.add(e.getLong("due") + "|" + e.optString("title"))) { same++; continue; }
                    e.put("cal", cal);
                    if (!o.optString("color").isEmpty() || !e.has("color")) e.put("color", o.optString("color"));
                    if (!o.optBoolean("keepLead")) e.put("silent", o.optBoolean("silent")).put("lead", o.optInt("lead")); else if (!e.has("lead")) e.put("silent", true);
                    if (o.has("shared")) e.put("shared", o.getJSONArray("shared"));
                    byUid.put(e.getString("ical"), c.edit(null, e)); neu++;
                }
            } finally { c.quiet(false); }
        }
        return new JSONObject().put("added", neu).put("changed", upd).put("unchanged", same).put("bad", f.optInt("bad"));
    }

    /**
     * EN: Changes all entries of a calendar with the same fields, or deletes them for good (f == null). Returns their number.
     * DE: Ändert alle Einträge eines Kalenders gleich oder löscht sie endgültig (f == null). Liefert die Anzahl.
     * FR: Modifie toutes les entrées d'un agenda de la même façon ou les supprime (f == null). Renvoie leur nombre.
     */
    public static int all(Core c, String cal, JSONObject f) throws JSONException {
        if (cal.isEmpty()) throw new IllegalArgumentException("Kalender");
        synchronized (c) {
            List<JSONObject> l = entries(c, cal);
            c.quiet(true);
            try { for (JSONObject n : l) if (f == null) c.destroy(n.getString("id")); else c.edit(n.getString("id"), Merge.copy(f)); } finally { c.quiet(false); }
            return l.size();
        }
    }

    /**
     * EN: What is in the file? For the question before importing or answering.
     * DE: Was steht in der Datei? Für die Rückfrage vor dem Einlesen oder Antworten.
     * FR: Que contient le fichier ? Pour la question avant l'import ou la réponse.
     */
    public static JSONObject look(Core c, String text) throws JSONException {
        JSONObject f = parse(text);
        JSONArray ev = f.getJSONArray("events"), first = new JSONArray();
        int day = 0, alarm = 0; long a = Long.MAX_VALUE, z = 0;
        for (int i = 0; i < ev.length(); i++) {
            JSONObject e = ev.getJSONObject(i);
            if (e.optBoolean("allday")) day++; if (e.has("lead")) alarm++;
            a = Math.min(a, e.getLong("due")); z = Math.max(z, e.getLong("due"));
            if (i < 5) first.put(e);
        }
        f.put("events", first).put("count", ev.length()).put("alldays", day).put("alarms", alarm).put("from", a).put("to", z).put("text", text);
        if (ev.length() > 0) synchronized (c) {
            String u = ev.getJSONObject(0).getString("ical"); int i = u.indexOf(REC);
            List<JSONObject> l = find(c, i > 0 && ev.getJSONObject(0).optBoolean("x") ? u.substring(0, i) : u, true);
            if (!l.isEmpty()) f.put("known", c.flat(l.get(0), false));
        }
        return f;
    }

    /**
     * EN: Takes over a message: REQUEST with the own answer (stat), REPLY of a guest or CANCEL. Returns the reply to send for REQUEST.
     * DE: Übernimmt eine Nachricht: REQUEST mit der eigenen Antwort (stat), REPLY eines Gastes oder CANCEL. Liefert bei REQUEST die Antwort
     *     zum Verschicken.
     * FR: Reprend un message : REQUEST avec la propre réponse (stat), REPLY d'un invité ou CANCEL. Pour REQUEST, renvoie la réponse à envoyer.
     */
    public static JSONObject message(Core c, String text, String stat, JSONObject me) throws JSONException {
        JSONObject f = parse(text);
        JSONArray ev = f.getJSONArray("events");
        String method = f.getString("method");
        if (ev.length() == 0) throw new IllegalArgumentException("Kein Termin in der Datei");
        synchronized (c) {
            JSONObject e = ev.getJSONObject(0), org = e.optJSONObject("org");
            String full = e.getString("ical"); int i = full.indexOf(REC);
            String base = i > 0 && e.optBoolean("x") ? full.substring(0, i) : full;
            List<JSONObject> l = find(c, base, true);
            if (method.equals("REPLY")) {
                JSONObject g = e.optJSONArray("guests") == null ? null : e.getJSONArray("guests").getJSONObject(0);
                boolean hit = false;
                for (JSONObject n : l) {
                    JSONArray a = n.getJSONObject("m").optJSONArray("guests");
                    if (a == null || g == null || n.getJSONObject("m").has("org")) continue;
                    a = new JSONArray(a.toString());
                    for (int k = 0; k < a.length(); k++) if (a.getJSONObject(k).optString("mail").equalsIgnoreCase(g.optString("mail"))) { a.getJSONObject(k).put("stat", g.optString("stat")); hit = true; }
                    if (hit) c.edit(n.getString("id"), new JSONObject().put("guests", a));
                }
                if (!hit) throw new IllegalArgumentException("Zu dieser Antwort gibt es hier keinen Termin mit diesem Gast");
                return new JSONObject().put("id", l.get(0).getString("id"));
            }
            for (JSONObject n : l) {
                JSONObject o = n.getJSONObject("m").optJSONObject("org");
                if (o == null || org == null || !o.optString("mail").equalsIgnoreCase(org.optString("mail"))) throw new IllegalArgumentException("Diese Nachricht gehört zu einem Termin von jemand anderem");
                if (e.optInt("iseq") < n.getJSONObject("m").optInt("iseq")) throw new IllegalArgumentException("Es gibt schon eine neuere Fassung dieses Termins");
            }
            if (method.equals("CANCEL")) {
                if (l.isEmpty()) throw new IllegalArgumentException("Dieser Termin steht nicht in deinem Kalender");
                for (JSONObject n : l) c.edit(n.getString("id"), new JSONObject().put("cancelled", true).put("iseq", e.optInt("iseq")));
                return new JSONObject().put("id", l.get(0).getString("id"));
            }
            if (org == null || !stat.matches("ACCEPTED|TENTATIVE|DECLINED")) throw new IllegalArgumentException("Keine Einladung");
            JSONObject first = null;
            c.quiet(true);
            try {
                for (int k = 0; k < ev.length(); k++) {
                    JSONObject x = ev.getJSONObject(k), cur = null;
                    for (JSONObject n : l) if (uid(n).equals(x.getString("ical"))) cur = n;
                    boolean many = x.optBoolean("x");
                    x.remove("x"); x.remove("color"); x.put("stat", stat).put("me", me.optString("mail")).put("silent", stat.equals("DECLINED"));
                    if (cur == null) { if (!x.has("lead")) x.put("lead", x.optBoolean("allday") ? 360 : 30); if (many) x.put("cal", e.optString("title")); if (x.optString("title").isEmpty()) x.put("title", org.optString("name")); }
                    else { x.remove("lead"); if (x.optString("text").isEmpty()) x.remove("text"); }
                    if (cur != null) outer(cur, x);
                    JSONObject n = c.edit(cur == null ? null : cur.getString("id"), x);
                    if (first == null) first = Merge.copy(n).put("m", Merge.copy(n.getJSONObject("m")).put("x", many));
                }
            } finally { c.quiet(false); }
            return new JSONObject().put("id", first.getString("id")).put("mail", org.optString("mail")).put("ics", write(Collections.singletonList(first), "REPLY", "", me));
        }
    }

    /**
     * EN: Prepares an invitation (REQUEST), a cancellation (CANCEL) or, without mail addresses, a plain appointment (PUBLISH).
     * DE: Bereitet eine Einladung (REQUEST), eine Absage (CANCEL) oder ohne E-Mail-Adressen einen einfachen Termin (PUBLISH) vor.
     * FR: Prépare une invitation (REQUEST), une annulation (CANCEL) ou, sans adresses, un simple rendez-vous (PUBLISH).
     */
    public static JSONObject invite(Core c, String id, JSONArray guests, JSONObject me, boolean cancel) throws JSONException {
        synchronized (c) {
            JSONObject n = c.notes.get(id);
            if (c.gone(n) || n.getJSONObject("m").optLong("due") == 0) throw new IllegalArgumentException("Kein Termin in der Datei");
            JSONObject m = n.getJSONObject("m"), f = new JSONObject();
            if (m.has("org")) throw new IllegalArgumentException("Nur wer eingeladen hat, kann weitere Gäste einladen");
            JSONArray g = Reminders.people(guests == null ? m.optJSONArray("guests") : guests), old = m.optJSONArray("guests"), mails = new JSONArray();
            for (int i = 0; i < g.length(); i++) {
                JSONObject p = g.getJSONObject(i); mails.put(p.getString("mail"));
                for (int k = 0; old != null && k < old.length(); k++) if (old.getJSONObject(k).optString("mail").equalsIgnoreCase(p.optString("mail"))) p.put("stat", old.getJSONObject(k).optString("stat"));
            }
            String sig = Merge.hex(Merge.sha(n.getJSONObject("c").optString("title") + "|" + m.optLong("due") + "|" + m.optLong("end") + "|" + m.optString("place") + "|" + m.optString("repeat") + m.optInt("every") + "|" + m.optLong("until"))).substring(0, 12);
            // EN: a changed appointment gets a higher number and new answers | DE: ein geänderter Termin bekommt eine höhere Nummer und neue Antworten | FR: un rendez-vous modifié reçoit un numéro supérieur et de nouvelles réponses
            boolean moved = !m.optString("isig").isEmpty() && !m.optString("isig").equals(sig);
            if (moved && !cancel) for (int i = 0; i < g.length(); i++) g.getJSONObject(i).put("stat", "");
            f.put("guests", g).put("isig", sig).put("iseq", m.optInt("iseq") + (moved || cancel ? 1 : 0)); if (cancel) f.put("cancelled", true); else f.put("cancelled", false);
            n = c.edit(id, f);
            String method = mails.length() == 0 ? "PUBLISH" : cancel ? "CANCEL" : "REQUEST";
            return new JSONObject().put("ics", write(Collections.singletonList(n), method, "", me)).put("mails", mails).put("method", method).put("note", c.flat(n, true));
        }
    }
}
