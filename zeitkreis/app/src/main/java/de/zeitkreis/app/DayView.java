package de.zeitkreis.app;

import android.app.Activity;
import android.graphics.*;
import android.text.*;
import android.view.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.*;

/** Stundenraster für 1 bis 7 Tage. */
final class DayView extends View {
    final LocalDate from; final int days; final float hour, gut, den, fs;
    private final Activity a;
    private final List<Object[]> boxes = new ArrayList<>(); // {RectF, Occ}
    private final List<Occ> occ;
    LongConsumer create;
    private float tx, ty;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    DayView(Activity a, LocalDate from, int days, List<Occ> all) {
        super(a);
        this.a = a; this.from = from; this.days = days;
        den = getResources().getDisplayMetrics().density; fs = getResources().getConfiguration().fontScale;
        hour = S.num("hourH", 56) * den; gut = 44 * den * fs;
        occ = new ArrayList<>();
        for (Occ o : all) if (!band(o)) occ.add(o);
        setOnClickListener(v -> {
            for (int i = boxes.size() - 1; i >= 0; i--) if (((RectF) boxes.get(i)[0]).contains(tx, ty)) { EventActivity.open(a, (Occ) boxes.get(i)[1]); return; }
            if (tx < gut || create == null) return;
            LocalDate d = from.plusDays(Math.min(days - 1, (int) ((tx - gut) / ((getWidth() - gut) / days))));
            int m = Math.min(23 * 60 + 30, (int) (ty / hour * 2) * 30);
            create.accept(d.atTime(m / 60, m % 60).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
        });
        setContentDescription("Tagesplan");
    }
    /** Ganztägig oder länger als 24 Stunden: gehört in die Leiste oben. */
    static boolean band(Occ o) { return o.allDay || o.end - o.start >= 86400000L; }

    @Override public boolean onTouchEvent(MotionEvent e) { tx = e.getX(); ty = e.getY(); return super.onTouchEvent(e); }
    @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), (int) (24 * hour + 8 * den)); }

    @Override protected void onDraw(Canvas k) {
        boxes.clear();
        float w = getWidth(), cw = (w - gut) / days;
        boolean dark = Ui.dark(a);
        ZoneId z = ZoneId.systemDefault();
        tp.setTextSize(11.5f * den * fs); tp.setTextAlign(Paint.Align.RIGHT); tp.setColor(Ui.sub(a)); tp.setTypeface(Typeface.DEFAULT);
        for (int i = 0; i < 24; i++) {
            float y = i * hour;
            p.setColor(Ui.line(a)); k.drawRect(gut, y, w, y + Math.max(1, den * .7f), p);
            if (i > 0) k.drawText(S.h24() ? i + ":00" : (i % 12 == 0 ? 12 : i % 12) + (i < 12 ? " am" : " pm"), gut - 6 * den, y + 4 * den * fs, tp);
        }
        for (int d = 0; d < days; d++) {
            LocalDate day = from.plusDays(d);
            float x = gut + d * cw;
            if (d > 0) { p.setColor(Ui.line(a)); k.drawRect(x, 0, x + Math.max(1, den * .7f), 24 * hour, p); }
            List<Occ> l = new ArrayList<>();
            for (Occ o : occ) if (o.on(day)) l.add(o);
            Collections.sort(l, (q, r) -> q.start != r.start ? Long.compare(q.start, r.start) : Long.compare(r.end, q.end));
            float[][] pos = new float[l.size()][];
            // Gruppen überlappender Termine nebeneinander legen
            for (int i = 0; i < l.size(); ) {
                List<Float> cols = new ArrayList<>();
                int[] c = new int[l.size()];
                float end = -1;
                int j = i;
                for (; j < l.size(); j++) {
                    float s = minute(l.get(j).start, day, z), e = Math.max(s + 24, l.get(j).end >= day.plusDays(1).atStartOfDay(z).toInstant().toEpochMilli() ? 1440 : minute(l.get(j).end, day, z));
                    if (j > i && s >= end) break;
                    int q = 0;
                    while (q < cols.size() && cols.get(q) > s) q++;
                    if (q == cols.size()) cols.add(e); else cols.set(q, e);
                    c[j] = q; end = Math.max(end, e);
                    pos[j] = new float[]{s, e};
                }
                for (int q = i; q < j; q++) {
                    float bw = (cw - 3 * den) / cols.size(), bx = x + 1.5f * den + c[q] * bw;
                    box(k, l.get(q), new RectF(bx, pos[q][0] / 60 * hour + den, bx + bw - den, pos[q][1] / 60 * hour - den), dark);
                }
                i = j;
            }
            if (day.equals(LocalDate.now())) { float y = LocalTime.now().toSecondOfDay() / 3600f * hour; p.setColor(0xFFE5484D); k.drawRect(x, y - den, x + cw, y + den, p); k.drawCircle(x, y, 4 * den, p); }
        }
    }
    private static float minute(long t, LocalDate d, ZoneId z) { ZonedDateTime q = Instant.ofEpochMilli(t).atZone(z); return q.toLocalDate().isBefore(d) ? 0 : q.toLocalDate().isAfter(d) ? 1440 : q.getHour() * 60 + q.getMinute(); }

    private void box(Canvas k, Occ o, RectF r, boolean dark) {
        boxes.add(new Object[]{r, o});
        float rad = Math.min(8 * den, S.num("radius", 16) * den / 2);
        boolean solid = S.num("evStyle", 0) == 1;
        p.setColor(solid ? o.color : Ui.mix(Ui.card(a), o.color, dark ? .34f : .2f)); k.drawRoundRect(r, rad, rad, p);
        if (!solid) { p.setColor(o.color); k.drawRoundRect(new RectF(r.left, r.top, r.left + 3.5f * den, r.bottom), 2 * den, 2 * den, p); }
        tp.setTextAlign(Paint.Align.LEFT); tp.setColor(solid ? Ui.on(o.color) : Ui.text(a)); tp.setTextSize((days > 3 ? 10.5f : 13) * den * fs);
        int tw = (int) (r.width() - 8 * den);
        if (tw < 6 * den) return;
        StaticLayout s = new StaticLayout((o.pin ? "📌 " : "") + o.title + (r.height() > 40 * den && days <= 3 ? "\n" + Fmt.span(o) + (o.loc.isEmpty() ? "" : "\n" + o.loc) : ""), tp, tw, Layout.Alignment.ALIGN_NORMAL, 1, 0, false);
        k.save(); k.clipRect(r); k.translate(r.left + 6 * den, r.top + 2 * den); s.draw(k); k.restore();
    }
}
