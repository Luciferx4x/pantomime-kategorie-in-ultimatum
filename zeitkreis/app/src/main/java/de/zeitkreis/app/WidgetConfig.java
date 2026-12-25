package de.zeitkreis.app;

import android.appwidget.*;
import android.content.*;
import android.os.Bundle;
import android.widget.*;
import java.util.*;

/** Aussehen eines einzelnen Widgets. */
public class WidgetConfig extends Base {
    private int id;
    private String cls = "";
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0);
        setResult(RESULT_CANCELED, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
        if (id == 0) { finish(); return; }
        AppWidgetProviderInfo i = AppWidgetManager.getInstance(this).getAppWidgetInfo(id);
        if (i != null) cls = i.provider.getClassName();
        show();
    }
    private void show() {
        LinearLayout l = page("Widget anpassen"), c = Ui.card(this, l);
        String[] n = {"Wie die App", "Hell", "Dunkel"};
        int t = S.num(Widgets.k(id, "theme"), 0);
        Ui.item(c, "Helligkeit", n[t], null, () -> Ui.choose(this, "Helligkeit", Arrays.asList(n), t, k -> { S.put(Widgets.k(id, "theme"), k); show(); }));
        Ui.item(c, "Hintergrundfarbe", S.num(Widgets.k(id, "bg"), 0) == 0 ? "Automatisch" : "Eigene Farbe", Ui.dot(this, Widgets.bg(this, id), 24), () -> Ui.color(this, "Hintergrundfarbe", Widgets.bg(this, id), "Automatisch", x -> { S.put(Widgets.k(id, "bg"), x); show(); }));
        slider(c, "Deckkraft", "alpha", 92, 0, 100); slider(c, "Schriftgröße", "text", 100, 70, 160);
        if (cls.endsWith("Agenda")) { String[] d = {"3 Tage", "7 Tage", "30 Tage", "90 Tage"}; int[] v = {3, 7, 30, 90}; int cur = S.num(Widgets.k(id, "days"), 30), s = 2; for (int i = 0; i < 4; i++) if (v[i] == cur) s = i; int f = s; Ui.item(c, "Zeitraum", d[s], null, () -> Ui.choose(this, "Zeitraum", Arrays.asList(d), f, k -> { S.put(Widgets.k(id, "days"), v[k]); show(); })); }
        if (cls.endsWith("Next")) Ui.toggle(c, "Countdown zu angepinntem Termin", "Statt des nächsten Termins", S.num(Widgets.k(id, "pinned"), 0) == 1, on -> S.put(Widgets.k(id, "pinned"), on ? 1 : 0));
        l.addView(Ui.button(this, "Fertig", true, () -> { setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)); Widgets.update(this); finish(); }), Ui.lp(this, -1, -2, 14, 14, 14, 0));
    }
    private void slider(LinearLayout c, String title, String key, int def, int min, int max) {
        Ui.divider(c);
        TextView t = Ui.tv(this, title + ": " + S.num(Widgets.k(id, key), def) + " %", 16, Ui.text(this));
        c.addView(t, Ui.lp(this, -1, -2, 16, 12, 16, 0));
        SeekBar b = Ui.seek(this, max - min, S.num(Widgets.k(id, key), def) - min, v -> { S.put(Widgets.k(id, key), v + min); t.setText(title + ": " + (v + min) + " %"); });
        b.setContentDescription(title);
        c.addView(b, Ui.lp(this, -1, -2, 6, 0, 6, 8));
    }
    @Override protected void onStop() { super.onStop(); Widgets.update(this); }
}
