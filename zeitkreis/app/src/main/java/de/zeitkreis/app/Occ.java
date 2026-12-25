package de.zeitkreis.app;

import java.time.*;

/** Ein konkretes Vorkommen im Kalender, egal aus welcher Quelle. */
final class Occ {
    static final int OWN = 0, DEVICE = 1, HOLIDAY = 2, SCHOOL = 3, DISCOVER = 4, SPECIAL = 5;
    int src;
    Ev ev;
    String title = "", loc = "", info = "";
    long start, end, devId;
    boolean allDay, pin;
    int color;
    LocalDate d0, d1; // erster und letzter Tag, beide inklusive

    void days(ZoneId z) {
        ZoneId q = allDay ? ZoneOffset.UTC : z;
        d0 = Instant.ofEpochMilli(start).atZone(q).toLocalDate();
        d1 = Instant.ofEpochMilli(Math.max(start, end - 1)).atZone(q).toLocalDate();
    }

    boolean on(LocalDate d) { return !d.isBefore(d0) && !d.isAfter(d1); }
    boolean multi() { return !d0.equals(d1); }

    static int order(Occ a, Occ b) {
        if (a.pin != b.pin) return a.pin ? -1 : 1;
        boolean x = a.allDay || a.multi(), y = b.allDay || b.multi();
        if (x != y) return x ? -1 : 1;
        if (x && a.src != b.src && (a.src == HOLIDAY || b.src == HOLIDAY)) return a.src == HOLIDAY ? -1 : 1;
        if (a.start != b.start) return Long.compare(a.start, b.start);
        if (a.end != b.end) return Long.compare(b.end, a.end);
        return a.title.compareTo(b.title);
    }
}
