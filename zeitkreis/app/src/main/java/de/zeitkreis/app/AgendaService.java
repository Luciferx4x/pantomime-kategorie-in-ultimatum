package de.zeitkreis.app;

import android.content.*;
import android.net.Uri;
import android.widget.*;
import java.time.LocalDate;
import java.util.*;

/** Liefert die Zeilen des Agenda-Widgets. */
public class AgendaService extends RemoteViewsService {
    @Override public RemoteViewsFactory onGetViewFactory(Intent i) { return new F(getApplicationContext(), i.getIntExtra("id", 0)); }
    static final class F implements RemoteViewsFactory {
        final Context c; final int id; List<Object> l = new ArrayList<>();
        F(Context c, int id) { this.c = c; this.id = id; }
        @Override public void onCreate() { }
        @Override public void onDataSetChanged() {
            S.init(c);
            List<Object> n = new ArrayList<>();
            LocalDate a = LocalDate.now(), b = a.plusDays(S.num(Widgets.k(id, "days"), 30));
            List<Occ> all = Repo.range(c, a, b);
            for (LocalDate d = a; !d.isAfter(b) && n.size() < 90; d = d.plusDays(1)) { List<Occ> on = Repo.on(all, d); if (!on.isEmpty()) { n.add(d); n.addAll(on); } }
            l = n;
        }
        @Override public void onDestroy() { }
        @Override public int getCount() { return l.size(); }
        @Override public RemoteViews getViewAt(int p) {
            if (p >= l.size()) return null;
            boolean light = Widgets.lightText(c, id);
            int fg = light ? 0xFFF2F3F7 : 0xFF1B1D26, sub = light ? 0xFFB4B9C8 : 0xFF565B6A;
            float ts = S.num(Widgets.k(id, "text"), 100) / 100f;
            if (l.get(p) instanceof LocalDate) {
                LocalDate d = (LocalDate) l.get(p);
                RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.w_day);
                String[] w = Weather.get(Store.get(c)).get(d);
                v.setTextViewText(R.id.title, (d.equals(LocalDate.now()) ? "Heute" : d.equals(LocalDate.now().plusDays(1)) ? "Morgen" : Fmt.shortDay(d)) + (w == null ? "" : "   " + w[0] + " " + w[1]));
                v.setTextColor(R.id.title, sub); v.setTextViewTextSize(R.id.title, 2, 12.5f * ts);
                return v;
            }
            Occ o = (Occ) l.get(p);
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.w_item);
            v.setInt(R.id.bar, "setColorFilter", o.color);
            v.setTextViewText(R.id.title, (o.pin ? "📌 " : "") + o.title); v.setTextColor(R.id.title, fg); v.setTextViewTextSize(R.id.title, 2, 14.5f * ts);
            v.setTextViewText(R.id.sub, (o.src == Occ.HOLIDAY ? "Feiertag" : Fmt.span(o)) + (o.loc.isEmpty() ? "" : " · " + o.loc)); v.setTextColor(R.id.sub, sub); v.setTextViewTextSize(R.id.sub, 2, 12 * ts);
            if (o.ev != null) v.setOnClickFillInIntent(R.id.root, new Intent().setData(Uri.parse("zk-event:" + o.ev.id + "/" + o.start)).putExtra("cal", o.ev.cal).putExtra("ev", o.ev.id).putExtra("start", o.start));
            else if (o.src == Occ.DEVICE) v.setOnClickFillInIntent(R.id.root, new Intent().putExtra("dev", o.devId).putExtra("start", o.start));
            else if (o.src == Occ.DISCOVER) v.setOnClickFillInIntent(R.id.root, new Intent().putExtra("disc", o.title).putExtra("start", o.start).putExtra("end", o.end).putExtra("loc", o.loc).putExtra("url", o.info));
            return v;
        }
        @Override public RemoteViews getLoadingView() { return null; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public long getItemId(int p) { return p; }
        @Override public boolean hasStableIds() { return false; }
    }
}
