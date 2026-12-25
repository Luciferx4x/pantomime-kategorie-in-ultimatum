package de.zeitkreis.app;

import android.app.*;
import android.content.*;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import java.io.*;
import java.net.HttpURLConnection;
import java.security.MessageDigest;
import org.json.*;

/** Selbst-Update: version.json lesen, APK laden, Prüfsumme vergleichen, von Android installieren lassen. */
final class Updater {
    static final class Info { int code; String name = "", url = "", sha = "", notes = ""; }

    static String source() { String s = S.str("updateUrl", "").trim(); return s.isEmpty() ? BuildConfig.UPDATE_URL : s; }
    /** "name/repo" steht für die neueste Veröffentlichung auf GitHub. */
    static String resolve(String s) {
        s = s.trim().replaceFirst("^https://github\\.com/([^/]+/[^/]+?)(?:\\.git)?/?$", "$1");
        return s.matches("[\\w.-]+/[\\w.-]+") ? "https://github.com/" + s + "/releases/latest/download/version.json" : s;
    }
    static Info parse(String json, String base) throws Exception {
        JSONObject o = new JSONObject(json);
        Info i = new Info();
        i.code = o.getInt("versionCode"); i.name = o.optString("versionName"); i.notes = o.optString("notes"); i.sha = o.getString("sha256").toLowerCase(java.util.Locale.ROOT);
        i.url = new java.net.URL(new java.net.URL(base), o.getString("url")).toString();
        if (!i.url.startsWith("https://")) throw new IOException("Update-Adresse muss mit https beginnen");
        return i;
    }
    /** null = aktuell. */
    static Info check() throws Exception {
        String u = resolve(source());
        if (!u.startsWith("https://")) throw new IOException("Es ist noch kein Update-Server eingetragen");
        Info i = parse(Net.get(u), u);
        return i.code > BuildConfig.VERSION_CODE ? i : null;
    }

    static void install(Context c, Info i) throws Exception {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(c.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = pi.createSession(p);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            HttpURLConnection h = Net.open(i.url);
            try (InputStream in = h.getInputStream(); OutputStream out = s.openWrite("app", 0, -1)) {
                byte[] b = new byte[65536];
                for (int n; (n = in.read(b)) > 0; ) { out.write(b, 0, n); md.update(b, 0, n); }
                s.fsync(out);
            } finally { h.disconnect(); }
            if (!Sync.hex(md.digest()).equals(i.sha)) { s.abandon(); throw new IOException("Prüfsumme stimmt nicht, Update abgebrochen"); }
            int f = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            s.commit(PendingIntent.getBroadcast(c, id, new Intent(c, Receiver.class).setAction("install"), f).getIntentSender());
        } catch (Exception e) { try { pi.abandonSession(id); } catch (RuntimeException ignored) { } throw e; }
    }

    static boolean allowed(Context c) { return Build.VERSION.SDK_INT < 26 || c.getPackageManager().canRequestPackageInstalls(); }
    static void askPermission(Activity a) { if (Build.VERSION.SDK_INT >= 26) a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName()))); }

    /** Hintergrund: höchstens einmal am Tag. */
    static void daily(Context c) {
        if (App.visible > 0) return; // nicht installieren, während jemand die App benutzt
        if (!S.on("autoUpdate", true) || source().isEmpty() || System.currentTimeMillis() - S.p.getLong("tmp_upd", 0) < 20 * 3600000L) return;
        S.p.edit().putLong("tmp_upd", System.currentTimeMillis()).apply();
        try {
            Info i = check();
            if (i == null) return;
            if (allowed(c)) install(c, i);
            else Rem.notify(c, 7, Rem.CH_SHARED, "Update " + i.name + " ist da", "Tippen und unter „Mehr“ installieren", null, 0);
        } catch (Exception ignored) { }
    }
}
