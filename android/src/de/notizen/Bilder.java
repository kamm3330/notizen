package de.notizen;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

/**
 * EN: Passes single pictures to other apps and receives camera photos. Access only with permission for the single file.
 * DE: Gibt einzelne Bilder an andere Apps weiter und nimmt Kamerafotos entgegen. Zugriff nur mit Einzelerlaubnis.
 * FR: Transmet des images isolées à d'autres applications et reçoit les photos. Accès uniquement avec autorisation par fichier.
 */
public class Bilder extends ContentProvider {
    static Uri uri(String name) { return Uri.parse("content://de.notizen.files/" + name); }
    static File camera(Context c) { return new File(c.getCacheDir(), "kamera.jpg"); }
    /** EN: calendar file to send. DE: Kalenderdatei zum Verschicken. FR: fichier d'agenda à envoyer. */
    static File ics(Context c, String name) { File d = new File(c.getCacheDir(), "ics"); d.mkdirs(); return new File(d, name.replaceAll("[^\\w.-]", "_")); }
    private File file(Uri u) throws FileNotFoundException {
        String n = u.getLastPathSegment();
        if ("kamera.jpg".equals(n)) return camera(getContext());
        if (n != null && n.matches("[\\w-]+\\.(ics|zip)")) return ics(getContext(), n);
        if (n != null && n.matches("[0-9a-f]{40}\\.(jpg|png|gif|webp)")) return new File(getContext().getFilesDir(), "notizen/images/" + n.substring(0, 40));
        throw new FileNotFoundException();
    }
    @Override public boolean onCreate() { return true; }
    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        boolean cam = "kamera.jpg".equals(u.getLastPathSegment());
        return ParcelFileDescriptor.open(file(u), cam ? ParcelFileDescriptor.parseMode(mode) : ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public String getType(Uri u) { String s = String.valueOf(u.getLastPathSegment()); return s.endsWith(".zip") ? "application/zip" : s.endsWith(".ics") ? "text/calendar" : s.endsWith("png") ? "image/png" : s.endsWith("gif") ? "image/gif" : s.endsWith("webp") ? "image/webp" : "image/jpeg"; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        try { c.addRow(new Object[]{u.getLastPathSegment(), file(u).length()}); } catch (FileNotFoundException e) { /* empty | leer | vide */ }
        return c;
    }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
