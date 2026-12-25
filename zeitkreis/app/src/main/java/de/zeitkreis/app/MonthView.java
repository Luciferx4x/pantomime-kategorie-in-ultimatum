package de.zeitkreis.app;

import android.content.Context;
import android.graphics.Canvas;
import android.view.*;
import java.time.LocalDate;
import java.util.function.Consumer;

final class MonthView extends View {
    MonthDraw m;
    Consumer<LocalDate> tap, hold;
    private float x, y;
    MonthView(Context c, MonthDraw m) {
        super(c); this.m = m;
        setOnClickListener(v -> { LocalDate d = at(x, y); if (d != null && tap != null) tap.accept(d); });
        setOnLongClickListener(v -> { LocalDate d = at(x, y); if (d != null && hold != null) hold.accept(d); return true; });
        setContentDescription("Monatsübersicht");
    }
    private LocalDate at(float x, float y) { if (m.cw == 0 || y < m.head || x < m.gutter) return null; int c = Math.min(6, (int) ((x - m.gutter) / m.cw)), r = Math.min(m.rows - 1, (int) ((y - m.head) / m.ch)); return m.first.plusDays(r * 7L + c); }
    @Override public boolean onTouchEvent(MotionEvent e) { x = e.getX(); y = e.getY(); return super.onTouchEvent(e); }
    @Override protected void onDraw(Canvas k) { android.util.DisplayMetrics d = getResources().getDisplayMetrics(); m.draw(k, getWidth(), getHeight(), d.density, getResources().getConfiguration().fontScale); }
}
