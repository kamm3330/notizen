package de.notizen;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.webkit.*;
import java.io.*;
import java.util.*;
import org.json.*;

/**
 * EN: The window: a WebView that shows only the own interface, plus sharing, camera and picture choice.
 * DE: Das Fenster: ein WebView, der nur die eigene Oberfläche zeigt, dazu Teilen, Kamera und Bildauswahl.
 * FR: La fenêtre : une WebView qui n'affiche que l'interface propre, plus partage, appareil photo et choix d'images.
 */
public class MainActivity extends Activity {
    private WebView web;
    private String origin;
    private volatile String shared, note, save;
    private boolean dark;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        App.start();
        origin = "http://127.0.0.1:" + App.http.port() + "/";
        web = new WebView(this);
        web.setBackgroundColor(getColor(R.color.bg));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (r.getUrl().toString().startsWith(origin)) return false;
                open(r.getUrl().toString());
                return true;
            }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { recreate(); return true; }
        });
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Js(), "Android");
        setContentView(web);
        web.loadUrl(origin + "?k=" + App.core.state.optString("ui"));
        if (b == null) { take(getIntent()); openNote(getIntent()); }
        if (App.core.settings().optBoolean("live")) App.live(true);
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); take(i); openNote(i); }
    @Override protected void onStart() { super.onStart(); App.enter(); App.sync.hello(); App.sync.soon(200); }
    @Override protected void onPause() { super.onPause(); web.evaluateJavascript("window.flush && flush()", null); }
    @Override protected void onStop() {
        super.onStop();
        // EN: still sync the last change
        // DE: letzte Änderung noch abgleichen
        // FR: synchroniser encore la dernière modification
        new Handler(App.me.getMainLooper()).postDelayed(App::leave, 25000);
        App.soon(30000);
    }
    @Override protected void onDestroy() { web.destroy(); super.onDestroy(); }
    @Override public void onBackPressed() { web.evaluateJavascript("window.onBack ? onBack() : false", r -> { if (!"true".equals(r)) moveTaskToBack(true); }); }

    /**
     * EN: Opens a link in the browser.
     * DE: Öffnet einen Link im Browser.
     * FR: Ouvre un lien dans le navigateur.
     */
    private void open(String u) {
        if (u.startsWith("http://") || u.startsWith("https://")) try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (ActivityNotFoundException e) { /* no browser | kein Browser | pas de navigateur */ }
    }

    /**
     * EN: Opened from a reminder: show the note as soon as the interface is ready.
     * DE: Aus einer Erinnerung heraus: die Notiz zeigen, sobald die Oberfläche bereit ist.
     * FR: Ouvert depuis un rappel : afficher la note dès que l'interface est prête.
     */
    private void openNote(Intent i) {
        if (i == null || !"de.notizen.OPEN".equals(i.getAction()) || i.getData() == null || (i.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return;
        note = i.getData().getSchemeSpecificPart();
        web.evaluateJavascript("typeof S !== 'undefined' && S.uname && androidNote()", null);
    }

    // ---------- EN: Shared from other apps | DE: Von anderen Apps geteilt | FR: Partagé depuis d'autres applications
    /**
     * EN: Text and pictures shared by other apps become a new note.
     * DE: Von anderen Apps geteilte Texte und Bilder werden eine neue Notiz.
     * FR: Les textes et images partagés par d'autres applications deviennent une nouvelle note.
     */
    private void take(Intent i) {
        String a = i == null ? null : i.getAction();
        boolean view = Intent.ACTION_VIEW.equals(a) && i.getData() != null;
        if (!view && !Intent.ACTION_SEND.equals(a) && !Intent.ACTION_SEND_MULTIPLE.equals(a) || (i.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return;
        List<Uri> us = new ArrayList<>();
        if (view) us.add(i.getData()); else if (a.equals(Intent.ACTION_SEND)) { Uri u = i.getParcelableExtra(Intent.EXTRA_STREAM); if (u != null) us.add(u); }
        else { List<Uri> l = i.getParcelableArrayListExtra(Intent.EXTRA_STREAM); if (l != null) us.addAll(l); }
        CharSequence t = i.getCharSequenceExtra(Intent.EXTRA_TEXT), h = i.getCharSequenceExtra(Intent.EXTRA_SUBJECT);
        String type = i.getType();
        setIntent(new Intent(Intent.ACTION_MAIN));
        new Thread(() -> {
            try {
                JSONObject j = new JSONObject().put("title", h == null ? "" : h.toString());
                String text = t == null ? "" : t.toString();
                JSONArray im = new JSONArray();
                for (Uri u : us) {
                    String mt = getContentResolver().getType(u);
                    if (mt == null) mt = String.valueOf(type);
                    try {
                        if (view || mt.matches("text/(x-v|v)?calendar|application/ics") || String.valueOf(u.getLastPathSegment()).toLowerCase(Locale.ROOT).endsWith(".ics")) { calendar(u); return; }
                        if (mt.startsWith("text/")) { try (InputStream in = input(u)) { byte[] d = Core.readAll(in); text += (text.isEmpty() ? "" : "\n") + new String(d, 0, Math.min(d.length, 500000), "UTF-8"); } }
                        else im.put(image(u));
                    } catch (Exception e) { android.util.Log.w("Notizen", "geteilt", e); j.put("error", "Ein Teil konnte nicht gelesen werden"); }
                }
                shared = j.put("text", text).put("images", im).toString();
                ui.post(() -> web.evaluateJavascript("typeof S !== 'undefined' && S.uname && androidShared()", null));
            } catch (JSONException e) { throw new RuntimeException(e); }
        }).start();
    }

    /**
     * EN: Passes a calendar file to the interface, which asks what to do with it.
     * DE: Gibt eine Kalenderdatei an die Oberfläche, die dann fragt, was damit geschehen soll.
     * FR: Transmet un fichier d'agenda à l'interface, qui demande quoi en faire.
     */
    private void calendar(Uri u) throws Exception {
        byte[] d;
        try (InputStream in = input(u)) { d = Core.readAll(in); }
        String name = "";
        try (android.database.Cursor c = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) { if (c != null && c.moveToFirst() && c.getString(0) != null) name = c.getString(0); }
        catch (RuntimeException e) { /* without name | ohne Namen | sans nom */ }
        shared = new JSONObject().put("ics", Ics.decode(d)).put("name", name).toString();
        ui.post(() -> web.evaluateJavascript("typeof S !== 'undefined' && S.uname && androidShared()", null));
    }

    /**
     * EN: Accepts only foreign contents, never paths to own files.
     * DE: Nimmt nur fremde Inhalte an, nie Pfade auf eigene Dateien.
     * FR: N'accepte que des contenus externes, jamais des chemins vers ses propres fichiers.
     */
    private InputStream input(Uri u) throws IOException {
        // EN: Accept only foreign contents, never paths to own files
        // DE: Nur fremde Inhalte annehmen, nie Pfade auf eigene Dateien
        // FR: N'accepter que des contenus externes, jamais des chemins vers ses fichiers
        if (!"content".equals(u.getScheme()) || "de.notizen.files".equals(u.getAuthority()) && !"kamera.jpg".equals(u.getLastPathSegment())) throw new IOException("Quelle");
        InputStream in = getContentResolver().openInputStream(u);
        if (in == null) throw new IOException("leer");
        return in;
    }

    /**
     * EN: Copies a picture into the store and returns its id.
     * DE: Übernimmt ein Bild in den Speicher und liefert die Kennung.
     * FR: Copie une image dans le stockage et renvoie son identifiant.
     */
    private String image(Uri u) throws Exception {
        byte[] d;
        try (InputStream in = input(u)) { d = Core.readAll(in); }
        // EN: e.g. HEIC
        // DE: z. B. HEIC
        // FR: p. ex. HEIC
        if (Core.mime(d) == null) {
            Bitmap b = BitmapFactory.decodeByteArray(d, 0, d.length);
            if (b == null) throw new IOException("kein Bild");
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.JPEG, 90, o);
            d = o.toByteArray();
        }
        return App.core.putImage(d);
    }

    /**
     * EN: Answer to the question about notifications. If Android no longer asks, the system settings open.
     * DE: Antwort auf die Frage nach Benachrichtigungen. Fragt Android nicht mehr, öffnen sich die Systemeinstellungen.
     * FR: Réponse à la question sur les notifications. Si Android ne demande plus, les réglages système s'ouvrent.
     */
    @Override public void onRequestPermissionsResult(int req, String[] p, int[] r) {
        if (req == 2 && r.length > 0 && !Bell.allowed() && Build.VERSION.SDK_INT >= 33 && !shouldShowRequestPermissionRationale("android.permission.POST_NOTIFICATIONS")) notifySettings();
        redraw();
    }
    private void notifySettings() {
        try { startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName())); }
        catch (ActivityNotFoundException e) { android.util.Log.w("Notizen", "Einstellungen", e); }
    }
    /**
     * EN: TV boxes without a save dialog: pass the backup to another app.
     * DE: TV-Boxen ohne Speichern-Dialog: die Sicherung an eine andere App geben.
     * FR: Boîtiers TV sans dialogue d'enregistrement : passer la sauvegarde à une autre application.
     */
    private void shareBackup(String name) {
        try {
            File f = Bilder.ics(this, name);
            try (OutputStream o = new BufferedOutputStream(new FileOutputStream(f))) { App.core.backup(o); }
            Uri u = Bilder.uri(f.getName());
            Intent i = new Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.setClipData(ClipData.newRawUri("Sicherung", u));
            ui.post(() -> { try { startActivity(Intent.createChooser(i, null)); } catch (ActivityNotFoundException e) { say("Keine passende App gefunden"); } });
        } catch (Exception e) { android.util.Log.w("Notizen", "Sicherung", e); say("Speichern fehlgeschlagen"); }
    }
    private void say(String german) { ui.post(() -> web.evaluateJavascript("toast(tr(" + JSONObject.quote(german) + "))", null)); }
    private void choose(Intent i, int req) { ui.post(() -> { try { startActivityForResult(i, req); } catch (ActivityNotFoundException e) { say("Keine passende App gefunden"); } }); }
    private void redraw() { web.evaluateJavascript("typeof S !== 'undefined' && S.uname && drawList()", null); }
    @Override protected void onResume() { super.onResume(); redraw(); }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (res != RESULT_OK) return;
        if (req == 9 && data != null && data.getData() != null) new Thread(() -> { try { calendar(data.getData()); } catch (Exception e) { android.util.Log.w("Notizen", "Kalender", e); say("Ein Teil konnte nicht gelesen werden"); } }).start();
        if (req == 10 && data != null && data.getData() != null && save != null) {
            String t = save; save = null;
            new Thread(() -> { try (OutputStream o = getContentResolver().openOutputStream(data.getData(), "wt")) { o.write(t.getBytes("UTF-8")); o.flush(); say("Gespeichert"); } catch (Exception e) { android.util.Log.w("Notizen", "Kalender", e); say("Speichern fehlgeschlagen"); } }).start();
        }
        if (req == 12 && data != null && data.getData() != null) new Thread(() -> {
            try (OutputStream o = new BufferedOutputStream(getContentResolver().openOutputStream(data.getData(), "wt"))) { App.core.backup(o); o.flush(); say("Gespeichert"); } catch (Exception e) { android.util.Log.w("Notizen", "Sicherung", e); say("Speichern fehlgeschlagen"); }
        }).start();
        if (req == 13 && data != null && data.getData() != null) new Thread(() -> {
            File d = App.core.backupDir(); d.mkdirs();
            try (InputStream in = input(data.getData()); OutputStream o = new FileOutputStream(new File(d, "notizen-import.zip"))) { Core.copy(in, o); ui.post(() -> web.evaluateJavascript("window.androidBackup && androidBackup()", null)); } catch (Exception e) { android.util.Log.w("Notizen", "Sicherung", e); say("Ein Teil konnte nicht gelesen werden"); }
        }).start();
        if (req == 11 && data != null && data.getData() != null) try (android.database.Cursor c = getContentResolver().query(data.getData(), new String[]{android.provider.ContactsContract.CommonDataKinds.Email.DISPLAY_NAME, android.provider.ContactsContract.CommonDataKinds.Email.ADDRESS}, null, null, null)) {
            if (c != null && c.moveToFirst()) web.evaluateJavascript("androidMail(" + JSONObject.quote(String.valueOf(c.getString(0))) + "," + JSONObject.quote(String.valueOf(c.getString(1))) + ")", null);
        } catch (RuntimeException e) { android.util.Log.w("Notizen", "Kontakt", e); }
        if (req != 7 && req != 8) return;
        List<Uri> us = new ArrayList<>();
        // EN: some camera apps additionally return only a small preview
        // DE: manche Kamera-Apps liefern zusätzlich nur ein kleines Vorschaubild
        // FR: certaines applications photo ne renvoient en plus qu'un petit aperçu
        if (req == 8) us.add(Bilder.uri("kamera.jpg"));
        else if (data != null && data.getClipData() != null) for (int i = 0; i < data.getClipData().getItemCount(); i++) us.add(data.getClipData().getItemAt(i).getUri());
        else if (data != null && data.getData() != null) us.add(data.getData());
        new Thread(() -> {
            JSONArray a = new JSONArray();
            for (Uri u : us) try { a.put(image(u)); } catch (Exception e) { android.util.Log.w("Notizen", "Bild", e); }
            Bilder.camera(this).delete();
            ui.post(() -> web.evaluateJavascript(a.length() == 0 ? "toast(tr('Dieses Bild kann nicht gelesen werden'))" : "androidImages(" + a + ")", null));
        }).start();
    }

    /**
     * EN: Colours the system bars.
     * DE: Färbt die Systemleisten.
     * FR: Colore les barres système.
     */
    private void bar(int color) {
        Window w = getWindow();
        w.setStatusBarColor(color); w.setNavigationBarColor(color);
        boolean light = Color.luminance(color) > 0.45;
        int f = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR, v = w.getDecorView().getSystemUiVisibility();
        w.getDecorView().setSystemUiVisibility(light ? v | f : v & ~f);
    }

    /**
     * EN: Bridge to the interface; only the own page runs in the WebView.
     * DE: Brücke zur Oberfläche; im WebView läuft nur die eigene Seite.
     * FR: Pont vers l'interface ; seule la page propre s'exécute dans la WebView.
     */
    class Js {
        int pane() { return Color.parseColor(dark ? "#1a1f1e" : "#fbfcfb"); }
        @JavascriptInterface public void bars(boolean d) { dark = d; ui.post(() -> { bar(pane()); web.setBackgroundColor(pane()); }); }
        @JavascriptInterface public void tint(String rgb) {
            ui.post(() -> {
                try { String[] p = rgb.replaceAll("[^0-9,]", "").split(","); bar(p.length < 3 ? pane() : Color.rgb(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]))); if (p.length >= 3) getWindow().setNavigationBarColor(pane()); }
                catch (NumberFormatException e) { bar(pane()); }
            });
        }
        @JavascriptInterface public String shared() { String s = shared; shared = null; return s == null ? "" : s; }
        @JavascriptInterface public void link(String u) { ui.post(() -> open(u)); }
        @JavascriptInterface public void live(boolean on) {
            ui.post(() -> { if (on && Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1); App.live(on); });
        }
        @JavascriptInterface public void copy(String t) { ui.post(() -> getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Notiz", t))); }
        @JavascriptInterface public void share(String title, String text, String imgs) {
            ui.post(() -> {
                ArrayList<Uri> us = new ArrayList<>();
                ClipData cd = null;
                for (String i : imgs.split(",")) if (!i.isEmpty()) try {
                    String m = Core.mime(Core.bytes(App.core.image(i)));
                    Uri u = Bilder.uri(i + (m.endsWith("png") ? ".png" : m.endsWith("gif") ? ".gif" : m.endsWith("webp") ? ".webp" : ".jpg"));
                    us.add(u);
                    if (cd == null) cd = ClipData.newRawUri("Bild", u); else cd.addItem(new ClipData.Item(u));
                } catch (Exception e) { /* picture not there yet | Bild noch nicht da | image pas encore là */ }
                Intent i = new Intent(us.size() > 1 ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND).setType(us.isEmpty() ? "text/plain" : "image/*");
                if (!title.isEmpty()) i.putExtra(Intent.EXTRA_SUBJECT, title);
                i.putExtra(Intent.EXTRA_TEXT, title.isEmpty() ? text : title + "\n\n" + text);
                if (us.size() == 1) i.putExtra(Intent.EXTRA_STREAM, us.get(0)); else if (us.size() > 1) i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, us);
                if (cd != null) { i.setClipData(cd); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); }
                startActivity(Intent.createChooser(i, null));
            });
        }
        // EN: Calendar files: choose, save, send. Picking an address needs no permission for the contacts.
        // DE: Kalenderdateien: wählen, speichern, verschicken. Eine Adresse auszuwählen braucht kein Recht auf die Kontakte.
        // FR: Fichiers d'agenda : choisir, enregistrer, envoyer. Choisir une adresse n'exige aucun droit sur les contacts.
        @JavascriptInterface public void pickIcs() { choose(new Intent(Intent.ACTION_GET_CONTENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), 9); }
        // EN: backup as a file outside the app, and back
        // DE: Sicherung als Datei außerhalb der App, und zurück
        // FR: sauvegarde en fichier hors de l'application, et retour
        @JavascriptInterface public void saveBackup() {
            String name = "notizen-" + new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date()) + ".zip";
            ui.post(() -> {
                try { startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, name), 12); }
                catch (ActivityNotFoundException e) { new Thread(() -> shareBackup(name)).start(); }
            });
        }
        @JavascriptInterface public void pickBackup() { choose(new Intent(Intent.ACTION_GET_CONTENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), 13); }
        @JavascriptInterface public void solo(boolean on) { App.solo(on); }
        @JavascriptInterface public void pickMail() { choose(new Intent(Intent.ACTION_PICK, android.provider.ContactsContract.CommonDataKinds.Email.CONTENT_URI), 11); }
        @JavascriptInterface public void saveIcs(String text, String name) {
            save = text;
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/calendar").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, name);
            // EN: some TV boxes have no save dialog, then the share menu helps | DE: manche TV-Boxen haben keinen Speichern-Dialog, dann hilft das Teilen-Menü | FR: certains boîtiers TV n'ont pas de dialogue d'enregistrement, le menu de partage aide alors
            if (i.resolveActivity(getPackageManager()) == null) sendIcs(text, name, "", name, ""); else choose(i, 10);
        }
        @JavascriptInterface public void sendIcs(String text, String name, String mails, String subject, String body) {
            ui.post(() -> {
                try {
                    File f = Bilder.ics(MainActivity.this, name);
                    Core.write(f, text.getBytes("UTF-8"));
                    Uri u = Bilder.uri(f.getName());
                    Intent i = new Intent(Intent.ACTION_SEND).setType("text/calendar").putExtra(Intent.EXTRA_STREAM, u).putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, body).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    if (!mails.isEmpty()) i.putExtra(Intent.EXTRA_EMAIL, mails.split(","));
                    i.setClipData(ClipData.newRawUri("Termin", u));
                    startActivity(Intent.createChooser(i, null).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, new ComponentName[]{getComponentName()}));
                } catch (IOException | ActivityNotFoundException e) { say("Keine passende App gefunden"); }
            });
        }
        @JavascriptInterface public String note() { String s = note; note = null; return s == null ? "" : s; }
        @JavascriptInterface public boolean canNotify() { return Bell.allowed(); }
        @JavascriptInterface public void askNotify() {
            ui.post(() -> {
                if (Bell.allowed()) return;
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
                else notifySettings();
            });
        }
        /**
         * EN: Photo with the camera app; the result is stored in Bilder.camera().
         * DE: Foto mit der Kamera-App; das Ergebnis liegt in Bilder.camera().
         * FR: Photo avec l'application appareil photo ; résultat dans Bilder.camera().
         */
        @JavascriptInterface public void camera() {
            ui.post(() -> {
                Bilder.camera(MainActivity.this).delete();
                Uri u = Bilder.uri("kamera.jpg");
                Intent k = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, u).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                k.setClipData(ClipData.newRawUri("Foto", u));
                try { startActivityForResult(k, 8); }
                catch (ActivityNotFoundException e) { web.evaluateJavascript("toast(tr('Keine passende App gefunden'))", null); }
            });
        }
        @JavascriptInterface public void pick() {
            ui.post(() -> {
                Intent g = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                try { startActivityForResult(Intent.createChooser(g, null), 7); }
                catch (ActivityNotFoundException e) { web.evaluateJavascript("toast(tr('Keine passende App gefunden'))", null); }
            });
        }
    }
}
