package de.zeitkreis.app;

import android.os.Bundle;
import android.widget.*;

/** Übersicht aller Kalender. */
public class CalsActivity extends Base {
    @Override protected void onCreate(Bundle b) { super.onCreate(b); Sync.get(this).onStatus = this::show; }
    @Override protected void onResume() { super.onResume(); show(); }
    @Override protected void onDestroy() { super.onDestroy(); Sync.get(this).onStatus = null; }
    @Override public void changed() { show(); }
    private void show() {
        if (isFinishing()) return;
        LinearLayout l = page("Kalender");
        LinearLayout c = Ui.card(this, l);
        boolean sh = false;
        for (Cal k : st.cals()) {
            sh |= k.shared();
            Ui.item(c, k.emoji + "  " + k.name, k.shared() ? "Gemeinsam · " + (k.members.isEmpty() ? "wartet auf andere" : k.members.size() + 1 + " Mitglieder") : k.sub() ? "Abo" + (k.fetched == 0 ? "" : " · aktualisiert " + Fmt.ago(k.fetched)) : "Nur auf diesem Handy", Ui.dot(this, k.color, 16), () -> go(CalActivity.class, "cal", k.id));
        }
        l.addView(Ui.button(this, "Gemeinsamen Kalender anlegen", true, () -> go(CalActivity.class, "new", "shared")), Ui.lp(this, -1, -2, 14, 12, 14, 0));
        l.addView(Ui.button(this, "Mit Code beitreten", false, () -> Ui.ask(this, "Einladungscode", "ABCD-EFGH-...", "", t -> CalActivity.join(this, t))), Ui.lp(this, -1, -2, 14, 8, 14, 0));
        l.addView(Ui.button(this, "Privaten Kalender anlegen", false, () -> go(CalActivity.class, "new", "own")), Ui.lp(this, -1, -2, 14, 8, 14, 0));
        l.addView(Ui.button(this, "Kalender per Link abonnieren", false, () -> Ui.ask(this, "Adresse des Kalenders", "https://... .ics", "", t -> CalActivity.subscribe(this, t, ""))), Ui.lp(this, -1, -2, 14, 8, 14, 0));
        if (sh) { TextView t = Ui.tv(this, "Abgleich: " + Sync.get(this).status, 14, Ui.onBg(this)); l.addView(t, Ui.lp(this, -1, -2, 22, 14, 22, 0)); }
    }
}
