package de.zeitkreis.app;

import android.content.Context;
import java.time.*;
import java.util.*;

/** Führt alle Quellen zu einer Liste zusammen. */
final class Repo {
    static List<Occ> range(Context c, LocalDate from, LocalDate to) { return range(c, from, to, null); }

    static List<Occ> range(Context c, LocalDate from, LocalDate to, String onlyCal) {
        Store st = Store.get(c);
        ZoneId z = ZoneId.systemDefault();
        long a = from.atStartOfDay(z).toInstant().toEpochMilli(), b = to.plusDays(1).atStartOfDay(z).toInstant().toEpochMilli();
        long ua = from.toEpochDay() * 86400000L, ub = (to.toEpochDay() + 1) * 86400000L;
        List<Occ> l = new ArrayList<>();
        Map<String, Integer> once = new HashMap<>(); // steht ein Eintrag in mehreren Kalendern, erscheint er einmal, gemeinsame Kalender zuerst
        for (Cal cal : st.cals()) {
            if (onlyCal != null ? !cal.id.equals(onlyCal) : !cal.visible) continue;
            for (Ev e : st.events(cal.id)) {
                if (e.del || e.memo) continue;
                for (long t : Recur.starts(e, e.allDay ? ua : a, e.allDay ? ub : b)) {
                    Integer had = e.grp.isEmpty() ? null : once.get(e.grp + t + e.title);
                    if (had == null) { if (!e.grp.isEmpty()) once.put(e.grp + t + e.title, l.size()); l.add(occ(e, t, cal)); }
                    else if (cal.shared() && !st.cal(l.get(had).ev.cal).shared()) l.set(had, occ(e, t, cal));
                }
            }
        }
        if (onlyCal == null) {
            int n = l.size();
            Device.query(c, a, b, l);
            // Ganztägige Gerätetermine liefert Android auch für den Nachbartag, wenn die Zeitzone verschoben ist.
            for (int i = l.size() - 1; i >= n; i--) { Occ o = l.get(i); o.days(z); if (o.d1.isBefore(from) || o.d0.isAfter(to)) l.remove(i); }
            for (int y = from.getYear(); y <= to.getYear(); y++) for (Holidays.Day d : Holidays.year(st, y)) {
                if (d.to.isBefore(from) || d.from.isAfter(to)) continue;
                Occ o = new Occ();
                o.src = d.src; o.title = d.name; o.allDay = true; o.start = d.from.toEpochDay() * 86400000L; o.end = (d.to.toEpochDay() + 1) * 86400000L;
                o.color = d.src == Occ.HOLIDAY ? S.num("holColor", 0xFFE5484D) : d.src == Occ.SCHOOL ? S.num("schoolColor", 0xFF30A46C) : S.num("specialColor", 0xFFB07CE8);
                l.add(o);
            }
            if (S.on("discInCal", true)) for (Discover.Item d : Discover.cached(st)) {
                if (!d.on() || d.lasting() || d.rep) continue;
                if (d.end <= a && d.start < a || d.start >= b) continue;
                l.add(d.occ());
            }
        }
        if (onlyCal == null) Device.unique(l);
        for (Occ o : l) o.days(z);
        Collections.sort(l, Occ::order);
        return l;
    }

    static Occ occ(Ev e, long t, Cal c) {
        Occ o = new Occ();
        o.ev = e; o.title = e.title.isEmpty() ? "(Ohne Titel)" : e.title; o.loc = e.loc; o.info = e.note; o.start = t; o.end = t + Math.max(0, e.end - e.start); o.allDay = e.allDay; o.pin = e.pin;
        o.color = e.color != 0 ? e.color : c == null ? 0xFF5B6CFF : c.color;
        return o;
    }

    static List<Occ> on(List<Occ> l, LocalDate d) { List<Occ> r = new ArrayList<>(); for (Occ o : l) if (o.on(d)) r.add(o); return r; }

    /** Nächste freie Lücke für alle sichtbaren Kalender, zwischen 8 und 22 Uhr. */
    static List<long[]> free(Context c, LocalDate from, int days, int minutes) {
        List<long[]> out = new ArrayList<>();
        ZoneId z = ZoneId.systemDefault();
        List<Occ> all = range(c, from, from.plusDays(days));
        for (int i = 0; i < days && out.size() < 12; i++) {
            LocalDate d = from.plusDays(i);
            long t = Math.max(d.atTime(S.num("freeFrom", 8), 0).atZone(z).toInstant().toEpochMilli(), (System.currentTimeMillis() / 1800000 + 1) * 1800000), e = d.atTime(S.num("freeTo", 22), 0).atZone(z).toInstant().toEpochMilli();
            List<Occ> day = new ArrayList<>();
            for (Occ o : on(all, d)) if (!o.allDay && (o.src == Occ.OWN || o.src == Occ.DEVICE)) day.add(o);
            Collections.sort(day, (x, y) -> Long.compare(x.start, y.start));
            for (Occ o : day) { if (o.start - t >= minutes * 60000L) out.add(new long[]{t, Math.min(o.start, e)}); t = Math.max(t, o.end); }
            if (e - t >= minutes * 60000L) out.add(new long[]{t, e});
        }
        return out;
    }
}
