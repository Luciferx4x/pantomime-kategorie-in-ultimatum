package de.zeitkreis.app;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Gibt einzelne Dateien aus cache/share zum Teilen frei, sonst nichts. */
public class Files extends ContentProvider {
    static Uri put(Context c, String name, byte[] b) throws IOException {
        File d = new File(c.getCacheDir(), "share"); d.mkdirs();
        name = name.replaceAll("[^\\p{L}\\d ._-]", "").trim();
        try (FileOutputStream o = new FileOutputStream(new File(d, name))) { o.write(b); }
        return uri(c, name);
    }
    private static Uri uri(Context c, String n) { return new Uri.Builder().scheme("content").authority(c.getPackageName() + ".files").appendPath(n).build(); }
    private static Intent share(Context c, Uri u, String type, String title) {
        Intent i = new Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClipData(ClipData.newRawUri(title, u));
        return Intent.createChooser(i, title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }
    static Intent shareIcs(Context c, String name, Collection<Ev> l) {
        String n = name.replaceAll("[^\\p{L}\\d ._-]", "").trim();
        try { return share(c, put(c, (n.isEmpty() ? "Termin" : n.substring(0, Math.min(40, n.length()))) + ".ics", Ics.write(name, l).getBytes(StandardCharsets.UTF_8)), "text/calendar", "Kalenderdatei teilen"); } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    static Intent sharePic(Context c, byte[] b) throws IOException { return share(c, put(c, "Bild.jpg", b), "image/jpeg", "Bild teilen"); }
    /** Leere Datei, in die nur die Kamera-App schreiben darf. */
    static Uri camera(Context c) { cameraFile(c).getParentFile().mkdirs(); cameraFile(c).delete(); return uri(c, "kamera.jpg"); }
    static File cameraFile(Context c) { return new File(new File(c.getCacheDir(), "share"), "kamera.jpg"); }
    static Intent shareBackup(Context c, String s) throws IOException { return share(c, put(c, "Zeitkreis-Sicherung-" + java.time.LocalDate.now() + ".json", s.getBytes(StandardCharsets.UTF_8)), "application/json", "Sicherung speichern oder senden"); }
    static final String UPDATE = "update.apk";
    static Uri update(Context c) { return uri(c, UPDATE); }
    static Intent shareApp(Context c) { return share(c, uri(c, "Zeitkreis-" + BuildConfig.VERSION_NAME + ".apk"), "application/vnd.android.package-archive", "Zeitkreis weitergeben"); }

    private File file(Uri u) throws FileNotFoundException {
        String n = u.getLastPathSegment();
        if (n == null || n.contains("/") || n.contains("..")) throw new FileNotFoundException();
        return n.endsWith(".apk") && !n.equals(UPDATE) ? new File(getContext().getApplicationInfo().sourceDir) : new File(new File(getContext().getCacheDir(), "share"), n);
    }
    @Override public ParcelFileDescriptor openFile(Uri u, String m) throws FileNotFoundException { if (!m.equals("r") && "kamera.jpg".equals(u.getLastPathSegment())) return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.parseMode(m)); if (!m.equals("r")) throw new FileNotFoundException("nur lesen"); return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.MODE_READ_ONLY); }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        try { c.addRow(new Object[]{u.getLastPathSegment(), file(u).length()}); } catch (FileNotFoundException ignored) { }
        return c;
    }
    @Override public String getType(Uri u) { String n = "" + u.getLastPathSegment(); return n.endsWith(".ics") ? "text/calendar" : n.endsWith(".jpg") ? "image/jpeg" : n.endsWith(".apk") ? "application/vnd.android.package-archive" : "application/json"; }
    @Override public boolean onCreate() { return true; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
