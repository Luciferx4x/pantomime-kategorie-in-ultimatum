package de.zeitkreis.app;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.json.*;

/**
 * Holt die eigenen TimeTree-Kalender und sendet Änderungen zurück. Inoffiziell: benutzt die Schnittstelle der TimeTree-Webseite.
 * Das Passwort geht einmal an TimeTree und wird nicht gespeichert, nur die Sitzung (vom Backup ausgenommen).
 */
final class TimeTree {
    static final String URL = "timetree:";
    static String base = "https://timetreeapp.com/api/v1";

    /** Senden und Holen nie gleichzeitig, sonst überschreibt ein alter Stand die gerade gesendete Änderung. */
    static final Object LOCK = new Object();
    /** TimeTree hat die Anfrage selbst abgelehnt; ein neuer Versuch hilft nicht. */
    static final class Rejected extends IOException { final int code; Rejected(int s, int c) { super("TimeTree antwortet mit Fehler " + s + (c == 0 ? "" : ", " + c)); code = c; } }
    static final class LoggedOut extends IOException { LoggedOut() { super("Bitte neu bei TimeTree anmelden"); } }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("geraet", 0); }
    static boolean on(Context c) { return !session(c).isEmpty(); }
    private static String session(Context c) { return prefs(c).getString("timetree", ""); }
    static boolean is(Cal c) { return c.url.startsWith(URL); }
    static List<Cal> cals(Store st) { List<Cal> l = new ArrayList<>(); for (Cal c : st.cals()) if (is(c)) l.add(c); return l; }

    static void login(Context c, String mail, String password) throws IOException, JSONException {
        String body = new JSONObject().put("uid", mail.trim()).put("password", password).put("uuid", UUID.randomUUID().toString().replace("-", "")).toString();
        prefs(c).edit().remove("timetree").commit();
        call(c, "PUT", "/auth/email/signin", body);
        if (!on(c)) throw new IOException("TimeTree hat keine Sitzung geöffnet");
        S.p.edit().remove("tmp_ttPause").apply();
        token = "";
    }
    /** Meldet ab. Die geholten Kalender verschwinden, in TimeTree ändert sich nichts. */
    static void logout(Context c, Store st) {
        prefs(c).edit().remove("timetree").commit();
        token = "";
        S.p.edit().remove("tmp_ttSeen").remove("tmp_ttTry").apply();
        for (Cal x : cals(st)) st.removeCal(x.id);
    }

    /** Legt neue TimeTree-Kalender an. Was hier einmal gelöscht wurde, kommt nicht von selbst zurück. */
    static int discover(Context c, Store st) throws IOException, JSONException {
        JSONArray a = new JSONObject(call(c, "GET", "/calendars?since=0", null)).getJSONArray("calendars");
        Set<String> seen = S.set("tmp_ttSeen");
        int n = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            String u = URL + o.get("id");
            if (gone(o) || o.optBoolean("public")) continue;
            n++;
            Cal old = null;
            for (Cal x : cals(st)) if (x.url.equals(u)) old = x;
            String name = text(o, "name").isEmpty() ? "TimeTree" : text(o, "name");
            if (old == null && !seen.contains(u)) {
                Cal x = new Cal();
                x.url = u; x.name = name; x.emoji = "🌳"; x.color = Ui.PALETTE[(n + 1) % Ui.PALETTE.length]; x.upd = System.currentTimeMillis();
                x.notify = false; // TimeTree erinnert selbst
                st.putCal(x, false);
            }
            if (!seen.contains(u)) S.toggle("tmp_ttSeen", u);
        }
        return n;
    }

    /** Alle Termine eines Kalenders. Ein Fehler bricht ab, dann bleibt der alte Stand stehen. */
    static List<Ev> events(Context c, Cal cal) throws IOException, JSONException {
        String id = cal.url.substring(URL.length());
        if (!id.matches("\\d+")) throw new IOException("Unbekannter TimeTree-Kalender");
        Map<String, Integer> colors = new HashMap<>();
        try {
            JSONArray l = new JSONObject(call(c, "GET", "/calendar/" + id + "/labels", null)).getJSONArray("calendar_labels");
            for (int i = 0; i < l.length(); i++) colors.put(l.getJSONObject(i).optString("id"), color(l.getJSONObject(i).opt("color")));
        } catch (LoggedOut e) { throw e; } catch (IOException | JSONException ignored) { } // Farben sind Beiwerk
        Map<String, Ev> out = new LinkedHashMap<>();
        String since = null;
        for (int page = 0; page < 500; page++) {
            JSONObject o = new JSONObject(call(c, "GET", "/calendar/" + id + "/events/sync" + (since == null ? "" : "?since=" + since), null));
            JSONArray a = o.getJSONArray("events");
            for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.getJSONObject(i);
                Ev e = null;
                try { e = event(x, colors); } catch (RuntimeException | JSONException bad) { android.util.Log.w("Zeitkreis", "TimeTree-Termin nicht lesbar"); }
                if (e != null) out.put(x.optString("uuid"), e); else out.remove(x.optString("uuid"));
            }
            String next = o.optString("since");
            if (!o.optBoolean("chunk")) return new ArrayList<>(out.values());
            if (!next.matches("\\d+") || next.equals(since)) throw new IOException("TimeTree antwortet unerwartet");
            since = next;
        }
        throw new IOException("Zu viele Termine");
    }

    /** null = kein Termin (gelöscht, Notiz oder Geburtstag eines Mitglieds). */
    static Ev event(JSONObject o, Map<String, Integer> colors) throws JSONException {
        if (gone(o) || o.optInt("category", 1) == 2 || o.optInt("type") == 1) return null;
        boolean day = o.optBoolean("all_day");
        ZoneId a = zone(text(o, "start_timezone")), b = text(o, "end_timezone").isEmpty() ? a : zone(text(o, "end_timezone"));
        long from = o.getLong("start_at"), to = o.isNull("end_at") ? from : o.getLong("end_at");
        String s, t;
        if (day) {
            LocalDate d = Instant.ofEpochMilli(from).atZone(a).toLocalDate(), f = Instant.ofEpochMilli(to).atZone(b).toLocalDate();
            s = "DTSTART;VALUE=DATE:" + d.format(DateTimeFormatter.BASIC_ISO_DATE);
            t = "DTEND;VALUE=DATE:" + (f.isBefore(d) ? d : f).plusDays(1).format(DateTimeFormatter.BASIC_ISO_DATE); // in TimeTree zählt der letzte Tag mit
        } else {
            DateTimeFormatter f = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss", Locale.ROOT);
            s = "DTSTART;TZID=" + a.getId() + ":" + Instant.ofEpochMilli(from).atZone(a).format(f);
            t = "DTEND;TZID=" + a.getId() + ":" + Instant.ofEpochMilli(Math.max(from, to)).atZone(a).format(f);
        }
        StringBuilder x = new StringBuilder("BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nUID:timetree-").append(o.getString("uuid").replaceAll("[\\r\\n]", "")).append("\r\n").append(s).append("\r\n").append(t).append("\r\n");
        JSONArray r = o.optJSONArray("recurrences");
        if (r != null) for (int i = 0; i < r.length(); i++) {
            String l = r.getString(i).trim();
            if (l.regionMatches(true, 0, "RRULE", 0, 5) && !day) {
                // UNTIL nur als Datum meint bei Terminen mit Uhrzeit den ganzen Tag.
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)UNTIL=(\\d{8})(?![\\dT])").matcher(l);
                if (m.find()) l = m.replaceFirst("UNTIL=" + LocalDate.parse(m.group(1), DateTimeFormatter.BASIC_ISO_DATE).atTime(23, 59, 59).atZone(a).withZoneSameInstant(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'", Locale.ROOT)));
            }
            if (l.matches("(?is)(RRULE|EXDATE)[;:][^\\r\\n]+")) x.append(l).append("\r\n");
        }
        List<Ev> l = Ics.parse(x.append("END:VEVENT\r\nEND:VCALENDAR\r\n").toString());
        if (l.isEmpty()) throw new JSONException("nicht lesbar");
        Ev e = l.get(0);
        e.title = text(o, "title"); e.note = text(o, "note"); e.loc = text(o, "location"); e.ref = o.getString("uuid"); e.url = text(o, "url"); JSONObject att = o.optJSONObject("attachment"); if (e.url.isEmpty() && att != null) e.url = text(att, "url"); e.upd = Math.max(1, o.optLong("updated_at"));
        JSONArray m = o.optJSONArray("alerts");
        if (m != null) for (int i = 0; i < m.length(); i++) if (m.optInt(i, -1) >= 0) e.rem.add(m.optInt(i));
        String label = text(o, "label_id");
        if (label.isEmpty()) {
            JSONObject q = o.optJSONObject("relationships");
            if (q != null) q = q.optJSONObject("label");
            if (q != null) q = q.optJSONObject("data");
            if (q != null) label = q.optString("id").replaceFirst("^.*,", "");
        }
        Integer col = colors.get(label);
        if (col != null) e.color = col;
        return e;
    }

    // ---- Änderungen an TimeTree senden (Ablauf nach TimeTree-MCP und timetree-mcp, beide MIT) ----
    static boolean writes(Context c, Cal k) { return k != null && is(k) && S.on("ttWrite", true); }
    private static final String[] WHEN = {"s", "e", "a", "tz"}, SENT = {"t", "l", "n", "w", "s", "e", "a", "tz", "r", "ex", "rm", "d"};
    private static boolean changed(JSONObject a, JSONObject b, String... keys) { for (String k : keys) if (!Ev.same(a, b, k)) return true; return false; }
    /** Gibt es etwas, das TimeTree kennt? Bilder, eigene Farbe und Anpinnen bleiben immer nur hier. */
    static boolean differs(Ev e) {
        if (e.orig.isEmpty() || e.memo) return false;
        try { return e.orig.equals("-") || changed(e.json(), new JSONObject(e.orig), SENT); } catch (JSONException x) { return false; }
    }
    /** Was TimeTree nach dem Senden weiß: der gesendete Stand, bei rein Lokalem der alte. */
    static String known(Ev sent, String ref) {
        try {
            JSONObject o = sent.json(), b = sent.orig.equals("-") ? new JSONObject() : new JSONObject(sent.orig);
            for (String k : new String[]{"p", "c", "pi", "m", "x"}) { o.remove(k); if (b.has(k)) o.put(k, b.get(k)); }
            o.remove("o"); o.remove("pu"); o.put("rf", ref);
            return o.toString();
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }
    private static final java.util.concurrent.ScheduledExecutorService ex = java.util.concurrent.Executors.newSingleThreadScheduledExecutor();
    private static java.util.concurrent.ScheduledFuture<?> soon;
    /** Kommt vom Bildschirm, darf also nicht auf das Netz warten: eigene Sperre. */
    static void pushSoon(Context c) { synchronized (ex) {
        Context a = c.getApplicationContext();
        if (soon != null) soon.cancel(false);
        soon = ex.schedule(() -> { synchronized (LOCK) { push(a, Store.get(a)); } }, 1200, java.util.concurrent.TimeUnit.MILLISECONDS);
    } }
    static List<Ev> waiting(Store st) { List<Ev> l = new ArrayList<>(); for (Cal c : cals(st)) for (Ev e : st.events(c.id)) if (e.push) l.add(e); return l; }
    /** Änderungen aus Version 1.5 oder aus der Zeit mit ausgeschaltetem Senden. */
    static List<Ev> held(Store st) { List<Ev> l = new ArrayList<>(); for (Cal c : cals(st)) for (Ev e : st.events(c.id)) if (!e.push && differs(e)) l.add(e); return l; }
    static volatile String problem = "";

    /** Sendet alles Vorgemerkte. Bei Netzfehlern bleibt es vorgemerkt. Nur mit LOCK aufrufen. */
    static void push(Context c, Store st) {
        if (!on(c) || !S.on("ttWrite", true)) return;
        String last = "";
        for (Ev e : waiting(st)) {
            Cal k = st.cal(e.cal);
            if (k == null) continue;
            try { send(c, st, k, e); }
            catch (Rejected x) {
                st.setPush(e, false);
                String t = "TimeTree hat die Änderung an „" + (e.del ? "einem gelöschten Termin" : e.title) + "“ nicht angenommen. Sie gilt nur in Zeitkreis.";
                last = t + " (" + x.getMessage() + ")";
                if (App.visible > 0) toast(c, t); else Rem.notify(c, 9, Rem.CH_SHARED, "Nicht in TimeTree übernommen", t, null, 0);
            } catch (IOException | JSONException x) {
                last = "Wartet noch: " + (x instanceof UnknownHostException ? "keine Verbindung" : x.getMessage());
                if (!(x instanceof JSONException) && !String.valueOf(x.getMessage()).startsWith("TimeTree antwortet")) break; // Netz, Bremse oder Anmeldung: der Rest ginge auch nicht
            }
        }
        problem = last;
    }
    private static void toast(Context c, String t) { new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> android.widget.Toast.makeText(c, t, android.widget.Toast.LENGTH_LONG).show()); }

    private static void send(Context c, Store st, Cal k, Ev e) throws IOException, JSONException {
        String id = k.url.substring(URL.length());
        if (!id.matches("\\d+")) throw new Rejected(0, 0);
        if (e.orig.equals("-")) { create(c, st, k, id, e); return; }
        String ref = e.ref;
        if (ref.isEmpty()) for (Ev x : events(c, k)) if (x.id.equals(e.id)) ref = x.ref; // vor Version 1.6 geholt
        if (ref.isEmpty()) { if (e.del) { st.pushed(e, ref); return; } throw new Rejected(404, GONE); }
        if (!ref.matches("[A-Za-z0-9_-]{1,160}")) throw new Rejected(0, 0);
        String path = "/calendar/" + id + "/event/" + ref;
        if (e.del) { try { call(c, "DELETE", path, null); } catch (Rejected x) { if (x.code != GONE) throw x; } st.pushed(e, ref); return; }
        JSONObject a = e.json(), b = new JSONObject(e.orig), o = new JSONObject();
        if (changed(a, b, "t")) o.put("title", e.title);
        if (changed(a, b, "l")) o.put("location", e.loc);
        if (changed(a, b, "n")) o.put("note", e.note);
        if (changed(a, b, WHEN)) when(o, e);
        if (changed(a, b, "rm")) o.put("alerts", new JSONArray(e.rem));
        boolean rule = changed(a, b, "r"), out = changed(a, b, "ex"), url = changed(a, b, "w");
        if (rule || out || url) {
            // Nur ganz ersetzbar: den aktuellen Stand holen und Unbekanntes darin erhalten.
            JSONObject now = new JSONObject(call(c, "GET", path, null)).getJSONObject("event");
            if (rule || out) o.put("recurrences", recurrences(now.optJSONArray("recurrences"), e, Ev.of(b, ""), rule));
            if (url) { JSONObject t = now.optJSONObject("attachment"), n = new JSONObject(); if (t != null) for (String x : new String[]{"checklist", "virtual_user_attendees"}) if (t.optJSONArray(x) != null && t.optJSONArray(x).length() > 0) n.put(x, t.get(x)); o.put("attachment", n.put("url", e.url.isEmpty() ? JSONObject.NULL : e.url)); }
        }
        if (o.length() == 1 && o.has("recurrences") && !rule) o.put("silent", true);
        if (o.length() > 0) call(c, "PUT", path, o.toString());
        st.pushed(e, ref);
    }
    private static void when(JSONObject o, Ev e) throws JSONException {
        String z = e.allDay ? "UTC" : e.zone().getId();
        o.put("all_day", e.allDay).put("start_at", e.start).put("end_at", e.allDay ? Math.max(e.start, e.end - 86400000L) : e.end).put("start_timezone", z).put("end_timezone", z);
    }
    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'", Locale.ROOT).withZone(ZoneOffset.UTC);
    static JSONArray recurrences(JSONArray now, Ev e, Ev before, boolean rule) {
        List<String> l = new ArrayList<>();
        if (e.rrule.isEmpty()) return new JSONArray();
        TreeSet<Long> add = new TreeSet<>(e.ex); add.removeAll(before.ex);
        boolean fresh = !e.ex.containsAll(before.ex); // Serie verschoben: alte Ausnahmen gelten nicht mehr
        if (fresh) add = e.ex;
        if (now != null) for (int i = 0; i < now.length(); i++) { String x = now.optString(i), u = x.toUpperCase(Locale.ROOT); if (!(u.startsWith("RRULE") && rule || u.startsWith("EXDATE") && fresh)) l.add(x); }
        boolean has = false; for (String x : l) has |= x.toUpperCase(Locale.ROOT).startsWith("RRULE");
        if (!has) l.add(0, "RRULE:" + e.rrule);
        if (!add.isEmpty()) { StringBuilder s = new StringBuilder("EXDATE:"); for (long t : add) s.append(s.length() > 7 ? "," : "").append(UTC.format(Instant.ofEpochMilli(t))); l.add(s.toString()); }
        return new JSONArray(l);
    }
    private static void create(Context c, Store st, Cal k, String id, Ev e) throws IOException, JSONException {
        String uuid = "", mark = e.id;
        if (S.set("tmp_ttTry").contains(mark)) {
            // Beim letzten Mal kam keine klare Antwort: nachsehen, ob der Termin schon dort ist, statt ihn doppelt anzulegen.
            Set<String> have = new HashSet<>(); for (Ev x : st.events(k.id)) { have.add(x.ref); have.add(x.id); }
            for (Ev x : events(c, k)) if (x.title.equals(e.title) && x.start == e.start && x.end == e.end && x.allDay == e.allDay && !have.contains(x.ref) && !have.contains(x.id)) uuid = x.ref;
        } else S.toggle("tmp_ttTry", mark);
        if (uuid.isEmpty()) {
            JSONArray who = new JSONArray();
            try { JSONObject u = new JSONObject(call(c, "GET", "/user", null)).optJSONObject("user"); if (u != null && u.optLong("id") > 0) who.put(u.getLong("id")); } catch (Rejected | JSONException ignored) { }
            JSONObject o = new JSONObject().put("title", e.title).put("category", 1).put("label_id", 1).put("note", e.note).put("location", e.loc).put("attendees", who).put("alerts", new JSONArray(e.rem)).put("file_uuids", new JSONArray()).put("recurrences", recurrences(null, e, new Ev(), true));
            when(o, e);
            if (!e.url.isEmpty()) o.put("attachment", new JSONObject().put("url", e.url));
            try { uuid = new JSONObject(call(c, "POST", "/calendar/" + id + "/event", o.toString())).getJSONObject("event").getString("uuid"); }
            catch (Rejected x) { if (S.set("tmp_ttTry").contains(mark)) S.toggle("tmp_ttTry", mark); throw x; }
        }
        if (S.set("tmp_ttTry").contains(mark)) S.toggle("tmp_ttTry", mark);
        if (!st.pushed(e, uuid)) call(c, "DELETE", "/calendar/" + id + "/event/" + uuid, null); // inzwischen hier gelöscht
    }

    /** Schreiben verlangt einen Schlüssel, der in der TimeTree-Webseite steht. */
    private static volatile String token = "";
    private static String token(Context x) throws IOException {
        String cookie = session(x), root = base.replaceFirst("/api/v1$", "");
        java.net.URL u = new java.net.URL(root + "/calendars");
        for (int hop = 0; hop < 5; hop++) {
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            try {
                c.setConnectTimeout(12000); c.setReadTimeout(30000); c.setInstanceFollowRedirects(false);
                c.setRequestProperty("Cookie", "_session_id=" + cookie); c.setRequestProperty("User-Agent", "Zeitkreis-Android/" + BuildConfig.VERSION_NAME);
                int s = c.getResponseCode();
                cookie = keep(x, c, cookie, false);
                if (s >= 300 && s < 400 && c.getHeaderField("Location") != null) {
                    java.net.URL n = new java.net.URL(u, c.getHeaderField("Location"));
                    if (!n.getHost().equals(u.getHost()) || !n.getProtocol().equals(u.getProtocol())) throw new IOException("TimeTree leitet woandershin"); // Sitzung nie an andere Server geben
                    u = n; continue;
                }
                if (s != 200) throw new IOException("TimeTree antwortet mit Fehler " + s);
                String h; try (InputStream i = c.getInputStream()) { h = new String(Net.all(i, 8 << 20), StandardCharsets.UTF_8); }
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)<meta[^>]*name=\"csrf-token\"[^>]*content=\"([^\"\\s]+)\"").matcher(h);
                if (!m.find()) throw new IOException("TimeTree hat die Seite geändert, Senden geht gerade nicht");
                return token = m.group(1).replace("&amp;", "&").replace("&#43;", "+").replace("&#x2B;", "+");
            } finally { c.disconnect(); }
        }
        throw new IOException("TimeTree leitet im Kreis");
    }
    private static String keep(Context x, HttpURLConnection c, String cookie, boolean login) {
        for (Map.Entry<String, List<String>> h : c.getHeaderFields().entrySet()) if ("Set-Cookie".equalsIgnoreCase(h.getKey())) for (String v : h.getValue()) if (v.startsWith("_session_id=")) {
            String n = v.substring(12).split(";", 2)[0];
            if (!n.isEmpty() && (login || session(x).equals(cookie))) { prefs(x).edit().putString("timetree", n).commit(); cookie = n; }
        }
        return cookie;
    }
    private static final int GONE = -403, BAD_TOKEN = -1;

    private static boolean gone(JSONObject o) { return !o.isNull("deactivated_at") || !o.isNull("deleted_at"); }
    private static String text(JSONObject o, String k) { return o.isNull(k) ? "" : o.optString(k); }
    private static ZoneId zone(String s) { try { return ZoneId.of(s); } catch (DateTimeException e) { return s.isEmpty() ? ZoneOffset.UTC : ZoneId.systemDefault(); } }
    private static int color(Object c) {
        if (c instanceof Number) return ((Number) c).intValue() | 0xFF000000;
        String s = String.valueOf(c);
        return s.matches("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?") ? Integer.parseInt(s.substring(1, 7), 16) | 0xFF000000 : 0;
    }

    private static synchronized String call(Context x, String method, String path, String body) throws IOException {
        boolean login = path.equals("/auth/email/signin"), write = !login && !method.equals("GET");
        for (int round = 0; ; round++) {
            String cookie = session(x);
            if (!login && cookie.isEmpty()) throw new LoggedOut();
            if (!login && System.currentTimeMillis() < S.p.getLong("tmp_ttPause", 0)) throw new IOException("TimeTree bremst gerade, später noch einmal");
            String key = !write ? "" : token.isEmpty() ? token(x) : token;
            if (write) cookie = session(x);
            HttpURLConnection c = (HttpURLConnection) new java.net.URL(base + path).openConnection();
            try {
                c.setRequestMethod(method); c.setConnectTimeout(12000); c.setReadTimeout(30000); c.setInstanceFollowRedirects(false);
                c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("X-Timetreea", "web/2.1.0/en"); c.setRequestProperty("User-Agent", "Zeitkreis-Android/" + BuildConfig.VERSION_NAME);
                if (!login) c.setRequestProperty("Cookie", "_session_id=" + cookie);
                if (write) c.setRequestProperty("X-CSRF-Token", key);
                if (body != null) { byte[] b = body.getBytes(StandardCharsets.UTF_8); c.setDoOutput(true); c.setFixedLengthStreamingMode(b.length); try (OutputStream o = c.getOutputStream()) { o.write(b); } } // feste Länge: Android wiederholt dann nichts heimlich
                int s = c.getResponseCode();
                if (s < 200 || s > 299) {
                    int code = 0;
                    try (InputStream i = c.getErrorStream()) { if (i != null) code = new JSONObject(new String(Net.all(i, 1 << 20), StandardCharsets.UTF_8)).getJSONObject("error").optInt("code"); } catch (JSONException ignored) { }
                    if (s == 429 || code == -495) { S.p.edit().putLong("tmp_ttPause", System.currentTimeMillis() + 3600000L).apply(); throw new IOException("TimeTree bremst gerade, bitte in einer Stunde noch einmal"); }
                    if (login) throw new IOException(code == -702 ? "E-Mail oder Passwort stimmt nicht" : "Anmeldung abgelehnt (Fehler " + s + (code == 0 ? "" : ", " + code) + ")");
                    if (s == 401 || code == -493) {
                        // Nur löschen, wenn inzwischen nicht neu angemeldet wurde.
                        if (session(x).equals(cookie)) { prefs(x).edit().remove("timetree").commit(); token = ""; if (App.visible == 0) Rem.notify(x, 8, Rem.CH_SHARED, "TimeTree-Anmeldung abgelaufen", "Unter „Mehr“, „Andere Kalender-Apps“ neu anmelden.", null, 0); }
                        throw new LoggedOut();
                    }
                    if (write && (s == 403 || code == BAD_TOKEN)) { token = ""; if (round == 0) continue; throw new IOException("TimeTree nimmt gerade keine Änderungen an"); }
                    if (s >= 400 && s < 500 && s != 408) throw new Rejected(s, code);
                    throw new IOException("TimeTree antwortet mit Fehler " + s);
                }
                keep(x, c, cookie, login);
                try (InputStream i = c.getInputStream()) { return new String(Net.all(i, 30 << 20), StandardCharsets.UTF_8); }
            } finally { c.disconnect(); }
        }
    }
}
