package de.zeitkreis.app;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import android.app.*;
import android.content.Intent;
import android.view.*;
import android.widget.TextView;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;

/** Wann das Update fragt und wann es still laufen darf. */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 34)
public class UpdateTest {
    Application app;
    static void set(Object v) throws Exception { java.lang.reflect.Field f = Updater.class.getDeclaredField("ready"); f.setAccessible(true); f.set(null, v); }
    @Before public void up() throws Exception {
        app = RuntimeEnvironment.getApplication(); S.p = null; S.init(app); Store.resetForTest(); S.put("welcomed", true); S.put("tmp_calAsked", true);
        S.p.edit().putLong("tmp_upd", System.currentTimeMillis()).putLong("tmp_disc", System.currentTimeMillis()).putInt("tmp_discV", BuildConfig.VERSION_CODE).commit();
        Updater.Info i = new Updater.Info(); i.code = 99; i.name = "9.9"; i.url = "https://127.0.0.1:1/x.apk"; i.sha = "00"; i.notes = "Neues"; set(i);
    }
    @After public void down() throws Exception { set(null); }
    static String text(View v) { StringBuilder b = new StringBuilder(); if (v instanceof TextView) b.append(((TextView) v).getText()).append('\n'); if (v instanceof ViewGroup) for (int k = 0; k < ((ViewGroup) v).getChildCount(); k++) b.append(text(((ViewGroup) v).getChildAt(k))); return b.toString(); }
    static String dialog() throws Exception { for (int k = 0; k < 15; k++) { Thread.sleep(20); shadowOf(android.os.Looper.getMainLooper()).idle(); } Dialog d = ShadowDialog.getLatestDialog(); return d == null || !d.isShowing() ? "" : text(d.getWindow().getDecorView()); }
    void allow(boolean on) { shadowOf(app.getPackageManager()).setCanRequestPackageInstalls(on); }

    @Test public void asks() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().windowFocusChanged(true).get();
        ShadowDialog.reset();
        allow(false); Updater.opened(a); String t = dialog(); assertTrue(t, t.contains("Version 9.9 ist da") && t.contains("Installation erlauben"));
        ShadowDialog.getLatestDialog().dismiss(); Updater.opened(a); assertEquals("einmal am Tag reicht", "", dialog());
        S.p.edit().remove("tmp_updAsk").commit(); allow(true); Updater.opened(a); t = dialog(); assertTrue(t, t.contains("Installieren") && t.contains("Neues"));
        ShadowDialog.getLatestDialog().dismiss(); S.p.edit().remove("tmp_updAsk").commit(); S.put("autoUpdate", false); Updater.opened(a); assertEquals("ausgeschaltet", "", dialog());
    }
    /** Auch wenn man das Fenster wegtippt oder die App neu startet, bleibt der Hinweis oben stehen, bis installiert ist. */
    @Test public void banner() throws Exception {
        allow(true);
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get(); assertTrue(text(a.root).contains("Version 9.9 ist da"));
        set(null); a.refresh(); assertFalse(text(a.root).contains("ist da"));
        S.p.edit().putString("tmp_updInfo", "{\"c\":99,\"n\":\"9.9\",\"u\":\"https://x/a.apk\",\"s\":\"00\",\"t\":\"Neues\"}").commit(); a.refresh(); assertTrue(text(a.root).contains("Version 9.9 ist da"));
        S.put("autoUpdate", false); a.refresh(); assertFalse(text(a.root).contains("ist da")); S.put("autoUpdate", true);
        S.p.edit().putString("tmp_updInfo", "{\"c\":" + BuildConfig.VERSION_CODE + ",\"n\":\"x\",\"u\":\"\",\"s\":\"\"}").commit(); a.refresh(); assertFalse("schon installiert", text(a.root).contains("ist da"));
    }
    /** Fertig geladen, Finger auf Installieren: das Fenster des Handys geht auf und darf die neue APK lesen, nicht die eigene. */
    @Test public void window() throws Exception {
        java.io.File d = new java.io.File(app.getCacheDir(), "share"); d.mkdirs(); byte[] b = "neue Version".getBytes("UTF-8");
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(new java.io.File(d, "update.apk"))) { o.write(b); }
        Updater.Info i = new Updater.Info(); i.code = 99; i.name = "9.9"; i.url = "https://127.0.0.1:1/x.apk"; i.sha = Sync.hex(java.security.MessageDigest.getInstance("SHA-256").digest(b));
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        while (shadowOf(app).getNextStartedActivity() != null) { }
        allow(false); Updater.start(a, i); dialog(); Intent q = shadowOf(app).getNextStartedActivity(); assertEquals(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, q.getAction());
        allow(true); Updater.resumed(a); dialog(); q = shadowOf(app).getNextStartedActivity(); assertNotNull("geht nach der Erlaubnis von selbst weiter", q);
        assertEquals(Intent.ACTION_VIEW, q.getAction()); assertEquals("application/vnd.android.package-archive", q.getType()); assertTrue((q.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
        Robolectric.setupContentProvider(Files.class, "de.zeitkreis.app.files");
        try (java.io.InputStream in = app.getContentResolver().openInputStream(q.getData())) { assertArrayEquals(b, Net.all(in, 1000)); }
    }
    @Test public void xiaomi() throws Exception {
        shadowOf(app.getPackageManager()).setInstallSourceInfo(app.getPackageName(), app.getPackageName(), app.getPackageName()); allow(true);
        org.robolectric.shadows.ShadowBuild.setManufacturer("Xiaomi"); assertFalse(Updater.silent(app)); assertTrue(Updater.how(app).contains("Xiaomi"));
    }
    @Test public void silent() throws Exception {
        allow(true); assertFalse("von Hand installiert", Updater.silent(app));
        shadowOf(app.getPackageManager()).setInstallSourceInfo(app.getPackageName(), app.getPackageName(), app.getPackageName());
        assertTrue(Updater.silent(app)); assertTrue(Updater.how(app).contains("von selbst"));
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().windowFocusChanged(true).get(); ShadowDialog.reset();
        Updater.opened(a); assertEquals("stört nicht", "", dialog());
        // Handy fragt trotzdem: danach nicht bei jedem Verlassen neu
        new Receiver().onReceive(app, new Intent("install").putExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION));
        assertFalse(Updater.silent(app));
        allow(false); assertFalse(Updater.silent(app));
    }
}
