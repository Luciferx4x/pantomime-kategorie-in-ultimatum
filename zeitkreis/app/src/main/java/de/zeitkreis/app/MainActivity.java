package de.zeitkreis.app;

import android.*;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.temporal.*;
import java.util.*;
import org.json.*;

public class MainActivity extends Base {
    private static final String[] VIEWS = {"Monat", "Woche", "3 Tage", "Tag", "Agenda", "Jahr"};
    private int tab, view;
    private LocalDate day = LocalDate.now();
    private FrameLayout body;
    private TextView title;
    private LinearLayout tabs, note;
    private int agendaDays = 45, scrollY = -1;
    private String discCity = "", scrollKey = "";
    private boolean scrolled;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        view = S.num("startView", 0);
        if (b != null) { tab = b.getInt("tab"); view = b.getInt("view"); day = LocalDate.ofEpochDay(b.getLong("day")); }
        build();
        if (b == null) handle(getIntent());
        if (!S.on("welcomed", false)) startActivity(new Intent(this, WelcomeActivity.class));
        else if (S.on("device", true) && !S.on("tmp_calAsked", false)) { S.put("tmp_calAsked", true); need(st::changed, CAL); }
    }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putInt("tab", tab); b.putInt("view", view); b.putLong("day", day.toEpochDay()); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); handle(i); }
    @Override protected void onResume() { super.onResume(); refresh(); }
    @Override public void changed() { refresh(); }
    @Override public void onBackPressed() {
        if (tab != 0) { tab = 0; build(); } else if (view != S.num("startView", 0)) { view = S.num("startView", 0); build(); } else super.onBackPressed();
    }

    // ---- Aufrufe von außen ----
    private void handle(Intent i) {
        if (i == null) return;
        if (i.hasExtra("day")) { day = LocalDate.ofEpochDay(i.getLongExtra("day", day.toEpochDay())); tab = 0; if (view == 5) view = 0; build(); if (view == 0) daySheet(day); return; }
        String a = i.getAction();
        Uri u = i.getData();
        if (Intent.ACTION_SEND.equals(a)) {
            @SuppressWarnings("deprecation") Uri s = i.getParcelableExtra(Intent.EXTRA_STREAM);
            String t = i.getStringExtra(Intent.EXTRA_TEXT);
            if (s != null) importFrom(s);
            else if (t != null) { if (Sync.keyFrom(t) != null) CalActivity.join(this, t); else { Intent e = new Intent(this, EditActivity.class); e.putExtra("quick", t.length() > 200 ? t.substring(0, 200) : t); if (t.length() > 200) e.putExtra("note", t); startActivity(e); } }
        } else if (u != null && Intent.ACTION_VIEW.equals(a)) {
            String sc = "" + u.getScheme();
            if (sc.equals("zeitkreis")) CalActivity.join(this, u.toString());
            else if (sc.startsWith("webcal")) CalActivity.subscribe(this, u.toString(), "");
            else if ("com.android.calendar".equals(u.getHost())) {
                List<String> p = u.getPathSegments();
                try {
                    if (p.size() > 1 && p.get(0).equals("time")) { day = Instant.ofEpochMilli(Long.parseLong(p.get(1))).atZone(ZoneId.systemDefault()).toLocalDate(); tab = 0; build(); }
                    else if (p.size() > 1 && p.get(0).equals("events")) startActivity(new Intent(this, EventActivity.class).putExtra("dev", Long.parseLong(p.get(1))).putExtra("start", i.getLongExtra("beginTime", 0)));
                } catch (NumberFormatException ignored) { }
            } else importFrom(u);
        }
        setIntent(new Intent());
    }
    void importFrom(Uri u) {
        Net.bg.execute(() -> {
            try (java.io.InputStream in = getContentResolver().openInputStream(u)) {
                String t = new String(Net.all(in, 60 << 20), java.nio.charset.StandardCharsets.UTF_8);
                runOnUiThread(() -> importText(t));
            } catch (Exception | OutOfMemoryError e) { Ui.toast(this, "Datei lässt sich nicht lesen"); }
        });
    }
    void importText(String t) {
        if (isFinishing()) return;
        if (t.trim().startsWith("{")) { Ui.confirm(this, "Sicherung einspielen?", "Kalender, Termine und Einstellungen aus der Datei werden mit den vorhandenen zusammengeführt.", "Einspielen", () -> { try { st.restore(t); Holidays.clear(); relook(); recreate(); } catch (JSONException e) { Ui.toast(this, "Das ist keine Zeitkreis-Sicherung"); } }); return; }
        List<Ev> l = Ics.parse(t);
        if (l.isEmpty()) { Ui.toast(this, "In der Datei sind keine Termine"); return; }
        List<Cal> c = st.writable();
        List<String> n = new ArrayList<>();
        for (Cal x : c) n.add(x.emoji + "  " + x.name);
        n.add("➕  Neuer Kalender");
        Ui.choose(this, l.size() == 1 ? "„" + l.get(0).title + "“ speichern in" : l.size() + " Termine speichern in", n, -1, k -> {
            Cal x;
            if (k < c.size()) x = c.get(k); else { x = new Cal(); x.name = "Importiert"; x.emoji = "📥"; x.color = Ui.PALETTE[3]; st.putCal(x, true); }
            for (Ev e : l) { e.by = S.myId(); e.byName = S.myName(); }
            int q = st.importAll(x.id, l, false);
            Ui.toast(this, q + " neue Termine in „" + x.name + "“");
            day = Instant.ofEpochMilli(l.get(0).start).atZone(ZoneId.systemDefault()).toLocalDate(); tab = 0; build();
        });
    }

    // ---- Aufbau ----
    private void build() {
        root.removeAllViews();
        int fg = Ui.onBg(this);
        LinearLayout h = Ui.row(this);
        title = Ui.bold(Ui.tv(this, "", 21, fg));
        title.setMaxLines(1); title.setEllipsize(TextUtils.TruncateAt.END); title.setGravity(Gravity.CENTER_VERTICAL); title.setPadding(Ui.dp(this, 14), 0, 0, 0);
        h.addView(title, Ui.lp(0, Ui.M, 1));
        if (tab == 0) {
            title.setOnClickListener(v -> new DatePickerDialog(this, (p, y, m, d) -> { day = LocalDate.of(y, m + 1, d); refresh(); }, day.getYear(), day.getMonthValue() - 1, day.getDayOfMonth()).show());
            h.addView(Ui.icon(this, R.drawable.ic_today, "Heute", fg, () -> { day = LocalDate.now(); agendaDays = 45; scrollY = -1; refresh(); }));
            h.addView(Ui.icon(this, R.drawable.ic_view, "Ansicht wählen", fg, () -> Ui.choose(this, "Ansicht", Arrays.asList(VIEWS), view, k -> { view = k; scrollY = -1; refresh(); })));
            h.addView(Ui.icon(this, R.drawable.ic_layers, "Kalender ein- und ausblenden", fg, this::filter));
        }
        if (tab == 0 || tab == 1) h.addView(Ui.icon(this, R.drawable.ic_search, "Suchen", fg, () -> go(SearchActivity.class)));
        if (tab == 2) h.addView(Ui.icon(this, R.drawable.ic_refresh, "Neu laden", fg, this::loadDiscover));
        root.addView(h, Ui.lp(this, Ui.M, Ui.dp(this, 56), 4, 0, 4, 0));

        note = Ui.col(this); root.addView(note, Ui.lp(this, Ui.M, Ui.W, 0, 0, 0, 0));
        FrameLayout f = new FrameLayout(this);
        body = new Swipe(this);
        f.addView(body, new FrameLayout.LayoutParams(-1, -1));
        if (tab < 2) {
            ImageView add = Ui.icon(this, R.drawable.ic_add, tab == 0 ? "Neuer Termin" : "Neuer Merkzettel", Ui.on(Ui.accent()), () -> { if (tab == 0) newEvent(day, null); else startActivity(new Intent(this, EditActivity.class).putExtra("memo", true)); });
            float r = Math.min(Ui.radius(this) + Ui.dp(this, 4), Ui.dp(this, 29));
            add.setBackground(Ui.press(this, Ui.round(Ui.accent(), r), r));
            add.setElevation(Ui.dp(this, 5));
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Ui.dp(this, 58), Ui.dp(this, 58), Gravity.BOTTOM | Gravity.END);
            p.setMargins(0, 0, Ui.dp(this, 16), Ui.dp(this, 14));
            f.addView(add, p);
        }
        root.addView(f, Ui.lp(Ui.M, 0, 1));

        tabs = Ui.row(this);
        tabs.setBackgroundColor(Ui.cardAlpha(this));
        String[] n = {"Kalender", "Merkliste", "Entdecken", "Neues", "Mehr"};
        int[] ic = {R.drawable.ic_calendar, R.drawable.ic_check, R.drawable.ic_place, R.drawable.ic_bell, R.drawable.ic_settings};
        for (int i = 0; i < 5; i++) {
            int k = i;
            LinearLayout t = Ui.col(this);
            t.setGravity(Gravity.CENTER);
            int c = i == tab ? Ui.readable(Ui.accent(), Ui.dark(this)) : Ui.sub(this);
            ImageView im = new ImageView(this); im.setImageResource(ic[i]); im.setColorFilter(c);
            t.addView(im, new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)));
            TextView x = Ui.tv(this, n[i], 11.5f, c); x.setMaxLines(1); x.setGravity(Gravity.CENTER); if (i == tab) Ui.bold(x);
            t.addView(x);
            t.setBackground(Ui.press(this, null, Ui.dp(this, 12)));
            t.setSelected(i == tab);
            t.setOnClickListener(v -> { if (tab != k) { tab = k; scrollY = -1; if (k == 3) S.p.edit().putLong("tmp_seen", System.currentTimeMillis()).apply(); build(); } });
            tabs.addView(t, Ui.lp(0, Ui.dp(this, 60), 1));
        }
        root.addView(tabs, new LinearLayout.LayoutParams(Ui.M, Ui.W));
        refresh();
    }

    void refresh() {
        if (body == null) return;
        View old = body.getChildCount() > 0 ? body.findViewWithTag("scroll") : null;
        String key = tab + "/" + view + "/" + discCity;
        if (!key.equals(scrollKey)) scrollY = -1; else if (old != null && scrolled) scrollY = old.getScrollY();
        scrollKey = key; scrolled = false;
        body.removeAllViews();
        View v = tab == 0 ? calendar() : tab == 1 ? memos() : tab == 2 ? discover() : tab == 3 ? feed() : more();
        body.addView(v, new FrameLayout.LayoutParams(-1, -1));
        banner();
        View s = body.findViewWithTag("scroll");
        if (s != null) { int y = Math.max(0, scrollY); s.post(() -> { s.setScrollY(y); if (s.getParent() != null) scrolled = true; }); }
    }
    /** Bleibt oben stehen, bis das Update installiert ist. */
    void banner() {
        note.removeAllViews();
        Updater.Info i = Updater.pending(this);
        if (i == null) return;
        LinearLayout r = Ui.item(Ui.card(this, note), "⬆️  Version " + i.name + " ist da", i.notes.isEmpty() ? "Tippen zum Installieren" : i.notes, null, () -> Updater.start(this, i));
        r.addView(Ui.button(this, "Installieren", true, () -> Updater.start(this, i)), Ui.lp(this, -2, -2, 8, 0, 0, 0));
    }
    private LinearLayout scroll(FrameLayout[] out) {
        ScrollView s = new ScrollView(this);
        s.setTag("scroll"); s.setClipToPadding(false);
        LinearLayout l = Ui.col(this);
        l.setPadding(0, 0, 0, Ui.dp(this, 90));
        s.addView(l);
        out[0] = s;
        return l;
    }
    private void empty(LinearLayout l, String emoji, String t, String s) {
        TextView e = Ui.tv(this, emoji, 44, Ui.onBg(this)); e.setGravity(Gravity.CENTER); l.addView(e, Ui.lp(this, Ui.M, Ui.W, 0, 50, 0, 8));
        TextView a = Ui.bold(Ui.tv(this, t, 18, Ui.onBg(this))); a.setGravity(Gravity.CENTER); l.addView(a, Ui.lp(this, Ui.M, Ui.W, 30, 0, 30, 6));
        TextView b = Ui.tv(this, s, 15, Ui.onBg(this)); b.setAlpha(.8f); b.setGravity(Gravity.CENTER); l.addView(b, Ui.lp(this, Ui.M, Ui.W, 34, 0, 34, 14));
    }

    // ---- Kalender ----
    private void step(int dir) {
        if (tab != 0 || view == 4) return;
        day = view == 0 ? day.withDayOfMonth(1).plusMonths(dir) : view == 1 ? day.plusWeeks(dir) : view == 2 ? day.plusDays(3L * dir) : view == 3 ? day.plusDays(dir) : day.plusYears(dir);
        if (view == 0 && YearMonth.from(day).equals(YearMonth.now())) day = LocalDate.now();
        refresh();
        body.setTranslationX(dir * body.getWidth() * .25f); body.setAlpha(.3f);
        body.animate().translationX(0).alpha(1).setDuration(170).start();
    }
    private View calendar() {
        title.setText(view == 5 ? "" + day.getYear() : view == 3 ? Fmt.shortDay(day) : Fmt.month(YearMonth.from(day)));
        LinearLayout l = Ui.col(this);
        LinearLayout card = Ui.col(this);
        card.setBackground(Ui.round(Ui.cardAlpha(this), Ui.radius(this))); card.setClipToOutline(true);
        if (view == 0) {
            MonthDraw m = MonthDraw.of(this, Ui.dark(this));
            m.month(YearMonth.from(day)); m.sel = day.equals(LocalDate.now()) ? null : day;
            m.occ = Repo.range(this, m.first, m.first.plusDays(m.rows * 7L - 1)); m.weather = Weather.get(st);
            MonthView v = new MonthView(this, m);
            v.tap = d -> { day = d; m.sel = d; v.invalidate(); daySheet(d); };
            v.hold = d -> newEvent(d, null);
            card.addView(v, new LinearLayout.LayoutParams(-1, -1));
        } else if (view == 4) return agenda();
        else if (view == 5) return year();
        else days(card, view == 1 ? 7 : view == 2 ? 3 : 1);
        l.addView(card, Ui.lp(this, -1, -1, 8, 0, 8, 8));
        return l;
    }
    private void days(LinearLayout card, int n) {
        LocalDate from = n == 7 ? day.with(TemporalAdjusters.previousOrSame(S.weekStart())) : day;
        List<Occ> occ = Repo.range(this, from, from.plusDays(n - 1));
        DayView v = new DayView(this, from, n, occ);
        v.create = t -> { Intent i = new Intent(this, EditActivity.class); i.putExtra("start", t); startActivity(i); };
        LinearLayout h = new LinearLayout(this);
        h.addView(new View(this), new LinearLayout.LayoutParams((int) v.gut, 1));
        Map<LocalDate, String[]> wt = Weather.get(st);
        for (int i = 0; i < n; i++) {
            LocalDate d = from.plusDays(i);
            LinearLayout c = Ui.col(this);
            c.setPadding(1, Ui.dp(this, 6), 1, Ui.dp(this, 4));
            boolean td = d.equals(LocalDate.now());
            String w = d.getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT, Fmt.DE).replace(".", "");
            TextView t = Ui.bold(Ui.tv(this, n == 1 ? Fmt.day(d) : w + (n == 7 ? "\n" : " ") + d.getDayOfMonth(), n == 7 ? 12.5f : 15, td ? Ui.readable(Ui.accent(), Ui.dark(this)) : Ui.text(this)));
            t.setGravity(Gravity.CENTER); c.addView(t);
            if (wt.get(d) != null) { TextView q = Ui.tv(this, wt.get(d)[0] + (n < 7 ? " " + wt.get(d)[1] + " / " + wt.get(d)[2] : ""), 12, Ui.sub(this)); q.setGravity(Gravity.CENTER); c.addView(q); }
            for (Occ o : Repo.on(occ, d)) if (DayView.band(o)) {
                TextView b = Ui.tv(this, o.title, n == 7 ? 10 : 13, Ui.on(o.color));
                b.setMaxLines(1); b.setEllipsize(n == 7 ? null : TextUtils.TruncateAt.END); b.setPadding(Ui.dp(this, 4), Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2));
                b.setBackground(Ui.round(o.color, Ui.dp(this, 5)));
                b.setOnClickListener(x -> EventActivity.open(this, o));
                c.addView(b, Ui.lp(this, -1, -2, 1, 1, 1, 1));
            }
            if (n > 1) c.setOnClickListener(x -> { day = d; daySheet(d); });
            h.addView(c, Ui.lp(0, -2, 1));
        }
        card.addView(h);
        View line = new View(this); line.setBackgroundColor(Ui.line(this)); card.addView(line, new LinearLayout.LayoutParams(-1, Ui.dp(this, 1)));
        ScrollView s = new ScrollView(this);
        s.setTag("scroll"); s.addView(v);
        if (scrollY < 0) scrollY = (int) (Math.max(0, Math.min(LocalTime.now().getHour() - 2, 14)) * v.hour);
        card.addView(s, Ui.lp(-1, 0, 1));
    }
    private View agenda() {
        title.setText("Agenda");
        FrameLayout[] f = new FrameLayout[1];
        LinearLayout l = scroll(f);
        LocalDate to = day.plusDays(agendaDays);
        List<Occ> occ = Repo.range(this, day, to);
        Map<LocalDate, String[]> wt = Weather.get(st);
        int n = 0;
        for (LocalDate d = day; !d.isAfter(to); d = d.plusDays(1)) {
            List<Occ> on = Repo.on(occ, d);
            if (on.isEmpty()) continue;
            String[] w = wt.get(d);
            String r = d.equals(LocalDate.now()) ? "Heute, " : d.equals(LocalDate.now().plusDays(1)) ? "Morgen, " : "";
            Ui.header(this, l, r + Fmt.day(d) + (d.getYear() != LocalDate.now().getYear() ? " " + d.getYear() : "") + (w == null ? "" : "   " + w[0] + " " + w[1]));
            LinearLayout c = Ui.card(this, l);
            for (Occ o : on) { Ui.occ(this, c, o, null); n++; }
        }
        if (n == 0) empty(l, "🌤️", "Alles frei", "In den nächsten " + agendaDays + " Tagen steht nichts an.");
        l.addView(Ui.button(this, "Weitere Tage laden", false, () -> { agendaDays += 60; refresh(); }), Ui.lp(this, -1, -2, 14, 12, 14, 0));
        return f[0];
    }
    private View year() {
        FrameLayout[] f = new FrameLayout[1];
        LinearLayout l = scroll(f);
        int y = day.getYear();
        Set<LocalDate> hol = new HashSet<>();
        for (Holidays.Day d : Holidays.year(st, y)) if (d.src == Occ.HOLIDAY) hol.add(d.from);
        Set<LocalDate> busy = new HashSet<>();
        for (Occ o : Repo.range(this, LocalDate.of(y, 1, 1), LocalDate.of(y, 12, 31))) if (o.src == Occ.OWN || o.src == Occ.DEVICE) for (LocalDate d = o.d0; !d.isAfter(o.d1) && d.getYear() <= y; d = d.plusDays(1)) busy.add(d);
        for (int r = 0; r < 4; r++) {
            LinearLayout row = new LinearLayout(this);
            for (int i = 0; i < 3; i++) {
                YearMonth m = YearMonth.of(y, r * 3 + i + 1);
                MiniMonth v = new MiniMonth(this, m, hol, busy);
                v.setBackground(Ui.press(this, Ui.round(Ui.cardAlpha(this), Ui.radius(this)), Ui.radius(this)));
                v.setOnClickListener(x -> { day = m.equals(YearMonth.now()) ? LocalDate.now() : m.atDay(1); view = 0; refresh(); });
                LinearLayout.LayoutParams p = Ui.lp(0, Ui.dp(this, 142), 1); p.setMargins(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
                row.addView(v, p);
            }
            l.addView(row, Ui.lp(this, -1, -2, 7, 0, 7, 0));
        }
        return f[0];
    }
    private static final class MiniMonth extends View {
        final YearMonth m; final Set<LocalDate> hol, busy; final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        MiniMonth(Context c, YearMonth m, Set<LocalDate> h, Set<LocalDate> b) { super(c); this.m = m; hol = h; busy = b; setContentDescription(Fmt.month(m)); }
        @Override protected void onDraw(Canvas k) {
            Context c = getContext(); float d = getResources().getDisplayMetrics().density, cw = (getWidth() - 12 * d) / 7, ch = (getHeight() - 32 * d) / 6;
            p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextSize(13 * d); p.setTextAlign(Paint.Align.LEFT); p.setColor(m.equals(YearMonth.now()) ? Ui.readable(Ui.accent(), Ui.dark(c)) : Ui.text(c));
            k.drawText(m.getMonth().getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, Fmt.DE), 9 * d, 19 * d, p);
            p.setTypeface(Typeface.DEFAULT); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(9.5f * d);
            LocalDate a = m.atDay(1).with(TemporalAdjusters.previousOrSame(S.weekStart()));
            for (int i = 0; i < 42; i++) {
                LocalDate t = a.plusDays(i);
                if (t.getMonthValue() != m.getMonthValue()) continue;
                float x = 6 * d + cw * (i % 7 + .5f), y = 26 * d + ch * (i / 7 + .5f);
                if (t.equals(LocalDate.now())) { p.setColor(Ui.accent()); k.drawCircle(x, y, 7.5f * d, p); p.setColor(Ui.on(Ui.accent())); }
                else if (hol.contains(t) || t.getDayOfWeek() == DayOfWeek.SUNDAY) p.setColor(Ui.readable(0xFFE5484D, Ui.dark(c))); else p.setColor(Ui.text(c));
                k.drawText("" + t.getDayOfMonth(), x, y + 3.4f * d, p);
                if (busy.contains(t)) { p.setColor(Ui.accent()); k.drawCircle(x, y + 7 * d, 1.5f * d, p); }
            }
        }
    }

    private void newEvent(LocalDate d, String quick) {
        Intent i = new Intent(this, EditActivity.class);
        LocalTime t = LocalTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0);
        if (!d.equals(LocalDate.now())) t = LocalTime.of(S.num("newHour", 12), 0); else if (t.getHour() == 0) t = LocalTime.of(23, 0);
        i.putExtra("start", d.atTime(t).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
        startActivity(i);
    }
    private void daySheet(LocalDate d) {
        Ui.Sheet s = Ui.sheet(this, Fmt.day(d) + (d.getYear() != LocalDate.now().getYear() ? " " + d.getYear() : ""));
        String[] w = Weather.get(st).get(d);
        s.box.addView(Ui.tv(this, Fmt.until(d) + " · Woche " + d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) + (w == null ? "" : " · " + w[0] + " " + w[1] + " / " + w[2]), 14, Ui.sub(this)), Ui.lp(this, -1, -2, 20, 0, 20, 8));
        List<Occ> l = Repo.range(this, d, d);
        for (Occ o : l) Ui.occ(this, s.box, o, s::close);
        if (l.isEmpty()) s.box.addView(Ui.tv(this, "Noch nichts geplant.", 15.5f, Ui.sub(this)), Ui.lp(this, -1, -2, 20, 6, 20, 6));
        s.box.addView(Ui.button(this, "Neuer Termin", true, () -> { s.close(); newEvent(d, null); }), Ui.lp(this, -1, -2, 16, 14, 16, 4));
    }

    private void filter() {
        Ui.Sheet s = Ui.sheet(this, "Kalender");
        for (Cal c : st.cals()) {
            Ui.toggle(s.box, c.emoji + "  " + c.name, c.shared() ? "Gemeinsam · " + (c.members.size() + 1) + (c.members.isEmpty() ? " Mitglied" : " Mitglieder") : c.sub() ? "Abo" : "Nur auf diesem Handy", c.visible, on -> { c.visible = on; st.putCal(c, false); })
                    .addView(Ui.dot(this, c.color, 12), 0, Ui.lp(this, Ui.dp(this, 12), Ui.dp(this, 12), 0, 0, 12, 0));
        }
        for (Device.DCal c : Device.calendars(this)) Ui.toggle(s.box, c.name, c.account, c.visible, on -> { S.toggle("devHidden", "" + c.id); st.changed(); }).addView(Ui.dot(this, c.color, 12), 0, Ui.lp(this, Ui.dp(this, 12), Ui.dp(this, 12), 0, 0, 12, 0));
        Ui.toggle(s.box, "Feiertage", Holidays.name(Holidays.COUNTRIES, S.country()) + (S.region().isEmpty() ? "" : ", " + Holidays.name(Holidays.regions(S.country()), S.region())), S.on("holidays", true), on -> { S.put("holidays", on); Holidays.clear(); st.changed(); });
        Ui.toggle(s.box, "Schulferien", null, S.on("school", false), on -> { S.put("school", on); Holidays.clear(); st.changed(); Net.bg.execute(() -> Holidays.fetch(st, day.getYear())); });
        Ui.toggle(s.box, "Besondere Tage", "Advent, Muttertag, Zeitumstellung ...", S.on("special", true), on -> { S.put("special", on); Holidays.clear(); st.changed(); });
        Ui.toggle(s.box, "Events aus der Umgebung", null, S.on("discInCal", true), on -> { S.put("discInCal", on); st.changed(); });
        s.box.addView(Ui.button(this, "Kalender verwalten und teilen", true, () -> { s.close(); go(CalsActivity.class); }), Ui.lp(this, -1, -2, 16, 14, 16, 4));
    }

    // ---- Merkliste ----
    private View memos() {
        title.setText("Merkliste");
        FrameLayout[] f = new FrameLayout[1];
        LinearLayout l = scroll(f);
        int n = 0;
        for (Cal c : st.cals()) {
            List<Ev> m = new ArrayList<>();
            for (Ev e : st.events(c.id)) if (e.memo && !e.del) m.add(e);
            if (m.isEmpty()) continue;
            Collections.sort(m, (a, b) -> a.done != b.done ? a.done ? 1 : -1 : a.pin != b.pin ? a.pin ? -1 : 1 : Long.compare(b.upd, a.upd));
            Ui.header(this, l, c.emoji + "  " + c.name);
            LinearLayout k = Ui.card(this, l);
            for (Ev e : m) {
                n++;
                CheckBox b = new CheckBox(this);
                b.setChecked(e.done); b.setButtonTintList(android.content.res.ColorStateList.valueOf(e.color != 0 ? e.color : c.color)); b.setMinimumWidth(Ui.dp(this, 48)); b.setMinimumHeight(Ui.dp(this, 48)); b.setContentDescription("Erledigt: " + e.title);
                b.setOnClickListener(v -> { Ev x = e.copy(); x.done = b.isChecked(); st.save(x); });
                LinearLayout it = Ui.item(k, (e.pin ? "📌 " : "") + e.title, e.note, b, () -> startActivity(EventActivity.intent(this, e, 0)));
                if (e.done) { it.setAlpha(.55f); TextView t = (TextView) ((LinearLayout) it.getChildAt(0)).getChildAt(0); t.setPaintFlags(t.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG); }
            }
        }
        if (n == 0) empty(l, "📝", "Noch nichts gemerkt", "Ideen, Einkäufe und Pläne ohne festes Datum. In gemeinsamen Kalendern sehen und haken alle mit ab.");
        return f[0];
    }

    // ---- Entdecken ----
    private void loadDiscover() {
        if (S.cities().isEmpty()) { PlaceActivity.pick(this, this::afterCity); return; }
        Ui.toast(this, "Suche Events ...");
        Net.bg.execute(() -> { Discover.refresh(st); Weather.refresh(st); });
    }
    private void afterCity(JSONObject c) { List<JSONObject> l = S.cities(); l.add(c); S.cities(l); refresh(); loadDiscover(); }
    private View discover() {
        title.setText("Entdecken");
        FrameLayout[] f = new FrameLayout[1];
        LinearLayout l = scroll(f);
        List<JSONObject> cs = S.cities();
        LinearLayout chips = Ui.row(this);
        chips.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        List<String> n = new ArrayList<>();
        if (cs.size() > 1) n.add("");
        for (JSONObject c : cs) n.add(c.optString("n"));
        for (String x : n) chips.addView(chip(x.isEmpty() ? "Alle" : x, x.equals(discCity) || cs.size() == 1, () -> { discCity = x; refresh(); }));
        chips.addView(chip("+ Ort", false, () -> PlaceActivity.pick(this, this::afterCity)));
        if (!cs.isEmpty()) chips.addView(chip("Orte bearbeiten", false, () -> SettingsActivity.open(this, "online")));
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.addView(chips); l.addView(hs);
        if (cs.isEmpty()) { empty(l, "🎪", "Was ist los in deiner Stadt?", "Wähle deinen Wohnort oder eine andere Stadt. Dann zeigt Zeitkreis dort Veranstaltungen, Fußballspiele und das Wetter."); l.addView(Ui.button(this, "Ort wählen", true, () -> PlaceActivity.pick(this, this::afterCity)), Ui.lp(this, -1, -2, 40, 0, 40, 0)); return f[0]; }
        LinearLayout kinds = Ui.row(this); kinds.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        for (String[] x : Discover.CATS) { int q = 0; for (Discover.Item i : Discover.cached(st)) if (i.cat.equals(x[0]) && i.end >= System.currentTimeMillis() && (discCity.isEmpty() || discCity.equals(i.city))) q++; boolean on = !S.set("discCatOff").contains(x[0]); View v = chip(x[1] + " " + x[2] + " " + q, on, () -> { S.toggle("discCatOff", x[0]); st.changed(); refresh(); }); v.setContentDescription(x[2] + (on ? ": an" : ": aus")); kinds.addView(v); }
        HorizontalScrollView ks = new HorizontalScrollView(this); ks.setHorizontalScrollBarEnabled(false); ks.addView(kinds); l.addView(ks); kindScroll(ks);
        LinearLayout g = Ui.row(this); g.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        String town = discCity.isEmpty() ? cs.get(0).optString("n") : discCity;
        for (String x : new String[]{"Partys", "Clubs", "Konzerte", "Events"}) g.addView(chip("🔎 " + x + " in " + town, false, () -> tryStart(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(x + " in " + town))))));
        HorizontalScrollView gs = new HorizontalScrollView(this); gs.setHorizontalScrollBarEnabled(false); gs.addView(g);
        l.addView(Ui.tv(this, "Bei Google nachsehen", 14, Ui.onBg(this)), Ui.lp(this, -1, -2, 22, 6, 22, 0)); l.addView(gs);
        LinearLayout c = Ui.card(this, l);
        Ui.toggle(c, "Direkt im Kalender zeigen", null, S.on("discInCal", true), on -> { S.put("discInCal", on); st.changed(); });
        if (!Discover.error.isEmpty()) { TextView t = Ui.tv(this, Discover.error, 14, Ui.onBg(this)); l.addView(t, Ui.lp(this, -1, -2, 22, 6, 22, 0)); }
        LocalDate last = null;
        LinearLayout k = null;
        int cnt = 0, hidden = 0;
        List<Discover.Item> order = new ArrayList<>(), slow = new ArrayList<>();
        for (Discover.Item i : Discover.cached(st)) (i.lasting() ? slow : order).add(i);
        order.addAll(slow);
        boolean tail = false;
        for (Discover.Item i : order) {
            if (!i.on()) { hidden++; continue; }
            if (!discCity.isEmpty() && !discCity.equals(i.city) || i.end < System.currentTimeMillis() || !i.lasting() && cnt > 300) continue;
            cnt++;
            Occ o = i.occ(); o.days(ZoneId.systemDefault());
            LocalDate d = o.d0.isBefore(LocalDate.now()) ? LocalDate.now() : o.d0;
            if (i.lasting()) { if (!tail) { tail = true; Ui.header(this, l, "Über mehrere Tage"); k = Ui.card(this, l); } }
            else if (!d.equals(last)) { last = d; Ui.header(this, l, Fmt.day(d) + " · " + Fmt.until(d)); k = Ui.card(this, l); }
            LinearLayout it = Ui.item(k, i.title, Fmt.span(o) + (i.place.isEmpty() ? "" : " · " + i.place) + "\n" + Discover.catName(i.cat) + (i.cost().isEmpty() ? "" : " · 🎟️ " + i.cost()) + " · " + (i.src.equals("Fußball") ? "OpenLigaDB" : i.src) + (i.lic.isEmpty() ? "" : ", " + i.lic) + (i.rep ? " · mehrere Termine" : ""), null, () -> EventActivity.open(this, o));
            it.addView(Ui.icon(this, R.drawable.ic_add, "In meinen Kalender: " + i.title, Ui.readable(Ui.accent(), Ui.dark(this)), () -> { Ev e = i.ev(); List<Cal> w = st.writable(); e.cal = w.get(0).id; for (Cal q : w) if (q.id.equals(S.str("lastCal", ""))) e.cal = q.id; e.rem.add(S.num("defRem", 30)); st.save(e); Ui.toast(this, "Gespeichert in „" + st.cal(e.cal).name + "“"); }));
        }
        if (cnt == 0 && hidden > 0) empty(l, "🙈", "Alles ausgeblendet", "Tippe oben auf eine Kategorie, um sie wieder anzuzeigen.");
        else if (cnt == 0) empty(l, "🔭", "Gerade nichts gefunden", "Oben rechts neu laden oder den Umkreis vergrößern.");
        l.addView(Ui.button(this, "Umkreis und Quellen einstellen", false, () -> SettingsActivity.open(this, "online")), Ui.lp(this, -1, -2, 14, 14, 14, 0));
        return f[0];
    }
    private int kindX;
    /** Die Reihe bleibt beim Antippen dort, wohin man sie geschoben hat. */
    private void kindScroll(HorizontalScrollView v) { v.post(() -> { v.scrollTo(kindX, 0); v.getViewTreeObserver().addOnScrollChangedListener(() -> { if (v.isAttachedToWindow()) kindX = v.getScrollX(); }); }); }
    private View chip(String s, boolean on, Runnable r) {
        TextView t = Ui.tv(this, s, 14.5f, on ? Ui.on(Ui.accent()) : Ui.text(this));
        t.setGravity(Gravity.CENTER); t.setMinHeight(Ui.dp(this, 42)); Ui.pad(t, 16, 6);
        t.setBackground(Ui.press(this, Ui.round(on ? Ui.accent() : Ui.cardAlpha(this), Ui.dp(this, 21)), Ui.dp(this, 21)));
        t.setOnClickListener(v -> r.run());
        t.setLayoutParams(Ui.lp(this, -2, -2, 4, 4, 4, 6));
        return t;
    }

    // ---- Neues ----
    private View feed() {
        title.setText("Neues");
        FrameLayout[] f = new FrameLayout[1];
        LinearLayout l = scroll(f);
        // Countdown zu angepinnten Terminen
        List<Occ> pins = new ArrayList<>();
        LocalDate now = LocalDate.now();
        for (Occ o : Repo.range(this, now, now.plusDays(400))) if (o.pin && !o.d0.isBefore(now) && pins.size() < 6) pins.add(o);
        if (!pins.isEmpty()) { Ui.header(this, l, "Countdown"); LinearLayout c = Ui.card(this, l); for (Occ o : pins) Ui.item(c, o.title, Fmt.shortDay(o.d0), Ui.bold(Ui.tv(this, Fmt.until(o.d0), 15, Ui.readable(o.color, Ui.dark(this)))), () -> EventActivity.open(this, o)); }
        List<JSONObject> a = Feed.list(st);
        if (!a.isEmpty()) {
            Ui.header(this, l, "Aus gemeinsamen Kalendern");
            LinearLayout c = Ui.card(this, l);
            for (JSONObject o : a) {
                Cal k = st.cal(o.optString("c"));
                Ui.item(c, o.optString("t"), (k == null ? "" : k.emoji + " " + k.name + " · ") + Fmt.ago(o.optLong("at")), null, () -> { Ev e = st.event(o.optString("c"), o.optString("e")); if (e != null && !e.del) startActivity(EventActivity.intent(this, e, e.start)); });
            }
        } else {
            boolean sh = false;
            for (Cal c : st.cals()) sh |= c.shared();
            empty(l, "👥", sh ? "Noch keine Neuigkeiten" : "Gemeinsam planen", sh ? "Neue Termine, Änderungen, Kommentare und Zusagen der anderen erscheinen hier." : "Lade Familie oder Freunde mit einem Code ein. Alle sehen und bearbeiten denselben Kalender.");
            if (!sh) l.addView(Ui.button(this, "Gemeinsamen Kalender starten", true, () -> go(CalsActivity.class)), Ui.lp(this, -1, -2, 40, 0, 40, 0));
        }
        return f[0];
    }

    // ---- Mehr ----
    private View more() {
        title.setText("Mehr");
        FrameLayout[] f = new FrameLayout[1];
        LinearLayout l = scroll(f);
        LinearLayout c = Ui.card(this, l);
        Ui.item(c, "👤  " + S.myName(), "Benutzername und Farbe ändern", Ui.dot(this, S.num("myColor", 0xFF5B6CFF), 24), () -> SettingsActivity.open(this, "me"));
        c = Ui.card(this, l);
        Ui.item(c, "Kalender und Mitglieder", "Anlegen, teilen, beitreten, abonnieren", null, () -> go(CalsActivity.class));
        Ui.item(c, "Freie Zeiten finden", "Lücken in allen sichtbaren Kalendern", null, () -> go(FreeActivity.class));
        c = Ui.card(this, l);
        Ui.item(c, "Aussehen", "Farben, Hintergrund, Schrift, Ecken", null, () -> SettingsActivity.open(this, "look"));
        Ui.item(c, "Kalenderansicht", "Startansicht, Wochenbeginn, Terminstil", null, () -> SettingsActivity.open(this, "view"));
        Ui.item(c, "Wohnort, Feiertage und Events", "Land, Bundesland, Orte, Umkreis", null, () -> SettingsActivity.open(this, "online"));
        Ui.item(c, "Erinnerungen", "Vorlauf, Tagesüberblick, Mitteilungen", null, () -> SettingsActivity.open(this, "remind"));
        Ui.item(c, "Andere Kalender-Apps", "Einträge kommen automatisch", null, () -> SettingsActivity.open(this, "compat"));
        Ui.item(c, "Widgets", "Zum Startbildschirm hinzufügen", null, () -> SettingsActivity.open(this, "widgets"));
        c = Ui.card(this, l);
        Ui.item(c, "Sicherung", "Alles speichern oder wiederherstellen", null, () -> SettingsActivity.open(this, "backup"));
        Ui.item(c, "App weitergeben", "Zeitkreis als Datei an Freunde schicken", null, () -> tryStart(Files.shareApp(this)));
        Ui.item(c, "Update und Info", "Version " + BuildConfig.VERSION_NAME, null, () -> SettingsActivity.open(this, "update"));
        return f[0];
    }

    /** Waagerechtes Wischen blättert. Jede deutliche Bewegung bricht das Antippen ab, damit Wischen nie einen Eintrag öffnet. */
    final class Swipe extends FrameLayout {
        float x, y; boolean mine, moved, far; final int slop, tap;
        Swipe(Context c) { super(c); slop = ViewConfiguration.get(c).getScaledTouchSlop(); tap = Math.min(slop, Ui.dp(c, 10)); }
        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { x = e.getX(); y = e.getY(); mine = moved = far = false; return false; }
            float dx = Math.abs(e.getX() - x), dy = Math.abs(e.getY() - y);
            far |= dx > tap || dy > tap;
            if (a == MotionEvent.ACTION_UP) { if (far) { turn(e); return true; } return false; }
            if (a != MotionEvent.ACTION_MOVE) return false;
            // Beim ersten Mal darf eine Liste darunter die Bewegung zum Scrollen nehmen; dann wird hier nicht mehr gefragt.
            if (moved && (dy > slop || dx > dy * 1.6f)) return mine = true;
            moved |= dx > slop || dy > slop;
            return false;
        }
        private void turn(MotionEvent e) { float dx = e.getX() - x, dy = e.getY() - y; if (tab == 0 && view != 4 && Math.abs(dx) > Ui.dp(getContext(), 48) && Math.abs(dx) > Math.abs(dy) * 1.6f) post(() -> step(dx < 0 ? 1 : -1)); }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!mine) return super.onTouchEvent(e);
            if (e.getActionMasked() == MotionEvent.ACTION_UP) { mine = false; turn(e); }
            return true;
        }
    }
}
