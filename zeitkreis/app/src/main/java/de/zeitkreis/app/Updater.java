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

    /** Ab Android 12 geht es ohne Nachfrage, wenn Zeitkreis sich schon einmal selbst installiert hat. */
    static boolean silent(Context c) {
        if (Build.VERSION.SDK_INT < 31 || !allowed(c) || S.on("tmp_updLoud", false)) return false;
        try { return c.getPackageName().equals(c.getPackageManager().getInstallSourceInfo(c.getPackageName()).getInstallingPackageName()); } catch (android.content.pm.PackageManager.NameNotFoundException e) { return false; }
    }
    static String how(Context c) { return !allowed(c) ? "Braucht unten einmal deine Erlaubnis" : silent(c) ? "Läuft von selbst, sobald du die App verlässt" : Build.VERSION.SDK_INT >= 31 ? "Beim nächsten Update tippst du einmal auf „Installieren“, danach geht es von selbst" : "Android fragt bei jedem Update einmal nach"; }

    private static volatile Info ready;
    private static boolean busy;
    private static boolean due(long hours) { return S.on("autoUpdate", true) && !source().isEmpty() && System.currentTimeMillis() - S.p.getLong("tmp_upd", 0) > hours * 3600000L; }
    /** Merkt sich nur geglückte Prüfungen; ohne Netz geht es beim nächsten Mal weiter. */
    private static Info look() throws Exception { Info i = check(); S.p.edit().putLong("tmp_upd", System.currentTimeMillis()).apply(); ready = i; return i; }
    /** Je Version höchstens einmal am Tag nachfragen. */
    private static boolean ask(Info i, String key) { String k = i.code + "@" + java.time.LocalDate.now(); if (S.p.getString(key, "").equals(k)) return false; S.p.edit().putString(key, k).apply(); return true; }

    /** App geöffnet: nachsehen. Muss Android erst fragen, dann gleich hier, sonst still beim Verlassen. */
    static void opened(MainActivity a) {
        if (ready == null && !due(3) || !S.on("autoUpdate", true)) return;
        Net.bg.execute(() -> {
            Info i = ready;
            try { if (i == null) i = look(); } catch (Exception e) { return; }
            Info f = i;
            if (f == null || silent(a)) return;
            a.runOnUiThread(() -> {
                if (a.isFinishing() || App.visible == 0 || !a.hasWindowFocus() || !ask(f, "tmp_updAsk")) return;
                String t = f.notes.isEmpty() ? "Deine Termine bleiben erhalten." : f.notes;
                if (!allowed(a)) Ui.confirm(a, "Version " + f.name + " ist da", t + "\n\nDamit Zeitkreis sich selbst aktualisieren darf, schalte auf der nächsten Seite „Installation erlauben“ ein.", "Weiter", () -> { S.p.edit().remove("tmp_updAsk").apply(); askPermission(a); });
                else Ui.confirm(a, "Version " + f.name + " ist da", t, "Installieren", () -> { Ui.toast(a, "Update wird geladen ..."); Net.bg.execute(() -> run(a.getApplicationContext(), f, true)); });
            });
        });
    }
    /** App verlassen: jetzt stört ein stilles Update niemanden. */
    static void left(Context c) {
        if (ready == null || !S.on("autoUpdate", true) || !silent(c)) return;
        new Handler(Looper.getMainLooper()).postDelayed(() -> { Info i = ready; if (App.visible == 0 && i != null) Net.bg.execute(() -> { if (App.visible == 0) run(c, i, false); }); }, 4000);
    }
    private static void run(Context c, Info i, boolean say) {
        synchronized (Updater.class) { if (busy) return; busy = true; }
        try { install(c, i); } catch (Exception e) { if (say) new Handler(Looper.getMainLooper()).post(() -> android.widget.Toast.makeText(c, "Update nicht möglich: " + e.getMessage(), android.widget.Toast.LENGTH_LONG).show()); }
        finally { synchronized (Updater.class) { busy = false; } }
    }

    /** Hintergrund, alle paar Stunden. */
    static void daily(Context c) {
        if (App.visible > 0) return; // nicht installieren, während jemand die App benutzt
        if (ready == null && !due(6) || !S.on("autoUpdate", true)) return;
        try {
            Info i = ready != null ? ready : look();
            if (i == null) return;
            if (silent(c)) run(c, i, false);
            else if (!ask(i, "tmp_updNote")) return;
            else if (allowed(c)) run(c, i, false);
            else Rem.notify(c, 7, Rem.CH_SHARED, "Update " + i.name + " ist da", "Tippen und einmal „Installation erlauben“ einschalten. Danach geht es automatisch.", null, 0);
        } catch (Exception ignored) { }
    }
}
