package de.notizen;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.net.*;
import android.net.wifi.WifiManager;
import android.os.*;
import java.io.*;

/**
 * EN: Holds the shared core; window, background job and permanent service all use the same one.
 * DE: Hält den gemeinsamen Kern; Oberfläche, Hintergrundauftrag und Dauerdienst benutzen denselben.
 * FR: Contient le noyau commun ; fenêtre, tâche de fond et service permanent utilisent le même.
 */
public class App extends Application {
    static Core core;
    static Sync sync;
    static Http http;
    static App me;
    /**
     * EN: >0: somebody needs the sync right now (window open, job, service).
     * DE: >0: jemand braucht gerade den Abgleich (Fenster offen, Auftrag, Dauerdienst).
     * FR: >0 : quelqu'un a besoin de la synchronisation (fenêtre ouverte, tâche, service).
     */
    static final java.util.concurrent.atomic.AtomicInteger active = new java.util.concurrent.atomic.AtomicInteger();
    private static WifiManager.MulticastLock mlock;

    @Override public void onCreate() {
        super.onCreate();
        me = this;
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("live", Bell.lang().t("Dauerhafter Abgleich"), NotificationManager.IMPORTANCE_MIN));
        Bell.channel();
        schedule();
    }

    /**
     * EN: Starts core and server once.
     * DE: Startet Kern und Server einmalig.
     * FR: Démarre une fois le noyau et le serveur.
     */
    static synchronized void start() {
        if (core != null) return;
        try {
            Core c = new Core(new File(me.getFilesDir(), "notizen"), Build.MODEL);
            Sync s = new Sync(c);
            s.net = () -> active.get() > 0 && wlan();
            Api api = new Api(c, s, App::asset);
            http = new Http(Sync.PORT, api);
            s.port = http.port();
            s.start(Sync.PORT);
            sync = s; core = c;
            c.onAny = Bell::soon;
            Bell.soon();
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    /**
     * EN: Reads an interface file from the APK.
     * DE: Liest eine Oberflächendatei aus der APK.
     * FR: Lit un fichier de l'interface dans l'APK.
     */
    static byte[] asset(String p) throws IOException {
        try (InputStream in = me.getAssets().open("web/" + p)) { return Core.readAll(in); } catch (FileNotFoundException e) { return null; }
    }

    /**
     * EN: Is the phone on Wi-Fi (or cable)?
     * DE: Ist das Handy im WLAN (oder am Kabel)?
     * FR: Le téléphone est-il en Wi-Fi (ou par câble) ?
     */
    static boolean wlan() {
        ConnectivityManager cm = me.getSystemService(ConnectivityManager.class);
        // EN: also if a VPN or mobile data is active
        // DE: auch wenn nebenbei ein VPN oder Mobilfunk aktiv ist
        // FR: même si un VPN ou les données mobiles sont actifs
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities c = cm.getNetworkCapabilities(n);
            if (c != null && (c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) return true;
        }
        return false;
    }

    /**
     * EN: Sync is needed: allow receiving broadcasts.
     * DE: Abgleich wird gebraucht: Empfang von Rundrufen erlauben.
     * FR: La synchronisation est nécessaire : autoriser la réception des diffusions.
     */
    static void enter() {
        if (active.incrementAndGet() == 1) try {
            if (mlock == null) { mlock = me.getSystemService(WifiManager.class).createMulticastLock("notizen"); mlock.setReferenceCounted(false); }
            mlock.acquire();
        } catch (Exception e) { /* search mostly works anyway | Suche geht meist trotzdem | la recherche marche souvent quand même */ }
    }

    /**
     * EN: Counterpart of enter.
     * DE: Gegenstück zu enter.
     * FR: Contrepartie de enter.
     */
    static void leave() { if (active.decrementAndGet() == 0 && mlock != null) mlock.release(); }

    /**
     * EN: Every 15 minutes on Wi-Fi, and at once when the Wi-Fi connects.
     * DE: Alle 15 Minuten im WLAN, dazu sofort, wenn sich das WLAN verbindet.
     * FR: Toutes les 15 minutes en Wi-Fi, et aussitôt que le Wi-Fi se connecte.
     */
    void schedule() {
        if (solo()) return;
        try {
            JobScheduler js = getSystemService(JobScheduler.class);
            if (js.getPendingJob(1) == null)
                js.schedule(new JobInfo.Builder(1, new ComponentName(this, SyncJob.class)).setPeriodic(15 * 60000).setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).setPersisted(true).build());
            PendingIntent pi = PendingIntent.getBroadcast(this, 1, new Intent(this, Wake.class).setAction("de.notizen.WLAN"), PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0));
            ConnectivityManager cm = getSystemService(ConnectivityManager.class);
            try { cm.unregisterNetworkCallback(pi); } catch (Exception e) { /* was not there yet | war noch nicht da | n'existait pas encore */ }
            cm.registerNetworkCallback(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), pi);
        } catch (Exception e) { android.util.Log.w("Notizen", "Hintergrundabgleich", e); }
    }

    private static SharedPreferences prefs() { return me.getSharedPreferences("app", MODE_PRIVATE); }
    static boolean solo() { return prefs().getBoolean("solo", false); }
    /**
     * EN: Used on this device only: no background sync at all.
     * DE: Nur auf diesem Gerät benutzt: gar kein Abgleich im Hintergrund.
     * FR: Utilisé seulement sur cet appareil : aucune synchronisation en arrière-plan.
     */
    static void solo(boolean on) {
        if (on == solo()) return;
        prefs().edit().putBoolean("solo", on).apply();
        if (!on) { me.schedule(); return; }
        JobScheduler js = me.getSystemService(JobScheduler.class); js.cancel(1); js.cancel(2);
        try { me.getSystemService(ConnectivityManager.class).unregisterNetworkCallback(PendingIntent.getBroadcast(me, 1, new Intent(me, Wake.class).setAction("de.notizen.WLAN"), PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0))); }
        catch (RuntimeException e) { /* was not there | war nicht da | n'existait pas */ }
    }

    /**
     * EN: Starts a single background sync.
     * DE: Startet einen einzelnen Hintergrundabgleich.
     * FR: Lance une synchronisation unique en arrière-plan.
     */
    static void soon(long delay) {
        if (solo()) return;
        try {
            me.getSystemService(JobScheduler.class).schedule(new JobInfo.Builder(2, new ComponentName(me, SyncJob.class)).setMinimumLatency(delay).setOverrideDeadline(delay + 60000).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
        } catch (Exception e) { android.util.Log.w("Notizen", "Auftrag", e); }
    }

    /**
     * EN: Switches the permanent service on or off.
     * DE: Schaltet den Dauerdienst ein oder aus.
     * FR: Active ou désactive le service permanent.
     */
    static void live(boolean on) {
        Intent i = new Intent(me, LiveService.class);
        try { if (on) me.startForegroundService(i); else me.stopService(i); } catch (Exception e) { android.util.Log.w("Notizen", "Dauerdienst", e); }
    }
}
