package de.zeitkreis.app;

import static org.junit.Assert.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

/** Gegen einen nachgebauten Server; Antwortform nach TimeTree Exporter, Fehlercodes am echten Server geprüft. */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 34)
public class TimeTreeTest {
    static final ZoneId Z = ZoneId.of("Europe/Berlin");
    ServerSocket h; android.app.Application app; Store st;
    final List<String> log = Collections.synchronizedList(new ArrayList<>());
    volatile boolean expired, broken; String base; volatile String place = "Köln";
    static long t(int y, int m, int d, int hh, int mi) { return LocalDateTime.of(y, m, d, hh, mi).atZone(Z).toInstant().toEpochMilli(); }
    static long u(int y, int m, int d) { return LocalDate.of(y, m, d).toEpochDay() * 86400000L; }
    static JSONObject ev(String id, String title, long a, long b) throws JSONException { return new JSONObject().put("uuid", id).put("title", title).put("start_at", a).put("end_at", b).put("all_day", false).put("start_timezone", "Europe/Berlin").put("end_timezone", "Europe/Berlin").put("updated_at", 5).put("category", 1).put("type", 0).put("note", JSONObject.NULL).put("location", JSONObject.NULL).put("deactivated_at", JSONObject.NULL); }

    @Before public void up() throws Exception {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"));
        app = RuntimeEnvironment.getApplication(); S.p = null; S.init(app); Store.resetForTest(); st = Store.get(app); base = TimeTree.base;
        h = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        Thread th = new Thread(() -> { while (!h.isClosed()) try (Socket k = h.accept()) { answer(k); } catch (IOException ignored) { } }); th.setDaemon(true); th.start();
        TimeTree.base = "http://127.0.0.1:" + h.getLocalPort();
    }
    static String line(InputStream i) throws IOException { StringBuilder b = new StringBuilder(); for (int c; (c = i.read()) >= 0 && c != 10; ) if (c != 13) b.append((char) c); return b.toString(); }
    void answer(Socket k) throws IOException {
            InputStream in = new BufferedInputStream(k.getInputStream());
            String first = line(in), ck = "", set = ""; int len = 0;
            for (String l; !(l = line(in)).isEmpty(); ) { String[] q = l.split(": *", 2); if (q[0].equalsIgnoreCase("Cookie")) ck = q[1]; if (q[0].equalsIgnoreCase("Content-Length")) len = Integer.parseInt(q[1]); }
            byte[] bb = new byte[len]; new DataInputStream(in).readFully(bb);
            String p = first.split(" ")[1], body = new String(bb, StandardCharsets.UTF_8), out; int code = 200;
            log.add(first.replace(" HTTP/1.1", ""));
            try {
                if (p.equals("/auth/email/signin")) {
                    JSONObject o = new JSONObject(body);
                    if (o.getString("password").equals("richtig") && o.getString("uid").equals("a@b.de") && o.getString("uuid").length() == 32) { set = "Set-Cookie: andere=1; path=/\r\nset-cookie: _session_id=s1; path=/; HttpOnly\r\n"; out = "{}"; }
                    else { code = 400; out = "{\"error\":{\"code\":-702}}"; }
                } else if (expired || !ck.equals("_session_id=s1")) { code = 400; out = "{\"error\":{\"code\":-493}}"; }
                else if (p.startsWith("/calendars")) out = "{\"calendars\":[{\"id\":11,\"name\":\"Familie\",\"deactivated_at\":null},{\"id\":12,\"name\":\"Alt\",\"deactivated_at\":99},{\"id\":13,\"name\":\"Sport\"}]}";
                else if (p.endsWith("/labels")) out = "{\"calendar_labels\":[{\"id\":3,\"name\":\"Rot\",\"color\":" + 0xE73B3B + "}]}";
                else if (p.startsWith("/calendar/13/")) out = "{\"events\":[],\"chunk\":false,\"since\":1}";
                else if (p.endsWith("/events/sync")) {
                    JSONArray a = new JSONArray();
                    a.put(ev("e1", "Zahnarzt", t(2027, 1, 5, 15, 0), t(2027, 1, 5, 16, 0)).put("label_id", 3).put("note", "Karte\nmitnehmen; bitte").put("location", place).put("alerts", new JSONArray().put(30)));
                    a.put(ev("e2", "Urlaub", u(2027, 2, 1), u(2027, 2, 3)).put("all_day", true).put("start_timezone", "UTC").put("end_timezone", "UTC"));
                    a.put(ev("e3", "Training", t(2027, 3, 22, 18, 0), t(2027, 3, 22, 19, 0)).put("recurrences", new JSONArray().put("RRULE:FREQ=WEEKLY;UNTIL=20270412").put("EXDATE:20270405T160000Z")));
                    a.put(ev("e4", "Notiz", 1, 1).put("category", 2)); a.put(ev("e5", "Geburtstag", 1, 1).put("type", 1)); a.put(ev("e6", "Weg", 1, 1).put("deactivated_at", 7)); a.put(new JSONObject().put("uuid", "kaputt"));
                    a.put(ev("e8", "Später gelöscht", 1, 1));
                    out = new JSONObject().put("events", a).put("chunk", true).put("since", 1700000000000L).toString();
                } else if (broken) { code = 500; out = "kaputt"; }
                else out = new JSONObject().put("events", new JSONArray().put(ev("e7", "Seite zwei", t(2027, 5, 1, 9, 0), t(2027, 5, 1, 10, 0))).put(ev("e8", "x", 1, 1).put("deactivated_at", 9))).put("chunk", false).put("since", 1800000000000L).toString();
            } catch (JSONException e) { code = 500; out = e.toString(); }
            byte[] b = out.getBytes(StandardCharsets.UTF_8);
            OutputStream o = k.getOutputStream();
            o.write(("HTTP/1.1 " + code + " X\r\n" + set + "Content-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8)); o.write(b); o.flush();
    }
    @After public void down() throws Exception { h.close(); TimeTree.base = base; app.getSharedPreferences("geraet", 0).edit().clear().commit(); }

    static Ev by(List<Ev> l, String t) { for (Ev e : l) if (e.title.equals(t)) return e; return null; }

    @Test public void wholeWay() throws Exception {
        try { TimeTree.login(app, "a@b.de", "falsch"); fail(); } catch (java.io.IOException e) { assertEquals("E-Mail oder Passwort stimmt nicht", e.getMessage()); }
        assertFalse(TimeTree.on(app));
        TimeTree.login(app, " a@b.de ", "richtig"); assertTrue(TimeTree.on(app));
        Job.subs(st, true);
        List<Cal> c = TimeTree.cals(st); assertEquals(2, c.size()); assertEquals("Familie", c.get(0).name); assertFalse(st.writable().contains(c.get(0)));
        List<Ev> l = st.events(c.get(0).id); assertEquals(4, l.size());
        Ev z = by(l, "Zahnarzt"); assertEquals(t(2027, 1, 5, 15, 0), z.start); assertEquals(t(2027, 1, 5, 16, 0), z.end); assertEquals("Karte\nmitnehmen; bitte", z.note); assertEquals("Köln", z.loc); assertEquals(0xFFE73B3B, z.color); assertEquals(Arrays.asList(30), z.rem);
        Ev r = by(l, "Urlaub"); assertTrue(r.allDay); assertEquals(u(2027, 2, 1), r.start); assertEquals(u(2027, 2, 4), r.end);
        assertEquals("Sommerzeit, Ausnahme und letzter Tag", Arrays.asList(t(2027, 3, 22, 18, 0), t(2027, 3, 29, 18, 0), t(2027, 4, 12, 18, 0)), Recur.starts(by(l, "Training"), 0, t(2028, 1, 1, 0, 0)));
        assertNotNull(by(l, "Seite zwei")); assertNull(by(l, "Später gelöscht"));

        Job.subs(st, true); assertEquals("nichts doppelt", 4, st.events(c.get(0).id).size()); assertEquals(2, TimeTree.cals(st).size());
        st.removeCal(c.get(1).id); Job.subs(st, true); assertEquals("Gelöschtes bleibt weg", 1, TimeTree.cals(st).size());
        broken = true; Job.subs(st, true); assertEquals("halbe Antwort ändert nichts", 4, st.events(c.get(0).id).size()); broken = false;

        for (Object v : S.p.getAll().values()) assertFalse(String.valueOf(v).contains("richtig")); for (Object v : app.getSharedPreferences("geraet", 0).getAll().values()) assertFalse(String.valueOf(v).contains("richtig"));
        assertFalse("Sitzung nicht in der Sicherung", st.backup().contains("\"s1\""));
        for (String s : log) assertTrue("nur lesen: " + s, s.startsWith("GET ") || s.equals("PUT /auth/email/signin"));

        // Hier geändert: bleibt beim Abgleich, Neues aus TimeTree kommt trotzdem an
        String cal = c.get(0).id;
        Ev m = by(st.events(cal), "Zahnarzt").copy(); m.title = "Zahnarzt Dr. Weiß"; m.rem.add(60); st.save(m);
        Ev w = by(st.events(cal), "Urlaub").copy(); w.start += 86400000L; w.end += 86400000L; st.save(w);
        st.delete(by(st.events(cal), "Seite zwei"));
        Ev own = new Ev(); own.cal = cal; own.title = "Nur hier"; st.save(own);
        place = "Bonn"; Job.subs(st, true);
        Ev n1 = by(st.events(cal), "Zahnarzt Dr. Weiß"); assertEquals("Ort folgt der Quelle", "Bonn", n1.loc); assertEquals(Arrays.asList(30, 60), n1.rem); assertTrue(n1.ownRem()); assertNull(by(st.events(cal), "Zahnarzt"));
        assertEquals(u(2027, 2, 2), by(st.events(cal), "Urlaub").start); assertNull("gelöscht bleibt gelöscht", by(st.events(cal), "Seite zwei")); assertNotNull(by(st.events(cal), "Nur hier"));
        Store.resetForTest(); st = Store.get(app); place = "Trier"; Job.subs(st, true); assertEquals("auch nach Neustart", "Trier", by(st.events(cal), "Zahnarzt Dr. Weiß").loc);
        st.original(cal, n1.id); assertEquals("Trier", by(st.events(cal), "Zahnarzt").loc); st.original(cal, null); assertNotNull(by(st.events(cal), "Seite zwei")); assertEquals(u(2027, 2, 1), by(st.events(cal), "Urlaub").start);
        st.delete(by(st.events(cal), "Nur hier")); assertEquals(4, st.events(cal).size()); assertFalse(by(st.events(cal), "Zahnarzt").ownRem());
        // In einen eigenen Kalender verschieben: hier weg, dort ohne Bezug zur Quelle
        st.move(by(st.events(cal), "Training").copy(), st.writable().get(0).id); Job.subs(st, true); assertNull(by(st.events(cal), "Training")); assertEquals("", by(st.events(st.writable().get(0).id), "Training").orig); st.original(cal, null);

        expired = true; Job.subs(st, true);
        assertFalse(TimeTree.on(app)); assertEquals("alter Stand bleibt", 4, st.events(c.get(0).id).size());
        int n = log.size(); Job.subs(st, true); assertEquals("ohne Anmeldung keine Anfragen", n, log.size());
        expired = false; TimeTree.login(app, "a@b.de", "richtig"); Job.subs(st, true); assertEquals(1, TimeTree.cals(st).size());
        TimeTree.logout(app, st); assertFalse(TimeTree.on(app)); assertTrue(TimeTree.cals(st).isEmpty());
    }
}
