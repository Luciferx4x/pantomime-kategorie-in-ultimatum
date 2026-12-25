package de.zeitkreis.app;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import android.*;
import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.database.*;
import android.graphics.*;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.time.*;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {21, 27, 30, 34, 35}, qualifiers = "de-w393dp-h873dp-440dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class UiTest {
    Application app; Store st; String fam, own;
    static final ZoneId Z = ZoneId.of("Europe/Berlin");
    static ContentValues lastInsert;

    public static class FakeCal extends ContentProvider {
        public boolean onCreate() { return true; }
        public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
            MatrixCursor c = new MatrixCursor(p);
            long d = LocalDate.now().plusDays(1).atTime(9, 0).atZone(Z).toInstant().toEpochMilli();
            if (u.getPath().startsWith("/calendars")) c.addRow(new Object[]{7L, "ich@example.org", "ich@example.org", 0x0EA5E9, 700, "com.google", 0});
            else if (u.getPath().startsWith("/instances")) c.addRow(new Object[]{42L, "Google-Termin", d, d + 5400000, 0, 0x0EA5E9, 7L, "Büro", "Notiz", "ich@example.org", 1});
            if (twice && u.getPath().startsWith("/instances")) c.addRow(new Object[]{43L, "google-termin ", d, d + 5400000, 0, 0x0EA5E9, 8L, "", "", "Arbeit", 1});
            else if (u.getPath().startsWith("/events")) c.addRow(new Object[]{"Google-Termin", d, null, "P5400S", 0, "Europe/Berlin", "FREQ=WEEKLY", "Büro", "Notiz", 7L, "ich@example.org", 0x0EA5E9});
            else if (u.getPath().startsWith("/reminders")) c.addRow(new Object[]{10});
            return c;
        }
        static ContentValues calUpdate; static boolean twice;
        public String getType(Uri u) { return null; }
        public Uri insert(Uri u, ContentValues v) { if (u.getPath().startsWith("/events")) lastInsert = v; return ContentUris.withAppendedId(u, 99); }
        public int delete(Uri u, String s, String[] a) { return 1; }
        public int update(Uri u, ContentValues v, String s, String[] a) { if (u.getPath().startsWith("/calendars")) calUpdate = v; else lastInsert = v; return 1; }
    }

    static long at(int day, int h, int m) { return LocalDate.now().plusDays(day).atTime(h, m).atZone(Z).toInstant().toEpochMilli(); }
    Ev ev(String cal, String t, int day, int h, int m, int len) { Ev e = new Ev(); e.cal = cal; e.title = t; e.start = at(day, h, m); e.end = e.start + len * 60000L; e.rem.add(30); st.save(e); return e; }

    @Before public void setup() throws Exception {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin")); Locale.setDefault(Locale.GERMANY);
        app = RuntimeEnvironment.getApplication(); S.p = null; S.init(app); Store.resetForTest(); st = Store.get(app); Holidays.clear();
        S.put("welcomed", true); S.put("region", "NW"); S.put("myName", "Anna"); S.put("broker", "tcp://127.0.0.1:1"); S.put("home", "Köln");
        S.cities(new ArrayList<>(Arrays.asList(new JSONObject("{\"n\":\"Köln\",\"la\":50.94,\"lo\":6.96,\"cc\":\"DE\",\"r\":\"NW\"}"))));
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR);
        Robolectric.setupContentProvider(FakeCal.class, "com.android.calendar");
        own = st.cals().get(0).id;
        Cal f = new Cal(); f.name = "Familie"; f.emoji = "👨‍👩‍👧"; f.color = 0xFFEC4899; f.key = Sync.newKey(); f.members.put("b", "Ben\t" + 0xFF30A46C + "\t" + System.currentTimeMillis()); f.upd = 1; st.putCal(f, false); fam = f.id;
        Ev a = ev(fam, "Grillen im Park", 1, 18, 0, 180); a.loc = "Volksgarten Köln"; a.note = "Jeder bringt etwas mit"; a.pin = true; a.going.put("b", "ja\tBen\t1");
        Ev.Note n = new Ev.Note(); n.id = "1"; n.by = "b"; n.name = "Ben"; n.text = "Ich bringe Salat mit"; n.at = System.currentTimeMillis() - 600000; a.comments.add(n); st.save(a); grill = a;
        Ev s = ev(own, "Training", 0, 19, 0, 90); s.rrule = "FREQ=WEEKLY"; st.save(s); train = s;
        ev(own, "Zahnarzt", 2, 10, 30, 45); ev(fam, "Kino", 2, 10, 0, 150); ev(own, "Meeting mit langem Titel", 2, 11, 0, 60);
        Ev u = new Ev(); u.cal = fam; u.title = "Urlaub Ostsee"; u.allDay = true; u.start = LocalDate.now().plusDays(4).toEpochDay() * 86400000L; u.end = u.start + 6 * 86400000L; u.color = 0xFF14B8A6; st.save(u);
        for (String m : new String[]{"Milch und Brot", "Geschenk für Oma"}) { Ev k = new Ev(); k.cal = fam; k.title = m; k.memo = true; k.done = m.startsWith("M"); st.save(k); }
        JSONObject w = new JSONObject(); JSONArray t = new JSONArray(), c = new JSONArray(), hi = new JSONArray(), lo = new JSONArray(); int[] cs = {0, 2, 3, 61, 71, 95, 1}; for (int i = 0; i < 7; i++) { t.put(LocalDate.now().plusDays(i).toString()); c.put(cs[i]); hi.put(12.4 + i); lo.put(3.2); }
        st.write("weather", new JSONObject().put("daily", w.put("time", t).put("weather_code", c).put("temperature_2m_max", hi).put("temperature_2m_min", lo)).toString());
        Discover.Item i = new Discover.Item(); i.id = "1"; i.title = "Weihnachtskonzert"; i.place = "Philharmonie, Köln"; i.city = "Köln"; i.src = "Mobilizon"; i.start = at(3, 20, 0); i.end = i.start + 7200000;
        S.p.edit().putLong("tmp_disc", System.currentTimeMillis()).commit(); // kein Laden aus dem Netz
        st.write("discover", new JSONArray().put(i.json()).toString());
        Feed.add(st, f, a, "Ben zu „Grillen im Park“: Ich bringe Salat mit");
    }
    Ev grill, train;
    int sdk() { return android.os.Build.VERSION.SDK_INT; }

    void shot(View v, String n) throws IOException {
        if (sdk() < 26) return;
        Bitmap b = Bitmap.createBitmap(Math.max(1, v.getWidth()), Math.max(1, v.getHeight()), Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        File d = new File("build/shots"); d.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(d, n + "-" + sdk() + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 90, o); }
    }
    <T extends Activity> T open(Class<T> c, Intent i) { org.robolectric.android.controller.ActivityController<T> k = Robolectric.buildActivity(c, i == null ? new Intent(app, c) : i.setClass(app, c)).setup(); ShadowLooper.idleMainLooper(); return k.get(); }
    static View find(View v, String s) {
        if (v instanceof TextView && !(v instanceof EditText) && ((TextView) v).getText().toString().contains(s) || v.getContentDescription() != null && v.getContentDescription().toString().contains(s)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View r = find(((ViewGroup) v).getChildAt(i), s); if (r != null) return r; }
        return null;
    }
    static void click(View root, String s) { View v = find(root, s); assertNotNull("nicht gefunden: " + s, v); while (!v.hasOnClickListeners()) v = (View) v.getParent(); v.performClick(); ShadowLooper.idleMainLooper(); }
    static View dialog() { Dialog d = ShadowDialog.getLatestDialog(); assertNotNull(d); return d.getWindow().getDecorView(); }

    @Test public void mainScreens() throws Exception {
        MainActivity a = open(MainActivity.class, null);
        View r = a.root;
        shot(r, "01-monat");
        for (String[] v : new String[][]{{"Woche", "02-woche"}, {"3 Tage", "03-dreitage"}, {"Tag", "04-tag"}, {"Agenda", "05-agenda"}, {"Jahr", "06-jahr"}}) {
            click(r, "Ansicht wählen");
            ListItems: { LinearLayout l = (LinearLayout) ((ScrollView) ((ViewGroup) ((ViewGroup) dialog().findViewById(android.R.id.content)).getChildAt(0)).getChildAt(1)).getChildAt(0); for (int i = 0; i < l.getChildCount(); i++) { View q = find(l.getChildAt(i), v[0]); if (q != null && ((TextView) q).getText().toString().equals(v[0])) { l.getChildAt(i).performClick(); break ListItems; } } fail(v[0]); }
            ShadowLooper.idleMainLooper(); a.root.measure(View.MeasureSpec.makeMeasureSpec(r.getWidth(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(r.getHeight(), View.MeasureSpec.EXACTLY)); r.layout(0, 0, r.getWidth(), r.getHeight()); ShadowLooper.idleMainLooper();
            shot(r, v[1]);
        }
        assertNotNull(find(r, "" + LocalDate.now().getYear()));
        for (String[] v : new String[][]{{"Merkliste", "07-merkliste"}, {"Entdecken", "08-entdecken"}, {"Neues", "09-neues"}, {"Mehr", "10-mehr"}}) { click(r, v[0]); shot(r, v[1]); }
        click(r, "Entdecken"); click(r, "In meinen Kalender: Weihnachtskonzert"); assertTrue(st.events(own).stream().anyMatch(e -> e.title.equals("Weihnachtskonzert")));
        click(a.root.getChildAt(2), "Kalender"); click(r, "Kalender ein- und ausblenden"); shot(dialog(), "11-filter"); assertNotNull(find(dialog(), "Familie"));
    }

    static long count(List<Occ> l, String t) { return l.stream().filter(o -> o.title.trim().equalsIgnoreCase(t)).count(); }
    @Test public void otherAppsComeInAutomatically() throws Exception {
        FakeCal.calUpdate = null; FakeCal.twice = true;
        try {
            Device.fetch(app, true);
            assertEquals("abgewählter Kalender wird eingeschaltet", 1, (int) FakeCal.calUpdate.getAsInteger("sync_events"));
            FakeCal.calUpdate = null; Device.fetch(app, true); assertNull("nur einmal je Kalender", FakeCal.calUpdate);
            LocalDate d = LocalDate.now().plusDays(1);
            assertEquals(1, count(Repo.range(app, d, d), "Google-Termin"));
            S.put("devUnique", false); assertEquals(2, count(Repo.range(app, d, d), "Google-Termin")); S.put("devUnique", true);
            Device.stop(app); Device.start(app); int[] n = {0}; Store.Listener x = () -> n[0]++; ShadowLooper.idleMainLooper(); st.listen(x, true);
            app.getContentResolver().notifyChange(android.provider.CalendarContract.CONTENT_URI, null);
            ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS); assertTrue("Änderung kommt sofort an", n[0] > 0); st.listen(x, false); Device.stop(app);
        } finally { FakeCal.twice = false; }
    }

    @Test public void timeTreeLogin() throws Exception {
        SettingsActivity a = open(SettingsActivity.class, new Intent().putExtra("s", "compat"));
        click(a.root, "Mit TimeTree anmelden"); shot(dialog(), "40-timetree"); assertNotNull(find(dialog(), "wird nicht gespeichert"));
        app.getSharedPreferences("geraet", 0).edit().putString("timetree", "x").commit(); Cal c = new Cal(); c.url = "timetree:1"; c.name = "Familie"; c.fetched = System.currentTimeMillis(); st.putCal(c, false);
        shot(open(SettingsActivity.class, new Intent().putExtra("s", "compat")).root, "41-timetree-an");
        app.getSharedPreferences("geraet", 0).edit().remove("timetree").commit();
    }

    @Test public void updateConfirmation() {
        Intent ask = new Intent("frage.installation"), i = new Intent("install").putExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION).putExtra(Intent.EXTRA_INTENT, ask);
        NotificationManager m = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        int old = App.visible;
        try {
            App.visible = 0; new Receiver().onReceive(app, i);
            assertNull("im Hintergrund kein Fenster", shadowOf(app).getNextStartedActivity());
            Notification n = shadowOf(m).getNotification(7); assertNotNull(n); assertEquals("frage.installation", shadowOf(n.contentIntent).getSavedIntent().getAction());
            App.visible = 1; new Receiver().onReceive(app, i);
            assertEquals("frage.installation", shadowOf(app).getNextStartedActivity().getAction());
        } finally { App.visible = old; }
    }

    @Test public void eventScreen() throws Exception {
        EventActivity a = open(EventActivity.class, EventActivity.intent(app, grill, grill.start));
        shot(a.root, "12-termin");
        click(a.root, "👍 Ja");
        assertTrue(st.event(fam, grill.id).going.get(S.myId()).startsWith("ja\tAnna"));
        click(a.root, "Löschen"); click(((ViewGroup) dialog()), "Abbrechen"); assertFalse(st.event(fam, grill.id).del);
        // Gerätetermin
        EventActivity d = open(EventActivity.class, new Intent().putExtra("dev", 42L)); assertNotNull(find(d.root, "Google-Termin")); assertNotNull(find(d.root, "Bearbeiten"));
        assertEquals(5400000L, Device.event(app, 42).end - Device.event(app, 42).start);
    }

    @Test public void editing() throws Exception {
        EditActivity a = open(EditActivity.class, new Intent().putExtra("quick", "Übermorgen 14 Uhr Friseur in Bonn"));
        shot(a.root, "13-neu");
        click(a.root, "Speichern");
        Ev e = null; for (Ev x : st.events(own)) if (x.title.equals("Friseur")) e = x;
        assertNotNull(e); assertEquals("Bonn", e.loc); assertEquals(at(2, 14, 0), e.start); assertTrue(a.isFinishing());
        // Nur ein Vorkommen einer Serie ändern
        long occ = LocalDate.now().plusDays(7).atTime(19, 0).atZone(Z).toInstant().toEpochMilli();
        a = open(EditActivity.class, new Intent().putExtra("cal", own).putExtra("ev", train.id).putExtra("occ", occ));
        click(a.root, "Ganztägig"); click(a.root, "Speichern"); click(dialog(), "Nur diesen");
        assertTrue(st.event(own, train.id).ex.contains(occ));
        int n = 0; for (Ev x : st.events(own)) if (x.title.equals("Training") && x.allDay && x.rrule.isEmpty()) n++; assertEquals(1, n);
        // Ab hier alle: alte Serie endet, neue beginnt
        long o3 = LocalDate.now().plusDays(21).atTime(19, 0).atZone(Z).toInstant().toEpochMilli();
        a = open(EditActivity.class, new Intent().putExtra("cal", own).putExtra("ev", train.id).putExtra("occ", o3));
        click(a.root, "Speichern"); click(dialog(), "alle folgenden");
        assertEquals(2, Recur.starts(st.event(own, train.id), 0, o3 + 90L * 86400000).size());
        // Aufruf aus einer anderen App, Speichern in den Google-Kalender
        a = open(EditActivity.class, new Intent(Intent.ACTION_INSERT).setType("vnd.android.cursor.dir/event").putExtra("title", "Aus WhatsApp").putExtra("beginTime", at(5, 8, 0)).putExtra("endTime", at(5, 9, 30)));
        a.findViewById(android.R.id.content); click(a.root, "Kalender"); click(dialog(), "ich@example.org"); click(a.root, "Speichern");
        assertEquals("Aus WhatsApp", lastInsert.getAsString("title")); assertEquals(at(5, 9, 30), (long) lastInsert.getAsLong("dtend")); assertEquals(7L, (long) lastInsert.getAsLong("calendar_id"));
        a = open(EditActivity.class, new Intent().putExtra("memo", true)); assertNotNull(find(a.root, "Neuer Merkzettel"));
        a = open(EditActivity.class, null); click(a.root, "Wiederholung"); click(dialog(), "Eigene Regel"); shot(dialog(), "14-regel"); click(dialog(), "Übernehmen"); assertNotNull(find(a.root, "Wöchentlich"));
    }

    @Test public void settingsAndThemes() throws Exception {
        int i = 20;
        for (String s : new String[]{"look", "view", "online", "remind", "compat", "widgets", "backup", "update"}) shot(open(SettingsActivity.class, new Intent().putExtra("s", s)).root, i++ + "-" + s);
        shot(open(CalsActivity.class, null).root, "30-kalender");
        CalActivity c = open(CalActivity.class, new Intent().putExtra("cal", fam)); shot(c.root, "31-familie"); click(c.root, "Leute einladen"); shot(dialog(), "32-einladen"); assertNotNull(find(dialog(), Sync.code(st.cal(fam).key).substring(20)));
        shot(open(FreeActivity.class, null).root, "33-frei"); shot(open(WelcomeActivity.class, null).root, "34-start");
        SearchActivity q = open(SearchActivity.class, null); ((EditText) ((ViewGroup) ((ViewGroup) q.root.getChildAt(1)).getChildAt(0)).getChildAt(0)).setText("volksg"); ShadowLooper.idleMainLooper(); assertNotNull(find(q.root, "Grillen im Park"));
        SettingsActivity look = open(SettingsActivity.class, new Intent().putExtra("s", "look")); click(look.root, "Hauptfarbe"); shot(dialog(), "35-farbe");
        click(open(SettingsActivity.class, new Intent().putExtra("s", "look")).root, "Ozean"); assertEquals("dark", S.str("theme", ""));
        shot(open(MainActivity.class, null).root, "40-ozean"); S.put("evStyle", 1); S.put("bgColor", 0xFFFFE3C2); S.put("bgColor2", 0xFFFFC2D4); S.put("theme", "light"); S.put("weekNo", true); S.put("font", 130);
        shot(open(MainActivity.class, null).root, "41-sonne-gross"); S.put("startView", 1); shot(open(MainActivity.class, null).root, "42-woche-gross");
        S.put("theme", "black"); S.put("bgMode", "plain"); S.put("startView", 4); S.put("font", 100); shot(open(MainActivity.class, null).root, "43-schwarz");
    }

    @Test public void widgets() throws Exception {
        AppWidgetManager m = AppWidgetManager.getInstance(app);
        Object[][] w = {{Widgets.Month.class, 360, 380}, {Widgets.Week.class, 360, 150}, {Widgets.Agenda.class, 300, 300}, {Widgets.Next.class, 180, 90}};
        int id = 1;
        for (int pass = 0; pass < 2; pass++) for (Object[] x : w) {
            id++;
            if (pass == 1) { S.put(Widgets.k(id, "theme"), 2); S.put(Widgets.k(id, "text"), 130); S.put(Widgets.k(id, "alpha"), 60); S.put(Widgets.k(id, "pinned"), 1); }
            Bundle b = new Bundle(); b.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, (int) x[1]); b.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, (int) x[2]); m.updateAppWidgetOptions(id, b);
            RemoteViews v = Widgets.views(app, m, (Class<?>) x[0], id);
            FrameLayout f = new FrameLayout(app); f.setBackgroundColor(0xFF6A8CAF);
            View u = v.apply(app, f); f.addView(u);
            float d = app.getResources().getDisplayMetrics().density; int ww = (int) ((int) x[1] * d), hh = (int) ((int) x[2] * d);
            if (x[0] == Widgets.Agenda.class) {
                AgendaService.F fa = new AgendaService.F(app, id); fa.onDataSetChanged(); assertTrue(fa.getCount() > 6);
                LinearLayout l = new LinearLayout(app); l.setOrientation(LinearLayout.VERTICAL); for (int i = 0; i < Math.min(9, fa.getCount()); i++) l.addView(fa.getViewAt(i).apply(app, l));
                ((ViewGroup) u.findViewById(R.id.list).getParent()).addView(l); u.findViewById(R.id.empty).setVisibility(View.GONE);
            }
            f.measure(View.MeasureSpec.makeMeasureSpec(ww, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(hh, View.MeasureSpec.EXACTLY)); f.layout(0, 0, ww, hh);
            shot(f, "5" + id + "-widget");
        }
        Widgets.draw(app);
    }

    @Test public void incomingIntents() throws Exception {
        MainActivity a = open(MainActivity.class, new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Einladung " + Sync.code(Sync.newKey())));
        assertNotNull(find(dialog(), "Kalender beitreten?")); click(dialog(), "Beitreten"); assertEquals(3, st.cals().size());
        a.importText(Ics.write("x", Collections.singletonList(grill)).replace(grill.id, "neu")); click(dialog(), "Privat"); assertTrue(st.events(own).stream().anyMatch(e -> e.title.equals("Grillen im Park")));
        a = open(MainActivity.class, new Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/" + at(40, 1, 0)))); assertNotNull(find(a.root, Fmt.month(YearMonth.from(LocalDate.now().plusDays(40)))));
        a = open(MainActivity.class, new Intent().putExtra("day", LocalDate.now().plusDays(1).toEpochDay())); shot(dialog(), "15-tagblatt"); assertNotNull(find(dialog(), "Grillen im Park"));
        Files f = Robolectric.setupContentProvider(Files.class, app.getPackageName() + ".files");
        Uri u = Files.put(app, "T e/st.ics", "hallo".getBytes()); assertEquals("hallo", new String(Net.all(new FileInputStream(f.openFile(u, "r").getFileDescriptor()), 99)));
        for (String bad : new String[]{"content://x/..%2F..%2Ffiles%2Fdata%2Fcalendars", "content://x/%2E%2E"}) try { f.openFile(Uri.parse(bad), "r"); fail(bad); } catch (FileNotFoundException ok) { }
    }

    @Test public void alarmFires() throws Exception {
        S.p.edit().putLong("tmp_nextRem", 0).commit(); Rem.channels(app);
        Ev e = ev(own, "Gleich", 0, 0, 0, 5); e.start = System.currentTimeMillis() - 2000; e.end = e.start + 600000; e.rem.clear(); e.rem.add(0); st.save(e);
        for (int i = 0; i < 20; i++) { Thread.sleep(20); ShadowLooper.idleMainLooper(); }
        S.p.edit().putLong("tmp_nextRem", e.start - 1000).commit(); Rem.run(app);
        ShadowNotificationManager nm = shadowOf((NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE));
        assertTrue(nm.getAllNotifications().size() >= 1);
        Rem.run(app); int n = nm.getAllNotifications().size(); Rem.run(app); assertEquals(n, nm.getAllNotifications().size());
        assertNotNull(shadowOf((AlarmManager) app.getSystemService(Context.ALARM_SERVICE)).peekNextScheduledAlarm());
    }
}
