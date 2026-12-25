package de.zeitkreis.app;

import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.*;

/** Farben und Bausteine der Oberfläche. */
final class Ui {
    static final int[] PALETTE = {0xFF5B6CFF, 0xFF3B82F6, 0xFF0EA5E9, 0xFF14B8A6, 0xFF30A46C, 0xFF84CC16, 0xFFEAB308, 0xFFF59E0B, 0xFFF97316, 0xFFE5484D, 0xFFEC4899, 0xFFD946EF, 0xFF8B5CF6, 0xFF78716C, 0xFF64748B, 0xFF1F2937};
    static final int M = -1, W = -2;

    static boolean dark(Context c) {
        String t = S.str("theme", "system");
        if (t.equals("system")) return (Resources.getSystem().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        return !t.equals("light");
    }
    static boolean black() { return S.str("theme", "system").equals("black"); }
    static int accent() { return S.num("accent", 0xFF5B6CFF); }
    static int bg(Context c) { return dark(c) ? black() ? 0xFF000000 : 0xFF14151A : 0xFFF5F6FA; }
    static int card(Context c) { return dark(c) ? black() ? 0xFF0E0E10 : 0xFF1F2128 : 0xFFFFFFFF; }
    static int text(Context c) { return dark(c) ? 0xFFF2F3F7 : 0xFF1B1D26; }
    static int sub(Context c) { return dark(c) ? 0xFFA3A8B8 : 0xFF5F6473; }
    static int line(Context c) { return dark(c) ? 0xFF2F323C : 0xFFE3E5EC; }
    static int on(int bg) { return lum(bg) > 0.42 ? 0xFF16181F : 0xFFFFFFFF; }
    static double lum(int c) {
        double[] v = {Color.red(c) / 255.0, Color.green(c) / 255.0, Color.blue(c) / 255.0};
        for (int i = 0; i < 3; i++) v[i] = v[i] <= 0.03928 ? v[i] / 12.92 : Math.pow((v[i] + 0.055) / 1.055, 2.4);
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
    }
    /** Farbe so abdunkeln/aufhellen, dass sie als Schrift auf dem Hintergrund lesbar ist. */
    static int readable(int c, boolean dark) {
        for (int i = 0; i < 12; i++) { double l = lum(c); if (dark ? l > 0.22 : l < 0.18) break; c = mix(c, dark ? 0xFFFFFFFF : 0xFF000000, 0.12f); }
        return c;
    }
    static int mix(int a, int b, float t) { return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t), (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t), (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t)); }
    static int alpha(int c, int a) { return c & 0xFFFFFF | a << 24; }

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }
    static float radius(Context c) { return dp(c, S.num("radius", 16)); }

    static Drawable round(int color, float r) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(r); return g; }
    static Drawable press(Context c, Drawable d, float r) { return new RippleDrawable(ColorStateList.valueOf(alpha(accent(), 60)), d, round(0xFFFFFFFF, r)); }

    static Drawable background(Context c) {
        String m = S.str("bgMode", "plain");
        int b = bg(c);
        if (m.equals("color")) return new ColorDrawable(S.num("bgColor", b));
        if (m.equals("gradient")) return new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{S.num("bgColor", 0xFFB9C6FF), S.num("bgColor2", 0xFFFFD6E7)});
        if (m.equals("photo")) {
            Bitmap p = BitmapFactory.decodeFile(new java.io.File(c.getFilesDir(), "bg.jpg").getPath());
            if (p != null) {
                BitmapDrawable d = new BitmapDrawable(c.getResources(), p) {
                    @Override public void draw(Canvas k) {
                        Rect r = getBounds();
                        float s = Math.max(r.width() / (float) p.getWidth(), r.height() / (float) p.getHeight());
                        float w = p.getWidth() * s, h = p.getHeight() * s;
                        k.drawBitmap(p, null, new RectF(r.centerX() - w / 2, r.centerY() - h / 2, r.centerX() + w / 2, r.centerY() + h / 2), new Paint(Paint.FILTER_BITMAP_FLAG));
                        k.drawColor(alpha(b, S.num("bgDim", 45) * 255 / 100));
                    }
                };
                return d;
            }
        }
        return new ColorDrawable(b);
    }
    /** Schrift direkt auf dem Hintergrund (nicht auf einer Karte). */
    static int onBg(Context c) { String m = S.str("bgMode", "plain"); return m.equals("color") || m.equals("gradient") ? on(S.num("bgColor", bg(c))) : text(c); }
    static int cardAlpha(Context c) { return S.str("bgMode", "plain").equals("plain") ? card(c) : alpha(card(c), 255 * S.num("cardOpacity", 90) / 100); }

    static TextView tv(Context c, String s, float sp, int color) { TextView t = new TextView(c); t.setText(s); t.setTextSize(sp); t.setTextColor(color); return t; }
    static TextView bold(TextView t) { t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD)); return t; }
    static LinearLayout col(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    static LinearLayout row(Context c) { LinearLayout l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    static LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }
    static LinearLayout.LayoutParams lp(Context c, int w, int h, int l, int t, int r, int b) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h); p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b)); return p; }
    static <T extends View> T pad(T v, int h, int ver) { int a = dp(v.getContext(), h), b = dp(v.getContext(), ver); v.setPadding(a, b, a, b); return v; }

    static LinearLayout card(Context c, LinearLayout into) {
        LinearLayout l = col(c);
        l.setBackground(round(cardAlpha(c), radius(c)));
        l.setClipToOutline(true);
        into.addView(l, lp(c, M, W, 14, 6, 14, 6));
        return l;
    }
    static TextView header(Context c, LinearLayout into, String s) {
        TextView t = bold(tv(c, s, 14, onBg(c)));
        t.setAlpha(0.85f);
        into.addView(t, lp(c, M, W, 22, 14, 22, 2));
        return t;
    }
    static ImageView icon(Context c, int res, String desc, int color, Runnable r) {
        ImageView i = new ImageView(c);
        i.setImageResource(res); i.setColorFilter(color); i.setContentDescription(desc); i.setScaleType(ImageView.ScaleType.CENTER);
        i.setBackground(new RippleDrawable(ColorStateList.valueOf(alpha(accent(), 70)), null, round(0xFFFFFFFF, dp(c, 24))));
        i.setOnClickListener(v -> r.run());
        i.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 48), dp(c, 48)));
        return i;
    }
    static TextView button(Context c, String s, boolean main, Runnable r) {
        int bg = main ? accent() : dark(c) ? 0xFF343845 : 0xFFE8EAF2;
        TextView b = bold(tv(c, s, 15, main ? on(accent()) : text(c)));
        b.setGravity(Gravity.CENTER); b.setMinHeight(dp(c, 48)); pad(b, 18, 10);
        float rad = Math.min(radius(c), dp(c, 24));
        b.setBackground(press(c, round(bg, rad), rad));
        b.setOnClickListener(v -> r.run());
        return b;
    }
    static void divider(LinearLayout l) { if (l.getChildCount() == 0) return; Context c = l.getContext(); View v = new View(c); v.setBackgroundColor(line(c)); l.addView(v, lp(c, M, Math.max(1, dp(c, 0.7f)), 16, 0, 0, 0)); }

    /** Zeile mit Titel, Untertitel und optionalem Element rechts. */
    static LinearLayout item(LinearLayout into, String title, String sub, View end, Runnable r) {
        Context c = into.getContext();
        divider(into);
        LinearLayout l = pad(row(c), 16, 10);
        l.setMinimumHeight(dp(c, 56));
        LinearLayout t = col(c);
        t.addView(tv(c, title, 16, text(c)));
        if (sub != null && !sub.isEmpty()) t.addView(tv(c, sub, 13.5f, sub(c)));
        l.addView(t, lp(0, W, 1));
        if (end != null) { LinearLayout.LayoutParams p = end.getLayoutParams() instanceof LinearLayout.LayoutParams ? (LinearLayout.LayoutParams) end.getLayoutParams() : new LinearLayout.LayoutParams(W, W); p.leftMargin = dp(c, 10); l.addView(end, p); }
        if (r != null) { l.setBackground(press(c, null, 0)); l.setOnClickListener(v -> r.run()); }
        into.addView(l, new LinearLayout.LayoutParams(M, W));
        return l;
    }
    static View dot(Context c, int color, int size) { View v = new View(c); v.setBackground(round(color, dp(c, size))); v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, size), dp(c, size))); return v; }

    static Switch sw(Context c, boolean on) {
        Switch s = new Switch(c);
        s.setChecked(on); s.setClickable(false); s.setFocusable(false);
        if (Build.VERSION.SDK_INT < 23) return s; // Einfärben gibt es erst ab Android 6
        int[][] st = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(st, new int[]{accent(), dark(c) ? 0xFFB9BDC9 : 0xFFFAFAFA}));
        s.setTrackTintList(new ColorStateList(st, new int[]{alpha(accent(), 130), 0xFF8A8F9E}));
        return s;
    }
    static LinearLayout toggle(LinearLayout into, String title, String sub, boolean on, Consumer<Boolean> r) {
        Switch s = sw(into.getContext(), on);
        LinearLayout l = item(into, title, sub, s, null);
        l.setContentDescription(title + (on ? ", an" : ", aus"));
        l.setBackground(press(into.getContext(), null, 0));
        l.setOnClickListener(v -> { s.toggle(); l.setContentDescription(title + (s.isChecked() ? ", an" : ", aus")); r.accept(s.isChecked()); });
        return l;
    }
    static EditText input(Context c, String hint, String val, boolean multi) {
        EditText e = new EditText(c);
        e.setHint(hint); e.setText(val); e.setTextSize(16); e.setTextColor(text(c)); e.setHintTextColor(sub(c));
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | (multi ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        e.setBackground(round(dark(c) ? 0xFF2A2D37 : 0xFFEFF1F6, dp(c, 12)));
        e.setMinHeight(dp(c, 48)); pad(e, 14, 10);
        return e;
    }

    // ---- Dialoge ----
    static final class Sheet { Dialog d; LinearLayout box; void close() { try { d.dismiss(); } catch (RuntimeException ignored) { } } }
    static Sheet sheet(Activity a, String title) {
        Sheet s = new Sheet();
        s.d = new Dialog(a, dark(a) ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        s.box = col(a);
        LinearLayout out = col(a);
        out.setBackground(round(card(a), dp(a, 24)));
        out.setClipToOutline(true);
        if (title != null) out.addView(bold(pad(tv(a, title, 19, text(a)), 20, 16)));
        MaxScroll sc = new MaxScroll(a);
        sc.addView(s.box);
        out.addView(sc, new LinearLayout.LayoutParams(M, W));
        s.box.setPadding(0, 0, 0, dp(a, 12));
        s.d.setContentView(out);
        android.view.Window w = s.d.getWindow();
        w.setBackgroundDrawable(new InsetDrawable(new ColorDrawable(0), dp(a, 8)));
        w.setGravity(Gravity.BOTTOM); w.setLayout(M, W);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); w.setDimAmount(0.5f);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        s.d.setCanceledOnTouchOutside(true);
        if (Build.VERSION.SDK_INT >= 30) out.setOnApplyWindowInsetsListener((v, i) -> {
            android.graphics.Insets q = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
            FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) v.getLayoutParams();
            p.setMargins(dp(a, 8), 0, dp(a, 8), q.bottom + dp(a, 8)); v.setLayoutParams(p);
            return i;
        });
        s.d.show();
        return s;
    }
    static final class MaxScroll extends ScrollView {
        MaxScroll(Context c) { super(c); }
        @Override protected void onMeasure(int w, int h) { int max = (int) (getResources().getDisplayMetrics().heightPixels * 0.68f); if (MeasureSpec.getMode(h) != MeasureSpec.UNSPECIFIED) max = Math.min(max, MeasureSpec.getSize(h)); super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST)); }
    }
    static void choose(Activity a, String title, List<String> names, int sel, IntConsumer r) {
        Sheet s = sheet(a, title);
        for (int i = 0; i < names.size(); i++) {
            int k = i;
            TextView t = i == sel ? bold(tv(a, "✓", 18, readable(accent(), dark(a)))) : null;
            item(s.box, names.get(i), null, t, () -> { s.close(); r.accept(k); });
        }
    }
    static void confirm(Activity a, String title, String text, String yes, Runnable r) {
        Sheet s = sheet(a, title);
        s.box.addView(pad(tv(a, text, 15.5f, sub(a)), 20, 0));
        LinearLayout b = pad(row(a), 16, 14);
        b.addView(button(a, "Abbrechen", false, s::close), lp(0, W, 1));
        View y = button(a, yes, true, () -> { s.close(); r.run(); });
        LinearLayout.LayoutParams p = lp(0, W, 1); p.leftMargin = dp(a, 10);
        b.addView(y, p);
        s.box.addView(b);
    }
    static void ask(Activity a, String title, String hint, String val, Consumer<String> r) {
        Sheet s = sheet(a, title);
        EditText e = input(a, hint, val, false);
        e.setSelection(e.length());
        s.box.addView(e, lp(a, M, W, 16, 0, 16, 12));
        s.box.addView(button(a, "Übernehmen", true, () -> { s.close(); r.accept(e.getText().toString().trim()); }), lp(a, M, W, 16, 0, 16, 6));
        e.requestFocus();
        s.d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }
    static void info(Activity a, String title, String text) { Sheet s = sheet(a, title); TextView t = pad(tv(a, text, 15.5f, text(a)), 20, 0); t.setLineSpacing(0, 1.2f); s.box.addView(t); s.box.addView(button(a, "Verstanden", true, s::close), lp(a, M, W, 16, 16, 16, 4)); }
    static void toast(Context c, String s) { new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(c.getApplicationContext(), s, Toast.LENGTH_LONG).show()); }

    /** Farbwahl: Palette, Regler und Farbcode. zero != null fügt "Standard" hinzu. */
    static void color(Activity a, String title, int cur, String zero, IntConsumer r) {
        Sheet s = sheet(a, title);
        GridLayout g = new GridLayout(a);
        g.setColumnCount(8);
        LinearLayout gw = pad(row(a), 12, 0); gw.setGravity(Gravity.CENTER); gw.addView(g); s.box.addView(gw);
        float[] hsv = new float[3];
        Color.colorToHSV(cur == 0 ? accent() : cur, hsv);
        TextView ok = button(a, "Übernehmen", true, () -> { s.close(); r.accept(Color.HSVToColor(hsv)); });
        EditText hex = input(a, "#RRGGBB", "", false);
        SeekBar[] bars = new SeekBar[3];
        boolean[] busy = {false};
        Runnable show = () -> {
            busy[0] = true;
            int c = Color.HSVToColor(hsv);
            ok.setBackground(press(a, round(c, dp(a, 16)), dp(a, 16))); ok.setTextColor(on(c));
            if (!hex.hasFocus()) hex.setText(String.format("#%06X", c & 0xFFFFFF));
            bars[0].setProgress((int) hsv[0]); bars[1].setProgress((int) (hsv[1] * 100)); bars[2].setProgress((int) (hsv[2] * 100));
            busy[0] = false;
        };
        for (int c : PALETTE) { View v = dot(a, c, 34); GridLayout.LayoutParams p = new GridLayout.LayoutParams(); p.width = p.height = dp(a, 34); p.setMargins(dp(a, 3), dp(a, 5), dp(a, 3), dp(a, 5)); v.setContentDescription(String.format("Farbe #%06X", c & 0xFFFFFF)); v.setOnClickListener(x -> { s.close(); r.accept(c); }); g.addView(v, p); }
        String[] n = {"Farbton", "Sättigung", "Helligkeit"};
        for (int i = 0; i < 3; i++) { int k = i; s.box.addView(tv(a, n[i], 13.5f, sub(a)), lp(a, M, W, 20, 8, 20, 0)); bars[i] = seek(a, i == 0 ? 360 : 100, 0, v -> { if (busy[0]) return; hsv[k] = k == 0 ? v : v / 100f; hex.clearFocus(); show.run(); }); s.box.addView(bars[i], lp(a, M, W, 8, 0, 8, 0)); }
        hex.addTextChangedListener(new Watch(t -> { if (!hex.hasFocus() || busy[0] || !t.matches("#?[0-9a-fA-F]{6}")) return; Color.colorToHSV(Color.parseColor(t.startsWith("#") ? t : "#" + t), hsv); show.run(); }));
        s.box.addView(hex, lp(a, M, W, 16, 8, 16, 8));
        s.box.addView(ok, lp(a, M, W, 16, 0, 16, 4));
        if (zero != null) s.box.addView(button(a, zero, false, () -> { s.close(); r.accept(0); }), lp(a, M, W, 16, 4, 16, 4));
        show.run();
    }
    static SeekBar seek(Context c, int max, int val, IntConsumer r) {
        SeekBar b = new SeekBar(c);
        b.setMax(max); b.setProgress(val); b.setMinimumHeight(dp(c, 44));
        b.setProgressTintList(ColorStateList.valueOf(accent())); b.setThumbTintList(ColorStateList.valueOf(accent()));
        b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() { public void onProgressChanged(SeekBar s, int v, boolean u) { if (u) r.accept(v); } public void onStartTrackingTouch(SeekBar s) { } public void onStopTrackingTouch(SeekBar s) { } });
        return b;
    }
    static final class Watch implements TextWatcher {
        final Consumer<String> r;
        Watch(Consumer<String> r) { this.r = r; }
        public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
        public void onTextChanged(CharSequence s, int a, int b, int c) { }
        public void afterTextChanged(Editable e) { r.accept(e.toString()); }
    }

    /** Terminzeile, überall gleich. */
    static View occ(Activity a, LinearLayout into, Occ o, Runnable r) {
        divider(into);
        LinearLayout l = pad(row(a), 14, 9);
        l.setMinimumHeight(dp(a, 54));
        View bar = new View(a); bar.setBackground(round(o.color, dp(a, 3)));
        l.addView(bar, lp(a, dp(a, 5), dp(a, 38), 0, 0, 12, 0));
        LinearLayout t = col(a);
        TextView n = tv(a, (o.pin ? "📌 " : "") + o.title, 16, text(a));
        n.setMaxLines(2); n.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(n);
        String src = o.src == Occ.HOLIDAY ? "Feiertag" : o.src == Occ.SCHOOL ? "Schulferien, " + Fmt.span(o) : o.src == Occ.SPECIAL ? "Besonderer Tag" : Fmt.span(o);
        t.addView(tv(a, src + (o.loc.isEmpty() ? "" : " · " + o.loc), 13.5f, sub(a)));
        l.addView(t, lp(0, W, 1));
        if (o.ev != null && !o.ev.comments.isEmpty()) l.addView(tv(a, "💬 " + o.ev.comments.size(), 13, sub(a)));
        if (o.src != Occ.HOLIDAY && o.src != Occ.SCHOOL && o.src != Occ.SPECIAL) { l.setBackground(press(a, null, 0)); l.setOnClickListener(v -> { if (r != null) r.run(); EventActivity.open(a, o); }); }
        into.addView(l, new LinearLayout.LayoutParams(M, W));
        return l;
    }
}
