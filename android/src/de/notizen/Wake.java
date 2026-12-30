package de.notizen;

import android.content.*;

/**
 * EN: Woken by phone start, Wi-Fi connection, the alarm of a reminder or its buttons.
 * DE: Wird geweckt durch Neustart, WLAN-Verbindung, den Wecker einer Erinnerung oder deren Knöpfe.
 * FR: Réveillé par le démarrage, la connexion Wi-Fi, l'alarme d'un rappel ou ses boutons.
 */
public class Wake extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a = String.valueOf(i.getAction());
        if (a.equals("de.notizen.WLAN")) App.soon(1500);
        else if (a.startsWith("de.notizen.")) { App.start(); if (!a.endsWith("ALARM")) Bell.button(a, i.getData()); Bell.update(); }
        else { App.start(); Bell.update(); if (App.core.settings().optBoolean("live")) App.live(true); }
    }
}
