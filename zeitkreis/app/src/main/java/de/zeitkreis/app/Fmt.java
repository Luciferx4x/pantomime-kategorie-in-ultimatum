package de.zeitkreis.app;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

final class Fmt {
    static final Locale DE = Locale.GERMANY;
    static ZoneId z() { return ZoneId.systemDefault(); }
    static String date(LocalDate d) { return DateTimeFormatter.ofPattern("d. MMM yyyy", DE).format(d); }
    static String day(LocalDate d) { return DateTimeFormatter.ofPattern("EEEE, d. MMMM", DE).format(d); }
    static String shortDay(LocalDate d) { return DateTimeFormatter.ofPattern("EE, d. MMM", DE).format(d); }
    static String month(YearMonth m) { return DateTimeFormatter.ofPattern("LLLL yyyy", DE).format(m); }
    static String time(long t) { return DateTimeFormatter.ofPattern(S.h24() ? "HH:mm" : "h:mm a", S.h24() ? DE : Locale.US).format(Instant.ofEpochMilli(t).atZone(z())); }

    static String span(Occ o) {
        if (o.allDay) return o.multi() ? shortDay(o.d0) + " – " + shortDay(o.d1) : "Ganztägig";
        if (o.multi()) return shortDay(o.d0) + " " + time(o.start) + " – " + shortDay(o.d1) + " " + time(o.end);
        return o.end > o.start ? time(o.start) + " – " + time(o.end) : time(o.start);
    }
    static String until(LocalDate d) {
        long n = ChronoUnit.DAYS.between(LocalDate.now(), d);
        return n == 0 ? "Heute" : n == 1 ? "Morgen" : n == -1 ? "Gestern" : n > 0 ? "in " + n + " Tagen" : "vor " + -n + " Tagen";
    }
    static String rem(int m) {
        if (m == 0) return "Zu Beginn";
        if (m % 10080 == 0) return m / 10080 + (m == 10080 ? " Woche vorher" : " Wochen vorher");
        if (m % 1440 == 0) return m / 1440 + (m == 1440 ? " Tag vorher" : " Tage vorher");
        if (m % 60 == 0) return m / 60 + (m == 60 ? " Stunde vorher" : " Stunden vorher");
        return m + " Min. vorher";
    }
    static String ago(long t) {
        long m = Math.max(0, (System.currentTimeMillis() - t) / 60000);
        return m < 1 ? "gerade eben" : m < 60 ? "vor " + m + " Min." : m < 1440 ? "vor " + m / 60 + " Std." : date(Instant.ofEpochMilli(t).atZone(z()).toLocalDate());
    }
}
