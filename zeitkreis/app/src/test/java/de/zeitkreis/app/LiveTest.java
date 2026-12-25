package de.zeitkreis.app;

import static org.junit.Assert.*;
import java.time.*;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

/** Prüft die Online-Dienste mit dem echten App-Code. Nur mit ZK_LIVE=1. */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 34)
public class LiveTest {
    Store st;
    @Before public void up() { Assume.assumeTrue("1".equals(System.getenv("ZK_LIVE"))); TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin")); Store.resetForTest(); st = Store.get(RuntimeEnvironment.getApplication()); }
    static void show(String n, List<Discover.Item> l) { System.out.println(n + ": " + l.size()); for (Discover.Item i : l.subList(0, Math.min(4, l.size()))) System.out.println("   " + Instant.ofEpochMilli(i.start).atZone(ZoneId.of("Europe/Berlin")).toLocalDateTime() + " | " + i.title + " | " + i.place + " | " + i.url); }
    @Test public void geo() throws Exception { for (String q : new String[]{"Köln", "Wien", "Zürich", "München", "Paris"}) { JSONObject o = Discover.search(q).get(0); System.out.println(o); assertEquals(q, o.getString("n")); if (!q.equals("Paris")) assertFalse(q, o.getString("r").isEmpty()); } }
    @Test public void weather() throws Exception { S.cities(new ArrayList<>(Discover.search("Köln").subList(0, 1))); Weather.refresh(st); Map<LocalDate, String[]> m = Weather.get(st); System.out.println("Wetter " + m.size() + " " + Arrays.toString(m.get(LocalDate.now()))); assertTrue(m.size() >= 13); }
    @Test public void school() { S.put("country", "DE"); S.put("region", "NW"); S.put("school", true); Holidays.clear(); Holidays.fetch(st, 2026); int n = 0; for (Holidays.Day d : Holidays.year(st, 2026)) if (d.src == Occ.SCHOOL) { n++; System.out.println("Ferien " + d.name + " " + d.from + " bis " + d.to); } assertTrue(n >= 4); }
    @Test public void holidaysAbroadAndOfflineCheck() throws Exception {
        S.put("country", "CH"); S.put("region", "ZH"); Holidays.clear(); Holidays.fetch(st, 2026); StringBuilder s = new StringBuilder(); int n = 0; for (Holidays.Day d : Holidays.year(st, 2026)) if (d.src == Occ.HOLIDAY) { n++; s.append(d.name).append(", "); } System.out.println("ZH " + s); assertTrue(n >= 7);
        // Offline-Regeln für Deutschland und Österreich gegen Nager.Date
        for (String c : new String[]{"DE", "AT"}) for (int y : new int[]{2026, 2027}) { String j = Net.get("https://date.nager.at/api/v3/PublicHolidays/" + y + "/" + c); for (String[] r : c.equals("DE") ? Holidays.DE : new String[][]{{"", ""}}) { Set<LocalDate> a = new TreeSet<>(), b = new TreeSet<>(); for (Holidays.Day d : Holidays.offline(c, r[0], y)) a.add(d.from); for (Holidays.Day d : Holidays.nager(j, c, r[0])) b.add(d.from); if (!a.equals(b)) System.out.println("ABWEICHUNG " + c + r[0] + y + " App " + a + " Nager " + b); } }
    }
    @Test public void football() throws Exception { show("Fußball Köln", Discover.football("Köln")); show("Fußball Dortmund", Discover.football("Dortmund")); assertFalse(Discover.football("Dortmund").isEmpty()); }
    @Test public void mobilizon() throws Exception { S.put("discKm", 50); for (String q : new String[]{"Köln", "Berlin", "Lyon"}) show("Mobilizon " + q, Discover.mobilizon(Discover.search(q).get(0))); }

    /** Das veröffentlichte Release: version.json lesbar, APK ladbar, Prüfsumme gleich. */
    @Test public void release() throws Exception {
        assertFalse(BuildConfig.UPDATE_URL.isEmpty());
        String u = Updater.resolve(BuildConfig.UPDATE_URL);
        Updater.Info i = Updater.parse(Net.get(u), u);
        java.net.HttpURLConnection h = Net.open(i.url);
        byte[] b; try (java.io.InputStream in = h.getInputStream()) { b = Net.all(in, 50 << 20); }
        assertEquals(i.sha, Sync.hex(java.security.MessageDigest.getInstance("SHA-256").digest(b)));
        System.out.println("Release " + i.code + " " + i.name + " " + b.length + " Bytes, installiert " + BuildConfig.VERSION_CODE);
        assertTrue(i.code >= BuildConfig.VERSION_CODE);
    }

    /** Ohne Konto prüfbar: falsches Passwort und abgelaufene Sitzung werden am echten Server erkannt. */
    @Test public void timetree() throws Exception {
        android.app.Application app = RuntimeEnvironment.getApplication();
        try { TimeTree.login(app, "niemand@example.invalid", "falsch-12345"); fail(); } catch (java.io.IOException e) { assertEquals("E-Mail oder Passwort stimmt nicht", e.getMessage()); }
        app.getSharedPreferences("geraet", 0).edit().putString("timetree", "00000000000000000000000000000000").commit();
        try { TimeTree.discover(app, st); fail(); } catch (TimeTree.LoggedOut ok) { }
        assertFalse(TimeTree.on(app));
    }

    @Test public void cities() throws Exception {
        for (String q : new String[]{"Köln", "Berlin", "Hamburg"}) { JSONObject c = Discover.search(q).get(0); List<Discover.Item> l = Discover.cities(c); l.addAll(Discover.football(q)); l.addAll(Discover.mobilizon(c)); Map<String, Integer> n = new TreeMap<>(); for (Discover.Item i : l) if (i.end > System.currentTimeMillis()) { n.merge(i.cat, 1, Integer::sum); if (n.get(i.cat) < 5) System.out.println(q + " | " + i.cat + " | " + i.title + " | " + java.time.Instant.ofEpochMilli(i.start) + " | " + java.time.Instant.ofEpochMilli(i.end) + " | " + i.place); } System.out.println("ANZAHL " + q + " " + n); }
    }

    @Test public void region() throws Exception {
        for (String q : new String[]{"Köln", "Dortmund", "Berlin", "Hamburg", "München", "Frankfurt am Main", "Leipzig", "Hannover", "Nürnberg", "Bremen", "Stuttgart", "Dresden"}) {
            JSONObject c = Discover.search(q).get(0); List<Discover.Item> l = Discover.region(c); Map<String, Integer> n = new TreeMap<>(), cal = new TreeMap<>(), day = new TreeMap<>();
            for (Discover.Item i : l) { n.merge(i.cat, 1, Integer::sum); if (!i.rep && !i.lasting()) { cal.merge(i.cat, 1, Integer::sum); day.merge(Instant.ofEpochMilli(i.start).atZone(java.time.ZoneId.of("Europe/Berlin")).toLocalDate().toString(), 1, Integer::sum); } if (n.get(i.cat) % 9 == 1 && n.get(i.cat) < 80) System.out.println("  " + q + " | " + i.cat + " | " + i.title + " | " + Instant.ofEpochMilli(i.start).atZone(java.time.ZoneId.of("Europe/Berlin")).toLocalDateTime() + " | " + i.place + (i.rep ? " (Serie)" : "")); }
            System.out.println("ANZAHL " + q + " " + n + " Kalender " + cal + " höchstens am Tag " + day.values().stream().max(Integer::compare).orElse(0));
        }
    }

    /** Der ganze Weg wie in der App, auch für kleine Orte. */
    @Test public void reach() throws Exception {
        for (String q : System.getenv("ZK_ORTE").split(",")) {
            S.cities(new ArrayList<>(Discover.search(q).subList(0, 1))); long t = System.currentTimeMillis(); Discover.refresh(st); Map<String, Integer> n = new TreeMap<>(); int p = 0;
            for (Discover.Item i : Discover.cached(st)) if (!i.price.isEmpty()) n.merge("mit Preis " + i.cat, 1, Integer::sum);
            for (Discover.Item i : Discover.cached(st)) { n.merge(i.src + " " + i.cat, 1, Integer::sum); if (!i.cat.equals("party") && p++ < 45) System.out.println("   " + Instant.ofEpochMilli(i.start).atZone(ZoneId.of("Europe/Berlin")).toLocalDateTime() + " " + i.title + " | " + i.place + " | " + (i.price.isEmpty() ? "-" : i.price) + " | bis " + Instant.ofEpochMilli(i.end).atZone(ZoneId.of("Europe/Berlin")).toLocalTime() + (i.rep ? " (Serie)" : "")); }
            System.out.println("REICHWEITE " + q + " " + n + ", " + (System.currentTimeMillis() - t) / 1000 + " s " + Discover.error);
        }
    }
}
