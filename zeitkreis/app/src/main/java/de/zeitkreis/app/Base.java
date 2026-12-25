package de.zeitkreis.app;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Gemeinsame Grundlage aller Bildschirme: Design, Ränder, Kopfzeile. */
abstract class Base extends Activity implements Store.Listener {
    Store st;
    LinearLayout root;
    private int look;
    private final Map<Integer, Runnable> perms = new HashMap<>();
    interface Result { void got(Intent i); }
    private final Map<Integer, Result> results = new HashMap<>();
    private int next = 10;

    @Override protected void attachBaseContext(Context c) {
        S.init(c);
        Configuration f = new Configuration(c.getResources().getConfiguration());
        f.fontScale *= S.num("font", 100) / 100f;
        super.attachBaseContext(c.createConfigurationContext(f));
    }
    static int lookNow() { return S.num("look", 0); }
    static void relook() { S.put("look", lookNow() + 1); }

    @Override protected void onCreate(Bundle b) {
        setTheme(Ui.dark(this) ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(b);
        look = lookNow();
        st = Store.get(this);
        Window w = getWindow();
        boolean lightBars = Ui.on(0xFF000000 | Ui.onBg(this)) == 0xFFFFFFFF; // dunkle Schrift => helle Leiste
        int f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (lightBars && Build.VERSION.SDK_INT >= 23) f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (lightBars && Build.VERSION.SDK_INT >= 26) f |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        w.getDecorView().setSystemUiVisibility(f);
        w.setStatusBarColor(lightBars && Build.VERSION.SDK_INT < 23 ? 0x55000000 : 0);
        w.setNavigationBarColor(lightBars && Build.VERSION.SDK_INT < 26 ? 0x55000000 : 0);
        if (Build.VERSION.SDK_INT >= 29) w.setNavigationBarContrastEnforced(false);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        root = Ui.col(this);
        root.setBackground(Ui.background(this));
        root.setFitsSystemWindows(false);
        root.setFocusableInTouchMode(true); // sonst springt der Cursor ins erste Feld
        root.setOnApplyWindowInsetsListener((v, i) -> {
            if (Build.VERSION.SDK_INT >= 30) { android.graphics.Insets q = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime()); v.setPadding(q.left, q.top, q.right, q.bottom); }
            else v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(), i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            return i;
        });
        setContentView(root);
    }
    @Override protected void onStart() { super.onStart(); st.listen(this, true); }
    @Override protected void onStop() { super.onStop(); st.listen(this, false); }
    @Override protected void onResume() { super.onResume(); if (look != lookNow()) recreate(); }
    @Override public void changed() { }

    /** Kopfzeile mit Zurück-Pfeil und scrollender Inhalt darunter. */
    LinearLayout page(String title, View... actions) {
        root.removeAllViews();
        LinearLayout h = Ui.row(this);
        h.addView(Ui.icon(this, R.drawable.ic_back, "Zurück", Ui.onBg(this), this::finish));
        TextView t = Ui.bold(Ui.tv(this, title, 21, Ui.onBg(this)));
        t.setMaxLines(1); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        h.addView(t, Ui.lp(0, Ui.W, 1));
        for (View v : actions) h.addView(v);
        root.addView(h, Ui.lp(this, Ui.M, Ui.dp(this, 56), 4, 0, 4, 0));
        ScrollView s = new ScrollView(this);
        s.setClipToPadding(false);
        LinearLayout l = Ui.col(this);
        l.setPadding(0, 0, 0, Ui.dp(this, 28));
        s.addView(l);
        root.addView(s, Ui.lp(Ui.M, 0, 1));
        return l;
    }

    void need(Runnable then, String... p) {
        List<String> miss = new ArrayList<>();
        for (String x : p) if (!Device.has(this, x)) miss.add(x);
        if (miss.isEmpty() || Build.VERSION.SDK_INT < 23) { then.run(); return; }
        perms.put(++next, then);
        requestPermissions(miss.toArray(new String[0]), next);
    }
    @Override public void onRequestPermissionsResult(int c, String[] p, int[] g) { Device.start(this); Job.watch(this); Runnable r = perms.remove(c); if (r != null) r.run(); }

    static final String[] CAL = {android.Manifest.permission.READ_CALENDAR, android.Manifest.permission.WRITE_CALENDAR};
    /** Zugriff auf die Kalender des Handys. Fragt Android nicht mehr, geht es direkt in die Einstellungen der App. */
    void connect(Runnable then) {
        boolean could = Build.VERSION.SDK_INT >= 23 && shouldShowRequestPermissionRationale(CAL[0]);
        need(() -> {
            if (Build.VERSION.SDK_INT >= 23 && !Device.has(this, CAL[0]) && !could && !shouldShowRequestPermissionRationale(CAL[0])) {
                Ui.toast(this, "Bitte unter „Berechtigungen“ den Kalender erlauben");
                tryStart(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + getPackageName())));
            }
            then.run();
        }, CAL);
    }

    void forResult(Intent i, Result r) {
        results.put(++next, r);
        try { startActivityForResult(i, next); } catch (ActivityNotFoundException e) { results.remove(next); Ui.toast(this, "Dafür ist keine App installiert"); }
    }
    @Override protected void onActivityResult(int c, int code, Intent i) { Result r = results.remove(c); if (r != null && code == RESULT_OK && i != null) r.got(i); }

    void go(Class<?> c, String... kv) { Intent i = new Intent(this, c); for (int k = 0; k < kv.length; k += 2) i.putExtra(kv[k], kv[k + 1]); startActivity(i); }
    void tryStart(Intent i) { try { startActivity(i); } catch (RuntimeException e) { Ui.toast(this, "Dafür ist keine App installiert"); } }
}
