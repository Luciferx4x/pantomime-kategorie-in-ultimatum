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
 * Holt die eigenen TimeTree-Kalender. Inoffiziell: benutzt die Schnittstelle der TimeTree-Webseite, nur lesend.
 * Das Passwort geht einmal an TimeTree und wird nicht gespeichert, nur die Sitzung (vom Backup ausgenommen).
 */
final class TimeTree {
    static final String URL = "timetree:";
    static String base = "https://timetreeapp.com/api/v1";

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
    }
    /** Meldet ab. Die geholten Kalender verschwinden, in TimeTree ändert sich nichts. */
    static void logout(Context c, Store st) {
        prefs(c).edit().remove("timetree").commit();
        S.p.edit().remove("tmp_ttSeen").apply();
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
        e.title = text(o, "title"); e.note = text(o, "note"); e.loc = text(o, "location"); e.url = text(o, "url"); e.upd = Math.max(1, o.optLong("updated_at"));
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

    private static boolean gone(JSONObject o) { return !o.isNull("deactivated_at") || !o.isNull("deleted_at"); }
    private static String text(JSONObject o, String k) { return o.isNull(k) ? "" : o.optString(k); }
    private static ZoneId zone(String s) { try { return ZoneId.of(s); } catch (DateTimeException e) { return s.isEmpty() ? ZoneOffset.UTC : ZoneId.systemDefault(); } }
    private static int color(Object c) {
        if (c instanceof Number) return ((Number) c).intValue() | 0xFF000000;
        String s = String.valueOf(c);
        return s.matches("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?") ? Integer.parseInt(s.substring(1, 7), 16) | 0xFF000000 : 0;
    }

    private static synchronized String call(Context x, String method, String path, String body) throws IOException {
        String cookie = session(x);
        if (body == null && cookie.isEmpty()) throw new LoggedOut();
        if (body == null && System.currentTimeMillis() < S.p.getLong("tmp_ttPause", 0)) throw new IOException("TimeTree bremst gerade, später noch einmal");
        HttpURLConnection c = (HttpURLConnection) new java.net.URL(base + path).openConnection();
        try {
            c.setRequestMethod(method); c.setConnectTimeout(12000); c.setReadTimeout(30000); c.setInstanceFollowRedirects(false);
            c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("X-Timetreea", "web/2.1.0/en"); c.setRequestProperty("User-Agent", "Zeitkreis-Android/" + BuildConfig.VERSION_NAME);
            if (body == null) c.setRequestProperty("Cookie", "_session_id=" + cookie);
            else { c.setDoOutput(true); try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); } }
            int s = c.getResponseCode();
            if (s != 200) {
                int code = 0;
                try (InputStream i = c.getErrorStream()) { if (i != null) code = new JSONObject(new String(Net.all(i, 1 << 20), StandardCharsets.UTF_8)).getJSONObject("error").optInt("code"); } catch (JSONException ignored) { }
                if (s == 429 || code == -495) { S.p.edit().putLong("tmp_ttPause", System.currentTimeMillis() + 3600000L).apply(); throw new IOException("TimeTree bremst gerade, bitte in einer Stunde noch einmal"); }
                if (body != null) throw new IOException(code == -702 ? "E-Mail oder Passwort stimmt nicht" : "Anmeldung abgelehnt (Fehler " + s + (code == 0 ? "" : ", " + code) + ")");
                if (s == 401 || code == -493) {
                    // Nur löschen, wenn inzwischen nicht neu angemeldet wurde.
                    if (session(x).equals(cookie)) { prefs(x).edit().remove("timetree").commit(); if (App.visible == 0) Rem.notify(x, 8, Rem.CH_SHARED, "TimeTree-Anmeldung abgelaufen", "Unter „Mehr“, „Andere Kalender-Apps“ neu anmelden.", null, 0); }
                    throw new LoggedOut();
                }
                throw new IOException("TimeTree antwortet mit Fehler " + s);
            }
            for (Map.Entry<String, List<String>> h : c.getHeaderFields().entrySet()) if ("Set-Cookie".equalsIgnoreCase(h.getKey())) for (String v : h.getValue()) if (v.startsWith("_session_id=")) {
                String n = v.substring(12).split(";", 2)[0];
                if (!n.isEmpty() && (body != null || session(x).equals(cookie))) { prefs(x).edit().putString("timetree", n).commit(); cookie = n; }
            }
            try (InputStream i = c.getInputStream()) { return new String(Net.all(i, 30 << 20), StandardCharsets.UTF_8); }
        } finally { c.disconnect(); }
    }
}
