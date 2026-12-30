package de.notizen;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import java.util.*;
import org.json.*;

/**
 * EN: Reminders on the phone: sets the alarm clock to the next one and shows due ones as notifications.
 * DE: Erinnerungen am Handy: stellt den Wecker für die nächste und zeigt fällige als Benachrichtigung.
 * FR: Rappels sur le téléphone : règle l'alarme sur le prochain et affiche les rappels échus en notification.
 */
final class Bell {
    private static final Set<String> shown = new HashSet<>();
    private static final Handler ui = new Handler(Looper.getMainLooper());
    private static final Runnable work = Bell::update;

    /**
     * EN: After every change; combines several into one.
     * DE: Nach jeder Änderung; fasst mehrere zusammen.
     * FR: Après chaque modification ; en regroupe plusieurs.
     */
    static void soon() { ui.removeCallbacks(work); ui.postDelayed(work, 400); }

    /**
     * EN: Chosen language; before the core has started (App.onCreate) that of the phone.
     * DE: Gewählte Sprache; solange der Kern noch nicht läuft (App.onCreate), die des Handys.
     * FR: Langue choisie ; tant que le noyau n'a pas démarré (App.onCreate), celle du téléphone.
     */
    static Lang lang() { return Lang.load(App::asset, App.core == null ? "" : App.core.settings().optString("lang"), Locale.getDefault().toString()); }

    /**
     * EN: Shows what is due, removes what was finished elsewhere and sets the next alarm.
     * DE: Zeigt Fälliges, entfernt anderswo Erledigtes und stellt den nächsten Wecker.
     * FR: Affiche ce qui est échu, retire ce qui a été terminé ailleurs et règle la prochaine alarme.
     */
    static synchronized void update() {
        try {
            NotificationManager nm = App.me.getSystemService(NotificationManager.class);
            for (JSONObject n : Reminders.take(App.core, System.currentTimeMillis())) show(nm, n);
            // EN: finished elsewhere: remove the message
            // DE: anderswo erledigt: Meldung weg
            // FR: terminé ailleurs : retirer le message
            for (Iterator<String> i = shown.iterator(); i.hasNext(); ) {
                String id = i.next();
                if (!Reminders.ringing(App.core, id)) { nm.cancel(id, 9); i.remove(); }
            }
            AlarmManager am = App.me.getSystemService(AlarmManager.class);
            PendingIntent pi = act("ALARM", "");
            long t = Reminders.nextAlarm(App.core);
            if (t == 0) { am.cancel(pi); return; }
            t = Math.max(t, System.currentTimeMillis() + 500);
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi);
        } catch (Exception e) { android.util.Log.w("Notizen", "Erinnerung", e); }
    }

    /**
     * EN: Message to Wake for a button or the alarm.
     * DE: Nachricht an Wake für einen Knopf oder den Wecker.
     * FR: Message à Wake pour un bouton ou l'alarme.
     */
    private static PendingIntent act(String what, String id) {
        Intent i = new Intent(App.me, Wake.class).setAction("de.notizen." + what).setData(Uri.parse("notiz:" + id));
        return PendingIntent.getBroadcast(App.me, 3, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void channel() { App.me.getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("termin", lang().t("Erinnerungen"), NotificationManager.IMPORTANCE_HIGH)); }

    /**
     * EN: May the app show reminders (right granted, channel not switched off)?
     * DE: Darf die App Erinnerungen zeigen (Recht erteilt, Kanal nicht abgeschaltet)?
     * FR: L'application peut-elle afficher des rappels (droit accordé, canal non désactivé) ?
     */
    static boolean allowed() {
        NotificationManager nm = App.me.getSystemService(NotificationManager.class);
        NotificationChannel c = nm.getNotificationChannel("termin");
        return nm.areNotificationsEnabled() && (c == null || c.getImportance() != NotificationManager.IMPORTANCE_NONE);
    }

    /**
     * EN: Notification with "Done" and "In 10 minutes".
     * DE: Benachrichtigung mit "Erledigt" und "In 10 Minuten".
     * FR: Notification avec « Fait » et « Dans 10 minutes ».
     */
    private static void show(NotificationManager nm, JSONObject n) throws JSONException {
        String id = n.getString("id");
        Lang l = lang();
        channel();
        Intent open = new Intent(App.me, MainActivity.class).setAction("de.notizen.OPEN").setData(Uri.parse("notiz:" + id)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        nm.notify(id, 9, new Notification.Builder(App.me, "termin").setSmallIcon(R.drawable.ic_note).setColor(0xff1f5c57).setCategory(Notification.CATEGORY_REMINDER)
                .setContentTitle(Reminders.title(n, l)).setContentText(Reminders.text(n, l)).setStyle(new Notification.BigTextStyle().bigText(Reminders.text(n, l)))
                .setWhen(n.optLong("due")).setShowWhen(true).setAutoCancel(true).setContentIntent(PendingIntent.getActivity(App.me, 4, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .addAction(new Notification.Action.Builder(null, l.t("Erledigt"), act("DONE", id)).build())
                .addAction(new Notification.Action.Builder(null, l.t("In 10 Minuten"), act("SNOOZE", id)).build()).build());
        shown.add(id);
    }

    /**
     * EN: Buttons of the notification.
     * DE: Knöpfe der Benachrichtigung.
     * FR: Boutons de la notification.
     */
    static void button(String action, Uri data) {
        String id = data == null ? "" : data.getSchemeSpecificPart();
        try {
            if (action.endsWith("DONE")) { App.enter(); ui.postDelayed(App::leave, 20000); Reminders.done(App.core, id); }
            else if (action.endsWith("SNOOZE")) Reminders.snooze(App.core, id, 10);
            App.me.getSystemService(NotificationManager.class).cancel(id, 9);
        } catch (Exception e) { android.util.Log.w("Notizen", "Erinnerung", e); }
    }
}
