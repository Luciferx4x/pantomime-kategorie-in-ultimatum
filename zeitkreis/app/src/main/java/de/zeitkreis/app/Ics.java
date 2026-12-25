package de.zeitkreis.app;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.*;

/** iCalendar lesen und schreiben (Google, Apple, Outlook, Samsung, Thunderbird, Nextcloud ...). */
final class Ics {
    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("yyyyMMdd"), T = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");

    static List<Ev> parse(String text) {
        List<Ev> out = new ArrayList<>();
        Ev e = null;
        boolean alarm = false, hasEnd = false, cancelled = false;
        Duration dur = null;
        Map<String, List<Long>> overrides = new HashMap<>();
        Map<String, Ev> masters = new HashMap<>();
        String uid = "";
        long rid = 0;
        for (String l : text.replace("\r\n", "\n").replace('\r', '\n').replaceAll("\n[ \t]", "").split("\n")) {
            int c = colon(l);
            if (c < 0) continue;
            String head = l.substring(0, c), v = l.substring(c + 1).trim();
            String[] hp = head.split(";");
            String k = hp[0].toUpperCase(Locale.ROOT);
            String tz = null;
            boolean date = false;
            for (int i = 1; i < hp.length; i++) {
                String h = hp[i].toUpperCase(Locale.ROOT);
                if (h.startsWith("TZID=")) tz = hp[i].substring(5).replace("\"", "");
                if (h.equals("VALUE=DATE")) date = true;
            }
            if (k.equals("BEGIN") && v.equalsIgnoreCase("VEVENT")) { e = new Ev(); alarm = hasEnd = cancelled = false; dur = null; uid = ""; rid = 0; continue; }
            if (e == null) continue;
            if (k.equals("BEGIN")) { alarm = true; continue; }
            if (k.equals("END") && !v.equalsIgnoreCase("VEVENT")) { alarm = false; continue; }
            try {
                if (alarm) {
                    if (k.equals("TRIGGER") && v.startsWith("-P")) e.rem.add((int) duration(v.substring(1)).toMinutes());
                    else if (k.equals("TRIGGER") && (v.equals("PT0S") || v.equals("PT0M") || v.equals("P0D"))) e.rem.add(0);
                    continue;
                }
                switch (k) {
                    case "UID": uid = v; break;
                    case "SUMMARY": e.title = un(v); break;
                    case "LOCATION": e.loc = un(v); break;
                    case "DESCRIPTION": e.note = un(v); break;
                    case "URL": e.url = v; break;
                    case "STATUS": cancelled = v.equalsIgnoreCase("CANCELLED"); break;
                    case "RRULE": e.rrule = v; break;
                    case "DTSTART": {
                        e.allDay = date || v.length() == 8;
                        ZoneId z = zone(tz, v);
                        if (!e.allDay) e.tz = z.getId();
                        e.start = time(v, z); break;
                    }
                    case "DTEND": e.end = time(v, zone(tz, v)); hasEnd = true; break;
                    case "DURATION": dur = duration(v); break;
                    case "EXDATE": for (String x : v.split(",")) e.ex.add(time(x, zone(tz, x))); break;
                    case "RECURRENCE-ID": rid = time(v, zone(tz, v)); break;
                    case "END":
                        if (!hasEnd) e.end = dur != null ? e.start + dur.toMillis() : e.allDay ? e.start + 86400000L : e.start;
                        if (e.end < e.start) e.end = e.start;
                        e.id = UUID.nameUUIDFromBytes((uid.isEmpty() ? e.title + e.start : uid + (rid == 0 ? "" : "#" + rid)).getBytes(StandardCharsets.UTF_8)).toString();
                        if (rid != 0) overrides.computeIfAbsent(uid, x -> new ArrayList<>()).add(rid);
                        else masters.put(uid, e);
                        if (!cancelled && e.start != 0) out.add(e);
                        e = null; break;
                    default: break;
                }
            } catch (RuntimeException x) { /* einzelne kaputte Zeile überspringen */ }
        }
        for (Map.Entry<String, List<Long>> o : overrides.entrySet()) { Ev m = masters.get(o.getKey()); if (m != null) m.ex.addAll(o.getValue()); }
        return out;
    }

    private static int colon(String l) {
        boolean q = false;
        for (int i = 0; i < l.length(); i++) { char c = l.charAt(i); if (c == '"') q = !q; else if (c == ':' && !q) return i; }
        return -1;
    }

    private static ZoneId zone(String tz, String v) {
        if (v.length() == 8) return ZoneOffset.UTC;
        if (v.endsWith("Z")) return ZoneId.of("UTC");
        if (tz == null) return ZoneId.systemDefault();
        String w = WIN.get(tz);
        try { return ZoneId.of(w != null ? w : tz); } catch (Exception e) {
            Matcher m = Pattern.compile("([A-Z][A-Za-z]+/[A-Za-z_]+)$").matcher(tz);
            try { if (m.find()) return ZoneId.of(m.group(1)); } catch (Exception ignored) { }
            return ZoneId.systemDefault();
        }
    }
    /** Outlook/Exchange benutzt Windows-Namen. */
    private static final Map<String, String> WIN = new HashMap<>();
    static {
        String[] w = {"W. Europe Standard Time", "Europe/Berlin", "Central Europe Standard Time", "Europe/Budapest", "Romance Standard Time", "Europe/Paris", "Central European Standard Time", "Europe/Warsaw",
                "GMT Standard Time", "Europe/London", "Greenwich Standard Time", "Atlantic/Reykjavik", "E. Europe Standard Time", "Europe/Chisinau", "FLE Standard Time", "Europe/Kiev", "GTB Standard Time", "Europe/Bucharest",
                "Turkey Standard Time", "Europe/Istanbul", "Russian Standard Time", "Europe/Moscow", "Eastern Standard Time", "America/New_York", "Central Standard Time", "America/Chicago", "Mountain Standard Time", "America/Denver",
                "Pacific Standard Time", "America/Los_Angeles", "Tokyo Standard Time", "Asia/Tokyo", "China Standard Time", "Asia/Shanghai", "India Standard Time", "Asia/Kolkata", "Arab Standard Time", "Asia/Riyadh",
                "Arabian Standard Time", "Asia/Dubai", "Egypt Standard Time", "Africa/Cairo", "Syria Standard Time", "Asia/Damascus", "AUS Eastern Standard Time", "Australia/Sydney"};
        for (int i = 0; i < w.length; i += 2) WIN.put(w[i], w[i + 1]);
    }

    private static long time(String v, ZoneId z) {
        v = v.trim();
        if (v.length() == 8) return LocalDate.parse(v, D).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        return LocalDateTime.of(LocalDate.parse(v.substring(0, 8), D), LocalTime.of(Integer.parseInt(v.substring(9, 11)), Integer.parseInt(v.substring(11, 13)), v.length() > 14 ? Math.min(59, Integer.parseInt(v.substring(13, 15))) : 0)).atZone(z).toInstant().toEpochMilli();
    }

    static Duration duration(String v) {
        Matcher m = Pattern.compile("\\+?P(?:(\\d+)W)?(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?").matcher(v);
        if (!m.matches()) throw new IllegalArgumentException(v);
        long[] f = {604800, 86400, 3600, 60, 1};
        long s = 0;
        for (int i = 0; i < 5; i++) if (m.group(i + 1) != null) s += f[i] * Long.parseLong(m.group(i + 1));
        return Duration.ofSeconds(s);
    }

    private static String un(String s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) { char n = s.charAt(++i); b.append(n == 'n' || n == 'N' ? '\n' : n); } else b.append(c);
        }
        return b.toString();
    }
    private static String esc(String s) { return s.replace("\\", "\\\\").replace("\r", "").replace("\n", "\\n").replace(",", "\\,").replace(";", "\\;"); }

    static String write(String name, Collection<Ev> evs) {
        StringBuilder b = new StringBuilder();
        line(b, "BEGIN:VCALENDAR"); line(b, "VERSION:2.0"); line(b, "PRODID:-//Zeitkreis//DE"); line(b, "CALSCALE:GREGORIAN"); line(b, "X-WR-CALNAME:" + esc(name));
        for (Ev e : evs) {
            if (e.del || e.memo) continue;
            line(b, "BEGIN:VEVENT"); line(b, "UID:" + e.id + "@zeitkreis"); line(b, "DTSTAMP:" + utc(Math.max(e.upd, 1)));
            line(b, "DTSTART" + stamp(e, e.start)); line(b, "DTEND" + stamp(e, e.end));
            line(b, "SUMMARY:" + esc(e.title));
            if (!e.loc.isEmpty()) line(b, "LOCATION:" + esc(e.loc));
            if (!e.note.isEmpty()) line(b, "DESCRIPTION:" + esc(e.note));
            if (!e.url.isEmpty()) line(b, "URL:" + e.url.replace("\n", ""));
            if (!e.rrule.isEmpty()) line(b, "RRULE:" + e.rrule);
            for (long x : e.ex) line(b, "EXDATE" + stamp(e, x));
            for (int r : e.rem) { line(b, "BEGIN:VALARM"); line(b, "ACTION:DISPLAY"); line(b, "DESCRIPTION:" + esc(e.title)); line(b, r == 0 ? "TRIGGER:PT0S" : "TRIGGER:-PT" + r + "M"); line(b, "END:VALARM"); }
            line(b, "END:VEVENT");
        }
        line(b, "END:VCALENDAR");
        return b.toString();
    }
    private static String utc(long t) { return T.withZone(ZoneOffset.UTC).format(Instant.ofEpochMilli(t)) + "Z"; }
    /** Einmalige Termine in UTC (versteht jede App), Serien mit Zeitzone wegen Sommerzeit. */
    private static String stamp(Ev e, long t) {
        if (e.allDay) return ";VALUE=DATE:" + D.withZone(ZoneOffset.UTC).format(Instant.ofEpochMilli(t));
        ZoneId z = e.zone();
        if (e.rrule.isEmpty() || z.getId().equals("UTC") || z.getId().equals("Z")) return ":" + utc(t);
        return ";TZID=" + z.getId() + ":" + T.withZone(z).format(Instant.ofEpochMilli(t));
    }
    /** Zeilen auf höchstens 75 Bytes falten, ohne Zeichen zu zerschneiden. */
    private static void line(StringBuilder b, String s) {
        int n = 0;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            int len = cp < 0x80 ? 1 : cp < 0x800 ? 2 : cp < 0x10000 ? 3 : 4;
            if (n + len > 74) { b.append("\r\n "); n = 1; }
            b.appendCodePoint(cp); n += len; i += Character.charCount(cp);
        }
        b.append("\r\n");
    }
}
