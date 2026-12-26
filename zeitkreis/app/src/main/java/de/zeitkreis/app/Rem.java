package de.zeitkreis.app;

import android.app.*;
import android.content.*;
import android.os.Build;
import java.time.*;
import java.util.*;

/** Erinnerungen und Tagesüberblick. Gerätekalender erinnern selbst, darum hier nur eigene Termine. */
final class Rem {
    static final String CH_REM = "erinnerung", CH_SHARED = "gemeinsam";
    static final class Hit { long at, start; Ev ev; int min; }

    static void channels(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager m = c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(CH_REM, "Erinnerungen", NotificationManager.IMPORTANCE_HIGH));
        m.createNotificationChannel(new NotificationChannel(CH_SHARED, "Gemeinsame Kalender", NotificationManager.IMPORTANCE_DEFAULT));
    }

    static List<Hit> hits(Store st, long from, long to) {
        List<Hit> l = new ArrayList<>();
        Set<String> once = new HashSet<>(); // Eintrag in mehreren Kalendern: nur einmal erinnern
        for (Cal c : st.cals()) for (Ev e : st.events(c.id)) {
            if (e.del || e.memo || c.sub() && !c.notify && !e.ownRem()) continue;
            for (int m : e.rem) {
                // Ganztägige Termine: Vorlauf zählt ab 9 Uhr am Tag selbst.
                long shift = e.allDay ? allDayShift(e.start) : 0, lead = m * 60000L - shift;
                Ev q = e.copy(); q.end = q.start;
                for (long t : Recur.starts(q, from + lead - 7200000, to + lead + 7200000)) {
                    long at = t - m * 60000L + (e.allDay ? allDayShift(t) : 0);
                    if (at >= from && at < to && (e.grp.isEmpty() || once.add(e.grp + "/" + t + "/" + m))) { Hit h = new Hit(); h.at = at; h.start = t; h.ev = e; h.min = m; l.add(h); }
                }
            }
        }
        if (S.on("briefing", false)) {
            ZoneId z = ZoneId.systemDefault();
            for (LocalDate d = Instant.ofEpochMilli(from).atZone(z).toLocalDate(); ; d = d.plusDays(1)) {
                long at = d.atTime(S.num("briefingH", 7), 0).atZone(z).toInstant().toEpochMilli();
                if (at >= to) break;
                if (at >= from) { Hit h = new Hit(); h.at = at; h.start = at; l.add(h); }
            }
        }
        Collections.sort(l, (a, b) -> Long.compare(a.at, b.at));
        return l;
    }
    private static long allDayShift(long utc) {
        LocalDate d = LocalDate.ofEpochDay(Math.floorDiv(utc, 86400000L));
        return d.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() - utc;
    }

    static void schedule(Context c) { Net.bg.execute(() -> run(c)); }

    /** Fällige Erinnerungen zeigen und den nächsten Wecker stellen. */
    static synchronized void run(Context c) {
        Store st = Store.get(c);
        long now = System.currentTimeMillis(), next = S.p.getLong("tmp_nextRem", 0);
        if (next > 0 && next <= now) for (Hit h : hits(st, Math.max(next, now - 12 * 3600000L), now + 1)) show(c, st, h);
        List<Hit> l = hits(st, now + 1, now + 7 * 86400000L);
        long at = l.isEmpty() ? now + 6 * 86400000L : l.get(0).at;
        S.p.edit().putLong("tmp_nextRem", at).apply();
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = PendingIntent.getBroadcast(c, 1, new Intent(c, Receiver.class).setAction("alarm"), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        else if (Build.VERSION.SDK_INT >= 23) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        else am.setExact(AlarmManager.RTC_WAKEUP, at, pi);
    }

    private static void show(Context c, Store st, Hit h) {
        if (h.ev == null) {
            LocalDate d = Instant.ofEpochMilli(h.at).atZone(ZoneId.systemDefault()).toLocalDate();
            StringBuilder s = new StringBuilder();
            int n = 0;
            for (Occ o : Repo.range(c, d, d)) { if (o.src == Occ.DISCOVER) continue; if (n++ < 8) s.append(s.length() > 0 ? "\n" : "").append(o.allDay ? "" : Fmt.time(o.start) + "  ").append(o.title); }
            String[] w = Weather.get(st).get(d);
            notify(c, 5, CH_REM, Fmt.day(d) + (w == null ? "" : "  " + w[0] + " " + w[1]), n == 0 ? "Heute steht nichts an. Genieß den Tag!" : s.toString(), null, 0);
            return;
        }
        Occ o = Repo.occ(h.ev, h.start, st.cal(h.ev.cal));
        o.days(ZoneId.systemDefault());
        notify(c, (h.ev.id + h.start).hashCode(), CH_REM, o.title, (o.d0.equals(LocalDate.now()) ? "" : Fmt.shortDay(o.d0) + ", ") + (o.allDay ? "ganztägig" : Fmt.time(o.start)) + (o.loc.isEmpty() ? "" : " · " + o.loc), h.ev, h.start);
    }

    static void notify(Context c, int id, String ch, String title, String text, Ev e, long start) {
        notify(c, id, ch, title, text, e == null || e.del ? new Intent(c, MainActivity.class) : EventActivity.intent(c, e, start));
    }
    static void notify(Context c, int id, String ch, String title, String text, Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, ch) : new Notification.Builder(c).setDefaults(Notification.DEFAULT_ALL).setPriority(Notification.PRIORITY_HIGH);
        b.setSmallIcon(R.drawable.ic_calendar).setColor(S.num("accent", 0xFF5B6CFF)).setContentTitle(title).setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text)).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        try { ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(id, b.build()); } catch (SecurityException ignored) { }
    }
}
