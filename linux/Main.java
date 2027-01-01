package de.notizen;

import java.io.*;
import java.nio.file.*;

/**
 * EN: Start on Linux and in Docker: java -cp ... de.notizen.Main <data folder> <interface folder> [port]. Prints "BEREIT port key" and
 *     "ERINNERUNG {json}" for the window program.
 * DE: Start unter Linux und in Docker: java -cp ... de.notizen.Main <Datenordner> <Oberflächenordner> [port]. Meldet dem Fensterprogramm
 *     "BEREIT Port Schlüssel" und "ERINNERUNG {json}".
 * FR: Démarrage sous Linux et Docker : java -cp ... de.notizen.Main <dossier de données> <dossier d'interface> [port]. Annonce au
 *     programme de fenêtre « BEREIT port clé » et « ERINNERUNG {json} ».
 */
public class Main {
    /**
     * EN: Name of the computer, without asking the network.
     * DE: Name des Rechners, ohne das Netz zu fragen.
     * FR: Nom de l'ordinateur, sans interroger le réseau.
     */
    static String host() {
        try { String n = Core.read(new File("/proc/sys/kernel/hostname")).trim(); if (!n.isEmpty()) return n; } catch (IOException e) { /* then a general name | dann eben allgemein | alors un nom général */ }
        return "Linux-PC";
    }

    public static void main(String[] a) throws Exception {
        File dir = new File(a[0]), web = new File(a[1]);
        int port = a.length > 2 ? Integer.parseInt(a[2]) : Sync.PORT;
        String name = System.getenv("NOTIZEN_NAME");
        if (name == null || name.isEmpty()) name = host();
        dir.mkdirs();
        // EN: Never two programs on the same data folder
        // DE: Nie zwei Programme auf demselben Datenordner
        // FR: Jamais deux programmes sur le même dossier de données
        java.nio.channels.FileLock lock = new RandomAccessFile(new File(dir, "lock"), "rw").getChannel().tryLock();
        if (lock == null) { System.err.println("Läuft schon (Datenordner " + dir + ")"); System.exit(3); }
        Core core = new Core(dir, name);
        Sync sync = new Sync(core);
        Api api = new Api(core, sync, p -> { File f = new File(web, p); return f.isFile() ? Core.bytes(f) : null; });
        boolean docker = "1".equals(System.getenv("NOTIZEN_DOCKER"));
        api.env.put("linux", System.getenv("NOTIZEN_ALS_HANDY") == null /* tests only | nur für Tests | tests uniquement */).put("docker", docker);
        if (docker) {
            String pw = System.getenv("NOTIZEN_PASSWORT");
            api.env.put("pwfix", pw != null && !pw.isEmpty());
            if (pw == null || pw.isEmpty()) {
                pw = core.state.optString("webpw");
                if (pw.isEmpty()) { pw = Core.rnd(5); core.state.put("webpw", pw); core.saveState(); }
                System.out.println("Passwort für den Browser: " + pw);
            }
            api.password = pw;
        }
        sync.server = api.env.optBoolean("linux");
        Http http = new Http(port, api);
        sync.port = http.port();
        sync.start(Sync.PORT);
        Thread bell = new Thread(() -> {
            for (;;) try {
                Thread.sleep(3000);
                for (org.json.JSONObject n : Reminders.take(core, System.currentTimeMillis())) {
                    // EN: no window to report to, and no note titles in the Docker log
                    // DE: kein Fenster zum Melden, und keine Notiztitel im Docker-Protokoll
                    // FR: pas de fenêtre à avertir, et pas de titres de notes dans le journal Docker
                    if (docker) continue;
                    Lang l = api.lang(System.getenv("NOTIZEN_SPRACHE"));
                    System.out.println("ERINNERUNG " + new org.json.JSONObject().put("id", n.getString("id")).put("title", Reminders.title(n, l)).put("body", Reminders.text(n, l)));
                }
            } catch (InterruptedException e) { return; } catch (Exception e) { e.printStackTrace(); }
        }, "erinnerung");
        bell.setDaemon(true); bell.start();
        System.out.println("BEREIT " + http.port() + " " + (docker ? "" : core.state.optString("ui")));
        // EN: ends together with the window
        // DE: endet mit dem Fenster
        // FR: se termine avec la fenêtre
        if (!docker && System.getenv("NOTIZEN_KIND") != null) {
            while (System.in.read() >= 0) { }
            core.saveState();
            System.exit(0);
        }
        Thread.currentThread().join();
    }
}
