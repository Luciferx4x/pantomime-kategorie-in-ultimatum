package de.zeitkreis.app;

import android.app.job.*;
import android.content.*;
import android.os.Build;
import java.util.*;

/** Regelmäßiger Abgleich im Hintergrund. */
public class Job extends JobService {
    static void plan(Context c) {
        JobScheduler j = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        watch(c);
        for (JobInfo i : j.getAllPendingJobs()) if (i.getId() == 1) return;
        j.schedule(new JobInfo.Builder(1, new ComponentName(c, Job.class)).setPeriodic(15 * 60000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build());
    }
    /** Weckt die App, wenn eine andere Kalender-App etwas ändert, damit die Widgets stimmen. Gilt immer nur einmal. */
    static void watch(Context c) {
        if (Build.VERSION.SDK_INT < 24 || !Device.can(c)) return;
        JobInfo.Builder b = new JobInfo.Builder(2, new ComponentName(c, Job.class)).setTriggerContentUpdateDelay(3000).setTriggerContentMaxDelay(30000)
                .addTriggerContentUri(new JobInfo.TriggerContentUri(android.provider.CalendarContract.CONTENT_URI, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS));
        try { ((JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE)).schedule(b.build()); } catch (RuntimeException ignored) { }
    }
    @Override public boolean onStartJob(JobParameters p) {
        new Thread(() -> { try { if (p.getJobId() == 2) Widgets.draw(getApplicationContext()); else work(getApplicationContext()); } catch (InterruptedException ignored) { } finally { jobFinished(p, false); if (p.getJobId() == 2) watch(getApplicationContext()); } }).start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters p) { return false; }

    private static void work(Context c) throws InterruptedException {
        Updater.daily(c); // zuerst: das Laden der Events kann lange dauern
        Sync.get(c).once();
        Device.fetch(c, false);
        refresh(c, false);
        Widgets.draw(c);
    }

    static void refresh(Context c, boolean force) {
        Store st = Store.get(c);
        long now = System.currentTimeMillis();
        subs(st, force);
        Holidays.fetch(st, java.time.LocalDate.now().getYear());
        if (force || now - S.p.getLong("tmp_disc", 0) > 12 * 3600000L || S.p.getInt("tmp_discV", 0) != BuildConfig.VERSION_CODE) { /* nach einem Update gleich neu: es kann neue Quellen geben */ S.p.edit().putLong("tmp_disc", now).putInt("tmp_discV", BuildConfig.VERSION_CODE).apply(); if (!S.cities().isEmpty()) { Discover.refresh(st); Weather.refresh(st); } }
        else Discover.more(st);
    }
    /** Abonnierte Kalender-Links. */
    static void subs(Store st, boolean force) {
        Pics.clean(st);
        if (TimeTree.on(st.ctx)) {
            synchronized (TimeTree.LOCK) { TimeTree.push(st.ctx, st); }
            long now = System.currentTimeMillis();
            if (force || now - S.p.getLong("tmp_ttList", 0) > S.num("subHours", 6) * 3600000L) try { TimeTree.discover(st.ctx, st); S.p.edit().putLong("tmp_ttList", now).apply(); } catch (Exception ignored) { }
        }
        for (Cal x : st.cals()) if (x.sub() && (!TimeTree.is(x) || TimeTree.on(st.ctx)) && (force || System.currentTimeMillis() - x.fetched > S.num("subHours", 6) * 3600000L)) try { fetch(st, x); } catch (Exception ignored) { }
    }
    static int fetch(Store st, Cal x) throws Exception {
        if (TimeTree.is(x)) synchronized (TimeTree.LOCK) { TimeTree.push(st.ctx, st); return store(st, x, TimeTree.events(st.ctx, x)); } // erst senden, dann holen
        String t = Net.get(x.url.trim().replaceFirst("(?i)^webcals?://", "https://"));
        if (!t.contains("BEGIN:VCALENDAR")) throw new java.io.IOException("Unter dieser Adresse liegt kein Kalender");
        return store(st, x, Ics.parse(t));
    }
    private static int store(Store st, Cal x, List<Ev> l) {
        if (st.cal(x.id) == null) return 0; // inzwischen gelöscht
        x.fetched = System.currentTimeMillis();
        st.putCal(x, false);
        st.importAll(x.id, l, true);
        return l.size();
    }
}
