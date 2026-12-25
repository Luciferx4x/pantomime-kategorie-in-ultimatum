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
    static Info check() throws Exception { Info i = newest(); return i.code > BuildConfig.VERSION_CODE ? i : null; }
    static Info newest() throws Exception {
        String u = resolve(source());
        if (!u.startsWith("https://")) throw new IOException("Es ist noch kein Update-Server eingetragen");
        return parse(Net.get(u), u);
    }

    /** Lädt die APK und prüft sie. Liegt sie schon da, geht es sofort weiter. */
    private static synchronized File load(Context c, Info i) throws Exception {
        File d = new File(c.getCacheDir(), "share"), f = new File(d, Files.UPDATE), t = new File(d, "update.tmp"); d.mkdirs();
        if (f.exists() && sha(new FileInputStream(f), null).equals(i.sha)) return f;
        HttpURLConnection h = Net.open(i.url);
        try { if (!sha(h.getInputStream(), new FileOutputStream(t)).equals(i.sha)) throw new IOException("Prüfsumme stimmt nicht, Update abgebrochen"); } finally { h.disconnect(); }
        if (!t.renameTo(f)) throw new IOException("Kein Platz zum Speichern");
        return f;
    }
    private static String sha(InputStream in, OutputStream out) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream x = in; OutputStream y = out) { byte[] b = new byte[65536]; for (int n; (n = x.read(b)) > 0; ) { md.update(b, 0, n); if (y != null) y.write(b, 0, n); } }
        return Sync.hex(md.digest());
    }
    /** Das normale Installationsfenster des Handys. Xiaomi (HyperOS, MIUI) weist die andere Art stillschweigend ab. */
    static Intent window(Context c) {
        android.net.Uri u = Files.update(c);
        for (String p : new String[]{"com.miui.packageinstaller", "com.google.android.packageinstaller", "com.android.packageinstaller"}) try { c.grantUriPermission(p, u, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (RuntimeException ignored) { }
        Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(Intent.EXTRA_INSTALLER_PACKAGE_NAME, c.getPackageName());
        i.setClipData(ClipData.newRawUri("", u));
        return i;
    }
    /** Mit Fenster, wenn Android sowieso fragt; vor Android 7 nimmt das Fenster keine Datei aus der App an. */
    static void install(Context c, Info i, boolean quiet) throws Exception {
        File f = load(c, i);
        if (quiet || Build.VERSION.SDK_INT < 24) { session(c, f); return; }
        if (App.visible > 0) try { c.startActivity(window(c)); return; } catch (ActivityNotFoundException e) { session(c, f); return; }
        Rem.notify(c, 7, Rem.CH_SHARED, "Update " + i.name + " ist bereit", "Tippen zum Installieren. Deine Termine bleiben erhalten.", window(c));
    }
    private static void session(Context c, File f) throws Exception {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(c.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = pi.createSession(p);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite("app", 0, f.length())) { byte[] b = new byte[65536]; for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n); s.fsync(out); }
            int x = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            s.commit(PendingIntent.getBroadcast(c, id, new Intent(c, Receiver.class).setAction("install"), x).getIntentSender());
        } catch (Exception e) { try { pi.abandonSession(id); } catch (RuntimeException ignored) { } throw e; }
    }

    private static Info waiting; // Erlaubnis fehlt noch
    /** Jemand hat auf Installieren getippt. Fehlt die Erlaubnis, geht es nach dem Einschalten von selbst weiter. */
    static void start(Activity a, Info i) {
        if (!allowed(a)) { waiting = i; askPermission(a); return; }
        waiting = null;
        Ui.toast(a, "Update wird geladen ...");
        Net.bg.execute(() -> run(a.getApplicationContext(), i, true));
    }
    static void resumed(Activity a) { Info i = waiting; if (i != null && allowed(a)) start(a, i); }

    static boolean allowed(Context c) { return Build.VERSION.SDK_INT < 26 || c.getPackageManager().canRequestPackageInstalls(); }
    static void askPermission(Activity a) { if (Build.VERSION.SDK_INT >= 26) a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName()))); }

    static boolean xiaomi() { return (Build.MANUFACTURER + " " + Build.BRAND).toLowerCase(java.util.Locale.ROOT).matches(".*(xiaomi|redmi|poco|blackshark).*"); }
    /** Ab Android 12 geht es ohne Nachfrage, wenn Zeitkreis sich schon einmal selbst installiert hat. */
    static boolean silent(Context c) {
        if (Build.VERSION.SDK_INT < 31 || xiaomi() || !allowed(c) || S.on("tmp_updLoud", false)) return false;
        try { return c.getPackageName().equals(c.getPackageManager().getInstallSourceInfo(c.getPackageName()).getInstallingPackageName()); } catch (android.content.pm.PackageManager.NameNotFoundException e) { return false; }
    }
    static String how(Context c) { return !allowed(c) ? "Braucht unten einmal deine Erlaubnis" : silent(c) ? "Läuft von selbst, sobald du die App verlässt" : xiaomi() ? "Meldet sich von selbst, du tippst nur auf „Installieren“. Xiaomi erlaubt es nicht ganz ohne Tippen" : Build.VERSION.SDK_INT >= 31 && !S.on("tmp_updLoud", false) ? "Beim nächsten Update tippst du einmal auf „Installieren“, danach geht es von selbst" : "Android fragt bei jedem Update einmal nach"; }

    private static volatile Info ready;
    private static boolean busy;
    private static boolean due(long minutes) { return S.on("autoUpdate", true) && !source().isEmpty() && System.currentTimeMillis() - S.p.getLong("tmp_upd", 0) > minutes * 60000L; }
    /** Merkt sich nur geglückte Prüfungen; ohne Netz geht es beim nächsten Mal weiter. */
    private static Info look() throws Exception { Info i = check(); S.p.edit().putLong("tmp_upd", System.currentTimeMillis()).putString("tmp_updInfo", i == null ? "" : new JSONObject().put("c", i.code).put("n", i.name).put("u", i.url).put("s", i.sha).put("t", i.notes).toString()).apply(); ready = i; return i; }
    /** Gefundenes, noch nicht installiertes Update. Gilt auch nach einem Neustart der App. */
    static Info known() {
        if (ready != null) return ready;
        try { JSONObject o = new JSONObject(S.p.getString("tmp_updInfo", "")); if (o.getInt("c") <= BuildConfig.VERSION_CODE) return null; Info i = new Info(); i.code = o.getInt("c"); i.name = o.getString("n"); i.url = o.getString("u"); i.sha = o.getString("s"); i.notes = o.optString("t"); return i; } catch (JSONException e) { return null; }
    }
    /** Für den Hinweis oben in der App. Läuft das Update still, stört er nicht. */
    static Info pending(Context c) { return !S.on("autoUpdate", true) || silent(c) ? null : known(); }
    /** Je Version höchstens einmal am Tag nachfragen. */
    private static boolean ask(Info i, String key) { String k = i.code + "@" + java.time.LocalDate.now(); if (S.p.getString(key, "").equals(k)) return false; S.p.edit().putString(key, k).apply(); return true; }

    /** App geöffnet: nachsehen. Muss Android erst fragen, dann gleich hier, sonst still beim Verlassen. */
    static void opened(MainActivity a) {
        if (!S.on("autoUpdate", true) || known() == null && !due(5)) return;
        new Thread(() -> { // eigener Faden: das Laden der Events darf den Hinweis nicht aufhalten
            Info i = known();
            if (due(5)) try { i = look(); } catch (Exception e) { if (i == null) return; }
            Info f = i;
            if (f == null || silent(a)) return;
            a.runOnUiThread(() -> {
                if (!a.isFinishing()) a.banner();
                if (a.isFinishing() || App.visible == 0 || !a.hasWindowFocus() || !ask(f, "tmp_updAsk")) return;
                String t = f.notes.isEmpty() ? "Deine Termine bleiben erhalten." : f.notes;
                if (!allowed(a)) Ui.confirm(a, "Version " + f.name + " ist da", t + "\n\nDamit Zeitkreis sich selbst aktualisieren darf, schalte auf der nächsten Seite „Installation erlauben“ ein.", "Weiter", () -> start(a, f));
                else Ui.confirm(a, "Version " + f.name + " ist da", t, "Installieren", () -> start(a, f));
            });
        }).start();
    }
    /** App verlassen: jetzt stört ein stilles Update niemanden. */
    static void left(Context c) {
        if (ready == null || !S.on("autoUpdate", true) || !silent(c)) return;
        new Handler(Looper.getMainLooper()).postDelayed(() -> { Info i = ready; if (App.visible == 0 && i != null) Net.bg.execute(() -> { if (App.visible == 0) run(c, i, false); }); }, 4000);
    }
    private static boolean run(Context c, Info i, boolean say) {
        synchronized (Updater.class) { if (busy) return true; busy = true; }
        try { install(c, i, !say && silent(c)); return true; } catch (Exception e) { if (say) new Handler(Looper.getMainLooper()).post(() -> android.widget.Toast.makeText(c, "Update nicht möglich: " + e.getMessage(), android.widget.Toast.LENGTH_LONG).show()); return false; }
        finally { synchronized (Updater.class) { busy = false; } }
    }

    /** Hintergrund, alle paar Stunden. */
    static void daily(Context c) {
        if (App.visible > 0) return; // nicht installieren, während jemand die App benutzt
        if (!S.on("autoUpdate", true) || known() == null && !due(60)) return;
        try {
            Info i = due(60) ? look() : known();
            if (i == null) return;
            if (silent(c)) run(c, i, false);
            else if (!ask(i, "tmp_updNote")) return;
            else if (allowed(c)) { if (!run(c, i, false)) S.p.edit().remove("tmp_updNote").apply(); }
            else Rem.notify(c, 7, Rem.CH_SHARED, "Update " + i.name + " ist da", "Tippen und einmal „Installation erlauben“ einschalten. Danach geht es automatisch.", null, 0);
        } catch (Exception ignored) { }
    }
}
