package de.zeitkreis.app;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.util.DisplayMetrics;
import android.view.View;
import android.widget.RemoteViews;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/** Startbildschirm-Widgets: Monat, Woche, Agenda, nächster Termin. */
public final class Widgets {
    public static class Month extends P { }
    public static class Week extends P { }
    public static class Agenda extends P { }
    public static class Next extends P { }

    static abstract class P extends AppWidgetProvider {
        @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { later(c, null); }
        @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle b) { later(c, null); }
        @Override public void onDeleted(Context c, int[] ids) { S.init(c); SharedPreferences.Editor e = S.p.edit(); for (int id : ids) for (String k : S.p.getAll().keySet()) if (k.startsWith("w" + id + "_")) e.remove(k); e.apply(); }
        @Override public void onReceive(Context c, Intent i) {
            if ("nav".equals(i.getAction())) { S.init(c); int id = i.getIntExtra("id", 0), d = i.getIntExtra("d", 0); S.put(k(id, "off"), d == 0 ? 0 : S.num(k(id, "off"), 0) + d); later(c, null); } else super.onReceive(c, i);
        }
        private void later(Context c, Object o) { PendingResult r = goAsync(); Context a = c.getApplicationContext(); Net.bg.execute(() -> { try { S.init(a); draw(a); } finally { if (r != null) r.finish(); } }); }
    }
    static String k(int id, String n) { return "w" + id + "_" + n; }

    private static final Handler h = new Handler(Looper.getMainLooper());
    private static Runnable job;
    static void update(Context c) {
        Context a = c.getApplicationContext();
        synchronized (h) { if (job != null) h.removeCallbacks(job); h.postDelayed(job = () -> Net.bg.execute(() -> draw(a)), 400); }
    }

    static synchronized void draw(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (m == null) return;
        for (Class<?> t : new Class<?>[]{Month.class, Week.class, Agenda.class, Next.class})
            for (int id : m.getAppWidgetIds(new ComponentName(c, t))) try {
                m.updateAppWidget(id, views(c, m, t, id));
                if (t == Agenda.class) m.notifyAppWidgetViewDataChanged(id, R.id.list);
            } catch (RuntimeException e) { android.util.Log.w("Zeitkreis", "Widget", e); }
    }

    static boolean dark(Context c, int id) { int t = S.num(k(id, "theme"), 0); return t == 0 ? Ui.dark(c) : t == 2; }
    static int bg(Context c, int id) { int b = S.num(k(id, "bg"), 0); return b != 0 ? b : dark(c, id) ? 0xFF1B1D24 : 0xFFFFFFFF; }
    /** Schrift richtet sich nach der tatsächlichen Widget-Farbe. */
    static boolean lightText(Context c, int id) { return S.num(k(id, "bg"), 0) == 0 || S.num(k(id, "alpha"), 92) < 45 ? dark(c, id) : Ui.on(bg(c, id)) == 0xFFFFFFFF; }

    private static PendingIntent open(Context c, int req, LocalDate d) {
        Intent i = new Intent(c, MainActivity.class).setData(Uri.parse("zk-day:" + d)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (d != null) i.putExtra("day", d.toEpochDay());
        return PendingIntent.getActivity(c, req, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    private static PendingIntent add(Context c) { return PendingIntent.getActivity(c, 3, new Intent(c, EditActivity.class).setData(Uri.parse("zk-new:1")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE); }
    private static PendingIntent nav(Context c, Class<?> t, int id, int d) { return PendingIntent.getBroadcast(c, id * 4 + d + 1, new Intent(c, t).setAction("nav").putExtra("id", id).putExtra("d", d), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE); }

    static RemoteViews views(Context c, AppWidgetManager m, Class<?> t, int id) {
        boolean light = lightText(c, id);
        int fg = light ? 0xFFF2F3F7 : 0xFF1B1D26, sub = light ? 0xFFB4B9C8 : 0xFF565B6A;
        float ts = S.num(k(id, "text"), 100) / 100f;
        RemoteViews v = new RemoteViews(c.getPackageName(), t == Next.class ? R.layout.w_next : t == Agenda.class ? R.layout.w_agenda : R.layout.w_month);
        v.setInt(R.id.bg, "setColorFilter", bg(c, id));
        v.setInt(R.id.bg, "setImageAlpha", S.num(k(id, "alpha"), 92) * 255 / 100);
        LocalDate now = LocalDate.now();
        if (t == Next.class) {
            Occ o = null;
            boolean pinned = S.num(k(id, "pinned"), 0) == 1;
            for (Occ x : Repo.range(c, now, now.plusDays(pinned ? 400 : 60))) if ((x.src == Occ.OWN || x.src == Occ.DEVICE) && (pinned ? x.pin : true) && (x.allDay || x.end > System.currentTimeMillis()) && (o == null || x.start < o.start)) o = x;
            v.setTextColor(R.id.title, fg); v.setTextColor(R.id.sub, sub); v.setTextColor(R.id.big, Ui.readable(o == null ? Ui.accent() : o.color, light));
            v.setTextViewTextSize(R.id.title, 2, 15 * ts); v.setTextViewTextSize(R.id.sub, 2, 12.5f * ts); v.setTextViewTextSize(R.id.big, 2, 22 * ts);
            if (o == null) { v.setTextViewText(R.id.big, "Alles frei"); v.setTextViewText(R.id.title, pinned ? "Nichts angepinnt" : "Nichts geplant"); v.setTextViewText(R.id.sub, Fmt.shortDay(now)); v.setOnClickPendingIntent(R.id.root, open(c, 2, now)); }
            else {
                long min = (o.start - System.currentTimeMillis()) / 60000;
                v.setTextViewText(R.id.big, o.allDay || min > 1440 || min < 0 ? (min < 0 && !o.allDay ? "Jetzt" : cap(Fmt.until(o.d0.isBefore(now) ? now : o.d0))) : Fmt.time(o.start));
                v.setTextViewText(R.id.title, o.title);
                v.setTextViewText(R.id.sub, Fmt.shortDay(o.d0) + (o.allDay ? "" : ", " + Fmt.time(o.start)) + (o.loc.isEmpty() ? "" : " · " + o.loc));
                Intent i = o.ev != null ? EventActivity.intent(c, o.ev, o.start) : new Intent(c, EventActivity.class).setData(Uri.parse("zk-dev:" + o.devId + "/" + o.start)).putExtra("dev", o.devId).putExtra("start", o.start);
                v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, id, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            }
            return v;
        }
        v.setTextColor(R.id.title, fg); v.setTextViewTextSize(R.id.title, 2, (t == Week.class ? 14 : 16) * ts);
        v.setInt(R.id.add, "setColorFilter", fg); v.setOnClickPendingIntent(R.id.add, add(c));
        if (t == Agenda.class) {
            v.setTextViewText(R.id.title, Fmt.day(now)); v.setOnClickPendingIntent(R.id.title, open(c, 2, now));
            v.setTextColor(R.id.empty, sub); v.setEmptyView(R.id.list, R.id.empty);
            v.setRemoteAdapter(R.id.list, new Intent(c, AgendaService.class).setData(Uri.parse("zk-agenda:" + id)).putExtra("id", id));
            Intent i = new Intent(c, EventActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            v.setPendingIntentTemplate(R.id.list, PendingIntent.getActivity(c, 40000 + id, i, PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)));
            return v;
        }
        int off = S.num(k(id, "off"), 0);
        MonthDraw d = MonthDraw.of(c, light);
        LocalDate base;
        if (t == Month.class) { YearMonth ym = YearMonth.from(now).plusMonths(off); d.month(ym); base = ym.equals(YearMonth.from(now)) ? now : ym.atDay(1); v.setTextViewText(R.id.title, Fmt.month(ym)); }
        else { base = now.plusWeeks(off); d.first = base.with(TemporalAdjusters.previousOrSame(S.weekStart())); d.rows = 1; v.setTextViewText(R.id.title, "Woche " + d.first.plusDays(3).get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR) + "\n" + Fmt.month(YearMonth.from(base))); }
        d.occ = Repo.range(c, d.first, d.first.plusDays(d.rows * 7L - 1)); d.weather = Weather.get(Store.get(c)); d.textSize = Math.round(d.textSize * ts);
        v.setOnClickPendingIntent(R.id.title, nav(c, t, id, 0));
        v.setInt(R.id.prev, "setColorFilter", fg); v.setInt(R.id.next, "setColorFilter", fg);
        v.setOnClickPendingIntent(R.id.prev, nav(c, t, id, -1)); v.setOnClickPendingIntent(R.id.next, nav(c, t, id, 1));
        Bundle b = m.getAppWidgetOptions(id);
        DisplayMetrics dm = c.getResources().getDisplayMetrics();
        int wd = b == null ? 0 : b.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), hd = b == null ? 0 : b.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        if (wd < 60) wd = 320; if (hd < 60) hd = t == Month.class ? 330 : 130;
        v.setViewVisibility(R.id.add, wd < 230 ? View.GONE : View.VISIBLE); // schmal: lieber zwei große Knöpfe als drei enge
        float w = (wd - 12) * dm.density, hh = Math.max(40, hd - 66) * dm.density;
        // Android begrenzt die Bildgröße in Widgets auf etwa anderthalb Bildschirme
        float s = Math.min(1, (float) Math.sqrt(dm.widthPixels * (double) dm.heightPixels * .8 / (w * hh)));
        Bitmap img = Bitmap.createBitmap(Math.max(1, (int) (w * s)), Math.max(1, (int) (hh * s)), Bitmap.Config.ARGB_8888);
        d.draw(new Canvas(img), img.getWidth(), img.getHeight(), dm.density * s, 1);
        v.setImageViewBitmap(R.id.img, img);
        v.setContentDescription(R.id.img, t == Month.class ? "Monatsübersicht" : "Wochenübersicht");
        for (int r = 0; r < 6; r++) {
            if (r > 0) v.setViewVisibility(ROWS[r], r < d.rows ? View.VISIBLE : View.GONE);
            if (r < d.rows) for (int i = 0; i < 7; i++) v.setOnClickPendingIntent(DAYS[r * 7 + i], open(c, 100 + r * 7 + i, d.first.plusDays(r * 7L + i)));
        }
        return v;
    }
    private static String cap(String s) { return s.substring(0, 1).toUpperCase(Locale.GERMANY) + s.substring(1); }
    static final int[] ROWS = {R.id.r0, R.id.r1, R.id.r2, R.id.r3, R.id.r4, R.id.r5};
    static final int[] DAYS = {R.id.d0, R.id.d1, R.id.d2, R.id.d3, R.id.d4, R.id.d5, R.id.d6, R.id.d7, R.id.d8, R.id.d9, R.id.d10, R.id.d11, R.id.d12, R.id.d13, R.id.d14, R.id.d15, R.id.d16, R.id.d17, R.id.d18, R.id.d19, R.id.d20, R.id.d21, R.id.d22, R.id.d23, R.id.d24, R.id.d25, R.id.d26, R.id.d27, R.id.d28, R.id.d29, R.id.d30, R.id.d31, R.id.d32, R.id.d33, R.id.d34, R.id.d35, R.id.d36, R.id.d37, R.id.d38, R.id.d39, R.id.d40, R.id.d41};
}
