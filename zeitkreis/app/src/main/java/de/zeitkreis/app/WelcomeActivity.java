package de.zeitkreis.app;

import android.Manifest;
import android.os.*;
import android.view.Gravity;
import android.widget.*;

/** Erster Start: Name, Wohnort, vorhandene Kalender. */
public class WelcomeActivity extends Base {
    private EditText name;
    @Override protected void onCreate(Bundle b) { super.onCreate(b); show(); if (b == null) { S.put("tmp_calAsked", true); need(() -> { st.changed(); show(); }, CAL); } }
    @Override public void changed() { if (name == null || !name.hasFocus()) show(); }
    private void show() {
        if (name != null && name.length() > 0) S.put("myName", name.getText().toString().trim());
        root.removeAllViews();
        ScrollView sc = new ScrollView(this);
        LinearLayout l = Ui.col(this);
        sc.addView(l); root.addView(sc, Ui.lp(-1, 0, 1));
        ImageView im = new ImageView(this); im.setImageResource(R.drawable.logo); l.addView(im, Ui.lp(this, -1, Ui.dp(this, 92), 0, 28, 0, 8));
        TextView t = Ui.bold(Ui.tv(this, "Willkommen bei Zeitkreis", 26, Ui.onBg(this))); t.setGravity(Gravity.CENTER); l.addView(t);
        t = Ui.tv(this, "Ein Kalender für dich und deine Leute.", 16, Ui.onBg(this)); t.setGravity(Gravity.CENTER); t.setAlpha(.8f); l.addView(t, Ui.lp(this, -1, -2, 20, 4, 20, 14));
        LinearLayout c = Ui.card(this, l);
        c.addView(Ui.tv(this, "Dein Name (sehen nur Mitglieder deiner Kalender)", 13.5f, Ui.sub(this)), Ui.lp(this, -1, -2, 16, 14, 16, 6));
        name = Ui.input(this, "Name", S.str("myName", ""), false); c.addView(name, Ui.lp(this, -1, -2, 14, 0, 14, 14));
        c = Ui.card(this, l);
        Ui.item(c, "Wohnort", S.str("home", "").isEmpty() ? "Für Feiertage, Wetter und Events" : S.str("home", "") + " · " + Holidays.name(Holidays.COUNTRIES, S.country()), null, () -> PlaceActivity.pick(this, o -> { PlaceActivity.home(st, o); show(); }));
        String[][] r = Holidays.regions(S.country());
        if (r.length > 0) Ui.item(c, S.country().equals("CH") ? "Kanton" : "Bundesland", S.region().isEmpty() ? "Bitte wählen, bestimmt die Feiertage" : Holidays.name(r, S.region()), null, () -> SettingsActivity.region(this, this::show));
        c = Ui.card(this, l);
        boolean dv = Device.has(this, Manifest.permission.READ_CALENDAR);
        Ui.item(c, dv ? "Vorhandene Kalender verbunden ✓" : "Vorhandene Kalender anzeigen", dv ? Device.calendars(this).size() + " Kalender auf diesem Handy gefunden" : "Google, Samsung, Outlook und andere", null, dv ? null : () -> connect(() -> { st.changed(); show(); }));
        if (Build.VERSION.SDK_INT >= 33) { boolean n = Device.has(this, Manifest.permission.POST_NOTIFICATIONS); Ui.item(c, n ? "Erinnerungen erlaubt ✓" : "Erinnerungen erlauben", null, null, n ? null : () -> need(this::show, Manifest.permission.POST_NOTIFICATIONS)); }
        l.addView(Ui.button(this, "Los geht's", true, () -> { String x = name.getText().toString().trim(); if (!x.isEmpty()) S.put("myName", x); S.put("welcomed", true); finish(); }), Ui.lp(this, -1, -2, 14, 16, 14, 24));
    }
    @Override public void onBackPressed() { S.put("welcomed", true); super.onBackPressed(); }
}
