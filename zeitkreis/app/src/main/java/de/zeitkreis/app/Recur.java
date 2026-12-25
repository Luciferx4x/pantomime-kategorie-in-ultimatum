package de.zeitkreis.app;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.*;
import java.util.*;

/** Wiederholungen nach RFC 5545 (FREQ, INTERVAL, COUNT, UNTIL, BYDAY, BYMONTHDAY, BYMONTH, BYSETPOS, WKST). */
final class Recur {
    private static final String[] WD = {"MO", "TU", "WE", "TH", "FR", "SA", "SU"};
    String freq = "";
    int interval = 1, count = 0;
    long until = Long.MAX_VALUE;
    DayOfWeek wkst = DayOfWeek.MONDAY;
    final List<int[]> byDay = new ArrayList<>(); // {Position, Wochentag 1..7}
    final List<Integer> byMonthDay = new ArrayList<>(), byMonth = new ArrayList<>(), bySetPos = new ArrayList<>();

    static DayOfWeek day(String s) {
        for (int i = 0; i < 7; i++) if (WD[i].equals(s)) return DayOfWeek.of(i + 1);
        throw new IllegalArgumentException(s);
    }
    static String code(DayOfWeek d) { return WD[d.getValue() - 1]; }

    static Recur parse(String rule, ZoneId zone) {
        Recur r = new Recur();
        for (String p : rule.trim().toUpperCase(Locale.ROOT).replaceFirst("^RRULE:", "").split(";")) {
            int i = p.indexOf('=');
            if (i < 0) continue;
            String k = p.substring(0, i), v = p.substring(i + 1);
            switch (k) {
                case "FREQ": r.freq = v; break;
                case "INTERVAL": r.interval = Math.max(1, Integer.parseInt(v)); break;
                case "COUNT": r.count = Integer.parseInt(v); break;
                case "WKST": r.wkst = day(v); break;
                case "UNTIL": r.until = until(v, zone); break;
                case "BYDAY": for (String d : v.split(",")) { String n = d.substring(0, d.length() - 2); r.byDay.add(new int[]{n.isEmpty() ? 0 : Integer.parseInt(n.replace("+", "")), day(d.substring(d.length() - 2)).getValue()}); } break;
                case "BYMONTHDAY": for (String d : v.split(",")) r.byMonthDay.add(Integer.parseInt(d)); break;
                case "BYMONTH": for (String d : v.split(",")) r.byMonth.add(Integer.parseInt(d)); break;
                case "BYSETPOS": for (String d : v.split(",")) r.bySetPos.add(Integer.parseInt(d)); break;
                default: break;
            }
        }
        return r;
    }

    private static long until(String v, ZoneId z) {
        LocalDate d = LocalDate.parse(v.substring(0, 8), DateTimeFormatter.BASIC_ISO_DATE);
        if (v.length() < 15) return d.plusDays(1).atStartOfDay(z).toInstant().toEpochMilli() - 1;
        LocalTime t = LocalTime.of(Integer.parseInt(v.substring(9, 11)), Integer.parseInt(v.substring(11, 13)), Integer.parseInt(v.substring(13, 15)));
        return d.atTime(t).atZone(v.endsWith("Z") ? ZoneOffset.UTC : z).toInstant().toEpochMilli();
    }

    /** Startzeiten, deren Termin das Fenster [from, to) berührt. */
    static List<Long> starts(Ev e, long from, long to) {
        List<Long> out = new ArrayList<>();
        long len = Math.max(0, e.end - e.start);
        if (e.rrule.isEmpty()) {
            if (e.start < to && (e.start + len > from || e.start >= from)) out.add(e.start);
            return out;
        }
        ZoneId z = e.zone();
        Recur r;
        try { r = parse(e.rrule, z); } catch (RuntimeException x) { r = new Recur(); }
        ZonedDateTime s = Instant.ofEpochMilli(e.start).atZone(z);
        LocalTime time = s.toLocalTime();
        LocalDate base = s.toLocalDate();
        int n = 0;
        long k = 0;
        // Ohne COUNT darf direkt in die Nähe des Fensters gesprungen werden.
        if (r.count == 0 && from - len > e.start) {
            long days = (from - len - e.start) / 86400000L;
            long per = "DAILY".equals(r.freq) ? 1 : "WEEKLY".equals(r.freq) ? 7 : "MONTHLY".equals(r.freq) ? 31 : 366;
            k = Math.max(0, days / (per * r.interval) - 2);
        }
        boolean first = false;
        for (int guard = 0; guard < 20000; guard++, k++) {
            List<LocalDate> set = r.period(base, k);
            if (set == null) break;
            boolean past = false;
            for (LocalDate d : set) {
                if (d.isBefore(base)) continue;
                long t = d.atTime(time).atZone(z).toInstant().toEpochMilli();
                if (t > r.until || r.count > 0 && n >= r.count) return out;
                n++;
                if (t >= to) { past = true; if (r.count == 0) return out; continue; }
                if ((t + len > from || t >= from) && !e.ex.contains(t)) out.add(t);
            }
            if (past || r.anchor(base, k).isAfter(Instant.ofEpochMilli(to).atZone(z).toLocalDate().plusDays(1))) return out;
        }
        return out;
    }

    private LocalDate anchor(LocalDate b, long k) {
        switch (freq) {
            case "DAILY": return b.plusDays(k * interval);
            case "WEEKLY": return b.with(TemporalAdjusters.previousOrSame(wkst)).plusWeeks(k * interval);
            case "MONTHLY": return b.withDayOfMonth(1).plusMonths(k * interval);
            default: return b.withDayOfYear(1).plusYears(k * interval);
        }
    }

    private List<LocalDate> period(LocalDate b, long k) {
        TreeSet<LocalDate> s = new TreeSet<>();
        LocalDate a = anchor(b, k);
        switch (freq) {
            case "DAILY":
                if (okMonth(a) && okMonthDay(a) && okDay(a)) s.add(a);
                break;
            case "WEEKLY":
                for (int i = 0; i < 7; i++) {
                    LocalDate d = a.plusDays(i);
                    if (okMonth(d) && (byDay.isEmpty() ? d.getDayOfWeek() == b.getDayOfWeek() : okDay(d))) s.add(d);
                }
                break;
            case "MONTHLY":
                if (okMonth(a)) month(s, YearMonth.from(a), b.getDayOfMonth());
                break;
            case "YEARLY":
                if (byMonth.isEmpty() && byMonthDay.isEmpty() && !byDay.isEmpty()) {
                    for (LocalDate d = a; d.getYear() == a.getYear(); d = d.plusDays(1)) if (nth(d, a, a.with(TemporalAdjusters.lastDayOfYear()))) s.add(d);
                } else if (byMonth.isEmpty() && !byMonthDay.isEmpty()) {
                    for (int m = 1; m <= 12; m++) month(s, YearMonth.of(a.getYear(), m), b.getDayOfMonth());
                } else {
                    List<Integer> ms = byMonth.isEmpty() ? Collections.singletonList(b.getMonthValue()) : byMonth;
                    for (int m : ms) month(s, YearMonth.of(a.getYear(), m), b.getDayOfMonth());
                }
                break;
            default:
                return k == 0 ? Collections.singletonList(b) : null;
        }
        List<LocalDate> l = new ArrayList<>(s);
        if (bySetPos.isEmpty()) return l;
        TreeSet<LocalDate> p = new TreeSet<>();
        for (int i : bySetPos) { int x = i > 0 ? i - 1 : l.size() + i; if (x >= 0 && x < l.size()) p.add(l.get(x)); }
        return new ArrayList<>(p);
    }

    private void month(Set<LocalDate> s, YearMonth m, int dom) {
        if (byDay.isEmpty() && byMonthDay.isEmpty()) { if (dom <= m.lengthOfMonth()) s.add(m.atDay(dom)); return; }
        for (int i = 1; i <= m.lengthOfMonth(); i++) {
            LocalDate d = m.atDay(i);
            if (okMonthDay(d) && (byDay.isEmpty() || nth(d, m.atDay(1), m.atEndOfMonth()))) s.add(d);
        }
    }

    private boolean nth(LocalDate d, LocalDate lo, LocalDate hi) {
        for (int[] x : byDay) {
            if (x[1] != d.getDayOfWeek().getValue()) continue;
            if (x[0] == 0 || x[0] > 0 && ChronoUnit.DAYS.between(lo, d) / 7 + 1 == x[0] || x[0] < 0 && ChronoUnit.DAYS.between(d, hi) / 7 + 1 == -x[0]) return true;
        }
        return false;
    }
    private boolean okMonth(LocalDate d) { return byMonth.isEmpty() || byMonth.contains(d.getMonthValue()); }
    private boolean okDay(LocalDate d) {
        if (byDay.isEmpty()) return true;
        for (int[] x : byDay) if (x[1] == d.getDayOfWeek().getValue()) return true;
        return false;
    }
    private boolean okMonthDay(LocalDate d) { return byMonthDay.isEmpty() || byMonthDay.contains(d.getDayOfMonth()) || byMonthDay.contains(d.getDayOfMonth() - d.lengthOfMonth() - 1); }

    static String describe(String rule) {
        if (rule.isEmpty()) return "Einmalig";
        try {
            Recur r = parse(rule, ZoneId.systemDefault());
            String[] one = {"Täglich", "Wöchentlich", "Monatlich", "Jährlich"}, many = {"Tage", "Wochen", "Monate", "Jahre"};
            int i = Arrays.asList("DAILY", "WEEKLY", "MONTHLY", "YEARLY").indexOf(r.freq);
            if (i < 0) return "Wiederholt sich";
            StringBuilder s = new StringBuilder(r.interval == 1 ? one[i] : "Alle " + r.interval + " " + many[i]);
            if (!r.byDay.isEmpty()) {
                s.append(": ");
                String[] n = {"Mo", "Di", "Mi", "Do", "Fr", "Sa", "So"};
                for (int j = 0; j < r.byDay.size(); j++) { int[] d = r.byDay.get(j); s.append(j > 0 ? ", " : "").append(d[0] == 0 ? "" : d[0] == -1 ? "letzter " : d[0] + ". ").append(n[d[1] - 1]); }
            }
            if (r.count > 0) s.append(", ").append(r.count).append("×");
            if (r.until != Long.MAX_VALUE) s.append(", bis ").append(Fmt.date(Instant.ofEpochMilli(r.until).atZone(ZoneId.systemDefault()).toLocalDate()));
            return s.toString();
        } catch (RuntimeException e) { return "Wiederholt sich"; }
    }

    /** Regel so kürzen, dass sie vor dem Vorkommen t endet. */
    static String endBefore(String rule, long t) {
        String u = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC).format(Instant.ofEpochMilli(t - 1000));
        return rule.replaceAll(";?(COUNT|UNTIL)=[^;]*", "").replaceFirst("^;", "") + ";UNTIL=" + u;
    }
}
