package de.zeitkreis.app;

import android.os.Bundle;
import android.widget.*;
import java.time.LocalDate;
import java.util.*;

public class SearchActivity extends Base {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout l = page("Suchen");
        EditText in = Ui.input(this, "Titel, Ort oder Beschreibung", "", false);
        l.addView(in, Ui.lp(this, -1, -2, 14, 6, 14, 6));
        LinearLayout r = Ui.col(this);
        l.addView(r);
        LocalDate now = LocalDate.now();
        List<Occ> all = Repo.range(this, now.minusYears(1), now.plusYears(2));
        in.addTextChangedListener(new Ui.Watch(t -> {
            r.removeAllViews();
            String q = t.trim().toLowerCase(Locale.ROOT);
            if (q.length() < 2) return;
            LinearLayout up = null, past = null;
            int n = 0;
            Set<String> seen = new HashSet<>();
            for (Cal c : st.cals()) for (Ev e : st.events(c.id)) if (e.memo && !e.del && e.matches(q) && (e.grp.isEmpty() || seen.add(e.grp))) { if (up == null) { Ui.header(this, r, "Treffer"); up = Ui.card(this, r); } Ui.item(up, "📝 " + e.title, c.name, null, () -> startActivity(EventActivity.intent(this, e, 0))); }
            for (int pass = 0; pass < 2; pass++) {
                LinearLayout k = null;
                List<Occ> s = new ArrayList<>(all);
                Collections.sort(s, (x, y) -> x.d0.compareTo(y.d0));
                if (pass == 1) Collections.reverse(s);
                for (Occ o : s) {
                    if (o.d1.isBefore(now) != (pass == 1) || !(o.title + "\n" + o.loc + "\n" + o.info).toLowerCase(Locale.ROOT).contains(q) || o.ev != null && !o.ev.rrule.isEmpty() && !seen.add(pass + o.ev.id) || n++ > 80) continue;
                    if (k == null) { Ui.header(this, r, pass == 0 ? "Kommend" : "Vergangen"); k = Ui.card(this, r); }
                    String d = Fmt.shortDay(o.d0) + (o.d0.getYear() == now.getYear() ? "" : " " + o.d0.getYear());
                    Ui.item(k, o.title, o.allDay ? d : d + ", " + Fmt.time(o.start), Ui.dot(this, o.color, 12), o.src == Occ.OWN || o.src == Occ.DEVICE || o.src == Occ.DISCOVER ? () -> EventActivity.open(this, o) : null);
                }
            }
            if (r.getChildCount() == 0) r.addView(Ui.tv(this, "Nichts gefunden.", 16, Ui.onBg(this)), Ui.lp(this, -1, -2, 22, 16, 22, 0));
        }));
        in.requestFocus();
    }
}
