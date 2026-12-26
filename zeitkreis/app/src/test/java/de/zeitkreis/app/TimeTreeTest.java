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
    /** Schreiben: der Server führt die Termine wirklich. */
    final Map<String, JSONObject> db = Collections.synchronizedMap(new LinkedHashMap<>()); volatile boolean store, lost, deny; volatile String csrf = "k+1"; final List<JSONObject> sent = Collections.synchronizedList(new ArrayList<>());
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
            String first = line(in), ck = "", set = "", tok = ""; int len = 0;
            for (String l; !(l = line(in)).isEmpty(); ) { String[] q = l.split(": *", 2); if (q[0].equalsIgnoreCase("Cookie")) ck = q[1]; if (q[0].equalsIgnoreCase("X-CSRF-Token")) tok = q[1]; if (q[0].equalsIgnoreCase("Content-Length")) len = Integer.parseInt(q[1]); }
            byte[] bb = new byte[len]; new DataInputStream(in).readFully(bb);
            String p = first.split(" ")[1], body = new String(bb, StandardCharsets.UTF_8), out; int code = 200;
            String verb = first.split(" ")[0];
            log.add(first.replace(" HTTP/1.1", ""));
            try {
                if (p.equals("/auth/email/signin")) {
                    JSONObject o = new JSONObject(body);
                    if (o.getString("password").equals("richtig") && o.getString("uid").equals("a@b.de") && o.getString("uuid").length() == 32) { set = "Set-Cookie: andere=1; path=/\r\nset-cookie: _session_id=s1; path=/; HttpOnly\r\n"; out = "{}"; }
                    else { code = 400; out = "{\"error\":{\"code\":-702}}"; }
                } else if (expired || !ck.equals("_session_id=s1")) { code = 400; out = "{\"error\":{\"code\":-493}}"; }
                else if (p.equals("/calendars")) out = "<html><head><meta name=\"csrf-param\" content=\"x\" /><meta name=\"csrf-token\" content=\"" + csrf.replace("+", "&#43;") + "\" /></head></html>";
                else if (!verb.equals("GET") && !tok.equals(csrf)) { code = 422; out = "{\"error\":{\"code\":-1}}"; }
                else if (p.equals("/user")) out = "{\"user\":{\"id\":77}}";
                else if (verb.equals("POST")) {
                    JSONObject o = new JSONObject(body); sent.add(new JSONObject(body)); String id = "n" + (db.size() + 1);
                    if (deny) { code = 422; out = "{\"error\":{\"code\":-400}}"; }
                    else { db.put(id, o.put("uuid", id).put("updated_at", 9)); if (lost) { lost = false; k.close(); return; } out = new JSONObject().put("event", o).toString(); }
                } else if (p.contains("/event/")) {
                    JSONObject o = db.get(p.substring(p.lastIndexOf('/') + 1));
                    if (o == null) { code = 400; out = "{\"error\":{\"code\":-403}}"; }
                    else if (verb.equals("DELETE")) { db.remove(o.getString("uuid")); out = ""; }
                    else { if (verb.equals("PUT")) { JSONObject n = new JSONObject(body); sent.add(new JSONObject(body)); for (Iterator<String> i = n.keys(); i.hasNext(); ) { String q = i.next(); o.put(q, n.get(q)); } } out = new JSONObject().put("event", o).toString(); }
                } else if (store && p.startsWith("/calendar/11/events/sync")) out = new JSONObject().put("events", new JSONArray(db.values())).put("chunk", false).put("since", 5).toString();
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
        S.put("ttWrite", false); // erster Teil: Senden ausgeschaltet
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
        { Ev mv = by(st.events(cal), "Training"); Copies.save(st, mv.copy(), mv, 0, "", Collections.singleton(st.writable().get(0).id)); } Job.subs(st, true); assertNull(by(st.events(cal), "Training")); assertEquals("", by(st.events(st.writable().get(0).id), "Training").orig); st.original(cal, null);

        for (String s : log) assertTrue("ausgeschaltet heißt nur lesen: " + s, s.startsWith("GET ") || s.equals("PUT /auth/email/signin"));
        expired = true; Job.subs(st, true);
        assertFalse(TimeTree.on(app)); assertEquals("alter Stand bleibt", 4, st.events(c.get(0).id).size());
        int n = log.size(); Job.subs(st, true); assertEquals("ohne Anmeldung keine Anfragen", n, log.size());
        expired = false; TimeTree.login(app, "a@b.de", "richtig"); Job.subs(st, true); assertEquals(1, TimeTree.cals(st).size());
        TimeTree.logout(app, st); assertFalse(TimeTree.on(app)); assertTrue(TimeTree.cals(st).isEmpty());
    }

    void push() { synchronized (TimeTree.LOCK) { TimeTree.push(app, st); } }
    static Set<String> keys(JSONObject o) { Set<String> s = new TreeSet<>(); for (Iterator<String> i = o.keys(); i.hasNext(); ) s.add(i.next()); return s; }
    JSONObject last() { return sent.get(sent.size() - 1); }
    JSONObject titled(String t) { for (JSONObject o : db.values()) if (o.optString("title").equals(t)) return o; return null; }

    /** Ein Eintrag im eigenen Kalender und in TimeTree: bleibt in beide Richtungen gleich und wird nie doppelt gesendet. */
    @Test public void several() throws Exception {
        db.put("e2", ev("e2", "Urlaub", u(2027, 2, 1), u(2027, 2, 3)).put("all_day", true).put("start_timezone", "UTC").put("end_timezone", "UTC"));
        store = true; TimeTree.login(app, "a@b.de", "richtig"); Job.subs(st, true);
        String cal = TimeTree.cals(st).get(0).id, own = st.writable().get(0).id; Set<String> both = new LinkedHashSet<>(Arrays.asList(own, cal));
        Ev e = new Ev(); e.title = "Konzert"; e.start = t(2027, 7, 1, 18, 0); e.end = t(2027, 7, 1, 20, 0); e.tz = "Europe/Berlin"; e.rem.add(30);
        Copies.save(st, e, null, 0, "", both); push(); assertEquals(2, db.size()); assertNotNull(titled("Konzert"));
        Job.subs(st, true); Job.subs(st, true); assertEquals(2, st.events(cal).size()); assertEquals(1, st.events(own).size()); assertEquals(by(st.events(own), "Konzert").grp, by(st.events(cal), "Konzert").grp);
        // hier geändert, in der eigenen Kopie
        Ev x = by(st.events(own), "Konzert").copy(); x.title = "Konzert im Park"; st.save(x); push(); assertNotNull(titled("Konzert im Park")); int n = sent.size(); Job.subs(st, true); push(); assertEquals(n, sent.size());
        // dort geändert
        titled("Konzert im Park").put("start_at", t(2027, 7, 1, 19, 0)).put("end_at", t(2027, 7, 1, 21, 0)); Job.subs(st, true);
        assertEquals(t(2027, 7, 1, 19, 0), by(st.events(own), "Konzert im Park").start); assertEquals("Erinnerung bleibt", Arrays.asList(30), by(st.events(own), "Konzert im Park").rem); push(); assertEquals("geht nicht als Echo zurück", n, sent.size());
        // Bestehenden TimeTree-Termin zusätzlich in den eigenen Kalender: in TimeTree ändert sich nichts
        Ev w = by(st.events(cal), "Urlaub"); Copies.save(st, w.copy(), w, 0, "", both); push(); assertEquals(n, sent.size()); assertEquals("", by(st.events(cal), "Urlaub").orig); assertNotNull(by(st.events(own), "Urlaub")); Job.subs(st, true); assertEquals(2, Copies.of(st, by(st.events(own), "Urlaub")).size());
        // Dort gelöscht: nur dort weg. Hier überall gelöscht: auch dort weg
        db.remove(titled("Konzert im Park").getString("uuid")); Job.subs(st, true); assertNull(by(st.events(cal), "Konzert im Park")); assertNotNull(by(st.events(own), "Konzert im Park"));
        w = by(st.events(own), "Urlaub"); Copies.delete(st, w.grp, w, 0); push(); assertNull(titled("Urlaub")); assertNull(by(st.events(own), "Urlaub"));
    }

    @Test public void writing() throws Exception {
        db.put("e1", ev("e1", "Zahnarzt", t(2027, 1, 5, 15, 0), t(2027, 1, 5, 16, 0)).put("label_id", 3).put("location", "Köln").put("attendees", new JSONArray().put(5)).put("attachment", new JSONObject().put("url", "https://alt.de").put("checklist", new JSONArray().put(new JSONObject().put("title", "Karte")))));
        db.put("e2", ev("e2", "Urlaub", u(2027, 2, 1), u(2027, 2, 3)).put("all_day", true).put("start_timezone", "UTC").put("end_timezone", "UTC"));
        db.put("e3", ev("e3", "Training", t(2027, 3, 22, 18, 0), t(2027, 3, 22, 19, 0)).put("recurrences", new JSONArray().put("RRULE:FREQ=WEEKLY;UNTIL=20270412").put("EXDATE:20270405T160000Z")));
        db.put("e4", ev("e4", "Woche", u(2027, 6, 1), u(2027, 6, 1)).put("all_day", true).put("start_timezone", "UTC").put("end_timezone", "UTC").put("recurrences", new JSONArray().put("RRULE:FREQ=WEEKLY;COUNT=3")));
        store = true;
        TimeTree.login(app, "a@b.de", "richtig"); Job.subs(st, true);
        String cal = TimeTree.cals(st).get(0).id; assertEquals(4, st.events(cal).size());

        // Nur der Titel geht hinaus; was jemand anderes inzwischen geändert hat, bleibt.
        Ev z = by(st.events(cal), "Zahnarzt").copy(); z.title = "Zahnarzt Dr. Weiß"; z.color = 0xFF00FF00; db.get("e1").put("location", "Bonn"); st.save(z); assertTrue(st.event(cal, z.id).push);
        push(); assertEquals(Collections.singleton("title"), keys(last())); assertEquals("Zahnarzt Dr. Weiß", db.get("e1").getString("title")); assertEquals("Bonn", db.get("e1").getString("location"));
        assertFalse(st.event(cal, z.id).push); assertTrue(TimeTree.held(st).isEmpty());
        Job.subs(st, true); z = by(st.events(cal), "Zahnarzt Dr. Weiß"); assertEquals("Bonn", z.loc); assertEquals("eigene Farbe bleibt", 0xFF00FF00, z.color);
        db.get("e1").put("title", "Zahnarzt neu"); Job.subs(st, true); z = by(st.events(cal), "Zahnarzt neu"); assertNotNull("danach folgt der Titel wieder TimeTree", z);
        int n = sent.size(); z = z.copy(); z.color = 0xFF0000FF; z.pin = true; st.save(z); push(); assertEquals("Farbe und Anpinnen bleiben hier", n, sent.size());

        // Ablauf des Schlüssels: einmal neu holen
        csrf = "k+2"; z = st.event(cal, z.id).copy(); z.url = "https://neu.de"; st.save(z); push();
        assertEquals("https://neu.de", db.get("e1").getJSONObject("attachment").getString("url")); assertEquals("Karte", db.get("e1").getJSONObject("attachment").getJSONArray("checklist").getJSONObject(0).getString("title")); assertEquals(5, db.get("e1").getJSONArray("attendees").getInt(0));

        // Ganztägig: letzter Tag zählt dort mit
        Ev w = by(st.events(cal), "Urlaub").copy(); w.start += 86400000L; w.end += 2 * 86400000L; st.save(w); push();
        assertEquals(u(2027, 2, 2), db.get("e2").getLong("start_at")); assertEquals(u(2027, 2, 5), db.get("e2").getLong("end_at")); assertEquals("UTC", db.get("e2").getString("start_timezone"));
        Job.subs(st, true); assertEquals(u(2027, 2, 6), by(st.events(cal), "Urlaub").end);

        // Serie: ein Termin fällt aus, Regel und alte Ausnahme bleiben
        Ev r = by(st.events(cal), "Training").copy(); r.ex.add(t(2027, 3, 29, 18, 0)); st.save(r); push();
        assertEquals("[\"RRULE:FREQ=WEEKLY;UNTIL=20270412\",\"EXDATE:20270405T160000Z\",\"EXDATE:20270329T160000Z\"]", db.get("e3").getJSONArray("recurrences").toString());
        Job.subs(st, true); assertEquals(Arrays.asList(t(2027, 3, 22, 18, 0), t(2027, 4, 12, 18, 0)), Recur.starts(by(st.events(cal), "Training"), 0, t(2028, 1, 1, 0, 0)));
        Ev y = by(st.events(cal), "Woche").copy(); y.ex.add(u(2027, 6, 8)); st.save(y); push(); Job.subs(st, true);
        assertEquals("ganztägige Serie", Arrays.asList(u(2027, 6, 1), u(2027, 6, 15)), Recur.starts(by(st.events(cal), "Woche"), 0, t(2028, 1, 1, 0, 0)));
        r = by(st.events(cal), "Training").copy(); r.rrule = Recur.endBefore(r.rrule, t(2027, 4, 12, 18, 0)); st.save(r); push(); Job.subs(st, true); assertEquals(1, Recur.starts(by(st.events(cal), "Training"), 0, t(2028, 1, 1, 0, 0)).size());

        // Neu, mit verlorener Antwort: nicht doppelt, Kennung hier bleibt gleich
        Ev own = new Ev(); own.cal = cal; own.title = "Grillen"; own.start = t(2027, 7, 1, 18, 0); own.end = t(2027, 7, 1, 20, 0); own.tz = "Europe/Berlin"; own.rem.add(30); own.url = "https://g.de"; st.save(own);
        lost = true; push(); assertTrue(st.event(cal, own.id).push); assertTrue(TimeTree.problem, TimeTree.problem.startsWith("Wartet")); assertEquals(77, last().getJSONArray("attendees").getInt(0)); assertEquals(1, last().getInt("label_id"));
        push(); assertEquals(5, db.size()); assertFalse(st.event(cal, own.id).push); assertEquals("", TimeTree.problem);
        Job.subs(st, true); assertEquals(5, st.events(cal).size()); assertNotNull(st.event(cal, own.id));
        own = own.copy(); own.title = "Grillen im Park"; st.save(own); push(); assertEquals("alte Ansicht legt nichts doppelt an", 5, db.size()); assertNotNull(titled("Grillen im Park"));

        // Löschen, auch aus einer alten Ansicht heraus
        own.orig = "-"; st.delete(own); push(); assertNull(titled("Grillen im Park")); Job.subs(st, true); assertEquals(4, st.events(cal).size());
        // Dort gelöscht: verschwindet auch hier
        db.remove("e1"); Job.subs(st, true); assertEquals(3, st.events(cal).size());

        // Abgelehnt: bleibt hier, hält andere nicht auf, wird nicht endlos versucht
        deny = true; Ev no = new Ev(); no.cal = cal; no.title = "Nein"; no.start = no.end = t(2027, 8, 1, 9, 0); st.save(no); w = by(st.events(cal), "Urlaub").copy(); w.note = "Koffer"; st.save(w); push();
        assertEquals("Koffer", db.get("e2").getString("note")); assertFalse(st.event(cal, no.id).push); assertEquals(1, TimeTree.held(st).size()); n = sent.size(); push(); assertEquals(n, sent.size());
        deny = false; st.setPush(st.event(cal, no.id), true); push(); assertNotNull(titled("Nein"));

        // Stand aus 1.5: nur hier Geändertes geht nicht ungefragt hinaus, danach auch ohne gemerkte Kennung
        S.put("ttWrite", false); w = by(st.events(cal), "Urlaub").copy(); w.title = "Urlaub heimlich"; st.save(w); S.put("ttWrite", true);
        Ev old = st.event(cal, w.id).copy(); old.ref = ""; old.orig = new JSONObject(old.orig.isEmpty() ? "{}" : old.orig).toString(); st.touch(old);
        push(); assertNotNull(titled("Urlaub")); assertEquals(1, TimeTree.held(st).size());
        st.setPush(TimeTree.held(st).get(0), true); push(); assertNotNull(titled("Urlaub heimlich")); assertTrue(TimeTree.held(st).isEmpty());

        // Eine Sicherung sendet nichts von selbst
        w = st.event(cal, w.id).copy(); w.note = "x"; st.save(w); String b = st.backup(); st.original(cal, w.id); st.removeCal(cal); st.restore(b); assertTrue(TimeTree.waiting(st).isEmpty()); assertEquals(1, TimeTree.held(st).size());
        for (String s : log) assertFalse(s, s.contains("/13/event/"));
    }
}
