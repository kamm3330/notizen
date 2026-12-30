package de.notizen;

import android.app.job.*;

/**
 * EN: Background job started by Android: syncs once and ends.
 * DE: Hintergrundauftrag, von Android gestartet: gleicht einmal ab und endet.
 * FR: Tâche de fond lancée par Android : synchronise une fois puis se termine.
 */
public class SyncJob extends JobService {
    @Override public boolean onStartJob(JobParameters p) {
        new Thread(() -> {
            App.start();
            App.enter();
            int n = 0;
            try {
                // EN: Right after connecting the Wi-Fi sometimes needs a few seconds
                // DE: Direkt nach dem Verbinden braucht das WLAN manchmal ein paar Sekunden
                // FR: Juste après la connexion, le Wi-Fi a parfois besoin de quelques secondes
                for (int i = 0; i < 4 && n == 0 && App.sync.peers().size() > 0; i++) { if (i > 0) Thread.sleep(4000); n = App.sync.syncAll(); }
            } catch (InterruptedException e) { /* end | Ende | fin */ }
            finally { App.leave(); }
            android.util.Log.i("Notizen", "Abgleich im Hintergrund, erreicht: " + n);
            jobFinished(p, false);
        }).start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters p) { return false; }
}
