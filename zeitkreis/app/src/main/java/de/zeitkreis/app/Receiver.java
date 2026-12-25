package de.zeitkreis.app;

import android.content.*;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/** Wecker, Neustart, Zeitumstellung und Rückmeldung der Update-Installation. */
public class Receiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        S.init(c);
        if ("install".equals(i.getAction())) {
            int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                if (Updater.silent(c)) S.p.edit().putBoolean("tmp_updLoud", true).apply(); // dieses Handy fragt trotzdem: nicht bei jedem Verlassen neu versuchen
                @SuppressWarnings("deprecation") Intent q = i.getParcelableExtra(Intent.EXTRA_INTENT);
                // Im Hintergrund darf eine App seit Android 10 kein Fenster öffnen, darum dann eine Mitteilung.
                if (q != null && App.visible > 0) try { c.startActivity(q.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; } catch (RuntimeException ignored) { }
                if (q != null) Rem.notify(c, 7, Rem.CH_SHARED, "Update für Zeitkreis ist bereit", "Tippen zum Installieren. Deine Termine bleiben erhalten.", q);
            } else if (s != PackageInstaller.STATUS_SUCCESS && App.visible == 0) S.p.edit().putBoolean("tmp_updLoud", true).apply(); // still geht es hier nicht: künftig mit Fenster
            else if (s != PackageInstaller.STATUS_SUCCESS) Toast.makeText(c, "Update nicht installiert: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE), Toast.LENGTH_LONG).show();
            return;
        }
        PendingResult r = goAsync();
        Net.bg.execute(() -> { try { Rem.run(c.getApplicationContext()); Widgets.draw(c.getApplicationContext()); Job.plan(c.getApplicationContext()); } finally { r.finish(); } });
    }
}
