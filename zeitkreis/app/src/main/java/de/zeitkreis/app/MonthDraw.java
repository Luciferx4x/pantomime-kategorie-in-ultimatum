package de.zeitkreis.app;

import android.content.Context;
import android.graphics.*;
import android.text.*;
import java.time.*;
import java.time.temporal.*;
import java.util.*;

/** Zeichnet Monats- oder Wochenraster mit durchgehenden Balken. Genutzt von App und Widgets. */
final class MonthDraw {
    int text, sub, line, accent, cell, textSize = 11;
    boolean dark, weekNo, tint = true;
    LocalDate first; // erster Tag oben links
    int rows = 6, month = 0; // month = 0: keine Tage ausgrauen
    LocalDate sel;
    List<Occ> occ = Collections.emptyList();
    Map<LocalDate, String[]> weather = Collections.emptyMap();
    float head, gutter, cw, ch;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    static MonthDraw of(Context c, boolean dark) {
        MonthDraw m = new MonthDraw();
        m.dark = dark; m.text = dark ? 0xFFF2F3F7 : 0xFF1B1D26; m.sub = dark ? 0xFFA3A8B8 : 0xFF5F6473; m.line = dark ? 0x22FFFFFF : 0x18000000; m.accent = Ui.accent(); m.weekNo = S.on("weekNo", false);
        m.textSize = S.num("cellText", 11);
        return m;
    }
    void month(YearMonth m) { first = m.atDay(1).with(TemporalAdjusters.previousOrSame(S.weekStart())); rows = 6; month = m.getMonthValue(); if (!first.plusDays(35).isBefore(m.atEndOfMonth().plusDays(1))) rows = 5; }

    void draw(Canvas k, float w, float h, float den, float fs) {
        LocalDate today = LocalDate.now();
        head = 22 * den * fs; gutter = weekNo ? 22 * den * fs : 0;
        cw = (w - gutter) / 7; ch = (h - head) / rows;
        boolean tight = ch < 66 * den; // flache Zellen, vor allem in Widgets
        float small = 11.5f * den * fs, num = (tight ? 12 : 13) * den * fs, ev = textSize * den * fs * (tight ? .84f : 1), bar = ev * 1.42f, gap = 1.5f * den;
        Typeface bold = Typeface.create("sans-serif-medium", Typeface.BOLD), norm = Typeface.create("sans-serif", Typeface.NORMAL);
        for (int i = 0; i < 7; i++) {
            LocalDate d = first.plusDays(i);
            tp.setTypeface(bold); tp.setTextSize(small); tp.setColor(d.getDayOfWeek() == DayOfWeek.SUNDAY ? Ui.readable(0xFFE5484D, dark) : sub); tp.setTextAlign(Paint.Align.CENTER);
            k.drawText(new String[]{"Mo", "Di", "Mi", "Do", "Fr", "Sa", "So"}[d.getDayOfWeek().getValue() - 1], gutter + cw * (i + .5f), head * .72f, tp);
        }
        for (int r = 0; r < rows; r++) {
            float y = head + r * ch;
            LocalDate a = first.plusDays(7L * r), b = a.plusDays(6);
            p.setColor(line); k.drawRect(0, y, w, y + Math.max(1, den * .7f), p);
            if (weekNo) { tp.setTypeface(norm); tp.setTextSize(small * .9f); tp.setColor(sub); k.drawText("" + a.plusDays(3).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR), gutter / 2, y + num * 1.5f, tp); }
            float top = y + num * (tight ? 1.85f : 1.95f);
            int lanes = Math.max(0, (int) ((y + ch - top) / (bar + gap)));
            for (int i = 0; i < 7; i++) {
                LocalDate d = a.plusDays(i);
                float x = gutter + i * cw, cx = x + cw / 2, cy = y + num * 1.02f;
                if (d.equals(sel)) { p.setColor(Ui.alpha(accent, 40)); k.drawRoundRect(new RectF(x + den, y + den, x + cw - den, y + ch - den), 8 * den, 8 * den, p); }
                boolean out = month != 0 && d.getMonthValue() != month, hol = false;
                for (Occ o : occ) if (o.src == Occ.HOLIDAY && o.on(d)) hol = true;
                int c = d.getDayOfWeek() == DayOfWeek.SUNDAY || hol ? Ui.readable(0xFFE5484D, dark) : text;
                if (d.equals(today)) { p.setColor(accent); k.drawCircle(cx, cy, num * .88f, p); c = Ui.on(accent); }
                tp.setTypeface(d.equals(today) ? bold : norm); tp.setTextSize(num); tp.setColor(out ? Ui.alpha(c, 110) : c); tp.setTextAlign(Paint.Align.CENTER);
                k.drawText("" + d.getDayOfMonth(), cx, cy + num * .36f, tp);
                String[] wt = weather.get(d);
                if (wt != null && !tight && cw > num * 3.6f) { tp.setTextSize(num * .72f); tp.setColor(0xFF000000); k.drawText(wt[0], x + cw - num * .62f, y + num * .95f, tp); }
            }
            // Balken auf Spuren verteilen
            List<Occ> week = new ArrayList<>();
            for (Occ o : occ) if (!o.d1.isBefore(a) && !o.d0.isAfter(b)) week.add(o);
            if (lanes > 1) { // passt nicht alles, bleibt die letzte Spur für "+n" frei
                int max = 0;
                for (int i = 0; i < 7; i++) { int n = 0; for (Occ o : week) if (o.on(a.plusDays(i))) n++; max = Math.max(max, n); }
                if (max > lanes) lanes--;
            }
            boolean[][] used = new boolean[lanes + 1][7];
            int[] hidden = new int[7];
            for (Occ o : week) {
                int s = (int) Math.max(0, ChronoUnit.DAYS.between(a, o.d0)), e = (int) Math.min(6, ChronoUnit.DAYS.between(a, o.d1)), ln = 0;
                for (; ln < lanes; ln++) { boolean ok = true; for (int i = s; i <= e; i++) ok &= !used[ln][i]; if (ok) break; }
                if (ln >= lanes) { for (int i = s; i <= e; i++) hidden[i]++; continue; }
                for (int i = s; i <= e; i++) used[ln][i] = true;
                float x0 = gutter + s * cw + den, x1 = gutter + (e + 1) * cw - den, y0 = top + ln * (bar + gap);
                boolean solid = o.allDay || o.multi() || S.num("evStyle", 0) == 1;
                int fg;
                if (S.num("evStyle", 0) == 2 && !solid) { p.setColor(o.color); k.drawCircle(x0 + 4 * den, y0 + bar / 2, 2.6f * den, p); fg = text; x0 += 7 * den; }
                else if (solid) { p.setColor(o.color); k.drawRoundRect(new RectF(x0, y0, x1, y0 + bar), 4 * den, 4 * den, p); fg = Ui.on(o.color); }
                else { p.setColor(Ui.alpha(o.color, dark ? 80 : 48)); k.drawRoundRect(new RectF(x0, y0, x1, y0 + bar), 4 * den, 4 * den, p); p.setColor(o.color); k.drawRect(x0, y0 + den, x0 + 2.2f * den, y0 + bar - den, p); fg = text; x0 += 1.6f * den; }
                tp.setTypeface(norm); tp.setTextSize(ev); tp.setColor(fg); tp.setTextAlign(Paint.Align.LEFT);
                k.save(); k.clipRect(x0, y0, x1 - den, y0 + bar);
                k.drawText(o.title.replace('\n', ' '), x0 + 2.2f * den, y0 + bar * .74f, tp);
                k.restore();
            }
            for (int i = 0; i < 7; i++) if (hidden[i] > 0) {
                tp.setTypeface(bold); tp.setTextSize(ev * .92f); tp.setColor(sub);
                float ly = top + lanes * (bar + gap);
                boolean below = ly + bar * .8f < y + ch;
                tp.setTextAlign(below ? Paint.Align.LEFT : Paint.Align.RIGHT);
                k.drawText("+" + hidden[i], below ? gutter + i * cw + 3 * den : gutter + (i + 1) * cw - den, below ? ly + bar * .74f : y + num * .9f, tp);
            }
        }
    }
}
