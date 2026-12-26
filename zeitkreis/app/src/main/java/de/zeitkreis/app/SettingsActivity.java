package de.zeitkreis.app;

import android.Manifest;
import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.widget.*;
import java.util.*;
import java.util.function.*;
import org.json.*;

public class SettingsActivity extends Base {
    static void open(Activity a, String s) { a.startActivity(new Intent(a, SettingsActivity.class).putExtra("s", s)); }
    private String s;
    private String updState = "";

    @Override protected void onCreate(Bundle b) { super.onCreate(b); s = getIntent().getStringExtra("s"); if (s == null) s = "look"; show(); }
    @Override protected void onRestart() { super.onRestart(); show(); }

    static void remind(Activity a, String title, boolean none, IntConsumer r) {
        int[] v = {0, 5, 10, 15, 30, 60, 120, 1440, 2880, 10080};
        List<String> n = new ArrayList<>();
        for (int m : v) n.add(Fmt.rem(m));
        n.add("Eigene Zeit ..."); if (none) n.add("Keine");
        Ui.choose(a, title, n, -1, k -> { if (k < v.length) r.accept(v[k]); else if (k == v.length) Ui.ask(a, "Minuten vorher", "45", "", t -> { try { r.accept(Math.max(0, Math.min(40320, Integer.parseInt(t)))); } catch (NumberFormatException e) { Ui.toast(a, "Bitte eine Zahl eingeben"); } }); else r.accept(-1); });
    }
    static void region(Base a, Runnable then) {
        String[][] r = Holidays.regions(S.country());
        List<String> n = new ArrayList<>(); int sel = -1;
        for (int i = 0; i < r.length; i++) { n.add(r[i][1]); if (r[i][0].equals(S.region())) sel = i; }
        Ui.choose(a, S.country().equals("CH") ? "Kanton" : "Bundesland", n, sel, k -> { S.put("region", r[k][0]); Holidays.clear(); a.st.changed(); Net.bg.execute(() -> Holidays.fetch(a.st, java.time.LocalDate.now().getYear())); then.run(); });
    }

    private void restyle() { relook(); Widgets.update(this); recreate(); }
    private void pick(LinearLayout c, String title, String key, int def, String[] n, int[] v, boolean style) {
        int cur = S.num(key, def), i = 0;
        for (int k = 0; k < v.length; k++) if (v[k] == cur) i = k;
        int sel = i;
        Ui.item(c, title, n[i], null, () -> Ui.choose(this, title, Arrays.asList(n), sel, k -> { S.put(key, v[k]); st.changed(); if (style) restyle(); else show(); }));
    }
    private void slider(LinearLayout c, String title, String key, int def, int min, int max, String unit, boolean style) {
        Ui.divider(c);
        TextView t = Ui.tv(this, title + ": " + S.num(key, def) + unit, 16, Ui.text(this));
        c.addView(t, Ui.lp(this, -1, -2, 16, 12, 16, 0));
        SeekBar b = Ui.seek(this, max - min, S.num(key, def) - min, v -> { });
        b.setContentDescription(title);
        b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar x, int v, boolean u) { t.setText(title + ": " + (v + min) + unit); }
            public void onStartTrackingTouch(SeekBar x) { }
            public void onStopTrackingTouch(SeekBar x) { S.put(key, x.getProgress() + min); if (style) restyle(); else { relook(); st.changed(); } }
        });
        c.addView(b, Ui.lp(this, -1, -2, 6, 0, 6, 8));
    }
    private void colorItem(LinearLayout c, String title, String key, int def, boolean style) { Ui.item(c, title, null, Ui.dot(this, S.num(key, def), 24), () -> Ui.color(this, title, S.num(key, def), "Zurücksetzen", x -> { S.put(key, x == 0 ? def : x); st.changed(); if (style) restyle(); else show(); })); }

    private void show() {
        switch (s) { case "me": me(); break; case "view": view(); break; case "online": online(); break; case "remind": reminders(); break; case "compat": compat(); break; case "widgets": widgets(); break; case "backup": backup(); break; case "update": update(); break; default: look(); }
    }

    private static final Object[][] THEMES = {{"Standard", "system", 0xFF5B6CFF, "plain", 0, 0}, {"Morgenrot", "light", 0xFFE5484D, "gradient", 0xFFFFE3C2, 0xFFFFC2D4}, {"Ozean", "dark", 0xFF22B8CF, "gradient", 0xFF0B2A3C, 0xFF0D4A5E}, {"Wald", "light", 0xFF2F9E62, "gradient", 0xFFDDF3E0, 0xFFF4F6D8}, {"Flieder", "light", 0xFF8B5CF6, "gradient", 0xFFE9E0FF, 0xFFFBE4F6}, {"Mitternacht", "black", 0xFF8AA2FF, "plain", 0, 0}, {"Glut", "dark", 0xFFFF8A3D, "gradient", 0xFF2A1410, 0xFF4A1E1A}, {"Papier", "light", 0xFF1F2937, "color", 0xFFF3EDE2, 0}};
    private void look() {
        LinearLayout l = page("Aussehen");
        Ui.header(this, l, "Fertige Designs");
        LinearLayout r = Ui.pad(Ui.row(this), 10, 4);
        for (Object[] t : THEMES) {
            LinearLayout x = Ui.col(this); x.setGravity(android.view.Gravity.CENTER);
            boolean dark = !t[1].equals("light"), plain = t[3].equals("plain");
            int a = plain ? dark && !t[1].equals("system") ? 0xFF000000 : 0xFFF5F6FA : (int) t[4], b = plain || (int) t[5] == 0 ? a : (int) t[5];
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{a, b}); g.setCornerRadius(Ui.dp(this, 14)); g.setStroke(Ui.dp(this, 1), 0x44888888);
            FrameLayout f = new FrameLayout(this); f.setBackground(g);
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24), android.view.Gravity.CENTER); f.addView(Ui.dot(this, (int) t[2], 24), p);
            x.addView(f, new LinearLayout.LayoutParams(Ui.dp(this, 76), Ui.dp(this, 64)));
            TextView n = Ui.tv(this, (String) t[0], 12.5f, Ui.onBg(this)); n.setGravity(android.view.Gravity.CENTER); x.addView(n);
            x.setOnClickListener(v -> { S.p.edit().putString("theme", (String) t[1]).putInt("accent", (int) t[2]).putString("bgMode", (String) t[3]).putInt("bgColor", (int) t[4]).putInt("bgColor2", (int) t[5]).apply(); restyle(); });
            r.addView(x, Ui.lp(this, -2, -2, 5, 4, 5, 4));
        }
        HorizontalScrollView h = new HorizontalScrollView(this); h.setHorizontalScrollBarEnabled(false); h.addView(r); l.addView(h);
        LinearLayout c = Ui.card(this, l);
        String[] tk = {"system", "light", "dark", "black"}, tn = {"Wie das Handy", "Hell", "Dunkel", "Schwarz (spart Akku)"};
        int ti = Math.max(0, Arrays.asList(tk).indexOf(S.str("theme", "system")));
        Ui.item(c, "Helligkeit", tn[ti], null, () -> Ui.choose(this, "Helligkeit", Arrays.asList(tn), ti, k -> { S.put("theme", tk[k]); restyle(); }));
        colorItem(c, "Hauptfarbe", "accent", 0xFF5B6CFF, true);
        Ui.header(this, l, "Hintergrund");
        c = Ui.card(this, l);
        String[] bk = {"plain", "color", "gradient", "photo"}, bn = {"Schlicht", "Eigene Farbe", "Farbverlauf", "Eigenes Foto"};
        int bi = Math.max(0, Arrays.asList(bk).indexOf(S.str("bgMode", "plain")));
        Ui.item(c, "Art", bn[bi], null, () -> Ui.choose(this, "Hintergrund", Arrays.asList(bn), bi, k -> { if (k == 3) photo(); else { S.put("bgMode", bk[k]); if (k > 0 && S.num("bgColor", 0) == 0) { S.put("bgColor", Ui.dark(this) ? 0xFF1B2236 : 0xFFDDE3FF); S.put("bgColor2", Ui.dark(this) ? 0xFF3A2440 : 0xFFFFDCEB); } restyle(); } }));
        if (bi == 1 || bi == 2) colorItem(c, bi == 1 ? "Farbe" : "Farbe oben", "bgColor", 0xFFDDE3FF, true);
        if (bi == 2) colorItem(c, "Farbe unten", "bgColor2", 0xFFFFDCEB, true);
        if (bi == 3) { Ui.item(c, "Anderes Foto wählen", null, null, this::photo); slider(c, "Foto abschwächen", "bgDim", 45, 0, 90, " %", true); }
        if (bi > 0) slider(c, "Deckkraft der Karten", "cardOpacity", 90, 40, 100, " %", true);
        Ui.header(this, l, "Form und Schrift");
        c = Ui.card(this, l);
        slider(c, "Schriftgröße", "font", 100, 80, 140, " %", true);
        slider(c, "Runde Ecken", "radius", 16, 0, 28, "", true);
        Ui.header(this, l, "Farben im Kalender");
        c = Ui.card(this, l);
        colorItem(c, "Feiertage", "holColor", 0xFFE5484D, false); colorItem(c, "Schulferien", "schoolColor", 0xFF30A46C, false); colorItem(c, "Besondere Tage", "specialColor", 0xFFB07CE8, false); colorItem(c, "Events aus der Umgebung", "discColor", 0xFFF59E0B, false);
    }
    private void photo() {
        forResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), i -> Net.bg.execute(() -> {
            try {
                BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
                try (java.io.InputStream in = getContentResolver().openInputStream(i.getData())) { BitmapFactory.decodeStream(in, null, o); }
                o.inSampleSize = 1; while (Math.min(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= 1000) o.inSampleSize *= 2; o.inJustDecodeBounds = false;
                Bitmap b; try (java.io.InputStream in = getContentResolver().openInputStream(i.getData())) { b = BitmapFactory.decodeStream(in, null, o); }
                if (b == null) throw new java.io.IOException();
                try (java.io.InputStream in = getContentResolver().openInputStream(i.getData())) { if (Build.VERSION.SDK_INT >= 24) { int q = new android.media.ExifInterface(in).getAttributeInt("Orientation", 1), a = q == 6 ? 90 : q == 3 ? 180 : q == 8 ? 270 : 0; if (a != 0) { Matrix m = new Matrix(); m.postRotate(a); b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true); } } }
                try (java.io.FileOutputStream f = new java.io.FileOutputStream(new java.io.File(getFilesDir(), "bg.jpg"))) { b.compress(Bitmap.CompressFormat.JPEG, 88, f); }
                S.put("bgMode", "photo"); runOnUiThread(this::restyle);
            } catch (Exception e) { Ui.toast(this, "Dieses Bild lässt sich nicht laden"); }
        }));
    }

    private void view() {
        LinearLayout l = page("Kalenderansicht"), c = Ui.card(this, l);
        pick(c, "Startansicht", "startView", 0, new String[]{"Monat", "Woche", "3 Tage", "Tag", "Agenda", "Jahr"}, new int[]{0, 1, 2, 3, 4, 5}, false);
        pick(c, "Woche beginnt am", "weekStart", 1, new String[]{"Montag", "Samstag", "Sonntag"}, new int[]{1, 6, 7}, true);
        pick(c, "Terminstil", "evStyle", 0, new String[]{"Zart mit Farbstreifen", "Kräftig gefüllt", "Nur ein Farbpunkt"}, new int[]{0, 1, 2}, true);
        Ui.toggle(c, "Wochennummern", null, S.on("weekNo", false), on -> { S.put("weekNo", on); st.changed(); });
        Ui.toggle(c, "24-Stunden-Uhr", null, S.on("h24", true), on -> { S.put("h24", on); st.changed(); });
        Ui.toggle(c, "Wetter anzeigen", "Für deinen ersten Ort, von Open-Meteo", S.on("weather", true), on -> { S.put("weather", on); st.changed(); });
        slider(c, "Schrift in der Monatsansicht", "cellText", 11, 8, 16, "", false);
        slider(c, "Höhe einer Stunde", "hourH", 56, 36, 110, "", false);
        Ui.header(this, l, "Neue Termine");
        c = Ui.card(this, l);
        pick(c, "Übliche Dauer", "defLen", 60, new String[]{"15 Minuten", "30 Minuten", "45 Minuten", "1 Stunde", "1,5 Stunden", "2 Stunden"}, new int[]{15, 30, 45, 60, 90, 120}, false);
        pick(c, "Übliche Uhrzeit", "newHour", 12, new String[]{"8 Uhr", "9 Uhr", "10 Uhr", "12 Uhr", "15 Uhr", "18 Uhr", "20 Uhr"}, new int[]{8, 9, 10, 12, 15, 18, 20}, false);
    }

    private void online() {
        LinearLayout l = page("Wohnort und Events");
        Ui.header(this, l, "Feiertage");
        LinearLayout c = Ui.card(this, l);
        Ui.item(c, "Wohnort", S.str("home", "").isEmpty() ? "Noch nicht gewählt" : S.str("home", ""), null, () -> PlaceActivity.pick(this, o -> { PlaceActivity.home(st, o); show(); }));
        List<String> n = new ArrayList<>(); int sel = 0;
        for (int i = 0; i < Holidays.COUNTRIES.length; i++) { n.add(Holidays.COUNTRIES[i][1]); if (Holidays.COUNTRIES[i][0].equals(S.country())) sel = i; }
        int cs = sel;
        Ui.item(c, "Land", n.get(sel), null, () -> Ui.choose(this, "Land", n, cs, k -> { S.put("country", Holidays.COUNTRIES[k][0]); S.put("region", ""); Holidays.clear(); st.changed(); Net.bg.execute(() -> Holidays.fetch(st, java.time.LocalDate.now().getYear())); show(); }));
        if (Holidays.regions(S.country()).length > 0) Ui.item(c, S.country().equals("CH") ? "Kanton" : "Bundesland", S.region().isEmpty() ? "Nicht gewählt, nur landesweite Feiertage" : Holidays.name(Holidays.regions(S.country()), S.region()), null, () -> region(this, this::show));
        Ui.toggle(c, "Feiertage zeigen", null, S.on("holidays", true), on -> { S.put("holidays", on); Holidays.clear(); st.changed(); });
        Ui.toggle(c, "Schulferien zeigen", "Braucht ein Bundesland und einmal Internet", S.on("school", false), on -> { S.put("school", on); Holidays.clear(); st.changed(); Net.bg.execute(() -> Holidays.fetch(st, java.time.LocalDate.now().getYear())); });
        Ui.toggle(c, "Besondere Tage zeigen", null, S.on("special", true), on -> { S.put("special", on); Holidays.clear(); st.changed(); });
        Ui.header(this, l, "Orte für Events");
        c = Ui.card(this, l);
        List<JSONObject> cities = S.cities();
        for (JSONObject o : cities) Ui.item(c, o.optString("n"), o.optString("info"), Ui.icon(this, R.drawable.ic_close, "Entfernen", Ui.sub(this), () -> { cities.remove(o); S.cities(cities); show(); }), null);
        Ui.item(c, "Ort hinzufügen", null, null, () -> PlaceActivity.pick(this, o -> { cities.add(o); S.cities(cities); show(); Net.bg.execute(() -> { Discover.refresh(st); Weather.refresh(st); }); }));
        slider(c, "Umkreis", "discKm", Discover.KM, 5, 150, " km", false);
        Ui.toggle(c, "Direkt im Kalender zeigen", null, S.on("discInCal", true), on -> { S.put("discInCal", on); st.changed(); });
        Ui.header(this, l, "Welche Events");
        c = Ui.card(this, l);
        for (String[] x : Discover.CATS) Ui.toggle(c, x[1] + "  " + x[2], null, !S.set("discCatOff").contains(x[0]), on -> { S.toggle("discCatOff", x[0]); st.changed(); });
        Ui.header(this, l, "Quellen");
        c = Ui.card(this, l);
        Set<String> off = S.set("discOff");
        boolean tm = !Discover.tmKey().isEmpty();
        Ui.toggle(c, "Webseiten der Clubs", "Termine direkt vom Club. In Leipzig: Twenty One (Leipzig Beatzz) und Club N39", !off.contains(Discover.SITES), on -> S.toggle("discOff", Discover.SITES));
        for (String u : Discover.ownSites()) Ui.item(c, u.replaceFirst("^https?://(www\\.)?", "").replaceAll("/$", ""), "Von dir hinzugefügt", Ui.icon(this, R.drawable.ic_close, "Entfernen", Ui.sub(this), () -> { List<String> w = Discover.ownSites(); w.remove(u); S.put("clubSites", android.text.TextUtils.join("\n", w)); show(); Net.bg.execute(() -> Discover.refresh(st)); }), null);
        Ui.item(c, "Club oder Veranstalter hinzufügen", "Adresse der Seite mit den Terminen einfügen", null, () -> Ui.ask(this, "Webseite mit Terminen", "https://...", "", t -> addSite(t.trim())));
        Ui.toggle(c, "Clubs, Partys und Konzerte", "Programm von PRINZ und urbanite für 20 deutsche Großstädte und ihr Umland", !off.contains(Discover.CLUBS), on -> S.toggle("discOff", Discover.CLUBS));
        Ui.toggle(c, "Feste und Kultur", "Offene Kalender von Städten und Regionen in Deutschland, gesammelt von destination.one", !off.contains(Discover.REGION), on -> S.toggle("discOff", Discover.REGION));
        Ui.toggle(c, "Kulturzentren", "Konzerte und Partys der alternativen Szene von radar.squat.net, zurzeit vor allem Berlin", !off.contains(Discover.RADAR), on -> S.toggle("discOff", Discover.RADAR));
        Ui.item(c, "Ticketmaster" + (tm ? " ✓" : ""), tm ? "Konzerte, Shows, Theater und Sport sind eingeschaltet" : "Konzerte, Shows, Theater und Sport. Zusätzliche große Events. Den Schlüssel gibt es nur mit einer geschäftlichen E-Mail-Adresse", null, () -> ticketmaster(this, this::show));
        Ui.toggle(c, "Fußball und Eishockey", "Heimspiele in deinen Orten: 1. bis 3. Liga, Frauen-Bundesliga, DFB-Pokal, DEL und DEL2", !off.contains("Fußball"), on -> S.toggle("discOff", "Fußball"));
        Ui.toggle(c, "Stadtkalender", "Köln: Kultur und Konzerte der Stadt. Berlin: Straßenfeste und Weihnachtsmärkte", !off.contains("Stadtkalender"), on -> S.toggle("discOff", "Stadtkalender"));
        Ui.toggle(c, "Mobilizon", "Treffen und Kultur aus freien Netzwerken, je nach Stadt wenig", !off.contains("Mobilizon"), on -> S.toggle("discOff", "Mobilizon"));
        Ui.item(c, "Mobilizon-Server", S.str("mobServers", Discover.SERVERS), null, () -> Ui.ask(this, "Mobilizon-Server", "mobilizon.fr mobilize.berlin", S.str("mobServers", Discover.SERVERS), t -> { S.put("mobServers", t.isEmpty() ? Discover.SERVERS : t); show(); Net.bg.execute(() -> Discover.refresh(st)); }));
        Ui.item(c, "Veranstaltungskalender deiner Stadt", "Viele Städte, Vereine und Clubs bieten einen Kalender-Link an. Hier abonnieren", null, () -> Ui.ask(this, "Adresse des Kalenders", "https://... .ics", "", t -> CalActivity.subscribe(this, t, "")));
    }
    private void addSite(String t) {
        if (t.isEmpty()) return;
        String u = "https://" + t.replaceFirst("(?i)^https?://", "");
        Ui.toast(this, "Sehe nach ...");
        Net.bg.execute(() -> {
            int n = 0; boolean net = true;
            try { n = Discover.parseSite(Net.get(u), "", 0, 0, 0).size(); } catch (Exception e) { net = false; }
            int k = n; boolean ok = net;
            runOnUiThread(() -> {
                if (k == 0) { Ui.toast(this, ok ? "Auf dieser Seite sind keine lesbaren Termine. Versuche die Seite mit dem Programm" : "Die Seite ist nicht erreichbar"); return; }
                List<String> w = Discover.ownSites(); if (!w.contains(u)) w.add(u);
                S.put("clubSites", android.text.TextUtils.join("\n", w)); Ui.toast(this, k + (k == 1 ? " Termin" : " Termine") + " gefunden"); show();
                Net.bg.execute(() -> Discover.refresh(st));
            });
        });
    }
    static void ticketmaster(Base a, Runnable then) {
        Ui.Sheet s = Ui.sheet(a, "Ticketmaster einschalten");
        s.box.addView(Ui.tv(a, "1. Auf der Webseite kostenlos anmelden\n2. Unter „My Apps“ den „Consumer Key“ kopieren\n3. Hier einfügen", 15.5f, Ui.text(a)), Ui.lp(a, -1, -2, 20, 0, 20, 12));
        EditText e = Ui.input(a, "Consumer Key", S.str("tmKey", ""), false);
        s.box.addView(e, Ui.lp(a, -1, -2, 16, 0, 16, 10));
        s.box.addView(Ui.button(a, "Speichern", true, () -> { S.put("tmKey", e.getText().toString().trim()); s.close(); then.run(); Net.bg.execute(() -> Discover.refresh(a.st)); }), Ui.lp(a, -1, -2, 16, 0, 16, 8));
        s.box.addView(Ui.button(a, "Webseite öffnen", false, () -> a.tryStart(new Intent(Intent.ACTION_VIEW, Uri.parse("https://developer-acct.ticketmaster.com/user/register")))), Ui.lp(a, -1, -2, 16, 0, 16, 4));
    }

    private void me() {
        LinearLayout l = page("Dein Profil"), c = Ui.card(this, l);
        Ui.item(c, "Benutzername", S.myName(), null, () -> Ui.ask(this, "Benutzername", "Name", S.str("myName", ""), t -> {
            String n = t.replaceAll("\\s+", " ").trim();
            if (n.isEmpty()) { Ui.toast(this, "Der Name darf nicht leer sein"); return; }
            S.put("myName", n.substring(0, n.offsetByCodePoints(0, Math.min(40, n.codePointCount(0, n.length()))))); profile();
        }));
        Ui.item(c, "Deine Farbe", null, Ui.dot(this, S.num("myColor", 0xFF5B6CFF), 24), () -> Ui.color(this, "Deine Farbe", S.num("myColor", 0xFF5B6CFF), "Zurücksetzen", x -> { S.put("myColor", x == 0 ? 0xFF5B6CFF : x); profile(); }));
        TextView t = Ui.tv(this, "Name und Farbe sehen nur die Mitglieder deiner gemeinsamen Kalender. Der neue Name steht auch bei Terminen, Zusagen und Kommentaren, die du früher eingetragen hast.", 14, Ui.onBg(this)); t.setAlpha(.8f);
        l.addView(t, Ui.lp(this, -1, -2, 24, 8, 24, 8));
    }
    private void profile() { Sync.get(this).profile(); st.changed(); show(); }

    private void reminders() {
        LinearLayout l = page("Erinnerungen"), c = Ui.card(this, l);
        int d = S.num("defRem", 30);
        Ui.item(c, "Üblicher Vorlauf", d < 0 ? "Keine Erinnerung" : Fmt.rem(d), null, () -> remind(this, "Üblicher Vorlauf", true, m -> { S.put("defRem", m); show(); }));
        Ui.toggle(c, "Tagesüberblick", "Morgens alles auf einen Blick", S.on("briefing", false), on -> { S.put("briefing", on); Rem.schedule(this); show(); });
        if (S.on("briefing", false)) pick(c, "Uhrzeit des Überblicks", "briefingH", 7, new String[]{"5 Uhr", "6 Uhr", "7 Uhr", "8 Uhr", "9 Uhr", "20 Uhr"}, new int[]{5, 6, 7, 8, 9, 20}, false);
        Ui.toggle(c, "Neues aus gemeinsamen Kalendern", null, S.on("notifyShared", true), on -> S.put("notifyShared", on));
        c = Ui.card(this, l);
        if (Build.VERSION.SDK_INT >= 33 && !Device.has(this, Manifest.permission.POST_NOTIFICATIONS)) Ui.item(c, "Mitteilungen erlauben", "Zurzeit blockiert", null, () -> need(this::show, Manifest.permission.POST_NOTIFICATIONS));
        if (Build.VERSION.SDK_INT >= 26) Ui.item(c, "Ton und Vibration", "Android-Einstellungen für Mitteilungen", null, () -> tryStart(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())));
        if (Build.VERSION.SDK_INT >= 23) Ui.item(c, "Akku-Einstellungen", "Kommen Erinnerungen zu spät (oft bei Xiaomi), hier Autostart und „Keine Beschränkung“ einschalten", null, () -> tryStart(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
        Ui.header(this, l, "In gemeinsamen Kalendern");
        c = Ui.card(this, l);
        Ui.item(c, "Vermittler", S.str("broker", Sync.DEFAULT).equals(Sync.DEFAULT) ? "Öffentlich (HiveMQ und EMQX), Inhalte verschlüsselt" : S.str("broker", ""), null, () -> Ui.ask(this, "MQTT-Adresse", "ssl://mein-server:8883", S.str("broker", Sync.DEFAULT), t -> { S.put("broker", t.isEmpty() ? Sync.DEFAULT : t); Sync.get(this).restart(); show(); }));
    }

    private void compat() {
        LinearLayout l = page("Andere Kalender-Apps"), c = Ui.card(this, l);
        boolean p = Device.has(this, Manifest.permission.READ_CALENDAR);
        if (!p) Ui.item(c, "Kalender auf dem Handy verbinden", "Google, Samsung, Xiaomi, Outlook, Exchange, CalDAV", null, () -> connect(() -> { st.changed(); show(); }));
        else {
            Ui.toggle(c, "Einträge anderer Apps zeigen", "Änderungen gelten in beiden Richtungen", S.on("device", true), on -> { S.put("device", on); st.changed(); show(); });
            if (S.on("device", true)) {
                Ui.toggle(c, "Alle Kalender automatisch holen", "Schaltet auch Kalender ein, die in Google und Co. noch abgewählt sind", S.on("devAuto", true), on -> { S.put("devAuto", on); if (on) Net.bg.execute(() -> Device.fetch(this, true)); });
                Ui.toggle(c, "Doppelte Einträge ausblenden", "Gleicher Titel und gleiche Zeit", S.on("devUnique", true), on -> { S.put("devUnique", on); st.changed(); });
                Ui.item(c, "Jetzt alles holen", "Gleicht alle Konten und Abos sofort ab", null, () -> { Ui.toast(this, "Einträge werden geholt ..."); Net.bg.execute(() -> { Device.fetch(this, true); Job.subs(st, true); st.changed(); }); });
            }
        }
        timetree(l);
        apps(l, p);
        if (p) {
            Ui.header(this, l, "Kalender");
            c = Ui.card(this, l);
            for (Device.DCal d : Device.calendars(this)) Ui.toggle(c, d.name, d.account + (d.write ? "" : " · nur lesen"), d.visible, on -> { S.toggle("devHidden", "" + d.id); st.changed(); });
            Ui.item(c, "Weiteres Konto hinzufügen", "Google, Exchange und andere", null, () -> tryStart(new Intent(Settings.ACTION_ADD_ACCOUNT)));
        }
        Ui.header(this, l, "Dateien und Links");
        c = Ui.card(this, l);
        Ui.item(c, "Kalenderdatei importieren", "ICS aus Apple, Google, Outlook ...", null, () -> forResult(new Intent(Intent.ACTION_GET_CONTENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), i -> startActivity(new Intent(this, MainActivity.class).setAction(Intent.ACTION_VIEW).setData(i.getData()).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_GRANT_READ_URI_PERMISSION))));
        Ui.item(c, "Kalender per Link abonnieren", "iCloud, Google, Vereine, Müllabfuhr ...", null, () -> Ui.ask(this, "Adresse des Kalenders", "https://... .ics", "", t -> CalActivity.subscribe(this, t, "")));
        Ui.item(c, "Alles exportieren", "Eigene Termine als ICS-Datei", null, () -> { List<Ev> a = new ArrayList<>(); Set<String> once = new HashSet<>(); for (Cal k : st.writable()) for (Ev x : st.events(k.id)) if (x.del || x.grp.isEmpty() || once.add(x.grp)) a.add(x); tryStart(Files.shareIcs(this, "Kalenda", a)); });
        pick(c, "Abos aktualisieren", "subHours", 6, new String[]{"Stündlich", "Alle 6 Stunden", "Täglich"}, new int[]{1, 6, 24}, false);
    }

    private void timetree(LinearLayout l) {
        Ui.header(this, l, "TimeTree");
        LinearLayout c = Ui.card(this, l);
        List<Cal> t = TimeTree.cals(st);
        if (!TimeTree.on(this)) {
            Ui.item(c, t.isEmpty() ? "Mit TimeTree anmelden" : "Neu bei TimeTree anmelden", t.isEmpty() ? "Holt deine TimeTree-Kalender automatisch" : "Die Anmeldung ist abgelaufen. Die bisherigen Einträge bleiben stehen", null, () -> loginTimeTree(""));
            if (!t.isEmpty()) Ui.item(c, "TimeTree-Kalender entfernen", null, null, () -> { TimeTree.logout(this, st); show(); });
            return;
        }
        long last = 0; for (Cal x : t) last = Math.max(last, x.fetched);
        Ui.item(c, "TimeTree verbunden ✓", t.size() + " Kalender" + (last == 0 ? "" : " · zuletzt " + android.text.format.DateUtils.getRelativeTimeSpanString(last)), null, null);
        Ui.toggle(c, "Änderungen an TimeTree senden", "Gilt dort für alle Mitglieder des Kalenders", S.on("ttWrite", true), on -> { S.put("ttWrite", on); if (on) TimeTree.pushSoon(this); show(); });
        int wait = TimeTree.waiting(st).size(); List<Ev> held = TimeTree.held(st);
        if (wait > 0 || !TimeTree.problem.isEmpty()) Ui.item(c, wait > 0 ? wait + (wait == 1 ? " Änderung wartet" : " Änderungen warten") : "Letzte Meldung", TimeTree.problem.isEmpty() ? "Wird gesendet, sobald Internet da ist" : TimeTree.problem, null, null);
        if (!held.isEmpty() && S.on("ttWrite", true)) Ui.item(c, "Frühere Änderungen senden", held.size() + (held.size() == 1 ? " Termin wurde" : " Termine wurden") + " bisher nur in Kalenda geändert oder gelöscht", null, () -> {
            StringBuilder b = new StringBuilder(); int q = 0;
            for (Ev x : held) { if (q++ == 12) { b.append("\n... und ").append(held.size() - 12).append(" weitere"); break; } String q1 = x.title; if (x.del) try { q1 = "Löschen: " + new JSONObject(x.orig).optString("t"); } catch (JSONException ignored) { } b.append(b.length() > 0 ? "\n" : "").append("• ").append(q1); }
            Ui.confirm(this, "An TimeTree senden?", b + "\n\nDas gilt dort für alle Mitglieder.", "Senden", () -> { for (Ev x : held) st.setPush(x, true); TimeTree.pushSoon(this); show(); });
        });
        Ui.item(c, "Jetzt mit TimeTree abgleichen", "Sonst automatisch, so oft wie die Abos", null, () -> loadTimeTree());
        Ui.item(c, "Von TimeTree abmelden", null, null, () -> Ui.confirm(this, "Abmelden?", "Die TimeTree-Kalender verschwinden aus Kalenda, auch noch nicht gesendete Änderungen. In TimeTree bleibt alles.", "Abmelden", () -> { TimeTree.logout(this, st); show(); }));
    }
    private void loadTimeTree() {
        Ui.toast(this, "TimeTree wird geladen ...");
        Net.bg.execute(() -> {
            String r;
            try {
                TimeTree.discover(this, st);
                int n = 0; List<Cal> t = TimeTree.cals(st);
                for (Cal x : t) n += Job.fetch(st, x);
                r = t.size() + " Kalender und " + n + " Einträge aus TimeTree geholt";
            } catch (Exception e) { r = "TimeTree: " + (e instanceof java.io.IOException && e.getMessage() != null ? e instanceof java.net.UnknownHostException ? "keine Verbindung" : e.getMessage() : "unerwartete Antwort"); }
            Ui.toast(this, r);
            runOnUiThread(() -> { if (!isFinishing()) show(); });
        });
    }
    private void loginTimeTree(String mail) {
        Ui.Sheet s = Ui.sheet(this, "Mit TimeTree anmelden");
        EditText m = Ui.input(this, "E-Mail", mail, false), p = Ui.input(this, "Passwort", "", false);
        m.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        p.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD); p.setTypeface(m.getTypeface());
        s.box.addView(m, Ui.lp(this, -1, -2, 16, 0, 16, 10)); s.box.addView(p, Ui.lp(this, -1, -2, 16, 0, 16, 10));
        s.box.addView(Ui.tv(this, "Dein Passwort geht direkt an TimeTree und wird nicht gespeichert. Änderst oder löschst du hier Termine, gilt das auch in TimeTree für alle Mitglieder. Das lässt sich danach ausschalten.\n\nDas ist kein offizieller Weg: TimeTree kann ihn abschalten oder Konten einschränken.\n\nDu meldest dich sonst mit Google, Apple oder Facebook an? Dann lege in TimeTree zuerst E-Mail und Passwort fest.", 14, Ui.sub(this)), Ui.lp(this, -1, -2, 20, 0, 20, 12));
        s.box.addView(Ui.button(this, "Anmelden", true, () -> {
            String a = m.getText().toString().trim(), b = p.getText().toString();
            if (a.isEmpty() || b.isEmpty()) { Ui.toast(this, "Bitte E-Mail und Passwort eingeben"); return; }
            s.close();
            Ui.toast(this, "Anmeldung läuft ...");
            Net.bg.execute(() -> {
                try { TimeTree.login(this, a, b); runOnUiThread(this::loadTimeTree); }
                catch (Exception e) {
                    Ui.toast(this, e instanceof java.net.UnknownHostException ? "Keine Verbindung zu TimeTree" : e instanceof java.io.IOException && e.getMessage() != null ? e.getMessage() : "TimeTree antwortet unerwartet");
                    runOnUiThread(() -> { if (!isFinishing()) loginTimeTree(a); });
                }
            });
        }), Ui.lp(this, -1, -2, 16, 0, 16, 8));
    }

    /** Welche Kalender-Apps auf dem Handy sind und ob ihre Einträge ankommen. */
    private void apps(LinearLayout l, boolean p) {
        android.content.pm.PackageManager m = getPackageManager();
        Map<String, String> found = new LinkedHashMap<>();
        List<String> ids = new ArrayList<>(Arrays.asList("com.google.android.calendar", "com.samsung.android.calendar", "com.xiaomi.calendar", "com.android.calendar", "com.microsoft.office.outlook", "works.jubilee.timetree", "me.proton.android.calendar"));
        for (android.content.pm.ResolveInfo r : m.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR), 0)) if (!ids.contains(r.activityInfo.packageName)) ids.add(r.activityInfo.packageName);
        for (String i : ids) if (!i.equals(getPackageName())) try { found.put(i, m.getApplicationLabel(m.getApplicationInfo(i, 0)).toString()); } catch (android.content.pm.PackageManager.NameNotFoundException ignored) { }
        if (found.isEmpty()) return;
        boolean outlook = false;
        for (Device.DCal d : Device.calendars(this)) if (d.type.toLowerCase(Locale.ROOT).contains("outlook")) outlook = true;
        Ui.header(this, l, "Kalender-Apps auf diesem Handy");
        LinearLayout c = Ui.card(this, l);
        for (Map.Entry<String, String> a : found.entrySet()) {
            String i = a.getKey(), t;
            boolean ok = p && S.on("device", true);
            if (i.contains("timetree")) { ok = TimeTree.on(this); t = TimeTree.on(this) ? "Einträge kommen automatisch" : "Oben anmelden, dann kommen die Einträge automatisch"; }
            else if (i.contains("proton")) { ok = false; t = "Nur per Link: in Proton im Browser einen Link erstellen und unten abonnieren"; }
            else if (i.contains("outlook")) { ok &= outlook; t = outlook ? "Einträge kommen automatisch" : "Einmal in Outlook beim Konto „Kalender synchronisieren“ einschalten"; }
            else if (i.contains("google") || i.contains("samsung") || i.contains("xiaomi") || i.equals("com.android.calendar")) t = p ? "Einträge kommen automatisch" : "Oben verbinden, dann kommen die Einträge automatisch";
            else { ok = false; t = "Kommt automatisch, wenn die App Androids Kalender benutzt"; }
            Intent o = m.getLaunchIntentForPackage(i);
            Ui.item(c, a.getValue() + (ok ? " ✓" : ""), t, null, o == null ? null : () -> tryStart(o));
        }
    }

    private void widgets() {
        LinearLayout l = page("Widgets");
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        LinearLayout c = Ui.card(this, l);
        boolean pin = Build.VERSION.SDK_INT >= 26 && m.isRequestPinAppWidgetSupported();
        Object[][] w = {{"Monat", "Ganzer Monat mit allen Terminen", Widgets.Month.class}, {"Woche", "Sieben Tage nebeneinander", Widgets.Week.class}, {"Agenda", "Scrollbare Liste der nächsten Tage", Widgets.Agenda.class}, {"Nächster Termin", "Mit Countdown", Widgets.Next.class}};
        for (Object[] x : w) Ui.item(c, (String) x[0], (String) x[1], pin ? Ui.icon(this, R.drawable.ic_add, "Hinzufügen", Ui.readable(Ui.accent(), Ui.dark(this)), () -> { if (Build.VERSION.SDK_INT >= 26) m.requestPinAppWidget(new ComponentName(this, (Class<?>) x[2]), null, null); }) : null, null);
        TextView t = Ui.tv(this, "Oder lange auf den Startbildschirm drücken, „Widgets“ und dann „Kalenda“ wählen. Farbe, Deckkraft und Schrift stellst du je Widget ein.", 14, Ui.onBg(this)); l.addView(t, Ui.lp(this, -1, -2, 22, 8, 22, 4));
        LinearLayout e = null; int n = 0;
        for (Object[] x : w) for (int id : m.getAppWidgetIds(new ComponentName(this, (Class<?>) x[2]))) { if (e == null) { Ui.header(this, l, "Auf dem Startbildschirm"); e = Ui.card(this, l); } Ui.item(e, x[0] + " " + ++n, "Aussehen ändern", null, () -> startActivity(new Intent(this, WidgetConfig.class).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))); }
    }

    private void backup() {
        LinearLayout l = page("Sicherung"), c = Ui.card(this, l);
        Ui.item(c, "Sicherung erstellen", "Als Datei speichern oder senden, z. B. an Google Drive", null, () -> Net.bg.execute(() -> {
            try { Intent i = Files.shareBackup(this, st.backup()); int m = st.missing; runOnUiThread(() -> { if (m > 0) Ui.toast(this, m + (m == 1 ? " Bild ist" : " Bilder sind") + " nicht in der Sicherung"); tryStart(i); }); }
            catch (Exception | OutOfMemoryError e) { Ui.toast(this, "Sicherung nicht möglich"); }
        }));
        Ui.item(c, "Sicherung einspielen", null, null, () -> forResult(new Intent(Intent.ACTION_GET_CONTENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), i -> startActivity(new Intent(this, MainActivity.class).setAction(Intent.ACTION_VIEW).setData(i.getData()).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_GRANT_READ_URI_PERMISSION))));
        l.addView(Ui.tv(this, "Die Datei enthält auch die Codes deiner gemeinsamen Kalender. Gib sie nicht weiter.\n\nBilder sind bis zusammen 24 MB dabei. In der automatischen Google-Sicherung des Handys fehlen sie.", 14, Ui.onBg(this)), Ui.lp(this, -1, -2, 22, 8, 22, 0));
    }

    private void update() {
        LinearLayout l = page("Update und Info"), c = Ui.card(this, l);
        boolean set = !Updater.source().isEmpty();
        Ui.item(c, "Kalenda " + BuildConfig.VERSION_NAME, updState.isEmpty() ? null : updState, null, null);
        Ui.item(c, "Update-Server", set ? Updater.source() : "Noch nicht eingetragen", null, () -> Ui.ask(this, "Update-Server", "name/repo oder https://.../version.json", Updater.source(), t -> { S.put("updateUrl", t); show(); }));
        Ui.toggle(c, "Automatisch aktualisieren", Updater.how(this), S.on("autoUpdate", true), on -> S.put("autoUpdate", on));
        if (!Updater.allowed(this)) Ui.item(c, "Installation erlauben", "Android fragt einmal nach, damit Kalenda sich selbst aktualisieren darf", null, () -> Updater.askPermission(this));
        if (set) Ui.item(c, "Klappt es nicht?", "Neueste Version im Browser laden und dort öffnen", null, () -> Net.bg.execute(() -> { try { String u = Updater.newest().url; runOnUiThread(() -> tryStart(new Intent(Intent.ACTION_VIEW, Uri.parse(u)))); } catch (Exception e) { Ui.toast(this, "Nicht möglich: " + e.getMessage()); } }));
        if (set) l.addView(Ui.button(this, "Jetzt nach Updates suchen", true, () -> { updState = "Suche ..."; show(); Net.bg.execute(() -> { String r; Updater.Info i = null; try { i = Updater.check(); r = i == null ? "Du hast die neueste Version" : "Version " + i.name + " ist da"; } catch (Exception e) { r = "Nicht möglich: " + e.getMessage(); } Updater.Info f = i; updState = r; runOnUiThread(() -> { if (isFinishing()) return; show(); if (f != null) Ui.confirm(this, "Update auf " + f.name, f.notes.isEmpty() ? "Deine Termine bleiben erhalten." : f.notes, "Installieren", () -> Updater.start(this, f)); }); }); }), Ui.lp(this, -1, -2, 14, 10, 14, 0));
        c = Ui.card(this, l);
        Ui.item(c, "Datenschutz", "Was das Handy verlässt", null, () -> Ui.info(this, "Datenschutz", "Kalenda hat keine Werbung und keine Statistik. Private Termine bleiben auf dem Handy.\n\nGemeinsame Kalender laufen verschlüsselt über öffentliche MQTT-Vermittler. Diese sehen deine IP-Adresse, aber keine Inhalte. Bilder in gemeinsamen Kalendern gehen denselben Weg, verkleinert und ohne Aufnahmeort. Sie sind kostenlos und ohne Garantie, darum behält jedes Handy immer den vollen Kalender.\n\nFür Wetter, Ortssuche und Events werden der gewählte Ort und deine IP-Adresse an Open-Meteo, Mobilizon und, falls eingerichtet, Ticketmaster übertragen. OpenLigaDB, stadt-koeln.de und berlin.de sehen nur deine IP-Adresse. Feiertage und Ferien kommen von Nager.Date und OpenHolidays.\n\nMeldest du dich bei TimeTree an, gehen E-Mail und Passwort einmal direkt dorthin. Gespeichert wird nur die Sitzung auf diesem Handy. Änderst du TimeTree-Termine, werden sie dorthin gesendet."));
        Ui.item(c, "Quellen", "Open-Meteo, OpenHolidays, Nager.Date, Mobilizon, OpenLigaDB, Offene Daten Köln, Berlin.de, Eclipse Paho. TimeTree-Ablauf nach den Projekten TimeTree Exporter, TimeTree-MCP und timetree-mcp. Kalenda gehört nicht zu TimeTree", null, null);
    }
}
