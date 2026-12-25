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
                @SuppressWarnings("deprecation") Intent q = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (q != null) try { c.startActivity(q.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (RuntimeException e) { Rem.notify(c, 7, Rem.CH_SHARED, "Update bereit", "App öffnen und unter „Mehr“ installieren", null, 0); }
            } else if (s != PackageInstaller.STATUS_SUCCESS) Toast.makeText(c, "Update nicht installiert: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE), Toast.LENGTH_LONG).show();
            return;
        }
        PendingResult r = goAsync();
        Net.bg.execute(() -> { try { Rem.run(c.getApplicationContext()); Widgets.draw(c.getApplicationContext()); Job.plan(c.getApplicationContext()); } finally { r.finish(); } });
    }
}
