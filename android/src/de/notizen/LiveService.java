package de.notizen;

import android.app.*;
import android.content.*;
import android.net.wifi.WifiManager;
import android.os.*;

/**
 * EN: Optional permanent service "Always sync immediately" with a fixed notification.
 * DE: Dauerdienst "Immer sofort abgleichen" (freiwillig) mit fester Benachrichtigung.
 * FR: Service permanent facultatif « Toujours synchroniser immédiatement » avec notification fixe.
 */
public class LiveService extends Service {
    private WifiManager.WifiLock wl;
    private boolean in;
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i, int f, int id) {
        App.start();
        Notification n = new Notification.Builder(this, "live").setSmallIcon(R.drawable.ic_note).setContentTitle(Bell.lang().t("Notizen werden im WLAN abgeglichen"))
                .setContentIntent(PendingIntent.getActivity(this, 2, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).setOngoing(true).build();
        startForeground(1, n);
        if (!in) {
            in = true;
            App.enter();
            wl = getApplicationContext().getSystemService(WifiManager.class).createWifiLock(WifiManager.WIFI_MODE_FULL, "notizen");
            wl.acquire();
        }
        return START_STICKY;
    }
    @Override public void onDestroy() { if (in) { App.leave(); wl.release(); } super.onDestroy(); }
}
