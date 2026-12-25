package de.zeitkreis.app;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.os.Process;
import android.provider.CalendarContract.*;
import java.util.*;

/** Kalender anderer Apps auf dem Handy: Google, Samsung, Outlook, Exchange, CalDAV ... über Androids Kalender-Schnittstelle. */
final class Device {
    static final class DCal { long id; String name, account; int color; boolean write, visible; }

    static boolean has(Context c, String perm) { return c.checkPermission(perm, Process.myPid(), Process.myUid()) == PackageManager.PERMISSION_GRANTED; }
    static boolean can(Context c) { return S.on("device", true) && has(c, Manifest.permission.READ_CALENDAR); }
    static boolean canWrite(Context c) { return can(c) && has(c, Manifest.permission.WRITE_CALENDAR); }

    static List<DCal> calendars(Context c) {
        List<DCal> l = new ArrayList<>();
        if (!can(c)) return l;
        Set<String> hidden = S.set("devHidden");
        try (Cursor q = c.getContentResolver().query(Calendars.CONTENT_URI, new String[]{Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.CALENDAR_COLOR, Calendars.CALENDAR_ACCESS_LEVEL}, null, null, Calendars.ACCOUNT_NAME)) {
            while (q != null && q.moveToNext()) {
                DCal d = new DCal();
                d.id = q.getLong(0); d.name = q.isNull(1) ? "Kalender" : q.getString(1); d.account = q.isNull(2) ? "" : q.getString(2); d.color = q.getInt(3) | 0xFF000000;
                d.write = q.getInt(4) >= Calendars.CAL_ACCESS_CONTRIBUTOR; d.visible = !hidden.contains("" + d.id);
                l.add(d);
            }
        } catch (RuntimeException ignored) { }
        return l;
    }

    static void query(Context c, long from, long to, List<Occ> out) {
        if (!can(c)) return;
        Set<String> hidden = S.set("devHidden");
        android.net.Uri.Builder u = Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(u, from); ContentUris.appendId(u, to);
        String[] f = {Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.DISPLAY_COLOR, Instances.CALENDAR_ID, Instances.EVENT_LOCATION, Instances.DESCRIPTION, Instances.CALENDAR_DISPLAY_NAME, Instances.STATUS};
        try (Cursor q = c.getContentResolver().query(u.build(), f, null, null, Instances.BEGIN)) {
            while (q != null && q.moveToNext()) {
                if (hidden.contains("" + q.getLong(6)) || !q.isNull(10) && q.getInt(10) == Events.STATUS_CANCELED) continue;
                Occ o = new Occ();
                o.src = Occ.DEVICE; o.devId = q.getLong(0); o.title = q.isNull(1) || q.getString(1).isEmpty() ? "(Ohne Titel)" : q.getString(1);
                o.start = q.getLong(2); o.end = q.getLong(3); o.allDay = q.getInt(4) == 1; o.color = q.getInt(5) | 0xFF000000; o.loc = q.isNull(7) ? "" : q.getString(7);
                o.info = (q.isNull(8) ? "" : q.getString(8)) + "\n\n" + (q.isNull(9) ? "" : q.getString(9));
                o.info = o.info.trim();
                out.add(o);
            }
        } catch (RuntimeException ignored) { }
    }

    /** Termin in einen Gerätekalender schreiben (synchronisiert dann z. B. Google selbst). */
    static long insert(Context c, long cal, Ev e) {
        android.net.Uri u = c.getContentResolver().insert(Events.CONTENT_URI, values(cal, e));
        if (u == null) throw new IllegalStateException("Der Kalender hat den Termin nicht angenommen");
        long id = ContentUris.parseId(u);
        reminders(c, id, e);
        return id;
    }
    static ContentValues values(long cal, Ev e) {
        ContentValues v = new ContentValues();
        v.put(Events.CALENDAR_ID, cal); v.put(Events.TITLE, e.title); v.put(Events.EVENT_LOCATION, e.loc); v.put(Events.DESCRIPTION, e.url.isEmpty() ? e.note : (e.note + "\n" + e.url).trim());
        v.put(Events.DTSTART, e.start); v.put(Events.ALL_DAY, e.allDay ? 1 : 0); v.put(Events.EVENT_TIMEZONE, e.allDay ? "UTC" : e.tz); v.put(Events.HAS_ALARM, e.rem.isEmpty() ? 0 : 1);
        if (e.rrule.isEmpty()) v.put(Events.DTEND, e.end);
        else { v.put(Events.RRULE, e.rrule); v.put(Events.DURATION, e.allDay ? "P" + Math.max(1, (e.end - e.start) / 86400000L) + "D" : "P" + (e.end - e.start) / 1000 + "S"); }
        return v;
    }
    static void delete(Context c, long id) { c.getContentResolver().delete(ContentUris.withAppendedId(Events.CONTENT_URI, id), null, null); }

    /** Ein Vorkommen eines Gerätetermins. */
    static Occ load(Context c, long id, long start) {
        Ev e = event(c, id);
        if (e == null) return null;
        Occ o = Repo.occ(e, start == 0 ? e.start : start, null);
        o.src = Occ.DEVICE; o.devId = id; o.ev = null; o.color = e.color == 0 ? 0xFF5B6CFF : e.color;
        o.info = (e.note + (e.rrule.isEmpty() ? "" : "\n\n" + Recur.describe(e.rrule)) + "\n\n" + e.byName).trim();
        return o;
    }
    static Ev event(Context c, long id) {
        if (!can(c)) return null;
        String[] f = {Events.TITLE, Events.DTSTART, Events.DTEND, Events.DURATION, Events.ALL_DAY, Events.EVENT_TIMEZONE, Events.RRULE, Events.EVENT_LOCATION, Events.DESCRIPTION, Events.CALENDAR_ID, Events.CALENDAR_DISPLAY_NAME, Events.DISPLAY_COLOR};
        Ev e = null;
        try (Cursor q = c.getContentResolver().query(ContentUris.withAppendedId(Events.CONTENT_URI, id), f, null, null, null)) {
            if (q == null || !q.moveToFirst()) return null;
            e = new Ev();
            e.title = q.isNull(0) ? "" : q.getString(0); e.start = q.getLong(1); e.allDay = q.getInt(4) == 1;
            if (!q.isNull(5)) e.tz = q.getString(5);
            if (!q.isNull(6)) e.rrule = q.getString(6);
            e.loc = q.isNull(7) ? "" : q.getString(7); e.note = q.isNull(8) ? "" : q.getString(8); e.cal = "dev:" + q.getLong(9); e.byName = q.isNull(10) ? "" : q.getString(10); e.color = q.getInt(11) | 0xFF000000;
            e.end = e.start;
            if (!q.isNull(2)) e.end = q.getLong(2);
            else if (!q.isNull(3)) try { e.end = e.start + Ics.duration(q.getString(3).replaceFirst("^P(\\d+)S$", "PT$1S")).toMillis(); } catch (RuntimeException ignored) { }
        } catch (RuntimeException x) { return e; }
        try (Cursor q = c.getContentResolver().query(Reminders.CONTENT_URI, new String[]{Reminders.MINUTES}, Reminders.EVENT_ID + "=?", new String[]{"" + id}, null)) {
            while (q != null && q.moveToNext()) if (q.getInt(0) >= 0) e.rem.add(q.getInt(0));
        } catch (RuntimeException ignored) { }
        return e;
    }
    static void update(Context c, long id, long cal, Ev e) {
        Ev old = event(c, id);
        if (old != null && !old.cal.equals("dev:" + cal)) { insert(c, cal, e); delete(c, id); return; }
        ContentValues v = values(cal, e);
        v.remove(Events.CALENDAR_ID);
        if (e.rrule.isEmpty()) { v.putNull(Events.RRULE); v.putNull(Events.DURATION); } else v.putNull(Events.DTEND);
        android.net.Uri u = ContentUris.withAppendedId(Events.CONTENT_URI, id);
        if (c.getContentResolver().update(u, v, null, null) == 0) throw new IllegalStateException("nicht gefunden");
        c.getContentResolver().delete(Reminders.CONTENT_URI, Reminders.EVENT_ID + "=?", new String[]{"" + id});
        reminders(c, id, e);
    }
    private static void reminders(Context c, long id, Ev e) {
        for (int m : e.rem) {
            ContentValues r = new ContentValues();
            r.put(Reminders.EVENT_ID, id); r.put(Reminders.MINUTES, m); r.put(Reminders.METHOD, Reminders.METHOD_ALERT);
            c.getContentResolver().insert(Reminders.CONTENT_URI, r);
        }
    }
}
