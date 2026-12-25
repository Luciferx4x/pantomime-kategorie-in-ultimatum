package de.zeitkreis.app;

import android.app.job.*;
import android.content.*;
import java.util.*;

/** Regelmäßiger Abgleich im Hintergrund. */
public class Job extends JobService {
    static void plan(Context c) {
        JobScheduler j = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        for (JobInfo i : j.getAllPendingJobs()) if (i.getId() == 1) return;
        j.schedule(new JobInfo.Builder(1, new ComponentName(c, Job.class)).setPeriodic(15 * 60000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build());
    }
    @Override public boolean onStartJob(JobParameters p) {
        new Thread(() -> { try { work(getApplicationContext()); } catch (InterruptedException ignored) { } finally { jobFinished(p, false); } }).start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters p) { return false; }

    private static void work(Context c) throws InterruptedException {
        Sync.get(c).once();
        refresh(c, false);
        Updater.daily(c);
        Widgets.draw(c);
    }

    static void refresh(Context c, boolean force) {
        Store st = Store.get(c);
        long now = System.currentTimeMillis();
        for (Cal x : st.cals()) if (x.sub() && (force || now - x.fetched > S.num("subHours", 6) * 3600000L)) try { fetch(st, x); } catch (Exception ignored) { }
        Holidays.fetch(st, java.time.LocalDate.now().getYear());
        if (force || now - S.p.getLong("tmp_disc", 0) > 12 * 3600000L) { S.p.edit().putLong("tmp_disc", now).apply(); if (!S.cities().isEmpty()) { Discover.refresh(st); Weather.refresh(st); } }
    }
    static int fetch(Store st, Cal x) throws Exception {
        String t = Net.get(x.url.trim().replaceFirst("(?i)^webcals?://", "https://"));
        if (!t.contains("BEGIN:VCALENDAR")) throw new java.io.IOException("Unter dieser Adresse liegt kein Kalender");
        List<Ev> l = Ics.parse(t);
        x.fetched = System.currentTimeMillis();
        st.putCal(x, false);
        st.importAll(x.id, l, true);
        return l.size();
    }
}
