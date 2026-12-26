package de.zeitkreis.app;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CalendarContract;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;

/** Ein Termin im Detail, mit Zusagen und Kommentaren. */
public class EventActivity extends Base {
    private Occ o;
    private String grp = "";

    static Intent intent(Context c, Ev e, long start) { return new Intent(c, EventActivity.class).setData(Uri.parse("zk-event:" + e.id + "/" + start)).putExtra("cal", e.cal).putExtra("ev", e.id).putExtra("start", start); }
    static void open(Context c, Occ o) {
        if (o.ev != null) { c.startActivity(intent(c, o.ev, o.start)); return; }
        if (o.src == Occ.DEVICE) { c.startActivity(new Intent(c, EventActivity.class).putExtra("dev", o.devId).putExtra("start", o.start)); return; }
        c.startActivity(new Intent(c, EventActivity.class).putExtra("disc", o.title).putExtra("start", o.start).putExtra("end", o.end).putExtra("loc", o.loc).putExtra("url", o.info));
    }

    @Override protected void onCreate(Bundle b) { super.onCreate(b); show(); }
    @Override protected void onRestart() { super.onRestart(); show(); }
    @Override public void changed() { if (getCurrentFocus() instanceof EditText && ((EditText) getCurrentFocus()).length() > 0) return; show(); }

    private void show() {
        Intent i = getIntent();
        long start = i.getLongExtra("start", 0);
        o = null;
        if (i.hasExtra("ev")) { Ev e = st.event(i.getStringExtra("cal"), i.getStringExtra("ev")); if ((e == null || e.del) && !grp.isEmpty()) { List<Ev> x = Copies.of(st, grp, null); if (!x.isEmpty()) { e = x.get(0); i.putExtra("cal", e.cal).putExtra("ev", e.id); } } if (e != null && !e.del) { grp = e.grp; o = Repo.occ(e, start == 0 ? e.start : start, st.cal(e.cal)); } }
        else if (i.hasExtra("dev")) o = Device.load(this, i.getLongExtra("dev", 0), start);
        else { o = new Occ(); o.src = Occ.DISCOVER; o.title = i.getStringExtra("disc"); o.start = start; o.end = i.getLongExtra("end", start); o.loc = i.getStringExtra("loc"); o.info = i.getStringExtra("url"); o.color = S.num("discColor", 0xFFF59E0B); }
        if (o == null) { Ui.toast(this, "Diesen Termin gibt es nicht mehr"); finish(); return; }
        o.days(ZoneId.systemDefault());
        Ev e = o.ev;
        Cal cal = e == null ? null : st.cal(e.cal);
        boolean memo = e != null && e.memo;
        int fg = Ui.onBg(this);
        List<View> act = new ArrayList<>();
        if (e != null) { act.add(Ui.icon(this, R.drawable.ic_edit, "Bearbeiten", fg, this::edit)); act.add(Ui.icon(this, R.drawable.ic_delete, "Löschen", fg, this::delete)); }
        if (o.src == Occ.DEVICE && Device.canWrite(this)) { act.add(Ui.icon(this, R.drawable.ic_edit, "Bearbeiten", fg, this::editDevice)); if (Device.writable(this, o.devId)) act.add(Ui.icon(this, R.drawable.ic_delete, "Löschen", fg, this::delete)); }
        LinearLayout l = page(memo ? "Merkzettel" : "Termin", act.toArray(new View[0]));

        LinearLayout c = Ui.card(this, l);
        LinearLayout h = Ui.pad(Ui.col(this), 18, 16);
        View bar = Ui.dot(this, o.color, 6); h.addView(bar, Ui.lp(this, Ui.dp(this, 46), Ui.dp(this, 6), 0, 0, 0, 10));
        h.addView(Ui.bold(Ui.tv(this, (o.pin ? "📌 " : "") + o.title, 24, Ui.text(this))));
        if (!memo) {
            h.addView(Ui.tv(this, (o.multi() ? "" : Fmt.day(o.d0) + (o.d0.getYear() != LocalDate.now().getYear() ? " " + o.d0.getYear() : "") + "\n") + Fmt.span(o), 16, Ui.text(this)), Ui.lp(this, -1, -2, 0, 8, 0, 0));
            h.addView(Ui.tv(this, Fmt.until(o.d0) + (e != null && !e.rrule.isEmpty() ? " · " + Recur.describe(e.rrule) : ""), 14.5f, Ui.sub(this)), Ui.lp(this, -1, -2, 0, 4, 0, 0));
        }
        c.addView(h);
        if (!o.loc.isEmpty()) Ui.item(c, o.loc, "Route anzeigen", null, () -> tryStart(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(o.loc)))));
        String url = e != null ? e.url : o.src == Occ.DISCOVER ? o.info : "";
        Discover.Item fee = o.src == Occ.DISCOVER ? Discover.find(st, url, o.start) : new Discover.Item();
        if (!fee.cost().isEmpty() && !fee.title.isEmpty()) Ui.item(c, "🎟️  " + fee.cost(), fee.fees.isEmpty() ? fee.price.isEmpty() ? "Die Quelle nennt keinen. Vielleicht steht er hinter dem Link" : "Eintritt" : fee.fees.replace("; ", "\n"), null, null);
        if (!url.isEmpty()) Ui.item(c, "Link öffnen", url, null, () -> tryStart(new Intent(Intent.ACTION_VIEW, Uri.parse(url.contains("://") ? url : "https://" + url))));
        if (!o.info.isEmpty() && o.src != Occ.DISCOVER) { Ui.divider(c); TextView t = Ui.pad(Ui.tv(this, o.info, 15.5f, Ui.text(this)), 16, 12); t.setTextIsSelectable(true); t.setAutoLinkMask(android.text.util.Linkify.WEB_URLS | android.text.util.Linkify.PHONE_NUMBERS); t.setText(o.info); c.addView(t); }
        if (e != null && !e.pics.isEmpty()) c.addView(Pics.strip(this, e.pics, cal != null && cal.shared(), n -> startActivity(PicActivity.intent(this, e.pics, n)), null), Ui.lp(this, -1, -2, 16, 4, 16, 14));
        if (e != null && !e.rem.isEmpty()) { StringBuilder s = new StringBuilder(); for (int m : e.rem) s.append(s.length() > 0 ? ", " : "").append(Fmt.rem(m)); Ui.item(c, "Erinnerung", s.toString(), null, null); }
        if (e != null && e.push) Ui.item(c, "Wird noch an TimeTree gesendet", TimeTree.problem.isEmpty() ? null : TimeTree.problem, null, null);
        if (cal != null) Ui.item(c, cal.emoji + "  " + cal.name, e.byName.isEmpty() ? null : "Eingetragen von " + Cal.who(cal, e.by, e.byName), null, null);
        if (e != null) for (Ev x : Copies.of(st, e)) { Cal k = st.cal(x.cal); if (k != null && k != cal) Ui.item(c, "Auch in  " + k.emoji + "  " + k.name, k.shared() ? "Tippen für Zusagen und Kommentare dort" : null, null, k.shared() ? () -> { i.putExtra("cal", x.cal).putExtra("ev", x.id); show(); } : null); }
        String g0 = e != null ? e.grp : o.src == Occ.DEVICE ? Copies.groupOf(this, o.devId) : "";
        if (!g0.isEmpty()) { Map<Long, Long> d = Copies.device(this, g0); for (Device.DCal k : Device.calendars(this)) if (d.containsKey(k.id) && d.get(k.id) != o.devId) Ui.item(c, "Auch in  📱  " + k.name, null, null, null); }

        if (e != null && cal != null && cal.shared() && !memo) {
            Ui.header(this, l, "Wer kommt?");
            LinearLayout g = Ui.card(this, l);
            LinearLayout r = Ui.pad(Ui.row(this), 12, 12);
            String mine = e.going.containsKey(S.myId()) ? e.going.get(S.myId()).split("\t")[0] : "";
            for (String[] x : new String[][]{{"ja", "👍 Ja"}, {"vielleicht", "🤔 Vielleicht"}, {"nein", "👎 Nein"}}) {
                LinearLayout.LayoutParams p = Ui.lp(0, -2, 1); p.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
                TextView t = Ui.button(this, x[1], mine.equals(x[0]), () -> { long at = System.currentTimeMillis(); for (Ev q : Copies.of(st, e)) { Cal k = st.cal(q.cal); if (k == null || !k.shared()) continue; Ev n = q.copy(); n.going.put(S.myId(), x[0] + "\t" + S.myName().replace("\t", " ") + "\t" + at); st.touch(n); } });
                t.setTextSize(13.5f); t.setPadding(2, 0, 2, 0); r.addView(t, p);
            }
            g.addView(r);
            for (Map.Entry<String, String> x : e.going.entrySet()) { String[] v = x.getValue().split("\t"); if (v.length > 1) Ui.item(g, Cal.who(cal, x.getKey(), v[1]), null, Ui.tv(this, v[0].equals("ja") ? "👍" : v[0].equals("nein") ? "👎" : "🤔", 18, Ui.text(this)), null); }
        }
        if (e != null) {
            Ui.header(this, l, cal != null && cal.shared() ? "Kommentare" : "Notizen dazu");
            LinearLayout g = Ui.card(this, l);
            for (Ev.Note n : e.comments) Ui.item(g, n.text, Cal.who(cal, n.by, n.name) + " · " + Fmt.ago(n.at), null, null);
            LinearLayout r = Ui.pad(Ui.row(this), 12, 10);
            EditText in = Ui.input(this, "Schreib etwas ...", "", true);
            r.addView(in, Ui.lp(0, -2, 1));
            r.addView(Ui.icon(this, R.drawable.ic_send, "Senden", Ui.readable(Ui.accent(), Ui.dark(this)), () -> {
                String t = in.getText().toString().trim();
                if (t.isEmpty()) return;
                in.setText("");
                Ev x = st.event(e.cal, e.id).copy();
                Ev.Note n = new Ev.Note(); n.id = UUID.randomUUID().toString().substring(0, 12); n.by = S.myId(); n.name = S.myName(); n.text = t; n.at = System.currentTimeMillis();
                x.comments.add(n); st.touch(x); show();
            }));
            g.addView(r);
        }

        LinearLayout a = Ui.card(this, l);
        if (o.src == Occ.DISCOVER) Ui.item(a, "In meinen Kalender übernehmen", null, null, () -> startActivity(edit(ev())));
        if (memo) Ui.item(a, "Termin daraus machen", null, null, () -> startActivity(new Intent(this, EditActivity.class).putExtra("cal", e.cal).putExtra("ev", e.id).putExtra("memoToEvent", true)));
        else {
            Ui.item(a, "Als Text teilen", "WhatsApp, Mail, SMS ...", null, () -> tryStart(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text()), "Teilen")));
            Ui.item(a, "Als Kalenderdatei teilen", "Lässt sich in jeder Kalender-App öffnen", null, () -> tryStart(Files.shareIcs(this, o.title, Collections.singletonList(ev()))));
        }
        if (e != null && !e.orig.isEmpty() && !e.orig.equals("-")) Ui.item(a, "Original wiederherstellen", "Verwirft deine Änderungen an diesem Termin", null, () -> st.original(e.cal, e.id));
        if (e != null && !memo) {
            Ui.item(a, "Kopieren", null, null, () -> startActivity(edit(e)));
            if (Device.canWrite(this)) Ui.item(a, "In Google, Samsung ... kopieren", "Kalender auf diesem Handy", null, this::toDevice);
        }
    }
    private String text() { return o.title + "\n" + (o.multi() ? "" : Fmt.day(o.d0) + " " + o.d0.getYear() + ", ") + Fmt.span(o) + (o.loc.isEmpty() ? "" : "\n" + o.loc) + (o.ev != null && !o.ev.url.isEmpty() ? "\n" + o.ev.url : o.src == Occ.DISCOVER && !o.info.isEmpty() ? "\n" + o.info : ""); }
    private Ev ev() {
        if (o.ev != null) return o.ev;
        if (o.src == Occ.DEVICE) { Ev e = Device.event(this, o.devId); if (e != null) return e; }
        Ev e = new Ev(); e.title = o.title; e.loc = o.loc; e.start = o.start; e.end = o.end; e.allDay = o.allDay; if (o.src == Occ.DISCOVER) { e.url = o.info; String p = Discover.find(st, o.info, o.start).price; if (!p.isEmpty()) e.note = "Eintritt: " + p; } else e.note = o.info; return e;
    }
    private Intent edit(Ev e) { return new Intent(this, EditActivity.class).putExtra("json", e.json().toString()).putExtra("cal", e.cal).putExtra("start", o.start); }
    /** Manche Kalender erlauben keine Änderung, etwa Feiertage oder nur freigegebene. Dann entsteht eine eigene Kopie. */
    private void editDevice() {
        if (Device.writable(this, o.devId)) { startActivity(new Intent(this, EditActivity.class).putExtra("dev", o.devId).putExtra("occ", o.start)); return; }
        Ev e = Device.event(this, o.devId);
        if (e == null) return;
        Ui.confirm(this, "Eigene Kopie bearbeiten?", "„" + e.byName + "“ erlaubt keine Änderungen. Kalenda kann eine Kopie in deinem eigenen Kalender anlegen, das Original bleibt daneben stehen.", "Kopie", () -> { e.cal = ""; e.color = 0; startActivity(edit(e)); });
    }
    private void edit() { startActivity(new Intent(this, EditActivity.class).putExtra("cal", o.ev.cal).putExtra("ev", o.ev.id).putExtra("occ", o.start)); }

    private void toDevice() {
        List<Device.DCal> l = new ArrayList<>();
        List<String> n = new ArrayList<>();
        for (Device.DCal d : Device.calendars(this)) if (d.write) { l.add(d); n.add(d.name + (d.account.equals(d.name) ? "" : " (" + d.account + ")")); }
        if (l.isEmpty()) { Ui.toast(this, "Auf dem Handy ist kein beschreibbarer Kalender eingerichtet"); return; }
        Ui.choose(this, "Kopieren nach", n, -1, k -> { try { Device.insert(this, l.get(k).id, o.ev); Ui.toast(this, "Kopiert nach „" + l.get(k).name + "“"); st.changed(); } catch (RuntimeException x) { Ui.toast(this, "Der Kalender hat den Termin nicht angenommen"); } });
    }
    private String many(String g) {
        int n = Copies.of(st, g, null).size() + Copies.device(this, g).size();
        return n < 2 ? "" : "\n\nEr steht in " + n + " Kalendern und verschwindet aus allen. Soll er nur aus einem heraus, tippe auf Bearbeiten und nimm dort das Häkchen weg.";
    }
    private void delete() {
        String g = o.ev != null ? o.ev.grp : Copies.groupOf(this, o.devId);
        if (o.src == Occ.DEVICE) { Ui.confirm(this, "Termin löschen?", "Er wird auch in der App gelöscht, aus der er stammt. Bei einer Serie sind das alle Termine." + many(g), "Löschen", () -> { st.listen(this, false); Copies.delete(st, g, null, o.devId); finish(); }); return; }
        Ev e = o.ev;
        if (e.rrule.isEmpty()) { Cal c = st.cal(e.cal); Ui.confirm(this, "Löschen?", (c != null && c.shared() ? "„" + e.title + "“ verschwindet bei allen Mitgliedern." : TimeTree.writes(this, c) && !e.orig.equals("-") ? "„" + e.title + "“ wird auch in TimeTree gelöscht, bei allen Mitgliedern." : "„" + e.title + "“ wird gelöscht.") + many(g), "Löschen", () -> { st.listen(this, false); Copies.delete(st, g, e, 0); finish(); }); return; }
        Ui.choose(this, TimeTree.writes(this, st.cal(e.cal)) ? "Serie löschen, auch in TimeTree" : "Serie löschen", Arrays.asList("Nur diesen Termin", "Diesen und alle folgenden", "Ganze Serie"), -1, k -> {
            st.listen(this, false);
            Ev n = e.copy();
            if (k == 0) { n.ex.add(o.start); st.save(n); } else if (k == 1 && o.start > e.start) { n.rrule = Recur.endBefore(e.rrule, o.start); st.save(n); } else Copies.delete(st, g, e, 0);
            finish();
        });
    }
}
