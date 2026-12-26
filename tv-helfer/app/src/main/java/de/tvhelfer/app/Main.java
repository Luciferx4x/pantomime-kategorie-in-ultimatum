package de.tvhelfer.app;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Ein Bildschirm: Fernseher finden, Spotify neu starten, notfalls den ganzen Fernseher. */
public class Main extends Activity {
    LinearLayout box; TextView state, log; Button fix, boot, again, ip, copy;
    private Tv tv; private volatile boolean busy;
    static boolean auto = true; // im Test aus

    interface Work { void run() throws Exception; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); int p = dp(20); box.setPadding(p, p, p, p);
        ScrollView s = new ScrollView(this); s.setBackgroundColor(0xFFF5F6FA); s.setFillViewport(true); s.addView(box);
        s.setOnApplyWindowInsetsListener((v, i) -> { v.setPadding(0, i.getSystemWindowInsetTop(), 0, i.getSystemWindowInsetBottom()); return i; });
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        getWindow().setStatusBarColor(0xFFF5F6FA); getWindow().setNavigationBarColor(0xFFF5F6FA);
        setContentView(s);
        text("TV-Helfer", 28, 0xFF1F2A44).setTypeface(Typeface.DEFAULT_BOLD);
        state = text("", 18, 0xFF1F2A44);
        fix = button("Spotify neu starten", 0xFF1DB954, Color.BLACK, () -> work("Spotify wird neu gestartet ...", this::repair));
        boot = button("Ganzen Fernseher neu starten", 0xFF1F2A44, Color.WHITE, () -> work("Der Fernseher wird neu gestartet ...", this::reboot));
        again = button("Noch einmal suchen", 0xFFE3E6EF, 0xFF1F2A44, this::search);
        ip = button("Adresse von Hand eingeben", 0xFFE3E6EF, 0xFF1F2A44, this::ask);
        log = text("", 15, 0xFF5B6275); log.setTextIsSelectable(true);
        copy = button("Protokoll kopieren", 0xFFE3E6EF, 0xFF1F2A44, () -> { getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("TV-Helfer", state.getText() + "\n" + log.getText())); Toast.makeText(this, "Kopiert", Toast.LENGTH_SHORT).show(); });
        show();
        if (auto) search();
    }
    private int dp(int x) { return Math.round(x * getResources().getDisplayMetrics().density); }
    private TextView text(String t, int size, int color) { TextView v = new TextView(this); v.setText(t); v.setTextSize(size); v.setTextColor(color); v.setPadding(0, dp(6), 0, dp(10)); box.addView(v); return v; }
    private Button button(String t, int bg, int fg, Runnable r) {
        Button b = new Button(this); b.setText(t); b.setAllCaps(false); b.setTextSize(18); b.setTextColor(fg); b.setStateListAnimator(null);
        GradientDrawable g = new GradientDrawable(); g.setColor(bg); g.setCornerRadius(dp(16)); b.setBackground(g);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(60)); p.topMargin = dp(12); box.addView(b, p); b.setOnClickListener(v -> r.run()); return b;
    }
    void set(Tv t) { tv = t; if (t != null) { t.token = getPreferences(0).getString("t_" + t.host, ""); getPreferences(0).edit().putString("host", t.host).apply(); state.setText("Gefunden: " + t.name + (t.model.isEmpty() ? "" : " (" + t.model + ")")); } show(); }
    private void show() {
        for (Button b : new Button[]{fix, boot}) b.setVisibility(tv == null ? View.GONE : View.VISIBLE);
        for (Button b : new Button[]{fix, boot, again, ip}) { b.setEnabled(!busy); b.setAlpha(busy ? .45f : 1); }
        copy.setVisibility(log.length() == 0 || busy ? View.GONE : View.VISIBLE);
    }
    void say(String s) { runOnUiThread(() -> { log.append((log.length() == 0 ? "" : "\n") + "• " + s); show(); }); }
    private void state(String s) { runOnUiThread(() -> state.setText(s)); }

    private void work(String s, Work w) {
        if (busy) return;
        busy = true; log.setText(""); state.setText(s); show();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread(() -> {
            try { w.run(); } catch (Exception e) { state("Das hat nicht geklappt."); say(e.getMessage() == null ? e.toString() : e.getMessage()); }
            if (tv != null) getPreferences(0).edit().putString("t_" + tv.host, tv.token).apply();
            runOnUiThread(() -> { busy = false; getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); show(); });
        }).start();
    }
    private void search() {
        work("Ich suche deinen Fernseher ...", () -> {
            String h = getPreferences(0).getString("host", "");
            if (!h.isEmpty()) { Tv t = new Tv(h, 8001, 8002); if (t.info()) { runOnUiThread(() -> set(t)); return; } }
            if (Tv.mine().isEmpty()) { state("Dein Handy ist nicht im WLAN."); say("Verbinde es mit demselben WLAN wie den Fernseher und suche noch einmal."); return; }
            List<Tv> l = Tv.find();
            if (l.isEmpty()) { state("Kein Samsung-Fernseher gefunden."); say("Ist er an und im selben WLAN wie dein Handy? Gastnetz und VPN stören. Geräte von vor 2016 können das nicht."); return; }
            runOnUiThread(() -> {
                set(l.get(0));
                if (l.size() > 1) { String[] n = new String[l.size()]; for (int i = 0; i < n.length; i++) n[i] = l.get(i).name + "  " + l.get(i).model; new AlertDialog.Builder(this).setTitle("Welcher Fernseher?").setItems(n, (d, i) -> set(l.get(i))).show(); }
            });
        });
    }
    private void ask() {
        EditText e = new EditText(this); e.setHint("192.168.178.30"); e.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        new AlertDialog.Builder(this).setTitle("IP-Adresse des Fernsehers").setMessage("Steht am Fernseher unter Einstellungen, Netzwerk, Netzwerkstatus, IP-Einstellungen.").setView(e).setNegativeButton("Abbrechen", null).setPositiveButton("Verbinden", (d, i) -> {
            String h = e.getText().toString().trim();
            if (!h.matches("(10|192\\.168|172\\.(1[6-9]|2\\d|3[01]))(\\.\\d{1,3}){2,3}")) { Toast.makeText(this, "Das ist keine Adresse aus dem Heimnetz", Toast.LENGTH_LONG).show(); return; }
            work("Verbinde ...", () -> { Tv t = new Tv(h, 8001, 8002); if (t.info()) runOnUiThread(() -> set(t)); else { state("Unter dieser Adresse antwortet kein Samsung-Fernseher."); } });
        }).show();
    }
    private void repair() throws Exception {
        Boolean ok = tv.repair(this::say);
        state(ok != null ? "Fertig: Spotify wurde geschlossen und neu gestartet." : "Spotify ist gestartet. Schau nach, ob es wieder stimmt.");
        say("Fehlen Titel und Videos immer noch, starte unten den ganzen Fernseher neu.");
    }
    private void reboot() throws Exception {
        boolean on = tv.reboot(this::say);
        state(on ? "Der Fernseher antwortet wieder." : "Der Fernseher ist aus.");
        say(on ? "Ging er zwischendurch aus und zeigte das Samsung-Logo, war es ein echter Neustart. Sonst halte die Ein/Aus-Taste der Fernbedienung selbst gedrückt." : "Schalte ihn mit der Fernbedienung wieder ein.");
    }
}
