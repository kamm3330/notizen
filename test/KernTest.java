import de.notizen.*;
import org.json.*;
import java.io.*;
import java.util.*;

/*
 * EN: Core tests: sync, conflicts, permissions, backup, appointments, administration, random changes.
 * DE: Kerntests: Abgleich, Konflikte, Rechte, Sicherung, Termine, Verwaltung, zufällige Änderungen.
 * FR: Tests du noyau : synchronisation, conflits, droits, sauvegarde, rendez-vous, administration, modifications aléatoires.
 */
public class KernTest {
    static int ok, bad;
    static void t(String n, boolean b) { if (b) ok++; else { bad++; System.out.println("FEHLER: " + n); } }
    static class G { Core c; Sync s; Http h; Api a; File d; String host = "127.0.0.1";
        G(File base, String n, int port) throws Exception { d = new File(base, n); c = new Core(d, n); s = new Sync(c); a = new Api(c, s, p -> null); h = new Http(port, a); s.port = h.port(); }
        JSONObject ed(String id, Object... kv) throws Exception { JSONObject o = new JSONObject(); for (int i = 0; i < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]); return c.flat(c.edit(id, o), true); }
        JSONObject get(String id) throws Exception { JSONObject n = c.notes.get(id); return c.gone(n) ? null : c.flat(n, true); }
    }
    static void pair(G host, G j, boolean own) throws Exception {
        String code = host.s.openPairing(own ? "own" : "other").getString("code"); j.s.join("127.0.0.1", host.h.port(), code); Thread.sleep(300);
        for (JSONObject p : host.s.peers()) host.c.obj("peers").getJSONObject(p.getString("dev")).put("host", "127.0.0.1");
    }
    static void sync(G a, G b) { t("Abgleich " + a.c.state.optString("name") + "-" + b.c.state.optString("name"), a.s.syncWith(b.c.dev())); }
    static JSONArray arr(String... s) { return new JSONArray(Arrays.asList(s)); }

    public static void main(String[] x) { try { lauf(x); } catch (Throwable e) { e.printStackTrace(); System.exit(2); } }
    static void lauf(String[] x) throws Exception {
        File base = new File(x[0]); int P = 48100 + (x.length > 1 ? x[1].length() * 400 : 0);
        G handy = new G(base, "handy", P), pc = new G(base, "pc", P + 100), anna = new G(base, "anna", P + 200);
        handy.c.state.put("uname", "Peter").put("unameT", 1); anna.c.state.put("uname", "Anna").put("unameT", 1);
        for (G g : new G[]{handy, pc, anna}) g.c.onChange = () -> { };

        if (x.length > 1) { if (x[1].equals("zufall")) zufall(base); else if (x[1].equals("kalender")) kalender(base); else if (x[1].equals("schloss")) schutz(base); else verwaltung(base); System.out.println(x[1] + ": " + ok + " ok, " + bad + " Fehler"); System.exit(bad == 0 ? 0 : 1); }
        // EN: Wrong code, foreign access
        // DE: Falscher Code, fremder Zugriff
        // FR: Mauvais code, accès étranger
        pc.s.openPairing("own");
        try { handy.s.join("127.0.0.1", pc.h.port(), "00000000"); t("falscher Code abgewiesen", false); } catch (Exception e) { t("falscher Code: " + e.getMessage(), e.getMessage().contains("stimmt nicht")); }
        for (int i = 0; i < 4; i++) try { handy.s.join("127.0.0.1", pc.h.port(), "0000000" + i); } catch (Exception e) { }
        try { handy.s.join("127.0.0.1", pc.h.port(), "00000000"); } catch (Exception e) { }
        t("nach 5 Fehlversuchen zu", !pc.s.pairOpen());

        String id = handy.ed(null, "title", "Einkauf", "text", "[ ] Milch\n[ ] Brot\nEnde").getString("id");
        // EN: the PC takes over the identity of the phone
        // DE: der PC übernimmt die Identität vom Handy
        // FR: le PC reprend l'identité du téléphone
        pair(handy, pc, true);
        t("gleicher Benutzer", pc.c.uid().equals(handy.c.uid()) && pc.c.state.optString("uname").equals("Peter"));
        sync(handy, pc);
        t("Notiz am PC", pc.get(id) != null && pc.get(id).getString("title").equals("Einkauf"));
        pc.ed(id, "pinned", true, "color", "gelb"); sync(pc, handy);
        t("Farbe+angepinnt am Handy", handy.get(id).getBoolean("pinned") && handy.get(id).getString("color").equals("gelb"));

        // EN: Only one changes
        // DE: Nur einer ändert
        // FR: Un seul modifie
        pc.ed(id, "text", "[x] Milch\n[ ] Brot\nEnde"); sync(handy, pc);
        t("einfache Aenderung", handy.get(id).getString("text").equals("[x] Milch\n[ ] Brot\nEnde") && !handy.get(id).getBoolean("conflict"));

        // EN: Anna: another user at the PC
        // DE: Anna: anderer Benutzer am PC
        // FR: Anna : autre utilisateur du PC
        pair(pc, anna, false);
        sync(pc, anna); sync(pc, handy);
        t("Anna sieht nichts Ungeteiltes", anna.c.list("all", null, null, 0, false).length() == 0);
        t("Handy kennt Anna ueber den PC", handy.c.contacts().length() == 1 && handy.c.contacts().getJSONObject(0).getString("name").equals("Anna"));
        handy.ed(id, "shared", arr(anna.c.uid())); sync(handy, pc); sync(pc, anna);
        t("geteilt kommt an", anna.get(id) != null && anna.get(id).getString("ownerName").equals("Peter"));
        t("Persoenliches bleibt privat", !anna.get(id).getBoolean("pinned"));
        anna.ed(id, "text", "[x] Milch\n[ ] Brot\n[ ] Eier\nEnde"); sync(anna, pc); sync(handy, pc);
        t("Annas Aenderung am Handy", handy.get(id).getString("text").contains("Eier") && handy.get(id).getString("byName").equals("Anna"));

        // EN: Both change the same note
        // DE: Beide ändern dieselbe Notiz
        // FR: Les deux modifient la même note
        handy.ed(id, "text", "[x] Milch\n[ ] Vollkornbrot\n[ ] Eier\nEnde");
        Thread.sleep(5);
        anna.ed(id, "text", "[x] Milch\n[ ] Toastbrot\n[ ] Eier\nEnde");
        sync(handy, pc); sync(anna, pc); sync(handy, pc);
        JSONObject k = handy.get(id);
        t("beide Fassungen drin: " + k.getString("text"), k.getString("text").equals("[x] Milch\n[ ] Vollkornbrot\n[ ] Toastbrot\n[ ] Eier\nEnde") && k.getBoolean("conflict"));
        t("Herkunft", k.getJSONArray("blocks").getJSONObject(1).getJSONObject("v").getString("u").equals(handy.c.uid()) && k.getJSONArray("blocks").getJSONObject(2).getJSONObject("v").getString("u").equals(anna.c.uid()));
        t("alle gleich", anna.get(id).getString("text").equals(k.getString("text")) && pc.get(id).getString("text").equals(k.getString("text")));

        // EN: Writing while a foreign change arrives (outdated base)
        // DE: Schreiben, während eine fremde Änderung eintrifft (veraltete Grundlage)
        // FR: Écrire pendant qu'arrive une autre modification (base périmée)
        JSONObject n = pc.ed(null, "title", "Live", "text", "eins\nzwei");
        String l = n.getString("id"); JSONObject basis = n.getJSONObject("base");
        sync(pc, handy); handy.ed(l, "text", "eins\nzwei\ndrei"); sync(handy, pc);
        pc.ed(l, "text", "null\neins\nzwei", "base", basis); sync(pc, handy);
        t("nichts verloren", handy.get(l).getString("text").equals("null\neins\nzwei\ndrei"));

        // EN: Pictures
        // DE: Bilder
        // FR: Images
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(300, 200, 1), "png", bo);
        String img = handy.c.putImage(bo.toByteArray());
        handy.ed(id, "blocks", new JSONArray().put(new JSONObject().put("t", "img").put("img", img)), "text", "x"); 
        handy.ed(id, "blocks", new JSONArray().put(new JSONObject().put("t", "img").put("img", img)));
        sync(handy, pc); sync(pc, anna);
        t("Bild bei Anna", anna.c.image(img).exists());

        // EN: Permissions: Anna cannot delete, only remove herself
        // DE: Rechte: Anna kann nicht löschen; Austragen nur sich selbst
        // FR: Droits : Anna ne peut pas supprimer, seulement se retirer
        anna.ed(id, "trashed", true);
        t("bei Anna weg", anna.get(id) == null);
        sync(anna, pc); sync(pc, handy);
        t("bei mir noch da, Anna ausgetragen", handy.get(id) != null && handy.get(id).getJSONArray("shared").length() == 0);
        handy.ed(id, "shared", arr(anna.c.uid())); sync(handy, pc); sync(pc, anna);
        t("wieder geteilt", anna.get(id) != null);
        handy.ed(id, "shared", new JSONArray()); sync(handy, pc); sync(pc, anna);
        t("Freigabe beendet", anna.get(id) == null && !anna.c.notes.get(id).has("c"));
        { String e = TestZugang.gleich(pc.s, anna.s, pc.c, anna.c); t("danach Ruhe " + e, e.isEmpty()); }

        // EN: Anna shares with me -> on all my devices
        // DE: Anna teilt mit mir -> auf allen meinen Geräten
        // FR: Anna partage avec moi -> sur tous mes appareils
        String an = anna.ed(null, "title", "Von Anna", "text", "Hallo", "shared", arr(pc.c.uid())).getString("id");
        String ge = anna.ed(null, "title", "Geheim", "text", "privat").getString("id");
        sync(anna, pc); sync(pc, handy);
        t("Annas Notiz am Handy", handy.get(an) != null && handy.get(an).getString("byName").equals("Anna"));
        t("Annas Geheimes nicht", !pc.c.notes.containsKey(ge));

        // EN: Bin and continued writing
        // DE: Papierkorb und Weiterschreiben
        // FR: Corbeille et poursuite de l'écriture
        String w = pc.ed(null, "title", "Weg", "text", "a").getString("id"); sync(pc, handy);
        pc.ed(w, "trashed", true); Thread.sleep(5); handy.ed(w, "text", "a\nb"); sync(pc, handy);
        t("Weitergeschriebenes gewinnt gegen Papierkorb", !pc.get(w).getBoolean("trashed") && !handy.get(w).getBoolean("trashed"));
        pc.c.destroy(w); sync(pc, handy);
        t("endgueltig geloescht", handy.get(w) == null && !handy.c.notes.get(w).has("c"));

        // EN: Backup
        // DE: Sicherung
        // FR: Sauvegarde
        ByteArrayOutputStream z = new ByteArrayOutputStream(); pc.c.backup(z);
        pc.ed(l, "text", "kaputt"); pc.c.destroy(an); sync(pc, handy);
        JSONObject r = pc.c.restore(new ByteArrayInputStream(z.toByteArray()), false);
        t("nur fehlende: " + r, pc.get(l).getString("text").equals("kaputt"));
        r = pc.c.restore(new ByteArrayInputStream(z.toByteArray()), true); sync(pc, handy);
        t("ganzer Stand: " + r, handy.get(l).getString("text").equals("null\neins\nzwei\ndrei"));
        G neu = new G(base, "neu", P + 300); neu.c.onChange = () -> { };
        r = neu.c.restore(new ByteArrayInputStream(z.toByteArray()), false);
        t("neuer Rechner: " + r, neu.get(l) != null && neu.get(id) != null && neu.c.image(img).exists());
        try { neu.c.restore(new ByteArrayInputStream("quatsch".getBytes()), false); t("Unsinn abgewiesen", false); } catch (IllegalArgumentException e) { t("", true); }

        // EN: Restart
        // DE: Neustart
        // FR: Redémarrage
        Core c2 = new Core(handy.d, "x"); t("Neustart", c2.notes.size() == handy.c.notes.size() && c2.uid().equals(handy.c.uid()));

        // EN: Appointments
        // DE: Termine
        // FR: Rendez-vous
        long jetzt = System.currentTimeMillis();
        String te = pc.ed(null, "title", "Zahnarzt", "due", jetzt + 3600000, "lead", 90).getString("id"); sync(pc, handy);
        t("Termin am Handy", handy.get(te).getLong("due") == jetzt + 3600000 && handy.get(te).getInt("lead") == 90);
        t("klingelt auf beiden einmal", Reminders.take(pc.c, jetzt).size() == 1 && Reminders.take(handy.c, jetzt).size() == 1 && Reminders.take(pc.c, jetzt).isEmpty() && Reminders.ringing(handy.c, te));
        Reminders.snooze(handy.c, te, 10);
        t("verschoben", Math.abs(Reminders.nextAlarm(handy.c) - jetzt - 600000) < 5000 && !Reminders.ringing(handy.c, te) && Reminders.take(handy.c, jetzt + 700000).size() == 1);
        Reminders.done(pc.c, te); sync(pc, handy);
        t("erledigt ueberall", handy.get(te).getBoolean("dueDone") && !Reminders.ringing(handy.c, te) && Reminders.nextAlarm(handy.c) == 0);
        Calendar k31 = new GregorianCalendar(2026, 0, 31, 8, 0);
        String wd = pc.ed(null, "title", "Miete", "due", k31.getTimeInMillis(), "repeat", "month").getString("id"); Reminders.done(pc.c, wd);
        Calendar nx = Calendar.getInstance(); nx.setTimeInMillis(pc.get(wd).getLong("due"));
        t("monatlich weiter, Uhrzeit bleibt: " + nx.getTime(), nx.getTimeInMillis() > jetzt && nx.get(Calendar.HOUR_OF_DAY) == 8 && nx.get(Calendar.DAY_OF_MONTH) == nx.getActualMaximum(Calendar.DAY_OF_MONTH) || nx.get(Calendar.DAY_OF_MONTH) == 31);
        t("Liste Termine", pc.c.list("due", null, null, 0, false).getJSONObject(0).getString("id").equals(wd) && pc.c.list("due", null, null, 0, false).length() == 2);
        pc.ed(wd, "due", 0); t("Termin entfernt", pc.get(wd).getLong("due") == 0 && pc.c.list("due", null, null, 0, false).length() == 1);
        String alt2 = pc.ed(null, "title", "uralt", "due", jetzt - 20L * 86400000).getString("id"); t("lange verpasst bleibt still", Reminders.take(pc.c, jetzt).isEmpty());

        // EN: Removing a pairing
        // DE: Kopplung aufheben
        // FR: Supprimer une association
        pc.s.removePeer(anna.c.dev()); Thread.sleep(500);
        t("entkoppelt auf beiden Seiten", anna.c.obj("peers").length() == 0 && pc.c.contacts().length() == 0);
        sync(pc, handy); t("Handy kennt Anna nicht mehr", handy.c.contacts().length() == 0);

        System.out.println("ablauf: " + ok + " ok, " + bad + " Fehler");
        System.exit(bad == 0 ? 0 : 1);
    }

    static void pairFor(G host, G j, String u) throws Exception {
        String code = host.s.openPairing(u).getString("code"); j.s.join("127.0.0.1", host.h.port(), code); Thread.sleep(300);
        for (JSONObject p : host.s.peers()) host.c.obj("peers").getJSONObject(p.getString("dev")).put("host", "127.0.0.1");
    }

    // EN: Linux as administrator: user Anna with two devices, Ben with one, plus my own phone
    // DE: Linux als Verwaltung: Benutzer Anna mit zwei Geräten, Ben mit einem, dazu mein eigenes Handy
    // FR: Linux comme administrateur : Anna avec deux appareils, Ben avec un, plus mon téléphone
    static void verwaltung(File base) throws Exception {
        G pc = new G(base, "vpc", 47900), ich = new G(base, "vich", 47930), a1 = new G(base, "va1", 47960), a2 = new G(base, "va2", 47990), ben = new G(base, "vben", 48020);
        for (G g : new G[]{pc, ich, a1, a2, ben}) g.c.onChange = () -> { };
        pc.c.state.put("uname", "Peter").put("unameT", 1);
        String anna = pc.c.addUser("Anna"), b = pc.c.addUser("Ben");
        String alt = a1.ed(null, "title", "Annas alte Notiz", "text", "privat").getString("id");
        pairFor(pc, ich, "own"); pairFor(pc, a1, anna); pairFor(pc, a2, anna); pairFor(pc, ben, b);
        t("Name kommt vom PC", a1.c.state.optString("uname").equals("Anna") && a1.c.uid().equals(anna) && a2.c.uid().equals(anna));
        sync(a1, pc); sync(a2, pc); sync(ich, pc); sync(ben, pc);
        t("Annas Geraete gleichen ueber den PC ab", a2.get(alt) != null);
        t("am PC nicht sichtbar", pc.get(alt) == null && pc.c.list("all", null, null, 0, true).length() == 0);
        t("nicht auf meinem Handy, nicht bei Ben", !ich.c.notes.containsKey(alt) && !ben.c.notes.containsKey(alt));
        a1.ed(alt, "pinned", true, "text", "privat 2"); sync(a1, pc); sync(a2, pc);
        t("Persoenliches zwischen Annas Geraeten", a2.get(alt).getBoolean("pinned") && a2.get(alt).getString("text").equals("privat 2"));
        t("Kontakte ueberall", a1.c.contacts().length() == 2 && ben.c.contacts().length() == 2 && ich.c.contacts().length() == 2);
        a1.ed(alt, "shared", arr(b)); sync(a1, pc); sync(ben, pc);
        t("Anna teilt mit Ben ueber den PC, ich sehe nichts", ben.get(alt) != null && pc.get(alt) == null);
        ben.ed(alt, "text", "privat 2\nBen war da"); sync(ben, pc); sync(a2, pc);
        t("Ben aendert, Anna sieht es", a2.get(alt).getString("byName").equals("Ben") && !ben.get(alt).getBoolean("pinned"));
        a2.ed(alt, "shared", arr(b, pc.c.uid())); sync(a2, pc); sync(ich, pc);
        t("mit mir geteilt", pc.get(alt) != null && ich.get(alt) != null && !pc.get(alt).getBoolean("pinned"));
        ich.ed(alt, "archived", true); ich.ed(alt, "trashed", true); sync(ich, pc); sync(a1, pc);
        t("ich trage mich aus, Anna behaelt", pc.get(alt) == null && ich.get(alt) == null && a1.get(alt) != null && a1.get(alt).getJSONArray("shared").length() == 1);
        a1.ed(alt, "color", "rot"); sync(a1, pc); sync(a2, pc);
        t("danach weiter abgeglichen", a2.get(alt).getString("color").equals("rot"));
        ByteArrayOutputStream z = new ByteArrayOutputStream(); pc.c.backup(z);
        a1.c.destroy(alt); sync(a1, pc); sync(a2, pc); sync(ben, pc);
        t("Anna loescht ueberall", a2.get(alt) == null && ben.get(alt) == null && !pc.c.notes.get(alt).has("c"));
        pc.c.restore(new ByteArrayInputStream(z.toByteArray()), false); sync(a1, pc); sync(a2, pc);
        t("aus Sicherung zurueck, weiter nur bei Anna", a1.get(alt) != null && a2.get(alt) != null && pc.get(alt) == null);
        pc.c.renameUser(anna, "Anna K."); sync(a1, pc); sync(ben, pc);
        boolean kn = false; for (int i = 0; i < 2; i++) kn |= ben.c.contacts().getJSONObject(i).getString("name").equals("Anna K.");
        t("Umbenennen kommt an", a1.c.state.optString("uname").equals("Anna K.") && kn);
        String pr = a1.ed(null, "text", "ganz privat").getString("id"); sync(a1, pc);
        t("private Notiz liegt am PC", pc.c.notes.get(pr).has("c"));
        pc.s.removeUser(anna); Thread.sleep(500);
        t("Benutzer entfernt", pc.c.contacts().length() == 1 && !pc.c.notes.get(pr).has("c") && pc.c.notes.get(alt).has("c") && a1.get(pr) != null && a1.get(alt) != null && a1.c.obj("peers").length() == 0);
        // EN: Random changes via the managing computer
        // DE: Zufall über den verwaltenden Rechner
        // FR: Modifications aléatoires via l'ordinateur gestionnaire
    }

    // EN: 4 own devices change at random and sync in random order; in the end all must be equal.
    // DE: 4 eigene Geräte ändern wild und gleichen in zufälliger Reihenfolge ab; am Ende müssen alle gleich sein.
    // FR: 4 appareils modifient au hasard et se synchronisent dans un ordre aléatoire ; à la fin tous doivent être égaux.
    static void zufall(File base) throws Exception {
        for (int lauf = 0; lauf < 40; lauf++) {
            Random r = new Random(lauf);
            Core[] c = new Core[4]; Sync[] s = new Sync[4];
            for (int i = 0; i < 4; i++) { c[i] = new Core(new File(base, "z" + lauf + "_" + i), "g" + i); c[i].state.put("uid", "u12345678"); s[i] = new Sync(c[i]); c[i].onChange = () -> { }; }
            int wort = 0; Set<String> da = new HashSet<>();
            for (int k = 0; k < 60; k++) {
                int i = r.nextInt(4);
                List<String> ids = new ArrayList<>(c[i].notes.keySet()); Collections.sort(ids);
                int was = r.nextInt(10);
                if (ids.isEmpty() || was == 0) c[i].edit(null, new JSONObject().put("title", "T" + k).put("text", "a\nb\nc"));
                // EN: only add lines: every word must still exist in the end
                // DE: nur Zeilen hinzufügen: jedes Wort muss am Ende noch da sein
                // FR: seulement ajouter des lignes : chaque mot doit encore exister à la fin
                else if (was < 5) {
                    String id = ids.get(r.nextInt(ids.size()));
                    List<String> z = new ArrayList<>(Arrays.asList(c[i].flat(c[i].notes.get(id), true).getString("text").split("\n")));
                    String neu = "wort" + wort++; da.add(id + " " + neu); z.add(r.nextInt(z.size() + 1), neu);
                    c[i].edit(id, new JSONObject().put("text", String.join("\n", z)));
                } else if (was == 5) c[i].edit(ids.get(r.nextInt(ids.size())), new JSONObject().put("color", "f" + k));
                else tausch(s, c, i, (i + 1 + r.nextInt(3)) % 4);
            }
            for (int n = 0; n < 3; n++) for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) if (i != j) tausch(s, c, i, j);
            for (int i = 1; i < 4; i++) t("Zufall " + lauf + " Geraet " + i, alles(c[0]).equals(alles(c[i])));
            for (String d : da) { String[] q = d.split(" "); t("Wort " + d + " Lauf " + lauf, Arrays.asList(c[2].flat(c[2].notes.get(q[0]), true).getString("text").split("\n")).contains(q[1])); }
        }
    }
    static String alles(Core c) throws Exception { StringBuilder b = new StringBuilder(); for (String i : new TreeSet<>(c.notes.keySet())) for (String p : Merge.PARTS) b.append(i).append(p).append(Merge.hash(c.notes.get(i).optJSONObject(p))); return b.toString(); }
    static void tausch(Sync[] s, Core[] c, int i, int j) throws Exception { TestZugang.tausch(s[i], s[j], c[i], c[j]); }

    // EN: Calendar: files, repetitions, invitations | DE: Kalender: Dateien, Wiederholungen, Einladungen | FR: Agenda : fichiers, répétitions, invitations
    static long at(int y, int m, int d, int h) { return new GregorianCalendar(y, m - 1, d, h, 0).getTimeInMillis(); }
    static String ics(String... ev) { StringBuilder b = new StringBuilder("BEGIN:VCALENDAR\nVERSION:2.0\n"); for (String e : ev) b.append(e.startsWith("METHOD") ? e + "\n" : "BEGIN:VEVENT\n" + e + "\nEND:VEVENT\n"); return b + "END:VCALENDAR\n"; }
    static JSONArray ev(String s) throws Exception { return Ics.parse(s).getJSONArray("events"); }
    static JSONObject me(String m) throws Exception { return new JSONObject().put("mail", m).put("name", "Name, \"X\""); }
    static void kalender(File base) throws Exception {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"));
        G a = new G(base, "a", 51300), b = new G(base, "b", 51400); a.c.onChange = b.c.onChange = () -> { }; int Y = Calendar.getInstance().get(Calendar.YEAR) + 1;
        JSONObject e = ev(ics("UID:1\nDTSTART;VALUE=DATE:20270105\nDTEND;VALUE=DATE:20270106\nSUMMARY:Restmüll\\, gelbe To\n nne\nDESCRIPTION:Zeile 1\\nZeile 2\nCOLOR:yellow\nBEGIN:VALARM\nTRIGGER:-PT6H\nEND:VALARM")).getJSONObject(0);
        t("ganztaegig " + e, e.getLong("due") == at(2027, 1, 5, 0) && e.getBoolean("allday") && e.getLong("end") == 0 && e.getString("title").equals("Restmüll, gelbe Tonne") && e.getString("text").equals("Zeile 1\nZeile 2") && e.getString("color").equals("gelb") && e.getInt("lead") == 360);
        e = ev(ics("DTSTART;TZID=\"W. Europe Standard Time\":20270701T140000\nDURATION:PT1H30M\nSUMMARY:x")).getJSONObject(0); t("Windows-Zone, Dauer", e.getLong("due") == at(2027, 7, 1, 14) && e.getLong("end") - e.getLong("due") == 5400000);
        t("UTC und fremde Zone", ev(ics("DTSTART:20270701T120000Z")).getJSONObject(0).getLong("due") == at(2027, 7, 1, 14) && ev(ics("DTSTART;TZID=America/New_York:20270701T080000")).getJSONObject(0).getLong("due") == at(2027, 7, 1, 14));
        t("Umlaute in Windows-1252", Ics.decode("Müll".getBytes("windows-1252")).equals("Müll") && Ics.decode("\ufeffMüll".getBytes("UTF-8")).equals("Müll"));
        try { Ics.parse("<html>"); t("keine Kalenderdatei", false); } catch (IllegalArgumentException x) { t("keine Kalenderdatei", true); }
        t("kaputter Eintrag gezaehlt", Ics.parse(ics("SUMMARY:x", "DTSTART:20270101T100000Z")).getInt("bad") == 1);
        // EN: Repetitions | DE: Wiederholungen | FR: Répétitions
        e = ev(ics("DTSTART;TZID=Europe/Berlin:" + Y + "0104T090000\nRRULE:FREQ=WEEKLY;INTERVAL=2;COUNT=3")).getJSONObject(0); t("alle 2 Wochen, 3-mal", e.getString("repeat").equals("week") && e.getInt("every") == 2 && e.getLong("until") == at(Y, 2, 1, 9));
        JSONArray l = ev(ics("DTSTART;TZID=Europe/Berlin:" + Y + "0301T090000\nRRULE:FREQ=MONTHLY;BYDAY=-1FR;COUNT=4")); t("letzter Freitag " + l.length(), l.length() == 4 && l.getJSONObject(3).getBoolean("x"));
        for (int i = 0; i < l.length(); i++) { Calendar k = Calendar.getInstance(); k.setTimeInMillis(l.getJSONObject(i).getLong("due")); int d = k.get(Calendar.DAY_OF_MONTH); t("Freitag " + k.getTime(), k.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY && d + 7 > k.getActualMaximum(Calendar.DAY_OF_MONTH) && k.get(Calendar.HOUR_OF_DAY) == 9); }
        l = ev(ics("DTSTART;VALUE=DATE:20270104\nRRULE:FREQ=WEEKLY;UNTIL=20270125\nEXDATE;VALUE=DATE:20270111")); t("Ausnahme fehlt " + l.length(), l.length() == 3 && l.getJSONObject(1).getLong("due") == at(2027, 1, 18, 0));
        l = ev(ics("UID:s\nDTSTART:20270104T080000Z\nRRULE:FREQ=DAILY;COUNT=3", "UID:s\nRECURRENCE-ID:20270105T080000Z\nDTSTART:20270105T100000Z")); t("verschobener Einzeltermin", l.length() == 3);
        l = ev(ics("DTSTART:20270131T080000Z\nRRULE:FREQ=MONTHLY;COUNT=3")); t("31. ueberspringt kurze Monate", l.length() == 3 && l.getJSONObject(1).getLong("due") == at(2027, 3, 31, 9));
        // EN: Import, again, change, sync | DE: Einlesen, noch einmal, ändern, abgleichen | FR: Importer, encore, modifier, synchroniser
        StringBuilder sb = new StringBuilder(); String[] tonnen = new String[400]; for (int i = 0; i < 400; i++) tonnen[i] = "UID:m" + i + "\nDTSTART;VALUE=DATE:" + Ics.stamp(at(Y, 1, 1 + i, 0), true) + "\nSUMMARY:Tonne " + i % 4;
        long t0 = System.currentTimeMillis(); JSONObject r = Ics.load(a.c, ics(tonnen), new JSONObject().put("cal", "Müll").put("color", "braun").put("lead", 360)); System.out.println("400 eingelesen in " + (System.currentTimeMillis() - t0) + " ms");
        t("eingelesen " + r, r.getInt("added") == 400); t("nicht zwischen den Notizen", a.c.list("notes", null, null, 0, false).length() == 0 && a.c.list("due", null, null, 0, false).length() == 400);
        t("noch einmal: nichts neu", Ics.load(a.c, ics(tonnen), new JSONObject().put("cal", "Müll")).getInt("unchanged") == 400);
        tonnen[0] = tonnen[0].replace("Tonne 0", "Papier"); r = Ics.load(a.c, ics(tonnen), new JSONObject().put("cal", "Müll")); t("eine geaendert " + r, r.getInt("changed") == 1 && r.getInt("added") == 0);
        t("Farbe blieb", a.c.list("due", "Papier", null, 0, false).getJSONObject(0).getString("color").equals("braun"));
        pair(a, b, true); sync(a, b); t("auf dem zweiten Geraet", b.c.list("due", null, null, 0, false).length() == 400 && b.c.list("due", null, null, 0, false).getJSONObject(0).getString("cal").equals("Müll"));
        t("Wecker am Vorabend", Reminders.nextAlarm(b.c) == at(Y, 1, 1, 0) - 6 * 3600000L);
        t("umbenannt", Ics.all(a.c, "Müll", new JSONObject().put("cal", "Abfuhr").put("silent", true)) == 400 && Ics.entries(a.c, "Abfuhr").size() == 400 && Reminders.nextAlarm(a.c) == 0);
        t("entfernt", Ics.all(a.c, "Abfuhr", null) == 400 && a.c.list("due", null, null, 0, false).length() == 0); sync(a, b); t("auch dort weg", b.c.list("due", null, null, 0, false).length() == 0);
        // EN: Reminders of repetitions | DE: Erinnern bei Wiederholungen | FR: Rappels des répétitions
        long now = System.currentTimeMillis(), min = 60000;
        Ics.load(a.c, ics("UID:alt\nDTSTART:20200101T080000Z\nRRULE:FREQ=WEEKLY\nSUMMARY:alt", "UID:einmal\nDTSTART:" + Ics.stamp(now - 3600000, false) + "\nSUMMARY:vorbei"), new JSONObject().put("cal", "K")); t("Vergangenes klingelt nicht beim Einlesen", Reminders.take(a.c, now + min).isEmpty()); long na = Reminders.nextAlarm(a.c); t("naechste Woche schon", na > now && na < now + 8 * 86400000L);
        t("klingelt dann", Reminders.take(a.c, na + 1).size() == 1 && Reminders.nextAlarm(a.c) > na + 6 * 86400000L); Ics.all(a.c, "K", null);
        String id = a.ed(null, "title", "Tablette", "due", now - 3 * 86400000L - min, "repeat", "day", "end", now - 3 * 86400000L).getString("id"); List<JSONObject> tk = Reminders.take(a.c, now); t("nur der heutige klingelt", tk.size() == 1 && now - tk.get(0).getLong("due") < 2 * 3600000L + 2 * min && Reminders.ringing(a.c, id));
        Reminders.done(a.c, id); JSONObject f = a.get(id); t("erledigt: morgen weiter, Dauer bleibt", f.getLong("due") > now && f.getLong("due") < now + 26 * 3600000L && f.getLong("end") - f.getLong("due") == min && Reminders.nextAlarm(a.c) == f.getLong("due"));
        String w2 = a.ed(null, "title", "Pilates", "due", at(2026, 1, 5, 18), "repeat", "week", "every", 2, "until", at(2026, 1, 25, 0)).getString("id"); t("Serie zu Ende", Reminders.after(a.c.notes.get(w2).getJSONObject("m"), at(2026, 1, 20, 0)) == 0 && Reminders.after(a.c.notes.get(w2).getJSONObject("m"), at(2026, 1, 6, 0)) == at(2026, 1, 19, 18));
        Reminders.done(a.c, w2); t("Ende erledigt", a.get(w2).getBoolean("dueDone")); a.ed(w2, "due", 0); t("alles entfernt", !a.c.notes.get(w2).getJSONObject("m").has("every") && !a.c.notes.get(w2).getJSONObject("m").has("until"));
        // EN: Out and in again | DE: Ausgeben und wieder einlesen | FR: Exporter et réimporter
        G c = new G(base, "c", 51500), d = new G(base, "d", 51600); c.c.onChange = d.c.onChange = () -> { };
        String s1 = c.ed(null, "title", "Grüße; an, \\alle\\ 🎉 " + "lang ".repeat(30).trim(), "text", "a\nb, c", "due", at(Y, 1, 31, 10), "end", at(Y, 1, 31, 12), "repeat", "month", "place", "Köln, Dom", "color", "lila", "lead", 30).getString("id");
        c.ed(null, "title", "Urlaub", "due", at(Y, 7, 1, 0), "end", at(Y, 7, 15, 0), "allday", true, "lead", -480); c.ed(null, "title", "Tanz", "due", at(Y, 3, 1, 20), "repeat", "week", "every", 3, "until", at(Y, 6, 1, 0));
        String out = Ics.write(Ics.entries(c.c, null), "", "Alles", null); for (String z : out.split("\r\n")) if (z.getBytes("UTF-8").length > 75) t("Zeile zu lang: " + z, false);
        t("Zeitzone dabei", out.contains("BEGIN:VTIMEZONE") && out.contains("RRULE:FREQ=YEARLY;BYMONTH=3;BYDAY=-1SU") && out.contains("TZID=Europe/Berlin:"));
        r = Ics.load(d.c, out, new JSONObject().put("keepLead", true)); t("alles wieder da " + r, r.getInt("added") == 3 && r.getInt("bad") == 0); JSONArray la = c.c.list("due", null, null, 0, true), lb = d.c.list("due", null, null, 0, true);
        for (int i = 0; i < 3; i++) for (String k : new String[]{"title", "text", "due", "end", "allday", "repeat", "every", "until", "place", "color", "lead"}) t("gleich: " + k + " " + la.getJSONObject(i).get(k) + " / " + lb.getJSONObject(i).get(k), String.valueOf(la.getJSONObject(i).get(k)).equals(String.valueOf(lb.getJSONObject(i).get(k))));
        t("eigene Datei doppelt nicht", Ics.load(c.c, out, new JSONObject()).getInt("unchanged") == 3);
        // EN: Invitation | DE: Einladung | FR: Invitation
        JSONArray gs = new JSONArray().put(new JSONObject().put("mail", "anna@example.org").put("name", "Anna")).put(new JSONObject().put("mail", "kein\r\nATTENDEE")); r = Ics.invite(c.c, s1, gs, me("peter@example.org"), false); String req = r.getString("ics");
        t("Einladung " + r.getJSONArray("mails"), r.getString("method").equals("REQUEST") && r.getJSONArray("mails").length() == 1 && req.contains("METHOD:REQUEST") && req.contains("SEQUENCE:0") && !req.contains("VALARM"));
        JSONObject in = Ics.look(d.c, req.replace("UID:" + s1, "UID:neu" + s1)); t("erkannt", in.getString("method").equals("REQUEST") && in.getJSONArray("events").getJSONObject(0).getJSONObject("org").getString("mail").equals("peter@example.org"));
        G g = new G(base, "g", 51700); g.c.onChange = () -> { }; r = Ics.message(g.c, req, "ACCEPTED", me("anna@example.org")); String gid = r.getString("id"), rep = r.getString("ics"); t("beim Gast", g.get(gid).getString("stat").equals("ACCEPTED") && g.get(gid).getLong("due") == at(Y, 1, 31, 10) && r.getString("mail").equals("peter@example.org"));
        t("Antwort", rep.contains("METHOD:REPLY") && rep.contains("PARTSTAT=ACCEPTED") && rep.contains(s1 + "@notizen")); Ics.message(c.c, rep, "", new JSONObject()); t("Antwort eingetragen", c.get(s1).getJSONArray("guests").getJSONObject(0).getString("stat").equals("ACCEPTED"));
        c.ed(s1, "due", at(Y, 1, 30, 15)); r = Ics.invite(c.c, s1, null, me("peter@example.org"), false); t("verlegt: neue Nummer, Antwort offen", r.getString("ics").contains("SEQUENCE:1") && c.get(s1).getJSONArray("guests").getJSONObject(0).getString("stat").isEmpty());
        t("aktualisiert, nicht doppelt", Ics.message(g.c, r.getString("ics"), "TENTATIVE", me("anna@example.org")).getString("id").equals(gid) && g.get(gid).getLong("due") == at(Y, 1, 30, 15));
        try { Ics.message(g.c, req, "ACCEPTED", me("anna@example.org")); t("alte Fassung abgelehnt", false); } catch (IllegalArgumentException x) { t("alte Fassung abgelehnt", true); }
        String ab = Ics.invite(c.c, s1, null, me("peter@example.org"), true).getString("ics");
        try { Ics.message(g.c, ab.replace("peter@example.org", "boese@example.org"), "", new JSONObject()); t("fremde Absage abgelehnt", false); } catch (IllegalArgumentException x) { t("fremde Absage abgelehnt", true); }
        Ics.message(g.c, ab, "", new JSONObject()); t("abgesagt", g.get(gid).getBoolean("cancelled") && ab.contains("METHOD:CANCEL") && ab.contains("STATUS:CANCELLED") && ab.contains("SEQUENCE:2"));
        t("ohne Adressen", Ics.invite(c.c, lb.length() > 0 ? c.c.list("due", "Urlaub", null, 0, false).getJSONObject(0).getString("id") : "", new JSONArray(), new JSONObject(), false).getString("method").equals("PUBLISH"));
    }

    // EN: Notes with a password | DE: Notizen mit Passwort | FR: Notes avec mot de passe
    static final byte[] PNG = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==");
    interface X { Object run() throws Exception; }
    static boolean zu(X x, String part) { try { x.run(); return false; } catch (Exception e) { return String.valueOf(e.getMessage()).contains(part); } }
    static String platte(File d) throws Exception { StringBuilder b = new StringBuilder(); for (File f : d.listFiles()) if (f.isDirectory()) b.append(platte(f)); else if (!f.getName().equals("lock")) b.append(new String(Core.bytes(f), "ISO-8859-1")); return b.toString(); }
    static JSONObject auf(G g, String id, Lock.Session s) throws Exception { return g.c.lock.flat(g.c.notes.get(id), s); }
    static JSONObject txt(String s) throws Exception { return new JSONObject().put("text", s); }
    static void schutz(File base) throws Exception {
        G a = new G(base, "a", 51800), b = new G(base, "b", 51900), c = new G(base, "c", 52000); for (G g : new G[]{a, b, c}) g.c.onChange = () -> { };
        pair(a, b, true); pair(a, c, true); String img = a.c.putImage(PNG);
        JSONArray bl = Text.blocks("PIN ist XGEHEIMX\n[ ] zwei").put(new JSONObject().put("t", "img").put("img", img));
        String id = a.ed(null, "title", "Bankdaten", "blocks", bl, "due", System.currentTimeMillis() + 86400000L).getString("id"); sync(a, b); t("vorher ueberall lesbar", b.get(id).getString("text").contains("XGEHEIMX") && b.c.image(img).exists());
        t("zu kurz", zu(() -> a.c.lock.protect(id, "abc", null), "mindestens 4"));
        Lock.Session s = a.c.lock.protect(id, "Schlüssel 1", null); JSONObject f = a.get(id);
        t("nur der Titel " + f, f.getBoolean("locked") && f.getString("title").equals("Bankdaten") && f.getString("text").isEmpty() && f.getString("image").isEmpty() && f.getJSONArray("blocks").length() == 0 && f.getInt("open") == 0 && f.getLong("due") > 0);
        t("nichts auf der Platte", !platte(a.d).contains("XGEHEIMX") && !a.c.image(img).exists() && !platte(a.d).contains("IHDR"));
        t("Suche findet nur den Titel", a.c.list("all", "xgeheimx", null, 0, false).length() == 0 && a.c.list("all", "bankdaten", null, 0, false).length() == 1);
        t("Kalenderdatei ohne Text", !Ics.write(Ics.entries(a.c, null), "", "x", null).contains("XGEHEIMX"));
        sync(a, b); t("auch auf B nichts", !platte(b.d).contains("XGEHEIMX") && !b.c.image(img).exists() && !platte(b.d).contains("IHDR")); t("B sieht den Titel", b.get(id).getBoolean("locked") && b.get(id).getString("title").equals("Bankdaten"));
        t("falsches Passwort", zu(() -> b.c.lock.unlock(id, "schlüssel 1", null), "stimmt nicht")); t("ohne Oeffnen nicht aenderbar", zu(() -> b.c.edit(id, txt("x")), "geschützt") && zu(() -> b.c.edit(id, new JSONObject().put("title", "x")), "geschützt"));
        Lock.Session sb = b.c.lock.unlock(id, "Schlu\u0308ssel 1", null); f = auf(b, id, sb); t("B oeffnet", f.getString("text").contains("XGEHEIMX") && f.getBoolean("unlocked") && f.getInt("open") == 1);
        String gi = f.getString("image"); t("Bild verschluesselt da", !gi.equals(img) && Arrays.equals(Lock.show(sb, Core.bytes(b.c.image(gi))), PNG) && zu(() -> Lock.show(null, Core.bytes(b.c.image(gi))), "geschützt"));
        b.c.edit(id, txt("neuer Text").put("title", "Bank").put("base", f.getJSONObject("base")), sb); t("weiter zu", b.get(id).getString("text").isEmpty() && b.get(id).getString("title").equals("Bank")); sync(a, b); t("A liest die Aenderung", auf(a, id, s).getString("text").equals("neuer Text") && auf(a, id, s).getString("title").equals("Bank"));
        b.c.edit(id, new JSONObject().put("color", "rot").put("pinned", true)); t("Farbe und Anpinnen ohne Passwort", b.get(id).getString("color").equals("rot"));
        // EN: changed at the same time | DE: gleichzeitig geändert | FR: modifié en même temps
        a.c.edit(id, txt("gemeinsam\nvon A"), s); sync(a, b); sync(a, c); Lock.Session sc = c.c.lock.unlock(id, "Schlüssel 1", null);
        a.c.edit(id, txt("gemeinsam\nAAA"), s); b.c.edit(id, txt("gemeinsam\nBBB"), sb); c.c.edit(id, txt("gemeinsam\nCCC"), sc); sync(a, b); sync(a, c); sync(a, b); sync(a, c);
        t("ueberall gleich", alles(a.c).equals(alles(b.c)) && alles(a.c).equals(alles(c.c))); f = auf(b, id, sb); String z = f.getString("text"); t("alle drei Fassungen: " + z, z.contains("AAA") && z.contains("BBB") && z.contains("CCC") && z.indexOf("gemeinsam") == z.lastIndexOf("gemeinsam") && f.getBoolean("conflict") && !b.get(id).getBoolean("conflict"));
        b.c.edit(id, txt("aufgeräumt").put("base", f.getJSONObject("base")), sb); t("wieder ein Umschlag", b.c.notes.get(id).getJSONObject("c").getJSONArray("lock").length() == 1); sync(a, b); sync(a, c);
        // EN: old base | DE: veralteter Stand | FR: état dépassé
        JSONObject alt = auf(a, id, s).getJSONObject("base"); a.c.edit(id, txt("eins"), s); a.c.edit(id, txt("zwei").put("base", alt), s); z = auf(a, id, s).getString("text"); t("beide bei altem Stand: " + z, z.contains("eins") && z.contains("zwei"));
        a.c.edit(id, txt("PIN XGEHEIMX"), s); sync(a, b); sync(a, c);
        // EN: new password, opened before stays open | DE: neues Passwort, Geöffnetes bleibt offen | FR: nouveau mot de passe, l'ouvert reste ouvert
        a.c.lock.protect(id, "zweites", s); sync(a, b); t("altes Passwort geht nicht mehr", zu(() -> b.c.lock.unlock(id, "Schlüssel 1", null), "stimmt nicht")); t("neues geht", auf(b, id, b.c.lock.unlock(id, "zweites", null)).getString("text").contains("XGEHEIMX"));
        // EN: protected here, edited unprotected there | DE: hier geschützt, dort ungeschützt geändert | FR: protégé ici, modifié sans protection là
        String d = a.ed(null, "title", "D", "text", "alt").getString("id"); sync(a, b); Lock.Session sd = a.c.lock.protect(d, "vier", null); b.ed(d, "text", "alt\nvon B"); sync(a, b); sync(a, b);
        t("bleibt geschuetzt", a.get(d).getBoolean("locked") && b.get(d).getBoolean("locked") && a.get(d).getString("text").isEmpty() && b.get(d).getString("text").isEmpty()); f = auf(a, d, sd); t("nichts verloren " + f.getString("text"), f.getString("text").contains("alt") && f.getString("text").contains("von B")); a.c.edit(d, txt("fertig"), sd); t("Rest verschluesselt", a.c.notes.get(d).getJSONObject("c").getJSONArray("blocks").length() == 0); sync(a, b);
        // EN: two different passwords at the same time | DE: zwei verschiedene Passwörter gleichzeitig | FR: deux mots de passe différents en même temps
        String e = a.ed(null, "title", "E", "text", "Basis").getString("id"); sync(a, b); Lock.Session ea = a.c.lock.protect(e, "pwaa", null), eb = b.c.lock.protect(e, "pwbb", null); a.c.edit(e, txt("Basis\naaa"), ea); b.c.edit(e, txt("Basis\nbbb"), eb); sync(a, b); sync(a, b);
        t("anderes Passwort gemeldet", auf(a, e, ea).getBoolean("otherPassword")); a.c.edit(e, txt("Basis\naaa2"), ea); t("anderer Umschlag bleibt", a.c.notes.get(e).getJSONObject("c").getJSONArray("lock").length() == 2 && zu(() -> { a.c.lock.free(e, ea); return 0; }, "anderes Passwort")); a.c.lock.unlock(e, "pwbb", ea); z = auf(a, e, ea).getString("text"); t("beide offen: " + z, z.contains("aaa2") && z.contains("bbb")); a.c.edit(e, txt("eins"), ea); t("vereint", a.c.notes.get(e).getJSONObject("c").getJSONArray("lock").length() == 1);
        // EN: backup, restart, other user, removal | DE: Sicherung, Neustart, anderer Benutzer, Entfernen | FR: sauvegarde, redémarrage, autre utilisateur, retrait
        String m = a.ed(null, "title", "M", "blocks", bl).getString("id"); a.c.putImage(PNG); Lock.Session sm = a.c.lock.protect(m, "mmmm", null); java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(); a.c.backup(o); G r = new G(base, "r", 52100); r.c.onChange = () -> { }; r.c.restore(new java.io.ByteArrayInputStream(o.toByteArray()), false);
        Lock.Session sr = r.c.lock.unlock(m, "mmmm", null); f = auf(r, m, sr); t("aus der Sicherung", f.getString("text").contains("XGEHEIMX") && Arrays.equals(Lock.show(sr, Core.bytes(r.c.image(f.getString("image")))), PNG) && !platte(r.d).contains("XGEHEIMX"));
        r.c.lock.free(m, sr); f = r.get(m); t("Schutz entfernt", !f.getBoolean("locked") && f.getString("text").contains("XGEHEIMX") && f.getString("image").equals(img) && r.c.image(img).exists());
        Core neu = new Core(a.d, "a"); t("nach Neustart zu", neu.flat(neu.notes.get(m), true).getBoolean("locked") && neu.lock.session(sm.token, m) == null); t("Marke gilt nur fuer eine Notiz", a.c.lock.session(sm.token, d) == null && a.c.lock.session(sm.token, m) == sm);
        a.c.lock.close(sm.token); t("geschlossen", a.c.lock.session(sm.token, m) == null);
        for (int i = 0; i < 8; i++) zu(() -> a.c.lock.unlock(m, "nein", null), "x"); t("Raten gebremst", zu(() -> a.c.lock.unlock(m, "mmmm", null), "Zu viele"));
        G p = new G(base, "p", 52200); p.c.onChange = () -> { }; pair(a, p, false); a.ed(d, "shared", arr(p.c.uid())); sync(a, p); t("Mitbenutzer oeffnet", auf(p, d, p.c.lock.unlock(d, "vier", null)).getString("text").equals("fertig")); t("aber nur der Besitzer aendert das Passwort", zu(() -> p.c.lock.protect(d, "neuu", p.c.lock.unlock(d, "vier", null)), "Besitzer"));
    }
}
