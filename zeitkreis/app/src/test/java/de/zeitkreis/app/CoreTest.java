package de.zeitkreis.app;

import static org.junit.Assert.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class) @Config(sdk = 34)
public class CoreTest {
    @Test public void eventKinds() throws Exception {
        String[][] t = {{"MEETING", "Konzert im K (F)", "konzert"}, {"", "Weihnachtskonzert", "konzert"}, {"MEETING", "Jam Session au Music bar", "konzert"}, {"KONZERT", "GALLIUM CUT", "konzert"}, {"Music", "Coldplay", "konzert"}, {"Music", "90er Party mit DJ Tom", "party"},
                {"MEETING", "Silvesterparty am Rhein", "party"}, {"", "Ü30 im Alten Wartesaal", "party"}, {"PARTY", "Tresen", "party"}, {"", "Biesdorfer Blütenfest", "fest"}, {"", "Schöneberger Kürbisfest", "fest"}, {"", "Weihnachtsmarkt am Dom", "fest"}, {"Arts & Theatre", "Faust", "fest"}, {"MEETING", "Film im K(P) 'El Topo'", "fest"},
                {"MEETING", "Stadtlauf Köln", "sport"}, {"SPORTS", "Lauf", "sport"}, {"", "Tischtennis für alle", "sport"}, {"", "Kaffee und Kuchen", "sonst"}, {"", "Manifest lesen", "sonst"}, {"", "Vorlesung Physik", "sonst"}, {"MEETING", "Reihe zum Arbeitsmarkt", "sonst"}, {"", "Bücherbabys – die literarische Krabbelgruppe", "sonst"}, {"", "Festplatte retten", "sonst"}, {"", "Vorlesen mit dem Kamishibai-Erzähltheater", "sonst"}, {"", "Adjektive üben", "sonst"}};
        for (String[] x : t) assertEquals(x[1], x[2], Discover.category(x[0], x[1]));
        String[][] c = {{"15 bis 16 Uhr", "15:00", "16:00"}, {"15:30 bis 17:30 Uhr", "15:30", "17:30"}, {"Um 11 Uhr", "11:00", "13:00"}, {"3 Termine:<br /> 14 bis 14:30 Uhr<br /> 14:30 bis 15 Uhr", "14:00", "14:30"}, {"Fr 14-22 Uhr\nSa 12-22 Uhr", "14:00", "22:00"}, {"03.07.2026 17:00-24:00 Uhr\n04.07.2026 10-24 Uhr", "17:00", "00:00"}, {"FR 04.12.2026 16:00-22:00\nSA 05.12.2026 14:00-22:00", "16:00", "22:00"}, {"ganztags", "10:00", "18:00"}, {"19.30 Uhr", "19:30", "21:30"}};
        for (String[] x : c) { Discover.Item d = new Discover.Item(); assertTrue(Discover.when(d, "2026-07-03", "", x[0])); ZoneId z = ZoneId.of("Europe/Berlin"); assertEquals(x[0], x[1], Instant.ofEpochMilli(d.start).atZone(z).toLocalTime().toString()); assertEquals(x[0], x[2], Instant.ofEpochMilli(d.end).atZone(z).toLocalTime().toString()); assertTrue(d.end > d.start && d.end - d.start < 86400000L); }
        assertFalse(Discover.when(new Discover.Item(), "", "", ""));
    }

    /** Eine Version ohne Bilder ändert den Termin: Bilder bleiben. Bewusstes Entfernen gewinnt. Reihenfolge egal. */
    @Test public void picturesMerge() throws Exception {
        String p = "0123456789abcdef0123456789abcdef";
        Ev a = new Ev(); a.id = "x"; a.title = "A"; a.upd = 4; a.picsSet = true; a.pics.add(p);
        org.json.JSONObject o = a.json(); o.remove("pi"); Ev same = Ev.of(o, ""); o.put("t", "B").put("u", 5); Ev old = Ev.of(o, "");
        for (Ev m : new Ev[]{Ev.merge(a, old), Ev.merge(old, a)}) { assertEquals("B", m.title); assertEquals(Arrays.asList(p), m.pics); }
        assertEquals(1, Ev.merge(a, same).pics.size()); assertEquals(1, Ev.merge(same, a).pics.size()); assertNotEquals(a.canon(), same.canon());
        Ev r = a.copy(); r.pics.clear(); r.upd = 6;
        assertTrue(Ev.merge(a, r.copy()).pics.isEmpty()); assertTrue(Ev.merge(r.copy(), a).pics.isEmpty());
        o.put("pi", new org.json.JSONArray().put("../../data/calendars").put(p).put(p)); assertEquals("nur echte Namen", Arrays.asList(p), Ev.of(o, "").pics);
    }

    static final ZoneId Z = ZoneId.of("Europe/Berlin");
    @Before public void tz() { TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin")); S.init(RuntimeEnvironment.getApplication()); }
    static long t(int y, int m, int d, int h, int mi) { return LocalDateTime.of(y, m, d, h, mi).atZone(Z).toInstant().toEpochMilli(); }

    @Test public void rruleLikeDateutil() throws Exception {
        JSONArray a = new JSONArray(new String(Net.all(getClass().getResourceAsStream("/rrule.json"), 1 << 24), StandardCharsets.UTF_8));
        int bad = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONArray c = a.getJSONArray(i);
            Ev e = new Ev(); e.tz = "Europe/Berlin"; e.rrule = c.getString(0); e.start = e.end = c.getLong(1);
            List<Long> exp = new ArrayList<>(); for (int j = 0; j < c.getJSONArray(4).length(); j++) exp.add(c.getJSONArray(4).getLong(j));
            List<Long> got = Recur.starts(e, c.getLong(2), c.getLong(3));
            if (!got.equals(exp) && bad++ < 8) System.out.println("RRULE " + c.getString(0) + " ab " + Instant.ofEpochMilli(e.start).atZone(Z) + "\n erwartet " + show(exp) + "\n bekam    " + show(got));
        }
        assertEquals(0, bad);
    }
    static String show(List<Long> l) { StringBuilder s = new StringBuilder(l.size() + ":"); for (long t : l.subList(0, Math.min(6, l.size()))) s.append(Instant.ofEpochMilli(t).atZone(Z).toLocalDateTime()).append(' '); return s.toString(); }

    @Test public void seriesSpanningWindowAndExdate() {
        Ev e = new Ev(); e.tz = "Europe/Berlin"; e.rrule = "FREQ=WEEKLY"; e.start = t(2025, 1, 3, 22, 0); e.end = t(2025, 1, 5, 10, 0);
        assertEquals(1, Recur.starts(e, t(2025, 3, 9, 0, 0), t(2025, 3, 10, 0, 0)).size());
        e.ex.add(t(2025, 3, 7, 22, 0));
        assertEquals(0, Recur.starts(e, t(2025, 3, 9, 0, 0), t(2025, 3, 10, 0, 0)).size());
        String cut = Recur.endBefore(e.rrule, t(2025, 2, 7, 22, 0)); e.rrule = cut;
        assertEquals(5, Recur.starts(e, 0, t(2026, 1, 1, 0, 0)).size());
    }

    @Test public void icsRoundTripAndForeignFiles() {
        String g = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VTIMEZONE\r\nTZID:W. Europe Standard Time\r\nBEGIN:STANDARD\r\nDTSTART:16010101T030000\r\nRRULE:FREQ=YEARLY;BYDAY=-1SU;BYMONTH=10\r\nEND:STANDARD\r\nEND:VTIMEZONE\r\n"
                + "BEGIN:VEVENT\r\nUID:a1\r\nDTSTART;TZID=\"W. Europe Standard Time\":20260105T090000\r\nDTEND;TZID=W. Europe Standard Time:20260105T093000\r\nRRULE:FREQ=WEEKLY;BYDAY=MO\r\nEXDATE;TZID=W. Europe Standard Time:20260112T090000\r\nSUMMARY:Team\\, Runde\\nzwei\r\nLOCATION:Köln\r\nBEGIN:VALARM\r\nTRIGGER:-PT15M\r\nDESCRIPTION:Falsch\r\nEND:VALARM\r\nEND:VEVENT\r\n"
                + "BEGIN:VEVENT\r\nUID:a1\r\nRECURRENCE-ID;TZID=W. Europe Standard Time:20260119T090000\r\nDTSTART;TZID=W. Europe Standard Time:20260119T140000\r\nDURATION:PT1H\r\nSUMMARY:Ver\r\n schoben\r\nEND:VEVENT\r\n"
                + "BEGIN:VEVENT\r\nUID:b\r\nDTSTART;VALUE=DATE:20260220\r\nDTEND;VALUE=DATE:20260223\r\nSUMMARY:Urlaub\r\nEND:VEVENT\r\nBEGIN:VEVENT\r\nUID:c\r\nDTSTART:20260301T100000Z\r\nSUMMARY:UTC\r\nEND:VEVENT\r\nBEGIN:VEVENT\r\nUID:d\r\nSTATUS:CANCELLED\r\nDTSTART:20260301T100000Z\r\nSUMMARY:weg\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n";
        List<Ev> l = Ics.parse(g);
        assertEquals(4, l.size());
        Ev a = l.get(0);
        assertEquals("Team, Runde\nzwei", a.title); assertEquals("Köln", a.loc); assertEquals("", a.note); assertEquals(Arrays.asList(15), a.rem);
        assertEquals(t(2026, 1, 5, 9, 0), a.start); assertEquals("verschobener und gelöschter Tag fehlen in der Serie", 2, Recur.starts(a, t(2026, 1, 1, 0, 0), t(2026, 1, 27, 0, 0)).size());
        assertEquals("Verschoben", l.get(1).title); assertEquals(3600000, l.get(1).end - l.get(1).start);
        assertTrue(l.get(2).allDay); assertEquals(3 * 86400000L, l.get(2).end - l.get(2).start);
        assertEquals(t(2026, 3, 1, 11, 0), l.get(3).start);
        a.note = "Lang; mit Komma, Zeile\nneu und Ümläuten 🎉🎉🎉 " + new String(new char[60]).replace("\0", "äö");
        String w = Ics.write("Tést", l);
        for (String s : w.split("\r\n")) assertTrue(s, s.getBytes(StandardCharsets.UTF_8).length <= 75);
        List<Ev> b = Ics.parse(w);
        for (int i = 0; i < 4; i++) { Ev x = l.get(i), y = b.get(i); assertEquals(x.title, y.title); assertEquals(x.note, y.note); assertEquals(x.start, y.start); assertEquals(x.end, y.end); assertEquals(x.rrule, y.rrule); assertEquals(x.ex, y.ex); assertEquals(x.allDay, y.allDay); assertEquals(x.rem, y.rem); }
    }

    private void q(String s, String title, String loc, long start, int min, String rule) {
        Ev e = Quick.parse(s, LocalDateTime.of(2026, 1, 7, 10, 0)); // Mittwoch
        assertEquals(s, title, e.title); assertEquals(s, loc, e.loc); assertEquals(s, Instant.ofEpochMilli(start).atZone(Z), Instant.ofEpochMilli(e.start).atZone(Z)); assertEquals(s, min, (e.end - e.start) / 60000); assertEquals(s, rule, e.rrule);
    }
    @Test public void quickEntry() {
        q("Morgen 15 Uhr Zahnarzt", "Zahnarzt", "", t(2026, 1, 8, 15, 0), 60, "");
        q("Freitag 18:30 bis 20 Uhr Kino in Köln", "Kino", "Köln", t(2026, 1, 9, 18, 30), 90, "");
        q("jeden Montag 18 Uhr Training", "Training", "", t(2026, 1, 12, 18, 0), 60, "FREQ=WEEKLY;BYDAY=MO");
        q("am 24.12. um 19 Uhr Essen bei Oma", "Essen", "Oma", t(2026, 12, 24, 19, 0), 60, "");
        q("heute Abend um 8 Uhr Spieleabend", "Spieleabend", "", t(2026, 1, 7, 20, 0), 60, "");
        q("übermorgen von 9 bis 17 Uhr Umzug", "Umzug", "", t(2026, 1, 9, 9, 0), 480, "");
        q("in 2 Wochen 14 Uhr 30 Friseur", "Friseur", "", t(2026, 1, 21, 14, 30), 60, "");
        q("um halb 9 Bus", "Bus", "", t(2026, 1, 8, 8, 30), 60, "");
        q("3. März 16 Uhr Lena 2 Stunden", "Lena", "", t(2026, 3, 3, 16, 0), 120, "");
        Ev e = Quick.parse("15.2.2027 Geburtstag Papa", LocalDateTime.of(2026, 1, 7, 10, 0));
        assertTrue(e.allDay); assertEquals("Geburtstag Papa", e.title); assertEquals(LocalDate.of(2027, 2, 15).toEpochDay() * 86400000L, e.start);
        assertEquals("Morgenkreis", Quick.parse("Morgenkreis", LocalDateTime.of(2026, 1, 7, 10, 0)).title);
        for (String s : new String[]{"", "99.99.", "25 Uhr", "um 12:99", "bis", "jeden", "in 999 Monaten x"}) Quick.parse(s, LocalDateTime.now());
    }

    private static Set<String> hol(String c, String r, int y) { Set<String> s = new TreeSet<>(); for (Holidays.Day d : Holidays.offline(c, r, y)) s.add(d.from.toString()); return s; }
    @Test public void holidays() {
        assertEquals(LocalDate.of(2026, 4, 5), Holidays.easter(2026)); assertEquals(LocalDate.of(2038, 4, 25), Holidays.easter(2038)); assertEquals(LocalDate.of(2024, 3, 31), Holidays.easter(2024));
        int[] n = {12, 13, 10, 12, 10, 10, 10, 11, 10, 11, 11, 12, 11, 11, 10, 11};
        for (int i = 0; i < 16; i++) assertEquals(Holidays.DE[i][1], n[i], hol("DE", Holidays.DE[i][0], 2026).size());
        assertTrue(hol("DE", "SN", 2026).contains("2026-11-18")); assertTrue(hol("DE", "NW", 2026).contains("2026-06-04")); assertEquals(13, hol("AT", "", 2026).size());
        Map<String, LocalDate> s = new HashMap<>(); for (Holidays.Day d : Holidays.special(2026)) s.put(d.name, d.from);
        assertEquals(LocalDate.of(2026, 5, 10), s.get("Muttertag")); assertEquals(LocalDate.of(2026, 11, 29), s.get("1. Advent")); assertEquals(LocalDate.of(2026, 2, 16), s.get("Rosenmontag")); assertEquals(LocalDate.of(2026, 3, 29), s.get("Beginn der Sommerzeit"));
    }

    @Test public void inviteCodeAndCrypto() throws Exception {
        for (int i = 0; i < 300; i++) { String k = Sync.newKey(), c = Sync.code(k); assertEquals(34, c.length()); assertEquals(k, Sync.keyFrom("Komm in unseren Kalender „Familie“\n\n" + c + "\n")); assertEquals(k, Sync.keyFrom(c.toLowerCase().replace("-", " "))); assertEquals(k, Sync.keyFrom("zeitkreis://join/" + c)); }
        String k = Sync.newKey(), c = Sync.code(k);
        char x = c.charAt(0) == 'A' ? 'B' : 'A';
        assertNull(Sync.keyFrom(x + c.substring(1))); assertNull(Sync.keyFrom("Treffen morgen um acht im Park mit allen"));
        byte[] b = Sync.seal(k, "Hällo 🎉"); assertEquals("Hällo 🎉", Sync.open(k, b)); b[20] ^= 1;
        try { Sync.open(k, b); fail(); } catch (java.security.GeneralSecurityException ok) { }
    }

    @Test public void mergeConverges() {
        Random r = new Random(3);
        for (int i = 0; i < 400; i++) {
            Ev base = new Ev(); base.title = "x"; base.upd = 5; base.start = 1000; base.end = 2000;
            Ev[] v = new Ev[3];
            for (int j = 0; j < 3; j++) {
                v[j] = base.copy();
                if (r.nextBoolean()) { v[j].title = "t" + r.nextInt(3); v[j].upd = 5 + r.nextInt(3); }
                if (r.nextInt(4) == 0) { v[j].del = true; v[j].upd = 7; }
                if (r.nextBoolean()) { Ev.Note n = new Ev.Note(); n.id = "n" + j; n.by = "g" + j; n.name = "N"; n.text = "hi" + j; n.at = r.nextInt(3); v[j].comments.add(n); }
                if (r.nextBoolean()) v[j].going.put("g" + r.nextInt(2), (r.nextBoolean() ? "ja" : "nein") + "\tN\t" + r.nextInt(3));
            }
            String a = Ev.merge(Ev.merge(v[0], v[1]), v[2]).canon(), b = Ev.merge(v[2], Ev.merge(v[1], v[0])).canon(), c = Ev.merge(Ev.merge(v[1], v[2]), v[0]).canon();
            assertEquals(a, b); assertEquals(a, c); assertEquals(a, Ev.of(Ev.merge(Ev.merge(v[0], v[1]), v[2]).json(), "").canon());
        }
    }

    @Test public void updaterParsing() throws Exception {
        assertEquals("https://github.com/a/b/releases/latest/download/version.json", Updater.resolve("a/b")); assertEquals("https://github.com/a/b/releases/latest/download/version.json", Updater.resolve("https://github.com/a/b/")); assertEquals("https://x.de/v.json", Updater.resolve("https://x.de/v.json"));
        Updater.Info i = Updater.parse("{\"versionCode\":2,\"versionName\":\"1.1\",\"url\":\"Zeitkreis.apk\",\"sha256\":\"AB\"}", "https://x.de/z/version.json");
        assertEquals("https://x.de/z/Zeitkreis.apk", i.url); assertEquals("ab", i.sha);
        try { Updater.parse("{\"versionCode\":2,\"url\":\"http://x.de/a.apk\",\"sha256\":\"AB\"}", "https://x.de/"); fail(); } catch (java.io.IOException ok) { }
    }

    @Test public void remindersAndRepo() {
        Store.resetForTest(); Store st = Store.get(RuntimeEnvironment.getApplication());
        String cal = st.cals().get(0).id;
        Ev e = new Ev(); e.cal = cal; e.title = "Serie"; e.start = t(2026, 1, 5, 9, 0); e.end = e.start + 3600000; e.rrule = "FREQ=DAILY"; e.rem.add(30); e.rem.add(1440); st.save(e);
        Ev f = new Ev(); f.cal = cal; f.title = "Ganz"; f.allDay = true; f.start = LocalDate.of(2026, 1, 8).toEpochDay() * 86400000L; f.end = f.start + 86400000L; f.rem.add(0); f.rem.add(1440); st.save(f);
        List<Rem.Hit> h = Rem.hits(st, t(2026, 1, 7, 0, 0), t(2026, 1, 8, 0, 0));
        List<String> s = new ArrayList<>(); for (Rem.Hit x : h) s.add(x.ev.title + " " + Instant.ofEpochMilli(x.at).atZone(Z).toLocalDateTime());
        assertEquals(Arrays.asList("Serie 2026-01-07T08:30", "Serie 2026-01-07T09:00", "Ganz 2026-01-07T09:00"), s);
        S.put("region", "NW"); Holidays.clear();
        List<Occ> o = Repo.range(RuntimeEnvironment.getApplication(), LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 8));
        assertEquals(1 + 4 + 1, o.size()); assertEquals("Neujahr", o.get(0).title);
        Store.resetForTest(); assertEquals(2, Store.get(RuntimeEnvironment.getApplication()).events(cal).size());
    }

    @Test public void backupRoundTrip() throws Exception {
        Store.resetForTest(); Store st = Store.get(RuntimeEnvironment.getApplication());
        Ev e = new Ev(); e.cal = st.cals().get(0).id; e.title = "Bleibt"; e.start = 1; e.end = 2; st.save(e); S.put("accent", 0xFF123456); S.put("cellText", 13);
        String b = st.backup(); st.delete(e); S.put("cellText", 9); assertEquals(0, st.events(e.cal).size());
        st.restore(b); assertEquals("Bleibt", st.events(e.cal).get(0).title); assertEquals(13, S.num("cellText", 0)); assertEquals(0xFF123456, S.num("accent", 0));
    }

    @Test public void eventParsers() throws Exception {
        assertEquals("u4pruyd", Discover.geohash(57.64911, 10.40744)); // bekanntes Beispiel
        List<Discover.Item> l = Discover.parseMobilizon("{\"data\":{\"searchEvents\":{\"elements\":[{\"uuid\":\"a\",\"title\":\"Fest\",\"url\":\"https://x\",\"beginsOn\":\"2027-01-05T18:00:00Z\",\"endsOn\":null,\"physicalAddress\":{\"description\":\"Halle\",\"street\":null,\"locality\":\"Köln\"}}]}}}");
        assertEquals("Halle, Köln", l.get(0).place); assertEquals(t(2027, 1, 5, 19, 0), l.get(0).start);
        l = Discover.parseTm("{\"_embedded\":{\"events\":[{\"id\":\"1\",\"name\":\"Konzert\",\"url\":\"https://t\",\"dates\":{\"start\":{\"localDate\":\"2027-02-01\",\"dateTime\":\"2027-02-01T19:00:00Z\"}},\"_embedded\":{\"venues\":[{\"name\":\"Lanxess Arena\",\"city\":{\"name\":\"Köln\"}}]}}]}}");
        assertEquals("Lanxess Arena, Köln", l.get(0).place); assertEquals(t(2027, 2, 1, 20, 0), l.get(0).start); assertTrue(Discover.parseTm("{\"page\":{}}").isEmpty());
    }

    /** destination.one: Rubriken, Serien, fehlende Uhrzeiten und Dauerangebote. */
    @Test public void region() throws Exception {
        String[][] c = {{"party", "Party/Nightlife", "XMAS XXL Special"}, {"party", "Sonstiges", "Ü30 Party"}, {"fest", "Weihnachtsmarkt\nParty/Nightlife\nSport", "Eisbahn"}, {"konzert", "Klassisches Konzert / Oper", "Winterabend"}, {"konzert", "Konzerte & Theater\nJazz", "Trio Blau"},
                {"fest", "Musical & Musiktheater", "Tarzan"}, {"fest", "Bühne\nSchauspiel", "Faust"}, {"fest", "Tradition, Brauchtum, Volksfest", "Rosenmontag"}, {"", "Führung/Besichtigung", "Kölschtour"}, {"", "Kurs/Seminar/Hobby", "Töpfern"}, {"", "Wochenmarkt\nMarkt", "Wochenmarkt"}, {"", "Vortrag/Lesung", "Reisebericht"}, {"sport", "Sportveranstaltung", "Hallencup"}, {"", "Sonstiges", "Irgendwas"}, {"", "Party/Nightlife\nAusflug/Exkursion", "Discover Deutz"}};
        for (String[] x : c) assertEquals(x[2], x[0], Discover.regionCat(x[1], x[2]));
        long now = t(2027, 1, 10, 12, 0);
        String h = "{\"global_id\":\"%s\",\"title\":\"%s\",\"categories\":[\"%s\"],\"name\":\"Halle\",\"street\":\"Weg 1\",\"city\":\"Köln\",\"web\":\"www.x.de\",\"attributes\":[{\"key\":\"license\",\"value\":\"CC-BY-SA\"}],\"timeIntervals\":[%s]}";
        String s = "{\"items\":[" + String.join(",",
                String.format(h, "a", "Clubnacht", "Party/Nightlife", "{\"start\":\"2027-01-16T22:00:00+01:00\",\"end\":\"2027-01-17T05:00:00+01:00\"}"),
                String.format(h, "b", "Jazz im Keller", "Jazz", "{\"start\":\"2026-10-07T20:00:00+02:00\",\"end\":\"2026-10-07T22:00:00+02:00\",\"freq\":\"Weekly\",\"interval\":2,\"weekdays\":[\"Wednesday\"],\"repeatUntil\":\"2027-02-03T22:00:00+01:00\"}"),
                String.format(h, "c", "Kunst heute", "Ausstellung", "{\"start\":\"2026-11-01T10:00:00+01:00\",\"end\":\"2026-11-01T17:00:00+01:00\",\"freq\":\"Daily\",\"interval\":1}"),
                String.format(h, "d", "Lichterfest", "Fest/Ball", "{\"start\":\"2027-01-20T00:00:00+01:00\",\"end\":\"2027-01-20T23:59:00+01:00\"}"),
                String.format(h, "t", "Test-VA3", "Konzert", "{\"start\":\"2027-01-20T20:00:00+01:00\",\"end\":\"2027-01-20T22:00:00+01:00\"}"), String.format(h, "u", "testevent", "Konzert", "{\"start\":\"2027-01-20T20:00:00+01:00\",\"end\":\"2027-01-20T22:00:00+01:00\"}"),
                String.format(h, "e", "Vorbei", "Konzert", "{\"start\":\"2027-01-01T20:00:00+01:00\",\"end\":\"2027-01-01T22:00:00+01:00\"}"),
                String.format(h, "f", "Hundert Jahre", "Brauchtum/Kultur", "{\"start\":\"2026-07-20T00:00:00+02:00\",\"end\":\"2126-07-21T00:00:00+01:00\"}")) + "]}";
        StringBuilder r = new StringBuilder();
        for (Discover.Item i : Discover.parseRegion(s, now)) { r.append(i.title).append(' ').append(Instant.ofEpochMilli(i.start).atZone(ZoneId.of("Europe/Berlin")).toLocalDateTime()).append(' ').append((i.end - i.start) / 3600000).append(i.rep ? "r" : "").append(';'); assertEquals("Halle, Weg 1, Köln", i.place); assertEquals("https://www.x.de", i.url); assertEquals("CC BY-SA", i.lic); assertEquals(i.lic, Discover.Item.of(i.json()).lic); }
        assertEquals("Clubnacht 2027-01-16T22:00 7;Jazz im Keller 2027-01-13T20:00 2;Jazz im Keller 2027-01-27T20:00 2;Kunst heute 2027-01-10T10:00 7r;Lichterfest 2027-01-20T10:00 8;", r.toString());
    }

    /** Radar: Umkreis, Abgesagtes, Vergangenes, leere Antwort. */
    @Test public void radar() throws Exception {
        String soon = OffsetDateTime.now().plusDays(3).withNano(0).toString(), old = OffsetDateTime.now().minusDays(3).withNano(0).toString();
        String h = "\"%s\":{\"title\":\"%s\",\"event_status\":\"%s\",\"url\":\"https://radar.squat.net/en/node/%1$s\",\"date_time\":[{\"time_start\":\"%s\",\"time_end\":\"%4$s\"}],\"offline\":[{\"map\":{\"lat\":\"%s\",\"lon\":\"8.40\"},\"address\":{\"name_line\":\"Club\",\"thoroughfare\":\"Weg 1\",\"locality\":\"Karlsruhe\"}}]}";
        String s = "{\"result\":{" + String.join(",", String.format(h, "1", "Punkabend", "confirmed", soon, "49.01"), String.format(h, "2", "Weit", "confirmed", soon, "49.60"), String.format(h, "3", "Zu weit", "confirmed", soon, "52.50"), String.format(h, "4", "Abgesagt", "cancelled", soon, "49.01"), String.format(h, "5", "Alt", "confirmed", old, "49.01")) + "}}";
        List<Discover.Item> l = Discover.parseRadar(s, "MUSIC", "Karlsruhe", 49.01, 8.40, 30);
        assertEquals(1, l.size());
        Map<String, Discover.Item> m = new HashMap<>(); for (Discover.Item i : l) m.put(i.title, i);
        assertEquals("konzert", m.get("Punkabend").cat); assertEquals("Club, Weg 1, Karlsruhe", m.get("Punkabend").place); assertEquals("https://radar.squat.net/de/node/1", m.get("Punkabend").url);
        assertTrue(Discover.parseRadar("{\"result\":[]}", "PARTY", "", 49, 8, 30).isEmpty());
        String nomap = "{\"result\":{\"9\":{\"title\":\"Kellerkonzert\",\"date_time\":[{\"time_start\":\"" + soon + "\"}],\"offline\":[{\"title\":\"Lunte Weisestr. 53  Berlin Germany\"}]}}}";
        assertEquals(1, Discover.parseRadar(nomap, "MUSIC", "Berlin", 52.5, 13.4, 30).size()); assertEquals(0, Discover.parseRadar(nomap, "MUSIC", "Köln", 50.9, 6.9, 30).size());
    }

    /** Übersichtsseiten von PRINZ und urbanite, wie sie am 25.12.2026 aussahen. */
    @Test public void clubs() throws Exception {
        String p = "<article id=\"event-teaser-%s\" class=\"card event_category-%s portal-leipzig\">%s<h3 class=\"h5 event-teaser-title x\">\n <a href=\"https://prinz.de/events/x/%s/\" class=\"y\">\n %s </a></h3><div class=\"small event-teaser-meta\" title=\"%s\"><span class=\"fw-bold\">\n %s </span></div></article>";
        String s = String.format(p, 1, "party-nachtleben", "", "2026-12-26", "ElsterTanz &#8211; Party &amp; mehr", "Leipzig, ELSTERARTIG", "20:00") + String.format(p, 2, "konzerte-livemusik event_category-party-nachtleben", "", "2026-12-27", "Orden Ogan", "Torgau, Halle", "19:30")
                + String.format(p, 3, "party-nachtleben", "Abgesagt", "2026-12-27", "Rave", "Leipzig, Club", "22:00") + String.format(p, 4, "party-nachtleben", "", "2026-12-27", "Salsa-Workshop", "Leipzig, Club", "11:00") + String.format(p, 5, "kinder-familie event_category-party-nachtleben", "", "2026-12-28", "Roller Disco", "Leipzig", "ganztägig")
                + "<article id=\"event-teaser-6\" class=\"card event_category-party-nachtleben\"><div class=\"fs-6\">\n 26. </div><div class=\"fs-6\">\n 23:00 </div><h4 class=\"event-teaser-title\"><a href=\"https://www.urbanite.net/events/n39/2026-12-26/\" title=\"N39\">N39 NIGHTS</a></h4><div class=\"event-teaser-location\" title=\"Leipzig, Club N39\"></div></article>";
        StringBuilder r = new StringBuilder();
        for (Discover.Item i : Discover.parseClubs(s)) r.append(i.title).append('|').append(i.cat).append('|').append(i.city).append('|').append(i.place).append('|').append(Instant.ofEpochMilli(i.start).atZone(ZoneId.of("Europe/Berlin")).toLocalDateTime()).append('|').append((i.end - i.start) / 3600000).append(';');
        assertEquals("ElsterTanz – Party & mehr|party|Leipzig|ELSTERARTIG, Leipzig|2026-12-26T20:00|6;Orden Ogan|konzert|Torgau|Halle, Torgau|2026-12-27T19:30|2;Roller Disco|fest|Leipzig|Leipzig|2026-12-28T10:00|8;N39 NIGHTS|party|Leipzig|Club N39, Leipzig|2026-12-26T23:00|6;", r.toString());
        assertTrue(Discover.parseClubs("<html></html>").isEmpty());
        assertEquals("leipzig", Discover.portal(51.38, 12.49, 15)[0]); assertEquals("halle", Discover.portal(51.48, 11.97, 15)[0]); assertNull(Discover.portal(51.51, 7.47, 15)); // Taucha, Halle, Dortmund
        List<Discover.Item> l = new ArrayList<>();
        for (int d = 0; d < 21; d++) for (String v : d % 7 == 0 ? new String[]{"Karaokebar", "Club"} : new String[]{"Karaokebar"}) { Discover.Item i = new Discover.Item(); i.title = "Abend " + d % 7; i.place = v; i.start = t(2027, 1, 2, 21, 0) + d * 86400000L; l.add(i); }
        int bar = 0, club = 0; for (Discover.Item i : Discover.calm(l)) { if (i.place.equals("Club")) { club++; assertFalse(i.rep); } else { bar++; assertTrue(i.rep); } }
        assertEquals(7, bar); assertEquals(3, club);
    }

    /** Termine auf Club-Webseiten (schema.org), einzeln und als Liste. */
    @Test public void sites() throws Exception {
        String day = LocalDate.now().plusDays(5).toString(), next = LocalDate.now().plusDays(6).toString(), late = LocalDate.now().plusDays(300).toString();
        String e = "{\"@type\":\"%s\",\"name\":\"%s\",\"url\":\"https://c/%2$s\",\"startDate\":\"%s\",\"endDate\":\"%s\",\"eventStatus\":\"https://schema.org/%s\",\"location\":{\"@type\":\"Place\",\"name\":\"Twenty One\",\"address\":{\"streetAddress\":\"Gottschedstraße 2\",\"addressLocality\":\"%s\"}%s}}";
        String geo = ",\"geo\":{\"latitude\":%s,\"longitude\":12.37}";
        String h = "<script type=\"application/ld+json\">{\"@type\":\"CollectionPage\",\"mainEntity\":{\"@type\":\"ItemList\",\"itemListElement\":[{\"@type\":\"ListItem\",\"item\":" + String.join("},{\"@type\":\"ListItem\",\"item\":",
                String.format(e, "Event", "KKBB", day + "T22:00:00+01:00", next + "T05:30:00+01:00", "EventScheduled", "Leipzig", String.format(geo, "51.34")), String.format(e, "Event", "Weg", day + "T22:00:00+01:00", "", "EventCancelled", "Leipzig", ""), String.format(e, "Event", "Fern", day + "T22:00:00+01:00", "", "EventScheduled", "Leipzig", String.format(geo, "52.50")),
                String.format(e, "Event", "Später", late + "T22:00:00+01:00", "", "EventScheduled", "Leipzig", "")) + "}]}}</script><script type='application/ld+json'>kaputt{</script><script type=\"application/ld+json\">[" + String.format(e, "MusicEvent", "Chorkonzert", day + "T19:00", "", "EventScheduled", "Leipzig", "") + "," + String.format(e, "Event", "Anderswo", day + "T19:00", "", "EventScheduled", "Halle", "") + "]</script>";
        StringBuilder r = new StringBuilder();
        for (Discover.Item i : Discover.parseSite(h, "Leipzig", 51.34, 12.37, 15)) r.append(i.title).append('|').append(i.cat).append('|').append(i.place).append('|').append((i.end - i.start) / 60000).append(';');
        assertEquals("KKBB|party|Twenty One, Gottschedstraße 2, Leipzig|450;Chorkonzert|konzert|Twenty One, Gottschedstraße 2, Leipzig|120;", r.toString());
        assertEquals(4, Discover.parseSite(h, "", 0, 0, 0).size()); assertTrue(Discover.parseSite("<html></html>", "", 0, 0, 0).isEmpty());
        S.put("clubSites", "https://a/\nhttps://b/x"); assertEquals(Arrays.asList("https://a/", "https://b/x"), Discover.ownSites()); S.put("clubSites", ""); assertTrue(Discover.ownSites().isEmpty());
    }

    /** Eintritt und Ende, Aufbau wie auf den echten Seiten. */
    @Test public void prices() throws Exception {
        long a = t(2026, 12, 26, 22, 0);
        String h = "<meta itemprop=\"endDate\" content=\"2026-12-27T05:00:00+01:00\"><h4 class=\"h6 m-0\">Abendkasse</h4><div><span content=\"EUR\">\n 7,00 EUR\n</span></div><h4 class=\"h6 m-0\">Vorverkauf</h4> <div class=\" mb-2\">15,70 EUR</div>";
        JSONObject o = Discover.parseDetail(h, a); assertEquals("Vorverkauf 15,70 €, Abendkasse 7 €", o.getString("p")); assertEquals(t(2026, 12, 27, 5, 0), o.getLong("e"));
        o = Discover.parseDetail("<meta itemprop=\"endDate\" content=\"2026-12-26T04:00:00+01:00\"><p>Achtung es gibt kein Vorverkauf, wir erheben lediglich ab 22 Uhr einen Kulturbeitrag von 5,- € (Studenten 3,- €)</p>", a); assertEquals("5 €", o.getString("p")); assertEquals(t(2026, 12, 27, 4, 0), o.getLong("e"));
        assertEquals("", Discover.parseDetail("<p>Caipi nur 7,50€. Bier 3 Euro.</p><article id=\"event-teaser-1\">Eintritt 9 €</article>", a).getString("p")); assertEquals("frei", Discover.parseDetail("<p>Der Eintritt ist frei!</p>", a).getString("p")); assertEquals("", Discover.parseDetail("<p>Bis 23 Uhr freier Eintritt</p>", a).getString("p"));
        assertEquals("5 €", Discover.parseDetail("<p>Kulturbeitrag ab 22:00 Uhr für unsere Künstler 5,-€ (3,-€ Studenten)</p>", a).getString("p"));
        String t = "{\"name\":\"%s\",\"price\":\"%s\",\"priceCurrency\":\"EUR\",\"availability\":\"https://schema.org/%s\"}";
        Discover.Item x = new Discover.Item(); Discover.offers(x, new JSONArray("[" + String.join(",", String.format(t, "EARLY BIRD", "7.00", "SoldOut"), String.format(t, "EARLY BIRD II", "8.00", "InStock"), String.format(t, "FASTLANE", "9.90", "InStock"), String.format(t, "Girls 3+1", "28.00", "InStock"), String.format(t, "STUDI TICKET", "5.00", "InStock")) + "]"));
        assertEquals("ab 8 €, Studierende 5 €", x.price); assertEquals("EARLY BIRD: 7 € (ausverkauft)\nEARLY BIRD II: 8 €\nFASTLANE: 9,90 €\nGirls 3+1: 28 €\nSTUDI TICKET: 5 €", Discover.Item.of(x.json().put("t", "x")).fees);
        String[][] one = {{"20", "InStock", "20 €"}, {"0", "OutOfStock", ""}, {"7", "SoldOut", "Vorverkauf ausverkauft"}, {"0", "InStock", "frei"}};
        for (String[] c : one) { Discover.offers(x, new JSONObject(String.format(t, "", c[0], c[1]))); assertEquals(c[2], x.price); } Discover.offers(x, null); assertEquals("", x.price);
        Discover.Item i = new Discover.Item(); i.title = "x"; i.price = "5 €"; assertEquals("5 €", Discover.Item.of(i.json()).price); assertEquals("Eintritt: 5 €", i.ev().note);
    }

    /** Preistexte, wie Veranstalter sie wirklich schreiben. */
    @Test public void fees() {
        String[][] c = {{"Tickets: \nVVK 25 Euro\nAK 30 Euro\n\nVorverkauf im Lükaz", "Vorverkauf 25 €, Abendkasse 30 €"}, {"Tickets im Vorverkauf 24 Euro, an der Abendkasse 29 Euro.", "Vorverkauf 24 €, Abendkasse 29 €"}, {"Eintritt 10,00 € · Abendkasse 13,00 €", "10 €, Abendkasse 13 €"}, {"Eintritt 69,00–119,00 €", "ab 69 €"},
                {"Preis: 19,50 € pro Person\nKinderticket: 9,50 € (Kinder bis 14 Jahre)", "19,50 €"}, {"Erwachsene: 8 Euro\nErmäßigt: 4 Euro*\nKinder und Jugendliche: frei", "8 €"}, {"Erwachsene: 8 Euro\nErwachsene in Gruppen ab 16 Personen: 7 Euro\nErmäßigt: 4 Euro*\nKinder und Jugendliche bis 17: frei\n\nNur Restaurantbesuch**: 1 Euro", "8 €"},
                {"Der Eintritt in die Ständige Ausstellung ist frei. \n\nPreise für die Sonderausstellung: \nRegulär 10,00 €\nErmäßigt 7,00 €\nBis einschließlich 18 Jahre 0,00 €\n\nAm ersten Mittwoch des Monats 3 € für die Sonderausstellungen.", "teils frei, sonst 10 €"}, {"VVK 22 €, AK 22 €", "22 €"}, {"28 € zzgl. VVK Gebühr", "28 €"}, {"35,89€ inkl. Gebühren\nFreie Platzwahl", "35,89 €"}, {"56€ | 50€ | 43€ | 35€ | 23€<br /> Kinder, Azubis und Studierende 9 €", "ab 23 €"},
                {"kostenfrei", "frei"}, {"Der Eintritt ist kostenfrei.\nEine Anmeldung ist nicht erforderlich.", "frei"}, {"Eintritt frei · Mindestverzehr 10,00 €", "frei"}, {"Der Eintritt ist frei, eine Hutspende wird erbeten.", "frei"}, {"Eintritt frei in der Dauerausstellung.\nSonderausstellungen: 10 € / erm. 5 €", "teils frei, sonst 10 €"},
                {"zuzüglich Servicegebühr", ""}, {"Für Mitglieder ist der Eintritt frei.", ""}, {"Preise zuzüglich 2,00 € Servicegebühr", ""}, {"Kinder bis 6 Jahre nehmen kostenlos teil.", ""}, {"", ""}};
        for (String[] x : c) { Discover.Item d = new Discover.Item(); Discover.fee(d, x[0], false); assertEquals(x[0], x[1], d.price); }
        Discover.Item d = new Discover.Item(); Discover.fee(d, "", true); assertEquals("frei", d.price); assertEquals("Preis nicht angegeben", new Discover.Item().cost());
        d = new Discover.Item(); d.src = Discover.CLUBS; assertEquals("noch nicht nachgesehen", "", d.cost()); d.seen = true; assertEquals("Preis nicht angegeben", d.cost());
    }
}
