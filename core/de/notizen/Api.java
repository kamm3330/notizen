package de.notizen;

import org.json.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;

/**
 * EN: Distributes requests: interface (/ and /ui), programming interface (/api/v1, see docs/API.en.md), sync (/peer) and pairing
 *     (/pair).
 * DE: Verteilt die Anfragen: Oberfläche (/ und /ui), Programmierschnittstelle (/api/v1, siehe docs/API.de.md), Abgleich (/peer) und
 *     Kopplung (/pair).
 * FR: Répartit les requêtes : interface (/ et /ui), interface de programmation (/api/v1, voir docs/API.fr.md), synchronisation (/peer)
 *     et association (/pair).
 */
public class Api implements Http.Handler {
    /**
     * EN: Source of the interface files (folder on Linux, APK assets on Android).
     * DE: Quelle der Oberflächendateien (Ordner unter Linux, Assets der APK unter Android).
     * FR: Source des fichiers de l'interface (dossier sous Linux, assets de l'APK sous Android).
     */
    public interface Assets { byte[] get(String path) throws IOException; }

    public final Core core;
    public final Sync sync;
    final Assets web;
    /**
     * EN: Docker: login from outside with a password; otherwise the interface is only available on the device itself.
     * DE: Docker: Anmeldung von außen mit Passwort; sonst Oberfläche nur am Gerät selbst.
     * FR: Docker : connexion externe avec mot de passe ; sinon l'interface n'est disponible que sur l'appareil.
     */
    public String password;
    public final JSONObject env = new JSONObject();
    final Map<String, long[]> bad = new HashMap<>();
    static final String CSP = "default-src 'self'; script-src 'self' 'wasm-unsafe-eval'; worker-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' blob: data:; media-src 'self' blob: mediastream:; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'";

    public Api(Core core, Sync sync, Assets web) { this.core = core; this.sync = sync; this.web = web; }

    static Http.Res json(Object o) throws IOException { return new Http.Res("application/json; charset=utf-8", o.toString().getBytes("UTF-8")); }
    /**
     * EN: Comparison in constant time, for keys.
     * DE: Vergleich in gleichbleibender Zeit, für Schlüssel.
     * FR: Comparaison en temps constant, pour les clés.
     */
    static boolean eq(String a, String b) { return a != null && b != null && MessageDigest.isEqual(a.getBytes(), b.getBytes()); }
    /**
     * EN: Request body as JSON.
     * DE: Inhalt der Anfrage als JSON.
     * FR: Corps de la requête en JSON.
     */
    static JSONObject body(Http.Req q) throws Exception { byte[] b = q.body(20000000); return b.length == 0 ? new JSONObject() : new JSONObject(new String(b, "UTF-8")); }

    /**
     * EN: Entry point of every request; permissions are checked here before anything is read.
     * DE: Einstieg jeder Anfrage; hier werden die Rechte geprüft, bevor etwas gelesen wird.
     * FR: Point d'entrée de chaque requête ; les droits sont vérifiés avant toute lecture.
     */
    public Http.Res handle(Http.Req q) throws Exception {
        String p = q.path, host = q.from.getHostAddress();
        if (p.equals("/peer") && q.method.equals("POST")) {
            if (sync.solo()) throw new Http.Err(503, "Der Abgleich ist dort ausgeschaltet");
            synchronized (core) { if (!core.obj("peers").has(q.head.getOrDefault("x-dev", ""))) throw new Http.Err(403, "nicht gekoppelt"); }
            return new Http.Res("application/octet-stream", sync.serve(q.head.get("x-dev"), q.body(120000000), host));
        }
        if ((p.equals("/pair/1") || p.equals("/pair/2")) && q.method.equals("POST")) return new Http.Res("application/json", sync.servePair(p.charAt(6) - '0', q.body(20000), host));

        boolean local = q.from.isLoopbackAddress(), ui = eq(q.cookie("notizen"), core.state.optString("ui")) && (local || password != null);
        if (p.equals("/") && q.query.containsKey("k")) {
            if (!local || !eq(q.query.get("k"), core.state.optString("ui"))) throw new Http.Err(403, "kein Zugang");
            return enter();
        }
        if (p.equals("/login") && q.method.equals("POST")) return login(q, host);
        if (p.startsWith("/api/v1/")) return api(q, p.substring(8), ui);
        if (p.startsWith("/ui/")) {
            if (!ui) throw new Http.Err(401, "Bitte anmelden");
            if (!q.method.equals("GET") && !q.head.containsKey("x-notizen")) throw new Http.Err(403, "Kopfzeile fehlt");
            return ui(q, p.substring(4));
        }
        if (!q.method.equals("GET") && !q.method.equals("HEAD")) throw new Http.Err(405, "Methode");
        if (p.equals("/lang.js")) {
            Http.Res r = new Http.Res("text/javascript; charset=utf-8", lang(q.head.get("accept-language")).script().getBytes("UTF-8"));
            r.head.put("Cache-Control", "no-store");
            return r;
        }
        if (p.equals("/")) p = ui ? "/index.html" : "/login.html";
        if (!p.matches("/((spell|dict)/)?[a-zA-Z0-9_-]+\\.(html|js|css|svg|png|wasm|dict)")) throw new Http.Err(404, "gibt es nicht");
        byte[] d = web.get(p.substring(1));
        if (d == null) throw new Http.Err(404, "gibt es nicht");
        String t = p.endsWith("html") ? "text/html; charset=utf-8" : p.endsWith("js") ? "text/javascript; charset=utf-8" : p.endsWith("css") ? "text/css; charset=utf-8" : p.endsWith("svg") ? "image/svg+xml" : p.endsWith("png") ? "image/png" : p.endsWith("wasm") ? "application/wasm" : "application/octet-stream";
        Http.Res r = new Http.Res(t, d);
        r.head.put("Content-Security-Policy", CSP);
        r.head.put("Referrer-Policy", "no-referrer");
        r.head.put("Cache-Control", p.startsWith("/dict/") || p.endsWith(".wasm") ? "private, max-age=604800" : "no-cache");
        return r;
    }

    /**
     * EN: Language by setting, otherwise by preference.
     * DE: Sprache nach Einstellung, sonst nach Vorliebe.
     * FR: Langue selon le réglage, sinon selon la préférence.
     */
    public Lang lang(String prefer) { return Lang.load(web, core.settings().optString("lang"), prefer); }

    /**
     * EN: Sets the session cookie and shows the interface.
     * DE: Setzt das Sitzungs-Cookie und zeigt die Oberfläche.
     * FR: Pose le cookie de session et affiche l'interface.
     */
    Http.Res enter() {
        Http.Res r = new Http.Res();
        r.code = 303;
        r.head.put("Location", "/");
        r.head.put("Set-Cookie", "notizen=" + core.state.optString("ui") + "; Path=/; HttpOnly; SameSite=Strict; Max-Age=31536000");
        return r;
    }

    /**
     * EN: Password login (Docker), at most 5 attempts per minute.
     * DE: Anmeldung mit Passwort (Docker), höchstens 5 Versuche je Minute.
     * FR: Connexion par mot de passe (Docker), 5 essais au plus par minute.
     */
    Http.Res login(Http.Req q, String host) throws Exception {
        long now = System.currentTimeMillis();
        String form = new String(q.body(4000), "UTF-8");
        synchronized (bad) {
            long[] b = bad.computeIfAbsent(host, k -> new long[2]);
            if (b[0] >= 5 && now - b[1] < 60000) throw new Http.Err(429, "Zu viele Versuche, bitte eine Minute warten");
            if (password == null || !eq(Merge.hex(Merge.sha(java.net.URLDecoder.decode(form.replaceFirst("^pw=", ""), "UTF-8"))), Merge.hex(Merge.sha(password)))) {
                b[0] = now - b[1] > 60000 ? 1 : b[0] + 1; b[1] = now;
                Http.Res r = new Http.Res(); r.code = 303; r.head.put("Location", "/login.html?falsch=1");
                return r;
            }
            bad.remove(host);
        }
        return enter();
    }

    // ---------- EN: Programming interface, see docs/API.en.md | DE: Programmierschnittstelle, siehe docs/API.de.md | FR: Interface de programmation, voir docs/API.fr.md
    /**
     * EN: Programming interface for other programs; key as "Authorization: Bearer nz_...".
     * DE: Programmierschnittstelle für andere Programme; Schlüssel als "Authorization: Bearer nz_...".
     * FR: Interface pour d'autres programmes ; clé sous la forme « Authorization: Bearer nz_... ».
     */
    Http.Res api(Http.Req q, String p, boolean ui) throws Exception {
        boolean write = !q.method.equals("GET") && !q.method.equals("HEAD");
        if (ui) { if (write && !q.head.containsKey("x-notizen")) throw new Http.Err(403, "Kopfzeile fehlt"); }
        else {
            String a = q.head.getOrDefault("authorization", ""), tok = a.startsWith("Bearer ") ? Merge.hex(Merge.sha(a.substring(7).trim())) : "";
            JSONObject t = null;
            synchronized (core) {
                JSONArray ts = core.state.getJSONArray("tokens");
                for (int i = 0; i < ts.length(); i++) if (eq(ts.getJSONObject(i).optString("hash"), tok)) t = ts.getJSONObject(i);
            }
            if (t == null) throw new Http.Err(401, "Zugangsschlüssel fehlt oder ist falsch");
            if (write && t.optBoolean("readonly") && !p.matches("notes/[^/]+/(unlock|close)")) throw new Http.Err(403, "Dieser Zugang darf nur lesen");
        }
        String[] s = p.split("/");
        String m = q.method.equals("HEAD") ? "GET" : q.method, mark = q.head.containsKey("x-lock") ? q.head.get("x-lock") : q.query.get("lock");
        if (p.equals("info") && m.equals("GET"))
            return json(new JSONObject().put("app", "notizen").put("api", 1).put("version", Core.VERSION).put("date", Core.DATE).put("device", core.state.optString("name")).put("user", core.state.optString("uname")).put("seq", core.seq));
        if (p.equals("changes") && m.equals("GET")) {
            // EN: a note stays open as long as its page is | DE: eine Notiz bleibt offen, solange ihre Seite es ist | FR: une note reste ouverte tant que sa page l'est
            core.lock.session(mark, null);
            long since = num(q, "since"), end = System.currentTimeMillis() + Math.min(25, q.query.containsKey("wait") ? num(q, "wait") : 25) * 1000;
            synchronized (core) {
                while (core.seq == since && System.currentTimeMillis() < end) core.wait(Math.max(1, end - System.currentTimeMillis()));
                return json(new JSONObject().put("seq", core.seq));
            }
        }
        if (p.equals("labels") && m.equals("GET")) return json(new JSONObject().put("labels", labels()));
        if (p.equals("calendar.ics") && m.equals("GET")) return calendar(q);
        if (p.equals("calendar") && m.equals("POST")) {
            JSONObject o = new JSONObject().put("cal", q.query.getOrDefault("cal", "")).put("color", q.query.getOrDefault("color", ""));
            if (q.query.containsKey("lead")) o.put("lead", num(q, "lead")); else if ("1".equals(q.query.get("silent"))) o.put("silent", true); else o.put("keepLead", true);
            return json(Ics.load(core, Ics.decode(q.body(20000000)), o));
        }
        if (s[0].equals("images")) {
            if (s.length == 1 && m.equals("POST")) {
                byte[] d = q.body(40000000);
                if (mark == null) return json(new JSONObject().put("image", core.putImage(d)));
                Lock.Session o = core.lock.session(mark, null); if (o == null) throw new Lock.Closed();
                return json(new JSONObject().put("image", core.lock.addImage(o, d)));
            }
            if (s.length == 2 && m.equals("GET")) {
                File f = core.image(s[1]);
                if (!f.exists()) throw new Http.Err(404, "Bild ist (noch) nicht da");
                byte[] d = Core.bytes(f); boolean secret = Lock.sealed(d);
                if (secret) d = Lock.show(core.lock.session(mark, null), d);
                Http.Res r = new Http.Res(Core.mime(d), d);
                r.head.put("Cache-Control", secret ? "no-store" : "private, max-age=31536000, immutable");
                return r;
            }
        }
        if (s[0].equals("notes")) {
            if (s.length == 1 && m.equals("GET")) {
                String v = q.query.getOrDefault("view", "notes");
                if (!v.matches("notes|archive|trash|all|due")) throw new Http.Err(400, "view");
                synchronized (core) {
                    return json(new JSONObject().put("seq", core.seq).put("notes", core.list(v, q.query.get("q"), q.query.get("label"), num(q, "since"), "1".equals(q.query.get("full")))));
                }
            }
            if (s.length == 1 && m.equals("POST")) { JSONObject r = core.flat(core.edit(null, body(q)), true); Http.Res x = json(r); x.code = 201; return x; }
            if (s.length >= 2) {
                String id = s[1];
                JSONObject n;
                synchronized (core) { n = core.notes.get(id); if (core.gone(n)) throw new Http.Err(404, "Notiz gibt es nicht"); n = Merge.copy(n); }
                Lock.Session o = core.lock.session(mark, id);
                if (s.length == 2 && m.equals("GET")) return json(core.lock.flat(n, o));
                if (s.length == 3 && m.equals("POST") && s[2].equals("close")) { core.lock.close(mark); return json(new JSONObject().put("ok", true)); }
                if (s.length == 3 && m.equals("POST") && s[2].matches("lock|unlock|free")) {
                    if (s[2].equals("free")) core.lock.free(id, o);
                    else { String pw = body(q).getString("password"); o = s[2].equals("lock") ? core.lock.protect(id, pw, o) : core.lock.unlock(id, pw, o); }
                    synchronized (core) { n = core.notes.get(id); if (core.gone(n)) throw new Http.Err(404, "Notiz gibt es nicht"); return json(core.lock.flat(n, o).put("lock", s[2].equals("free") ? "" : o.token)); }
                }
                if (s.length == 2 && (m.equals("PATCH") || m.equals("PUT"))) return json(core.lock.flat(core.edit(id, body(q), o), o));
                if (s.length == 2 && m.equals("DELETE")) {
                    if ("1".equals(q.query.get("forever"))) core.destroy(id); else core.edit(id, new JSONObject().put("trashed", true));
                    return json(new JSONObject().put("ok", true));
                }
                if (s.length == 3 && s[2].equals("append") && m.equals("POST")) {
                    JSONObject b = body(q);
                    synchronized (core) {
                        JSONObject c = core.notes.get(id).getJSONObject("c");
                        JSONArray bl = (Lock.locked(c) ? Lock.read(core.notes.get(id), o) : Merge.copy(c)).getJSONArray("blocks"), add = b.has("blocks") ? b.getJSONArray("blocks") : Text.blocks(b.getString("text"));
                        for (int i = 0; i < add.length(); i++) bl.put(add.get(i));
                        return json(core.lock.flat(core.edit(id, new JSONObject().put("blocks", bl), o), o));
                    }
                }
            }
        }
        throw new Http.Err(404, "gibt es nicht");
    }

    /**
     * EN: Calendar file: ?id= one appointment, ?cal= one calendar ("" = own), otherwise everything.
     * DE: Kalenderdatei: ?id= ein Termin, ?cal= ein Kalender ("" = eigene), sonst alles.
     * FR: Fichier d'agenda : ?id= un rendez-vous, ?cal= un agenda ("" = les propres), sinon tout.
     */
    Http.Res calendar(Http.Req q) throws Exception {
        String cal = q.query.get("cal"), id = q.query.get("id"), text;
        synchronized (core) {
            List<JSONObject> l = new ArrayList<>();
            if (id == null) l = Ics.entries(core, cal); else { JSONObject n = core.notes.get(id); if (core.gone(n) || n.getJSONObject("m").optLong("due") == 0) throw new Http.Err(404, "Notiz gibt es nicht"); l.add(n); }
            text = Ics.write(l, id == null ? "" : "PUBLISH", id != null ? "" : cal == null || cal.isEmpty() ? "Notizen" : cal, null);
        }
        Http.Res r = new Http.Res("text/calendar; charset=utf-8", text.getBytes("UTF-8"));
        r.head.put("Content-Disposition", "attachment; filename=\"" + (id != null ? "termin" : "kalender") + ".ics\"");
        return r;
    }
    /** EN: own address for invitations. DE: eigene Adresse für Einladungen. FR: propre adresse pour les invitations. */
    private JSONObject me(JSONObject b) throws JSONException {
        JSONArray a = Reminders.people(new JSONArray().put(new JSONObject().put("mail", b.optString("mail")).put("name", core.state.optString("uname"))));
        if (a.length() == 0) throw new IllegalArgumentException("Bitte eine gültige E-Mail-Adresse eingeben");
        return a.getJSONObject(0);
    }

    /**
     * EN: Number from the query, 0 if missing.
     * DE: Zahl aus der Adresse, 0 wenn sie fehlt.
     * FR: Nombre de l'adresse, 0 s'il manque.
     */
    static long num(Http.Req q, String k) { try { return Long.parseLong(q.query.getOrDefault(k, "0")); } catch (NumberFormatException e) { throw new IllegalArgumentException(k); } }

    /**
     * EN: All labels in use.
     * DE: Alle benutzten Labels.
     * FR: Toutes les étiquettes utilisées.
     */
    JSONArray labels() {
        TreeSet<String> r = new TreeSet<>(java.text.Collator.getInstance(Locale.GERMAN));
        synchronized (core) {
            for (JSONObject n : core.notes.values()) if (!core.gone(n) && !Core.trashed(n) && n.has("p")) {
                JSONArray a = n.optJSONObject("p").optJSONArray("labels");
                for (int i = 0; a != null && i < a.length(); i++) r.add(a.optString(i));
            }
        }
        return new JSONArray(r);
    }

    // ---------- EN: Only for the own interface | DE: Nur für die eigene Oberfläche | FR: Réservé à l'interface propre
    /**
     * EN: Only for the own interface: settings, users, pairing, backup, reminders. Not a stable API.
     * DE: Nur für die eigene Oberfläche: Einstellungen, Benutzer, Koppeln, Sicherung, Erinnerungen. Keine feste Schnittstelle.
     * FR: Réservé à l'interface propre : réglages, utilisateurs, association, sauvegarde, rappels. Pas une API stable.
     */
    Http.Res ui(Http.Req q, String p) throws Exception {
        boolean post = q.method.equals("POST");
        if (p.equals("state")) return json(state());
        if (p.equals("backup") && !post) {
            Http.Res r = new Http.Res();
            r.type = "application/zip";
            r.head.put("Content-Disposition", "attachment; filename=\"notizen-" + new java.text.SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.GERMAN).format(new Date()) + ".zip\"");
            r.writer = core::backup;
            return r;
        }
        if (p.equals("backups") && !post) {
            JSONArray a = new JSONArray();
            File[] fs = core.backupDir().listFiles((d, n) -> n.matches("notizen-[\\w-]+\\.zip"));
            if (fs != null) { fs = Arrays.stream(fs).filter(f -> !f.getName().equals("notizen-import.zip")).toArray(File[]::new); Arrays.sort(fs, (x, y) -> y.getName().compareTo(x.getName())); for (File f : fs) a.put(new JSONObject().put("name", f.getName()).put("size", f.length()).put("time", f.lastModified())); }
            return json(new JSONObject().put("dir", core.backupDir().getPath()).put("files", a));
        }
        if (!post) throw new Http.Err(404, "gibt es nicht");
        if (p.equals("restore")) {
            boolean all = "1".equals(q.query.get("all"));
            if (q.query.containsKey("file")) {
                String n = q.query.get("file");
                if (!n.matches("notizen-[\\w-]+\\.zip")) throw new Http.Err(400, "Datei");
                File f = new File(core.backupDir(), n);
                try (InputStream in = new FileInputStream(f)) { return json(core.restore(in, all)); }
                // EN: only a copy of the chosen file | DE: nur eine Kopie der gewählten Datei | FR: seulement une copie du fichier choisi
                finally { if (n.equals("notizen-import.zip")) f.delete(); }
            }
            return json(core.restore(q.stream(), all));
        }
        if (p.equals("ics/look")) return json(Ics.look(core, Ics.decode(q.body(20000000))));
        JSONObject b = body(q);
        switch (p) {
            case "ics/load": return json(Ics.load(core, b.getString("text"), b));
            case "ics/message": return json(Ics.message(core, b.getString("text"), b.optString("stat"), b.has("mail") ? me(b) : new JSONObject()));
            case "ics/invite": {
                JSONArray g = b.optJSONArray("guests"); boolean none = g != null && Reminders.people(g).length() == 0;
                return json(Ics.invite(core, b.getString("id"), g, none ? new JSONObject() : me(b), b.optBoolean("cancel")));
            }
            case "cal/edit": return json(new JSONObject().put("count", Ics.all(core, b.getString("cal"), b.getJSONObject("fields"))));
            case "cal/remove": return json(new JSONObject().put("count", Ics.all(core, b.getString("cal"), null)));
            case "settings":
                synchronized (core) {
                    if (b.has("uname")) core.state.put("uname", Core.cut(b.getString("uname").trim(), 40)).put("unameT", System.currentTimeMillis());
                    if (b.has("name") && !b.getString("name").trim().isEmpty()) core.state.put("name", Core.cut(b.getString("name").trim(), 40));
                    JSONObject s = b.optJSONObject("settings");
                    if (s != null) for (Iterator<String> i = s.keys(); i.hasNext(); ) {
                        String k = i.next();
                        if (k.equals("backupDir") && env.optBoolean("docker")) continue;
                        core.settings().put(k, s.get(k));
                    }
                    core.saveState();
                }
                core.changed(b.has("uname") || b.has("name"));
                return json(state());
            // EN: only with password login (Docker); a new password logs out all other browsers
            // DE: nur mit Passwort-Anmeldung (Docker); ein neues Passwort meldet alle anderen Browser ab
            // FR: seulement avec connexion par mot de passe (Docker) ; un nouveau mot de passe déconnecte les autres navigateurs
            case "password": {
                String neu = b.getString("neu");
                if (password == null || env.optBoolean("pwfix")) throw new Http.Err(400, "Das Passwort wird hier nicht verwaltet");
                if (!eq(b.getString("alt"), password)) throw new Http.Err(403, "Das bisherige Passwort stimmt nicht");
                if (neu.length() < 6) throw new Http.Err(400, "Das neue Passwort braucht mindestens 6 Zeichen");
                synchronized (core) { core.state.put("webpw", neu).put("ui", Core.rnd(24)); core.saveState(); password = neu; }
                Http.Res r = json(new JSONObject().put("ok", true));
                r.head.put("Set-Cookie", enter().head.get("Set-Cookie"));
                return r;
            }
            case "logout": {
                Http.Res r = json(new JSONObject().put("ok", true));
                r.head.put("Set-Cookie", "notizen=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0");
                return r;
            }
            case "sync": sync.hello(); return json(new JSONObject().put("reached", sync.syncAll()).put("wlan", sync.net.ok()));
            case "scan": return json(new JSONObject().put("devices", sync.scan(null, 2000)));
            case "pair/open": return json(sync.openPairing(b.optString("for", "own")));
            case "pair/close": sync.closePairing(); return json(new JSONObject());
            case "pair/join": return json(sync.join(b.getString("host"), b.optInt("port", Sync.PORT), b.getString("code")));
            case "peer/remove": sync.removePeer(b.getString("dev")); return json(state());
            case "user/add": core.addUser(b.getString("name")); core.changed(true); return json(state());
            case "user/rename": core.renameUser(b.getString("uid"), b.getString("name")); core.changed(true); return json(state());
            case "user/remove": sync.removeUser(b.getString("uid")); return json(state());
            case "user/manage":
                core.manage(b.getString("uid"), b.optBoolean("on")); return json(state());
            case "remind/snooze": Reminders.snooze(core, b.getString("id"), b.optInt("minutes")); return json(state());
            case "remind/done": Reminders.done(core, b.getString("id")); return json(state());
            case "backup/now": return json(new JSONObject().put("file", core.backupNow(false).getPath()));
            // EN: the picture was taken for a protected note and is stored there encrypted | DE: das Bild war für eine geschützte Notiz und liegt dort verschlüsselt | FR: l'image était pour une note protégée et y est chiffrée
            case "image/drop": core.dropImage(b.getString("id")); return json(new JSONObject());
            case "token/new": {
                String t = "nz_" + Core.rnd(20);
                synchronized (core) {
                    core.state.getJSONArray("tokens").put(new JSONObject().put("id", Core.rnd(4)).put("name", Core.cut(b.optString("name", "API"), 40)).put("readonly", b.optBoolean("readonly")).put("hash", Merge.hex(Merge.sha(t))));
                    core.saveState();
                }
                return json(new JSONObject().put("token", t));
            }
            case "token/remove":
                synchronized (core) {
                    JSONArray a = core.state.getJSONArray("tokens"), r = new JSONArray();
                    for (int i = 0; i < a.length(); i++) if (!a.getJSONObject(i).optString("id").equals(b.optString("id"))) r.put(a.get(i));
                    core.state.put("tokens", r); core.saveState();
                }
                return json(state());
            case "trash/empty":
                synchronized (core) { JSONArray a = core.list("trash", null, null, 0, false); for (int i = 0; i < a.length(); i++) core.destroy(a.getJSONObject(i).getString("id")); }
                return json(new JSONObject());
            default: throw new Http.Err(404, "gibt es nicht");
        }
    }

    /**
     * EN: Everything the interface needs besides the notes.
     * DE: Alles, was die Oberfläche außer den Notizen braucht.
     * FR: Tout ce dont l'interface a besoin en plus des notes.
     */
    JSONObject state() throws JSONException {
        synchronized (core) {
            JSONArray ps = new JSONArray(), ts = new JSONArray();
            for (JSONObject x : sync.peers()) {
                JSONObject st = sync.status.get(x.getString("dev"));
                ps.put(new JSONObject().put("dev", x.getString("dev")).put("name", x.optString("name")).put("own", sync.own(x)).put("hub", x.optBoolean("hub")).put("uid", x.optString("uid")).put("user", core.userName(x.optString("uid")))
                        .put("host", x.optString("host")).put("online", st != null && st.optBoolean("online")).put("last", x.optLong("last")).put("error", st == null ? "" : st.optString("error")));
            }
            JSONArray t = core.state.getJSONArray("tokens");
            for (int i = 0; i < t.length(); i++) { JSONObject c = Merge.copy(t.getJSONObject(i)); c.remove("hash"); ts.put(c); }
            return new JSONObject().put("version", Core.VERSION).put("date", Core.DATE).put("dev", core.dev()).put("name", core.state.optString("name")).put("uid", core.uid()).put("uname", core.state.optString("uname"))
                    .put("ringing", Reminders.ringing(core)).put("contacts", core.contacts()).put("managed", core.state.has("managed") ? Merge.copy(core.obj("managed")) : new JSONObject()).put("peers", ps).put("settings", Merge.copy(core.settings())).put("tokens", ts).put("labels", labels()).put("seq", core.seq)
                    .put("port", sync.port).put("addr", new JSONArray(Sync.addresses())).put("wlan", sync.net.ok()).put("env", Merge.copy(env)).put("pairOpen", sync.pairOpen()).put("lastPaired", sync.lastPaired);
        }
    }
}
