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
        /** Wenn gesetzt, merkt sich der Kalender wirklich, was hineingeschrieben wird. */
        static Map<Long, ContentValues> db;
        static Object val(ContentValues v, String k) { return k.equals("calendar_displayName") ? "ich@example.org" : k.equals("displayColor") ? (Object) 0x0EA5E9 : v.get(k); }
        public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
            if (db != null && !u.getPath().startsWith("/calendars")) {
                MatrixCursor c = new MatrixCursor(p);
                if (u.getPath().startsWith("/events")) { ContentValues v = db.get(ContentUris.parseId(u)); if (v != null) { Object[] r = new Object[p.length]; for (int i = 0; i < r.length; i++) r[i] = val(v, p[i]); c.addRow(r); } }
                return c;
            }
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
        public Uri insert(Uri u, ContentValues v) { if (db != null && u.getPath().startsWith("/events")) { long id = 500 + db.size(); db.put(id, v); lastInsert = v; return ContentUris.withAppendedId(u, id); } if (u.getPath().startsWith("/events")) lastInsert = v; return ContentUris.withAppendedId(u, 99); }
        public int delete(Uri u, String s, String[] a) { if (db != null && u.getPath().startsWith("/events")) return db.remove(ContentUris.parseId(u)) == null ? 0 : 1; return 1; }
        public int update(Uri u, ContentValues v, String s, String[] a) { if (db != null && u.getPath().startsWith("/events")) { ContentValues x = db.get(ContentUris.parseId(u)); if (x == null) return 0; x.putAll(v); return 1; } if (u.getPath().startsWith("/calendars")) calUpdate = v; else lastInsert = v; return 1; }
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
        S.p.edit().putLong("tmp_disc", System.currentTimeMillis()).putInt("tmp_discV", BuildConfig.VERSION_CODE).commit(); // kein Laden aus dem Netz
        st.write("discover", new JSONArray().put(i.json()).toString());
        Feed.add(st, f, a, "Ben zu „Grillen im Park“: Ich bringe Salat mit");
    }
    Ev grill, train;
    int sdk() { return android.os.Build.VERSION.SDK_INT; }

    void shot(View v, String n) throws IOException {
        if (sdk() < 26) { v.draw(new Canvas(Bitmap.createBitmap(Math.max(1, v.getWidth()), Math.max(1, v.getHeight()), Bitmap.Config.ARGB_8888))); return; }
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
        click(a.root.getChildAt(a.root.getChildCount() - 1), "Kalender"); click(r, "Kalender ein- und ausblenden"); shot(dialog(), "11-filter"); assertNotNull(find(dialog(), "Familie"));
    }

    static View exact(View v, String t) { if (v instanceof TextView && ((TextView) v).getText().toString().equals(t)) return v; if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View r = exact(((ViewGroup) v).getChildAt(i), t); if (r != null) return r; } return null; }
    Ev in(String cal, String t) { for (Ev e : st.events(cal)) if (!e.del && e.title.equals(t)) return e; return null; }
    /** Ein Eintrag in drei Kalendern (eigener, gemeinsamer, Google): einmal anlegen, ändern, abwählen, löschen. */
    @Test public void severalCalendars() throws Exception {
        FakeCal.db = new TreeMap<>();
        try {
            S.put("lastCal", own);
            EditActivity a = open(EditActivity.class, new Intent().putExtra("start", at(3, 15, 0))); edit(a.root, "Titel").setText("Stadtfest");
            click(a.root, "Kalender"); click(dialog(), "Privat"); assertTrue("einer bleibt", find(dialog(), "Privat, angekreuzt") != null);
            click(dialog(), "Familie"); click(dialog(), "ich@example.org"); shot(dialog(), "51-kalenderwahl"); click(dialog(), "Fertig");
            assertNotNull(find(a.root, "In 3 Kalendern")); shot(a.root, "52-mehrere"); click(a.root, "Speichern");
            Ev p = in(own, "Stadtfest"), f = in(fam, "Stadtfest"); assertNotNull(p); assertNotNull(f); assertEquals(p.grp, f.grp); assertNotEquals("", p.grp); assertNotEquals(p.id, f.id); assertEquals(1, FakeCal.db.size());
            assertEquals("Google erinnert nicht noch einmal", 0, (int) FakeCal.db.get(500L).getAsInteger("hasAlarm"));
            LocalDate d = LocalDate.now().plusDays(3); List<Occ> l = Repo.range(app, d, d); assertEquals("nur einmal in der Ansicht", 1, count(l, "Stadtfest"));
            for (Occ o : l) if (o.title.equals("Stadtfest")) assertEquals("der gemeinsame zuerst", fam, o.ev.cal);
            int n = 0; for (Rem.Hit h : Rem.hits(st, System.currentTimeMillis(), at(5, 0, 0))) if (h.ev != null && h.ev.title.equals("Stadtfest")) n++; assertEquals("nur eine Erinnerung", 1, n);

            EventActivity v = open(EventActivity.class, EventActivity.intent(app, f, f.start)); assertNotNull(find(v.root, "Auch in  😀  Privat")); assertNotNull(find(v.root, "Auch in  📱")); shot(v.root, "53-auch-in");
            // Ändern gilt überall, abwählen nimmt nur dort heraus
            a = open(EditActivity.class, new Intent().putExtra("cal", own).putExtra("ev", p.id)); assertNotNull(find(a.root, "In 3 Kalendern")); edit(a.root, "Titel").setText("Stadtfest mit Musik"); click(a.root, "Speichern");
            assertNotNull(in(own, "Stadtfest mit Musik")); assertNotNull(in(fam, "Stadtfest mit Musik")); assertEquals("Stadtfest mit Musik", FakeCal.db.get(500L).getAsString("title"));
            // Jemand aus der Familie ändert die Uhrzeit: die anderen Kopien ziehen mit, ein Löschen dort nicht
            Ev r = in(fam, "Stadtfest mit Musik").copy(); r.start += 3600000; r.end += 3600000; r.upd += 10; st.mergeRemote(fam, new ArrayList<>(Arrays.asList(r)), new boolean[1]);
            assertEquals(r.start, in(own, "Stadtfest mit Musik").start); assertEquals(r.start, (long) FakeCal.db.get(500L).getAsLong("dtstart")); assertEquals("gleicher Zeitstempel, kein Hochschaukeln", r.upd, in(own, "Stadtfest mit Musik").upd);
            // Google-Kopie öffnen: es ist derselbe Eintrag
            a = open(EditActivity.class, new Intent().putExtra("dev", 500L)); assertNotNull(find(a.root, "In 3 Kalendern")); click(a.root, "In 3 Kalendern"); click(dialog(), "Familie"); click(dialog(), "Fertig"); click(a.root, "Speichern");
            assertNull(in(fam, "Stadtfest mit Musik")); assertNotNull(in(own, "Stadtfest mit Musik")); assertEquals(1, FakeCal.db.size());
            // Löschen nimmt ihn überall heraus
            v = open(EventActivity.class, EventActivity.intent(app, in(own, "Stadtfest mit Musik"), r.start)); click(v.root, "Löschen"); assertNotNull(find(dialog(), "Er steht in 2 Kalendern")); exact(dialog(), "Löschen").performClick(); ShadowLooper.idleMainLooper();
            assertNull(in(own, "Stadtfest mit Musik")); assertTrue(FakeCal.db.isEmpty());
        } finally { FakeCal.db = null; }
    }
    /** Serie in zwei Kalendern: „Nur diesen“ und Löschen wirken in beiden. Eine fremde Nummer in Google wird nie angefasst. */
    @Test public void severalSeries() throws Exception {
        FakeCal.db = new TreeMap<>();
        try {
            Ev e = train.copy(); Copies.save(st, e, train, 0, "", new LinkedHashSet<>(Arrays.asList(own, fam, "dev:7"))); Ev p = in(own, "Training"), f = in(fam, "Training"); assertEquals(p.grp, f.grp);
            long occ = p.start + 7 * 86400000L; occ = Instant.ofEpochMilli(p.start).atZone(Z).plusDays(7).toInstant().toEpochMilli();
            EditActivity a = open(EditActivity.class, new Intent().putExtra("cal", fam).putExtra("ev", f.id).putExtra("occ", occ)); edit(a.root, "Titel").setText("Turnier"); click(a.root, "Speichern"); click(dialog(), "Nur diesen Termin");
            assertTrue(in(own, "Training").ex.contains(occ)); assertTrue(in(fam, "Training").ex.contains(occ)); assertNotNull(in(own, "Turnier")); assertNotNull(in(fam, "Turnier")); assertNotEquals(p.grp, in(own, "Turnier").grp); assertEquals(2, FakeCal.db.size()); assertNotNull(FakeCal.db.get(500L).getAsString("exdate"));
            FakeCal.db.get(500L).put("title", "Fremd"); FakeCal.db.get(500L).put("dtstart", 5L);
            Copies.delete(st, p.grp, in(own, "Training"), 0); assertNull(in(own, "Training")); assertNull(in(fam, "Training")); assertTrue("fremder Termin bleibt", FakeCal.db.containsKey(500L));
            Ev t = in(own, "Turnier"); Copies.delete(st, t.grp, t, 0); assertNull(in(fam, "Turnier")); assertFalse(FakeCal.db.containsKey(501L));
        } finally { FakeCal.db = null; }
    }

    /** Benutzername ändern: oben unter Mehr, gilt auch für Früheres und nur für einen selbst. */
    @Test public void userName() throws Exception {
        MainActivity m = open(MainActivity.class, null); click(m.root.getChildAt(m.root.getChildCount() - 1), "Mehr"); shot(m.root, "49-mehr"); click(m.root, "Benutzername und Farbe ändern");
        assertEquals("me", shadowOf(m).getNextStartedActivity().getStringExtra("s"));
        Ev.Note n = new Ev.Note(); n.id = "2"; n.by = S.myId(); n.name = "Anna"; n.text = "Bin dabei"; n.at = 5; grill.comments.add(n); st.save(grill);
        SettingsActivity a = open(SettingsActivity.class, new Intent().putExtra("s", "me")); shot(a.root, "50-profil");
        click(a.root, "Benutzername"); ((EditText) edit(dialog())).setText("  "); click(dialog(), "Übernehmen"); assertEquals("leer gilt nicht", "Anna", S.myName());
        click(a.root, "Benutzername"); ((EditText) edit(dialog())).setText(" Anna\tMaria "); click(dialog(), "Übernehmen"); assertEquals("Anna Maria", S.myName()); assertNotNull(find(a.root, "Anna Maria"));
        EventActivity e = open(EventActivity.class, EventActivity.intent(app, grill, 0)); assertNotNull(find(e.root, "Eingetragen von Anna Maria")); assertNotNull(find(e.root, "Anna Maria · ")); assertNotNull(find(e.root, "Ben · "));
        Cal c = st.cal(fam); c.members.put("b", "Benni\t1\t1"); assertEquals("Benni", Cal.who(c, "b", "Ben")); assertEquals("Weg", Cal.who(c, "z", "Weg"));
    }
    static View edit(View v) { if (v instanceof EditText) return v; if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View r = edit(((ViewGroup) v).getChildAt(i)); if (r != null) return r; } return null; }

    /** Der Update-Hinweis steht über dem Kalender und verdeckt nichts. */
    @Test public void updateBanner() throws Exception {
        Updater.Info i = new Updater.Info(); i.code = 99; i.name = "9.9"; i.url = "https://127.0.0.1:1/x.apk"; i.sha = "00"; i.notes = "Preise bei allen Veranstaltungen, Update-Hinweis oben in der App";
        UpdateTest.set(i);
        try { MainActivity a = open(MainActivity.class, null); assertNotNull(find(a.root, "Version 9.9 ist da")); assertNotNull(find(a.root, "Installieren")); shot(a.root, "48-update"); } finally { UpdateTest.set(null); }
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

    static byte[] photo(int w, int h, int color, int turn) throws Exception {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); Canvas k = new Canvas(b); k.drawColor(color); Paint p = new Paint(); p.setColor(0xFFFFFFFF); k.drawRect(0, 0, w / 2f, h / 4f, p);
        java.util.Random r = new java.util.Random(1); for (int i = 0; i < 4000; i++) { p.setColor(r.nextInt() | 0xFF000000); k.drawRect(r.nextInt(w), h / 2f + r.nextInt(h / 2), w, h, p); }
        ByteArrayOutputStream o = new ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, 95, o); byte[] j = o.toByteArray(); if (turn == 0) return j;
        ByteArrayOutputStream x = new ByteArrayOutputStream(); x.write(j, 0, 2); // EXIF mit Drehung voranstellen
        x.write(new byte[]{(byte) 0xFF, (byte) 0xE1, 0, 34, 'E', 'x', 'i', 'f', 0, 0, 'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 1, 18, 0, 3, 0, 0, 0, 1, 0, (byte) turn, 0, 0, 0, 0, 0, 0}); x.write(j, 2, j.length - 2); return x.toByteArray();
    }
    void idle() throws Exception { for (int i = 0; i < 4; i++) { Pics.bg.submit(() -> { }).get(); ShadowLooper.idleMainLooper(); } }
    static int count(View v, String d) { int n = v.getContentDescription() != null && v.getContentDescription().toString().matches(d) ? 1 : 0; if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) n += count(((ViewGroup) v).getChildAt(i), d); return n; }

    @Test public void eventFilter() throws Exception {
        Discover.Item p = Discover.Item.of(new JSONObject().put("t", "Rheinpark-Party").put("m", "ab 9,90 €, Studierende 5 €").put("x", "FASTLANE TICKET: 9,90 €\nSTUDI TICKET: 5 €").put("u", "https://c/1").put("c", "Köln").put("q", "Mobilizon").put("s", at(1, 21, 0)).put("e", at(1, 23, 0)).put("i", "2")), w = Discover.Item.of(new JSONObject().put("t", "Großer Weihnachtsmarkt").put("c", "Köln").put("q", "Stadtkalender").put("s", at(-5, 11, 0)).put("e", at(20, 23, 0)).put("i", "3")), k = Discover.cached(st).get(0);
        java.lang.reflect.Field f = Discover.class.getDeclaredField("mem"); f.setAccessible(true); f.set(null, new ArrayList<>(Arrays.asList(w, p, Discover.Item.of(k.json()))));
        try {
            MainActivity a = open(MainActivity.class, null); click(a.root, "Entdecken"); shot(a.root, "45-kategorien");
            assertNotNull(find(a.root, "Rheinpark-Party")); assertNotNull(find(a.root, "Weihnachtskonzert")); assertNotNull(find(a.root, "Über mehrere Tage"));
            assertTrue(inCal("Rheinpark-Party")); assertFalse("Dauerhaftes nicht im Kalender", inCal("Großer Weihnachtsmarkt"));
            assertNull(find(a.root, "Etwas weiter weg")); click(a.root, "🔎 Clubs in Köln"); assertEquals("https://www.google.com/search?q=Clubs%20in%20K%C3%B6ln", shadowOf(a).getNextStartedActivity().getDataString());
            Occ po = p.occ(); po.days(ZoneId.systemDefault()); EventActivity.open(a, po); EventActivity pv = open(EventActivity.class, shadowOf(a).getNextStartedActivity()); assertNotNull(find(pv.root, "FASTLANE TICKET: 9,90")); shot(pv.root, "47-eintritt");
            click(a.root, "Partys: an"); assertNull(find(a.root, "Rheinpark-Party")); assertNotNull(find(a.root, "Weihnachtskonzert")); assertFalse(inCal("Rheinpark-Party")); assertTrue(inCal("Weihnachtskonzert"));
            click(a.root, "Konzerte: an"); click(a.root, "Feste und Kultur: an"); assertNotNull(find(a.root, "Alles ausgeblendet")); click(a.root, "Partys: aus"); assertNotNull(find(a.root, "Rheinpark-Party"));
        } finally { f.set(null, null); }
    }
    boolean inCal(String t) { for (Occ o : Repo.range(app, LocalDate.now().minusDays(1), LocalDate.now().plusDays(9), null)) if (o.title.equals(t)) return true; return false; }

    @Test public void subscribedEdit() throws Exception {
        Cal c = new Cal(); c.name = "Abo"; c.url = "https://example.org/a.ics"; st.putCal(c, false);
        Ev e = new Ev(); e.title = "Vereinsabend"; e.start = at(1, 19, 0); e.end = at(1, 21, 0); st.importAll(c.id, Collections.singletonList(e), true);
        EventActivity v = open(EventActivity.class, EventActivity.intent(app, e, e.start)); assertNull(find(v.root, "Original")); click(v.root, "Bearbeiten"); Intent i = shadowOf(v).getNextStartedActivity();
        EditActivity x = open(EditActivity.class, i); assertNotNull(find(x.root, "bleiben beim Abgleich erhalten")); edit(x.root, "Titel").setText("Vereinsabend mit Quiz"); click(x.root, "Speichern");
        assertEquals("Vereinsabend mit Quiz", st.event(c.id, e.id).title); v = open(EventActivity.class, EventActivity.intent(app, e, e.start)); shot(v.root, "46-abo"); click(v.root, "Original wiederherstellen"); assertEquals("Vereinsabend", st.event(c.id, e.id).title);
    }
    static EditText edit(View v, String hint) { if (v instanceof EditText && hint.contentEquals(String.valueOf(((EditText) v).getHint()))) return (EditText) v; if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { EditText r = edit(((ViewGroup) v).getChildAt(i), hint); if (r != null) return r; } return null; }

    @Test public void pictures() throws Exception {
        Assume.assumeTrue(sdk() >= 26); // darunter gibt es im Test keine echten Bilder
        byte[] a = photo(4000, 3000, 0xFF2266CC, 6), b = photo(900, 600, 0xFF22AA55, 0);
        Uri ua = Uri.parse("content://bilder/1"), ub = Uri.parse("content://bilder/2"), uc = Uri.parse("content://bilder/3");
        ShadowContentResolver q = shadowOf(app.getContentResolver()); q.registerInputStream(ua, new ByteArrayInputStream(a)); q.registerInputStream(ub, new ByteArrayInputStream(b)); q.registerInputStream(uc, new ByteArrayInputStream("kein Bild".getBytes()));
        EditActivity e = open(EditActivity.class, new Intent().putExtra("cal", fam).putExtra("ev", grill.id));
        click(e.root, "Bild hinzufügen"); click(dialog(), "Aus der Galerie");
        Intent want = shadowOf(e).getNextStartedActivityForResult().intent; assertEquals("image/*", want.getType());
        ClipData cd = ClipData.newRawUri("", ua); cd.addItem(new ClipData.Item(ub)); cd.addItem(new ClipData.Item(uc)); Intent res = new Intent(); res.setClipData(cd);
        e.onActivityResult(1, Activity.RESULT_OK, res); idle();
        assertEquals("zwei Bilder, die kaputte Datei nicht", 2, count(e.root, "Bild \\d von \\d")); shot(e.root, "42-bild-bearbeiten");
        click(e.root, "Speichern"); Ev s = st.event(fam, grill.id); assertEquals(2, s.pics.size());
        Bitmap x = BitmapFactory.decodeFile(Pics.file(app, s.pics.get(0)).getPath()); assertEquals("gedreht und verkleinert", 1200, x.getWidth()); assertEquals(1600, x.getHeight()); assertTrue(Pics.file(app, s.pics.get(0)).length() <= Pics.BYTES);
        assertTrue("weiße Ecke wandert nach rechts oben", Color.red(x.getPixel(1190, 10)) > 240 && Color.red(x.getPixel(800, 10)) < 80);
        EventActivity v = open(EventActivity.class, EventActivity.intent(app, s, s.start)); idle(); shot(v.root, "43-bild-termin"); click(v.root, "Bild 2 von 2");
        Intent pi = shadowOf(v).getNextStartedActivity(); assertEquals(1, pi.getIntExtra("pos", 0));
        PicActivity g = open(PicActivity.class, new Intent(pi)); idle(); assertNotNull(find(g.root, "2 von 2")); click(g.root, "Nächstes Bild"); idle(); assertNotNull(find(g.root, "1 von 2")); shot(g.root, "44-bild-gross");
        click(g.root, "Bild teilen"); Intent sh = shadowOf(g).getNextStartedActivity().getParcelableExtra(Intent.EXTRA_INTENT); assertEquals("image/jpeg", sh.getType());

        // Sicherung hin und zurück
        String bak = st.backup(); assertEquals(0, st.missing); for (String i : s.pics) assertTrue(Pics.file(app, i).delete());
        st.restore(bak); for (String i : s.pics) assertTrue(Pics.has(app, i));
        // Kamera, während die Seite neu entsteht
        q.registerInputStream(Uri.fromFile(Files.cameraFile(app)), new ByteArrayInputStream(photo(800, 800, 0xFFCC2222, 0)));
        EditActivity o = open(EditActivity.class, new Intent().putExtra("cal", fam).putExtra("ev", grill.id)); click(o.root, "Bild hinzufügen"); click(dialog(), "Foto aufnehmen"); Intent cam = shadowOf(o).getNextStartedActivityForResult().intent; assertNotNull(cam.getParcelableExtra(android.provider.MediaStore.EXTRA_OUTPUT));
        o.onActivityResult(2, Activity.RESULT_OK, null); EditActivity n = open(EditActivity.class, new Intent().putExtra("cal", fam).putExtra("ev", grill.id)); idle();
        assertEquals(3, count(n.root, "Bild \\d von \\d")); click(n.root, "Bild 1 entfernen"); click(n.root, "Speichern"); assertEquals(2, st.event(fam, grill.id).pics.size());
        // Aufräumen lässt Benutztes und Frisches stehen
        File old = Pics.file(app, s.pics.get(0)), use = Pics.file(app, s.pics.get(1)); assertTrue(old.exists()); Pics.clean(st); assertTrue(old.exists()); old.setLastModified(1000); use.setLastModified(1000); Pics.clean(st); assertFalse(old.exists()); assertTrue(use.exists());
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
        for (String s : new String[]{"look", "me", "view", "online", "remind", "compat", "widgets", "backup", "update"}) shot(open(SettingsActivity.class, new Intent().putExtra("s", s)).root, i++ + "-" + s);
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

    /** Wie ein Finger: Punkte paarweise in dp, vom Startpunkt aus. */
    private Intent drag(MainActivity a, View on, float x, float y, float... to) {
        while (shadowOf(app).getNextStartedActivity() != null) { }
        View r = a.getWindow().getDecorView(); int[] p = new int[2]; on.getLocationInWindow(p); x += p[0]; y += p[1];
        float d = app.getResources().getDisplayMetrics().density; long t = android.os.SystemClock.uptimeMillis();
        r.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0)); float lx = x, ly = y;
        for (int i = 0; i < to.length; i += 2) { lx = x + to[i] * d; ly = y + to[i + 1] * d; r.dispatchTouchEvent(MotionEvent.obtain(t, t + 10 * i + 20, MotionEvent.ACTION_MOVE, lx, ly, 0)); }
        r.dispatchTouchEvent(MotionEvent.obtain(t, t + 200, MotionEvent.ACTION_UP, lx, ly, 0)); ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS);
        return shadowOf(app).getNextStartedActivity();
    }
    private static <T> T first(View v, Class<T> c) { if (c.isInstance(v)) return c.cast(v); if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { T t = first(((ViewGroup) v).getChildAt(i), c); if (t != null) return t; } return null; }
    private static LocalDate dayOf(MainActivity a) throws Exception { java.lang.reflect.Field f = MainActivity.class.getDeclaredField("day"); f.setAccessible(true); return (LocalDate) f.get(a); }

    @Test public void swipeNeverOpens() throws Exception {
        float[][] swipes = {{12, 0}, {20, 3}, {6, 6, 12, 11, 20, 18}, {0, 12}, {0, 9, 0, 14, 0, 20}, {12, 0, 18, 0, 22, 0}, {-15, 2, -20, 2}, {12, 0, 2, 0}};
        for (int view = 0; view < 5; view++) {
            S.put("startView", view); MainActivity a = open(MainActivity.class, null); shot(a.root, "60-wisch-" + view);
            DayView dv = first(a.root, DayView.class); MonthView mv = first(a.root, MonthView.class); View on; float x, y;
            if (dv != null) {
                java.lang.reflect.Field f = DayView.class.getDeclaredField("boxes"); f.setAccessible(true); RectF q = null; Rect vis = new Rect(); dv.getLocalVisibleRect(vis);
                for (Object o : (List<?>) f.get(dv)) { RectF b = (RectF) ((Object[]) o)[0]; if (vis.contains((int) b.centerX(), (int) b.centerY())) q = b; }
                assertNotNull("Termin sichtbar, Ansicht " + view, q); on = dv; x = q.centerX(); y = q.centerY();
            } else if (mv != null) { on = mv; x = mv.getWidth() / 2f; y = mv.getHeight() / 2f; }
            else { on = find(a.root, "Training"); assertNotNull(on); x = on.getWidth() / 2f; y = on.getHeight() / 2f; }
            LocalDate before = dayOf(a);
            for (float[] s : swipes) { assertNull("Ansicht " + view + " " + Arrays.toString(s), drag(a, on, x, y, s)); assertEquals("Ansicht " + view + " " + Arrays.toString(s), before, dayOf(a)); if (first(a.root, ScrollView.class) != null) first(a.root, ScrollView.class).scrollTo(0, first(a.root, ScrollView.class).getScrollY()); }
            if (mv == null) { a = open(MainActivity.class, null); a.root.measure(0, 0); shot(a.root, "60-wisch-" + view); on = dv != null ? first(a.root, DayView.class) : find(a.root, "Training"); assertNotNull("Antippen öffnet, Ansicht " + view, drag(a, on, x, y, 2, 2)); }
            if (view != 4) { a = open(MainActivity.class, null); shot(a.root, "60-wisch-" + view); before = dayOf(a); View b = first(a.root, MainActivity.Swipe.class); drag(a, b, b.getWidth() / 2f, b.getHeight() / 2f, -15, 1, -40, 2, -90, 3); assertTrue("blättert, Ansicht " + view, dayOf(a).isAfter(before)); before = dayOf(a); shot(a.root, "60-wisch-" + view); b = first(a.root, MainActivity.Swipe.class); drag(a, b, b.getWidth() / 2f, b.getHeight() / 2f, 90, 3); assertTrue("schneller Wisch zurück", dayOf(a).isBefore(before)); }
        }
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
