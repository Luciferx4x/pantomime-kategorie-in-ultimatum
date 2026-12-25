package de.zeitkreis.app;

import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.regex.*;

/** Versteht Sätze wie "Morgen 15 Uhr Zahnarzt in Köln" oder "jeden Montag 18:30 bis 20 Uhr Training". */
final class Quick {
    private static final String[] DAYS = {"montag", "dienstag", "mittwoch", "donnerstag", "freitag", "samstag", "sonntag"};
    private static final String[] MON = {"januar", "februar", "märz", "april", "mai", "juni", "juli", "august", "september", "oktober", "november", "dezember"};
    private static final int F = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private String s;
    private Matcher take(String re) {
        Matcher m = Pattern.compile("(?<![\\p{L}\\d])(?:" + re + ")(?![\\p{L}\\d])", F).matcher(s);
        if (!m.find()) return null;
        s = s.substring(0, m.start()) + " " + s.substring(m.end());
        return m;
    }

    static Ev parse(String text, LocalDateTime now) { return new Quick().run(text, now); }
    private Ev run(String text, LocalDateTime now) {
        s = " " + text.trim() + " ";
        Ev e = new Ev();
        LocalDate d = null, today = now.toLocalDate();
        Matcher m;
        String days = String.join("|", DAYS) + "|sonnabend";
        if ((m = take("jeden? (" + days + ")|(montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonntag)s")) != null) {
            DayOfWeek w = dow(m.group(1) != null ? m.group(1) : m.group(2));
            d = today.with(TemporalAdjusters.nextOrSame(w)); e.rrule = "FREQ=WEEKLY;BYDAY=" + Recur.code(w);
        } else if (take("täglich|jeden tag") != null) e.rrule = "FREQ=DAILY";
        else if (take("wöchentlich|jede woche") != null) e.rrule = "FREQ=WEEKLY";
        else if (take("monatlich|jeden monat") != null) e.rrule = "FREQ=MONTHLY";
        else if (take("jährlich|jedes jahr") != null) e.rrule = "FREQ=YEARLY";
        // Zeiten zuerst, damit "15.30 Uhr" kein Datum wird
        LocalTime a = null, b = null;
        String T = "(\\d{1,2})(?:[:.](\\d{2}))?";
        if ((m = take("(?:von |um |ab )?" + T + "(?: ?uhr)? ?(?:bis|-|–) ?" + T + " ?uhr(?: (\\d{2}))?")) != null || (m = take("(?:von |um )?(\\d{1,2}):(\\d{2}) ?(?:bis|-|–) ?(\\d{1,2}):(\\d{2})")) != null) { a = time(m.group(1), m.group(2)); b = time(m.group(3), m.group(4)); }
        else if ((m = take("(?:um |ab |gegen )?" + T + " ?uhr(?: (\\d{2}))?")) != null) a = time(m.group(1), m.group(2) != null ? m.group(2) : m.group(3));
        else if ((m = take("(?:um |ab )?(\\d{1,2}):(\\d{2})")) != null) a = time(m.group(1), m.group(2));
        else if ((m = take("um halb (\\d{1,2})")) != null) a = time("" + (Integer.parseInt(m.group(1)) + 23) % 24, "30");
        else if ((m = take("um (\\d{1,2})")) != null) a = time(m.group(1), null);
        int len = 60;
        if ((m = take("(\\d{1,2}) ?(stunden?|std\\.?|h)")) != null) len = 60 * Integer.parseInt(m.group(1));
        else if ((m = take("(\\d{1,3}) ?(minuten|min\\.?)")) != null) len = Integer.parseInt(m.group(1));

        if (d == null) {
            if (take("übermorgen") != null) d = today.plusDays(2);
            else if ((m = take("morgen(?! früh)|morgen früh")) != null) { d = today.plusDays(1); if (a == null && m.group().toLowerCase(Locale.GERMAN).endsWith("früh")) a = LocalTime.of(8, 0); }
            else if (take("heute") != null) d = today;
            else if ((m = take("(?:am )?(\\d{1,2})\\.(\\d{1,2})\\.(\\d{4}|\\d{2})?")) != null || (m = find("(?<![\\d])(?:am )?(\\d{1,2})\\.(\\d{1,2})\\.(\\d{4}|\\d{2})?")) != null) d = date(m.group(1), Integer.parseInt(m.group(2)), m.group(3), today);
            else if ((m = take("(?:am )?(\\d{1,2})\\.? (" + String.join("|", MON) + ")(?: (\\d{4}))?")) != null) d = date(m.group(1), Arrays.asList(MON).indexOf(m.group(2).toLowerCase(Locale.GERMAN)) + 1, m.group(3), today);
            else if ((m = take("in (\\d{1,3}) (tagen?|wochen?|monaten?)")) != null) { int n = Integer.parseInt(m.group(1)); char c = m.group(2).toLowerCase(Locale.GERMAN).charAt(0); d = c == 't' ? today.plusDays(n) : c == 'w' ? today.plusWeeks(n) : today.plusMonths(n); }
            else if (take("nächste woche") != null) d = today.plusWeeks(1);
            if ((m = take("(?:am |(nächsten?) |diesen )?(" + days + ")")) != null && d == null) { d = today.with(TemporalAdjusters.next(dow(m.group(2)))); if (m.group(1) != null && d.isBefore(today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)))) d = d.plusWeeks(1); }
        }
        if (take("(?:heute )?abends?") != null) { if (d == null) d = today; if (a == null) a = LocalTime.of(19, 0); else if (a.getHour() < 12) a = a.plusHours(12); }
        else if (take("mittags?") != null) { if (a == null) a = LocalTime.of(12, 0); }
        else if (take("nachmittags?") != null) { if (a == null) a = LocalTime.of(15, 0); else if (a.getHour() < 8) a = a.plusHours(12); }
        boolean pin = take("wichtig!?") != null;
        if ((m = Pattern.compile("(?<!\\p{L})(?:in|bei|im|beim) (\\p{Lu}[^,]{1,40}?)\\s*$").matcher(s)).find() && !s.substring(0, m.start()).trim().isEmpty()) { e.loc = m.group(1).trim(); s = s.substring(0, m.start()); }
        String t = s.replaceAll("\\s+", " ").trim().replaceAll("(?i)^(am|um|den|der|ein(en)? termin( für)?|termin:?|erinnere mich an) ", "").replaceAll("[ ,;:]+$", "");
        e.title = t.isEmpty() ? "" : t.substring(0, 1).toUpperCase(Locale.GERMAN) + t.substring(1);
        e.pin = pin;
        ZoneId z = ZoneId.systemDefault();
        if (a == null) { e.allDay = true; if (d == null) d = today; e.start = d.toEpochDay() * 86400000L; e.end = e.start + 86400000L; }
        else {
            if (d == null) d = a.isBefore(now.toLocalTime()) && e.rrule.isEmpty() ? today.plusDays(1) : today;
            e.start = d.atTime(a).atZone(z).toInstant().toEpochMilli();
            e.end = b == null ? e.start + len * 60000L : (b.isAfter(a) ? d : d.plusDays(1)).atTime(b).atZone(z).toInstant().toEpochMilli();
        }
        return e;
    }
    private Matcher find(String re) { Matcher m = Pattern.compile(re, F).matcher(s); if (!m.find()) return null; s = s.substring(0, m.start()) + " " + s.substring(m.end()); return m; }
    private static DayOfWeek dow(String n) { n = n.toLowerCase(Locale.GERMAN); return n.equals("sonnabend") ? DayOfWeek.SATURDAY : DayOfWeek.of(Arrays.asList(DAYS).indexOf(n) + 1); }
    private static LocalTime time(String h, String m) { return LocalTime.of(Integer.parseInt(h) % 24, m == null ? 0 : Math.min(59, Integer.parseInt(m))); }
    private static LocalDate date(String d, int m, String y, LocalDate today) {
        try {
            if (y != null) return LocalDate.of(Integer.parseInt(y) + (y.length() == 2 ? 2000 : 0), m, Integer.parseInt(d));
            LocalDate x = LocalDate.of(today.getYear(), m, Integer.parseInt(d));
            return x.isBefore(today) ? x.plusYears(1) : x;
        } catch (DateTimeException e) { return null; }
    }
}
