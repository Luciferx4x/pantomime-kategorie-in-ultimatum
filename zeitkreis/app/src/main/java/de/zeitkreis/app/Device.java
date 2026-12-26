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
    static final class DCal { long id; String name, account, type; int color; boolean write, visible, synced; }

    static boolean has(Context c, String perm) { return c.checkPermission(perm, Process.myPid(), Process.myUid()) == PackageManager.PERMISSION_GRANTED; }
    static boolean can(Context c) { return S.on("device", true) && has(c, Manifest.permission.READ_CALENDAR); }
    static boolean canWrite(Context c) { return can(c) && has(c, Manifest.permission.WRITE_CALENDAR); }

    static List<DCal> calendars(Context c) {
        List<DCal> l = new ArrayList<>();
        if (!can(c)) return l;
        Set<String> hidden = S.set("devHidden");
        try (Cursor q = c.getContentResolver().query(Calendars.CONTENT_URI, new String[]{Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.CALENDAR_COLOR, Calendars.CALENDAR_ACCESS_LEVEL, Calendars.ACCOUNT_TYPE, Calendars.SYNC_EVENTS}, null, null, Calendars.ACCOUNT_NAME)) {
            while (q != null && q.moveToNext()) {
                DCal d = new DCal();
                d.id = q.getLong(0); d.name = q.isNull(1) ? "Kalender" : q.getString(1); d.account = q.isNull(2) ? "" : q.getString(2); d.color = q.getInt(3) | 0xFF000000;
                d.write = q.getInt(4) >= Calendars.CAL_ACCESS_CONTRIBUTOR; d.visible = !hidden.contains("" + d.id); d.type = q.isNull(5) ? "" : q.getString(5); d.synced = q.getInt(6) == 1;
                l.add(d);
            }
        } catch (RuntimeException ignored) { }
        return l;
    }

    static boolean writable(Context c, long event) {
        Ev e = event(c, event);
        if (e != null && canWrite(c)) for (DCal d : calendars(c)) if (e.cal.equals("dev:" + d.id)) return d.write;
        return false;
    }

    private static android.database.ContentObserver watch;
    private static final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private static long asked;

    /** Solange die App offen ist: jede Änderung in einer anderen Kalender-App sofort übernehmen. */
    static synchronized void start(Context x) {
        Context c = x.getApplicationContext();
        if (!can(c)) return;
        if (watch == null) {
            Runnable r = () -> Store.get(c).changed();
            android.database.ContentObserver o = new android.database.ContentObserver(main) { @Override public void onChange(boolean self) { main.removeCallbacks(r); main.postDelayed(r, 700); } };
            try { c.getContentResolver().registerContentObserver(android.provider.CalendarContract.CONTENT_URI, true, o); watch = o; } catch (RuntimeException ignored) { }
        }
        Net.bg.execute(() -> fetch(c, false));
    }
    static synchronized void stop(Context c) { if (watch != null) { c.getContentResolver().unregisterContentObserver(watch); watch = null; } }

    /** Holt alle Kalender aller Konten: schaltet jeden einmalig ein und stößt den Abgleich der Konten an. */
    static void fetch(Context c, boolean now) {
        if (!can(c) || !S.on("devAuto", true)) return;
        synchronized (Device.class) { long t = android.os.SystemClock.elapsedRealtime(); if (!now && asked != 0 && t - asked < 10 * 60000L) return; asked = t; }
        Set<String> done = S.set("tmp_devOn");
        Set<android.accounts.Account> acc = new HashSet<>();
        for (DCal d : calendars(c)) {
            if (d.type.isEmpty() || d.account.isEmpty() || d.type.equals(android.provider.CalendarContract.ACCOUNT_TYPE_LOCAL)) continue;
            // Nur einmal je Kalender: Wer ihn danach wieder abwählt, behält recht.
            if (!done.contains("" + d.id)) {
                boolean ok = d.synced;
                if (!ok && canWrite(c)) try { ContentValues v = new ContentValues(); v.put(Calendars.SYNC_EVENTS, 1); ok = c.getContentResolver().update(ContentUris.withAppendedId(Calendars.CONTENT_URI, d.id), v, null, null) > 0; } catch (RuntimeException ignored) { }
                if (ok) S.toggle("tmp_devOn", "" + d.id);
            }
            acc.add(new android.accounts.Account(d.account, d.type));
        }
        android.os.Bundle b = new android.os.Bundle();
        b.putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true);
        if (now) b.putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true);
        for (android.accounts.Account a : acc) try { ContentResolver.requestSync(a, android.provider.CalendarContract.AUTHORITY, b); } catch (RuntimeException ignored) { }
    }

    /** Derselbe Termin in mehreren Kalendern erscheint nur einmal. Eigene Termine und Feiertage haben Vorrang. */
    static void unique(List<Occ> l) {
        if (!S.on("devUnique", true)) return;
        Set<String> k = new HashSet<>();
        for (Occ o : l) if (o.src != Occ.DEVICE) k.add(key(o));
        for (Iterator<Occ> i = l.iterator(); i.hasNext(); ) { Occ o = i.next(); if (o.src == Occ.DEVICE && !k.add(key(o))) i.remove(); }
    }
    private static String key(Occ o) { return o.title.trim().toLowerCase(Locale.ROOT) + "|" + o.start + "|" + o.end + "|" + o.allDay; }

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
        else {
            StringBuilder x = new StringBuilder();
            java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter.ofPattern(e.allDay ? "yyyyMMdd" : "yyyyMMdd'T'HHmmss'Z'").withZone(java.time.ZoneOffset.UTC);
            for (long t : e.ex) x.append(x.length() == 0 ? "" : ",").append(f.format(java.time.Instant.ofEpochMilli(t)));
            if (x.length() > 0) v.put(Events.EXDATE, x.toString());
            v.put(Events.RRULE, e.rrule); v.put(Events.DURATION, e.allDay ? "P" + Math.max(1, (e.end - e.start) / 86400000L) + "D" : "P" + (e.end - e.start) / 1000 + "S"); }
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
