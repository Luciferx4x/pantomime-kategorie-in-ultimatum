package de.zeitkreis.app;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.provider.CalendarContract;
import android.speech.RecognizerIntent;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;
import org.json.*;

/** Termin oder Merkzettel anlegen und bearbeiten. */
public class EditActivity extends Base {
    private Ev e;
    private boolean fresh = true;
    private long dev, occ;
    private EditText title, loc, note, url, quick;
    private LinearLayout form, picBox;
    /** Die Seite kann neu entstehen, während Kamera oder Galerie offen sind; Bilder gehen an die aktuelle. */
    private static EditActivity live;
    private static int loading;
    private static final int GALLERY = 1, CAMERA = 2;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        live = this;
        Intent i = getIntent();
        String a = i.getAction();
        if (b != null && b.containsKey("json")) {
            try { e = Ev.of(new JSONObject(b.getString("json")), b.getString("cal")); } catch (JSONException x) { finish(); return; }
            fresh = b.getBoolean("fresh"); dev = b.getLong("dev"); occ = b.getLong("occ");
        } else if (i.hasExtra("ev")) {
            Ev x = st.event(i.getStringExtra("cal"), i.getStringExtra("ev"));
            if (x == null) { finish(); return; }
            e = x.copy(); fresh = false; occ = i.getLongExtra("occ", 0);
            if (i.getBooleanExtra("memoToEvent", false)) { e.memo = false; e.done = false; hour(System.currentTimeMillis() / 3600000 * 3600000 + 3600000); }
            else if (!e.rrule.isEmpty() && occ != 0) { e.end = occ + e.end - e.start; e.start = occ; }
        } else if (i.hasExtra("json")) {
            try { e = Ev.of(new JSONObject(i.getStringExtra("json")), ""); } catch (JSONException x) { finish(); return; }
            e.id = UUID.randomUUID().toString(); e.by = ""; e.byName = ""; e.comments.clear(); e.going.clear(); e.cal = i.getStringExtra("cal");
        } else if (i.hasExtra("dev") || Intent.ACTION_EDIT.equals(a) && i.getData() != null && i.getData().getLastPathSegment() != null && i.getData().getLastPathSegment().matches("\\d+")) {
            dev = i.hasExtra("dev") ? i.getLongExtra("dev", 0) : Long.parseLong(i.getData().getLastPathSegment());
            e = Device.event(this, dev); fresh = false;
            if (e == null) { Ui.toast(this, "Diesen Termin gibt es nicht mehr"); finish(); return; }
        } else {
            e = new Ev();
            hour(i.getLongExtra("start", System.currentTimeMillis() / 3600000 * 3600000 + 3600000));
            if (S.num("defRem", 30) >= 0) e.rem.add(S.num("defRem", 30));
            e.memo = i.getBooleanExtra("memo", false);
            if (e.memo) { e.start = e.end = 0; e.rem.clear(); }
            if (Intent.ACTION_INSERT.equals(a) || Intent.ACTION_EDIT.equals(a)) {
                e.title = "" + Objects.toString(i.getStringExtra(CalendarContract.Events.TITLE), "");
                e.loc = Objects.toString(i.getStringExtra(CalendarContract.Events.EVENT_LOCATION), "");
                e.note = Objects.toString(i.getStringExtra(CalendarContract.Events.DESCRIPTION), "");
                e.rrule = Objects.toString(i.getStringExtra(CalendarContract.Events.RRULE), "");
                long s = i.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0), n = i.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, 0);
                if (s > 0) { hour(s); if (n > s) e.end = n; }
                if (i.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false)) allDay(true);
            }
        }
        if (e.cal.isEmpty() || !e.cal.startsWith("dev:") && (st.cal(e.cal) == null || fresh && st.cal(e.cal).sub())) {
            List<Cal> w = st.writable();
            if (w.isEmpty()) { Cal c = new Cal(); c.name = "Privat"; c.emoji = "😀"; st.putCal(c, true); w = st.writable(); }
            e.cal = w.get(0).id;
            for (Cal c : w) if (c.id.equals(S.str("lastCal", ""))) e.cal = c.id;
        }
        build();
        if (i.hasExtra("note") && b == null) note.setText(i.getStringExtra("note"));
        if (i.hasExtra("quick") && b == null) { quick.setText(i.getStringExtra("quick")); understand(); }
        if (fresh && b == null && e.title.isEmpty()) { (quick != null ? quick : title).requestFocus(); getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE); }
    }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); if (e == null || title == null) return; read(); b.putString("json", e.json().toString()); b.putString("cal", e.cal); b.putBoolean("fresh", fresh); b.putLong("dev", dev); b.putLong("occ", occ); }
    private void hour(long t) { e.allDay = false; e.tz = ZoneId.systemDefault().getId(); e.start = t; e.end = t + S.num("defLen", 60) * 60000L; }

    private void read() { e.title = title.getText().toString().trim(); e.loc = loc.getText().toString().trim(); e.note = note.getText().toString().trim(); e.url = url.getText().toString().trim(); }

    private void build() {
        LinearLayout l = page(e.memo ? fresh ? "Neuer Merkzettel" : "Merkzettel" : fresh ? "Neuer Termin" : "Termin bearbeiten", Ui.button(this, "Speichern", true, this::save));
        if (fresh && !e.memo) {
            LinearLayout c = Ui.pad(Ui.card(this, l), 12, 12), r = Ui.row(this);
            quick = Ui.input(this, "Morgen 15 Uhr Zahnarzt", "", false);
            quick.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
            quick.setOnEditorActionListener((v, k, x) -> { understand(); return true; });
            r.addView(quick, Ui.lp(0, -2, 1));
            if (getPackageManager().resolveActivity(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH), 0) != null)
                r.addView(Ui.icon(this, R.drawable.ic_mic, "Einsprechen", Ui.readable(Ui.accent(), Ui.dark(this)), () -> forResult(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE").putExtra(RecognizerIntent.EXTRA_PROMPT, "Zum Beispiel: Freitag 18 Uhr Kino in Köln"), x -> { ArrayList<String> t = x.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS); if (t != null && !t.isEmpty()) { quick.setText(t.get(0)); understand(); } })));
            r.addView(Ui.icon(this, R.drawable.ic_check, "Verstehen und eintragen", Ui.readable(Ui.accent(), Ui.dark(this)), this::understand));
            c.addView(Ui.tv(this, "Schnell eintragen", 13.5f, Ui.sub(this)), Ui.lp(this, -1, -2, 4, 0, 0, 6));
            c.addView(r);
        }
        form = Ui.col(this);
        l.addView(form);
        LinearLayout c = Ui.pad(Ui.card(this, form), 12, 12);
        title = Ui.input(this, "Titel", e.title, true); title.setTextSize(18); c.addView(title);
        loc = Ui.input(this, "Ort", e.loc, false); url = Ui.input(this, "Link", e.url, false); note = Ui.input(this, e.memo ? "Notiz" : "Beschreibung", e.note, true);
        if (!e.memo) c.addView(loc, Ui.lp(this, -1, -2, 0, 8, 0, 0));
        c.addView(note, Ui.lp(this, -1, -2, 0, 8, 0, 0)); picBox = Ui.col(this); c.addView(picBox); c.addView(url, Ui.lp(this, -1, -2, 0, 8, 0, 0));
        fields = Ui.col(this);
        form.addView(fields);
        fields();
    }
    private LinearLayout fields;

    private void pics() {
        picBox.removeAllViews();
        Cal x = st.cal(e.cal);
        if (!e.pics.isEmpty()) picBox.addView(Pics.strip(this, e.pics, x != null && x.shared(), n -> startActivity(PicActivity.intent(this, e.pics, n)), n -> { e.pics.remove(n); pics(); }), Ui.lp(this, -1, -2, 0, 8, 0, 0));
        if (e.cal.startsWith("dev:")) { if (!e.pics.isEmpty()) picBox.addView(Ui.tv(this, "Dieser Kalender kann keine Bilder speichern. Wähle unten einen Kalender von Zeitkreis.", 14, Ui.sub(this)), Ui.lp(this, -1, -2, 4, 8, 4, 0)); return; }
        if (loading > 0) picBox.addView(Ui.tv(this, "Bild wird geladen ...", 14, Ui.sub(this)), Ui.lp(this, -1, -2, 4, 8, 4, 0));
        if (e.pics.size() < Pics.MAX) picBox.addView(Ui.button(this, "Bild hinzufügen", false, this::addPic), Ui.lp(this, -2, -2, 0, 8, 0, 0));
    }
    private void addPic() {
        Ui.choose(this, "Bild hinzufügen", Arrays.asList("🌄  Aus der Galerie", "📷  Foto aufnehmen"), -1, k -> {
            Intent i;
            if (k == 0) i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            else { android.net.Uri u = Files.camera(this); i = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).putExtra(android.provider.MediaStore.EXTRA_OUTPUT, u).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION); i.setClipData(ClipData.newRawUri("Foto", u)); }
            try { startActivityForResult(i, k == 0 ? GALLERY : CAMERA); } catch (ActivityNotFoundException | SecurityException x) { Ui.toast(this, "Dafür ist keine App installiert"); }
        });
    }
    @Override protected void onActivityResult(int c, int code, Intent i) {
        if (c != GALLERY && c != CAMERA) { super.onActivityResult(c, code, i); return; }
        if (code != RESULT_OK || e == null) return;
        List<android.net.Uri> l = new ArrayList<>();
        if (c == CAMERA) l.add(android.net.Uri.fromFile(Files.cameraFile(this)));
        else if (i != null && i.getClipData() != null) for (int k = 0; k < i.getClipData().getItemCount(); k++) l.add(i.getClipData().getItemAt(k).getUri());
        else if (i != null && i.getData() != null) l.add(i.getData());
        if (e.pics.size() + l.size() > Pics.MAX) { Ui.toast(this, "Höchstens " + Pics.MAX + " Bilder je Termin"); l = l.subList(0, Math.max(0, Pics.MAX - e.pics.size())); }
        if (l.isEmpty()) return;
        String ev = e.id;
        List<android.net.Uri> get = l;
        loading++; pics();
        Pics.bg.execute(() -> {
            List<String> got = new ArrayList<>();
            int bad = 0;
            for (android.net.Uri u : get) try { if (u != null) got.add(Pics.load(getApplicationContext(), u)); } catch (java.io.IOException | RuntimeException x) { bad++; }
            if (c == CAMERA) Files.cameraFile(getApplicationContext()).delete();
            int n = bad;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                loading--;
                EditActivity a = live;
                if (a == null || a.isFinishing() || a.e == null || a.picBox == null) return;
                if (a.e.id.equals(ev)) for (String p : got) if (!a.e.pics.contains(p) && a.e.pics.size() < Pics.MAX) a.e.pics.add(p);
                if (n > 0) Ui.toast(a, n == 1 ? "Ein Bild lässt sich nicht laden" : n + " Bilder lassen sich nicht laden");
                a.pics();
            });
        });
    }
    @Override protected void onDestroy() { super.onDestroy(); if (live == this) live = null; }

    private void understand() {
        String t = quick.getText().toString().trim();
        if (t.isEmpty()) return;
        read();
        Ev q = Quick.parse(t, LocalDateTime.now());
        e.title = q.title; if (!q.loc.isEmpty()) e.loc = q.loc; e.start = q.start; e.end = q.end; e.allDay = q.allDay; e.rrule = q.rrule; e.pin |= q.pin; e.tz = ZoneId.systemDefault().getId();
        title.setText(e.title); loc.setText(e.loc);
        quick.clearFocus();
        ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(root.getWindowToken(), 0);
        fields();
    }

    private ZonedDateTime at(long t) { return Instant.ofEpochMilli(t).atZone(e.allDay ? ZoneOffset.UTC : ZoneId.systemDefault()); }
    private void allDay(boolean on) {
        LocalDate a = at(e.start).toLocalDate(), b = at(Math.max(e.start, e.end - 1)).toLocalDate();
        e.allDay = on;
        if (on) { e.start = a.toEpochDay() * 86400000L; e.end = (b.toEpochDay() + 1) * 86400000L; }
        else { e.tz = ZoneId.systemDefault().getId(); e.start = a.atTime(S.num("newHour", 12), 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(); e.end = b.atTime(S.num("newHour", 12), 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() + S.num("defLen", 60) * 60000L; }
    }
    private void set(boolean end, LocalDate d, LocalTime t) {
        long len = e.end - e.start;
        if (e.allDay) { if (end) e.end = (d.toEpochDay() + 1) * 86400000L; else { e.start = d.toEpochDay() * 86400000L; e.end = e.start + len; } if (e.end <= e.start) e.end = e.start + 86400000L; }
        else {
            long x = d.atTime(t).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            if (end) { e.end = x; if (e.end < e.start) { e.start = e.end - Math.max(0, len); } } else { e.start = x; e.end = x + len; }
        }
        fields();
    }
    private void when(LinearLayout c, boolean end) {
        ZonedDateTime z = at(end ? e.allDay ? e.end - 1 : e.end : e.start);
        LinearLayout r = Ui.pad(Ui.row(this), 16, 4);
        r.addView(Ui.tv(this, end ? "Bis" : "Von", 16, Ui.text(this)), Ui.lp(0, -2, 1));
        r.addView(Ui.button(this, Fmt.shortDay(z.toLocalDate()) + (z.getYear() == LocalDate.now().getYear() ? "" : " " + z.getYear()), false, () -> new DatePickerDialog(this, (p, y, m, d) -> set(end, LocalDate.of(y, m + 1, d), z.toLocalTime()), z.getYear(), z.getMonthValue() - 1, z.getDayOfMonth()).show()));
        if (!e.allDay) r.addView(Ui.button(this, Fmt.time(z.toInstant().toEpochMilli()), false, () -> new TimePickerDialog(this, (p, h, m) -> set(end, z.toLocalDate(), LocalTime.of(h, m)), z.getHour(), z.getMinute(), S.h24()).show()), Ui.lp(this, -2, -2, 8, 0, 0, 0));
        c.addView(r);
    }
    private void fields() {
        fields.removeAllViews();
        pics();
        LinearLayout c;
        if (!e.memo) {
            c = Ui.card(this, fields);
            Ui.toggle(c, "Ganztägig", null, e.allDay, on -> { allDay(on); fields(); });
            when(c, false); when(c, true);
            Ui.item(c, "Wiederholung", Recur.describe(e.rrule), null, this::repeat);
        }
        c = Ui.card(this, fields);
        String cn; int cc;
        if (e.cal.startsWith("dev:")) { cn = "Kalender auf dem Handy"; cc = Ui.accent(); for (Device.DCal d : Device.calendars(this)) if (e.cal.equals("dev:" + d.id)) { cn = d.name; cc = d.color; } }
        else { Cal x = st.cal(e.cal); cn = x == null ? "" : x.emoji + "  " + x.name + (x.shared() ? " (gemeinsam)" : ""); cc = x == null ? Ui.accent() : x.color; }
        int col = cc;
        Ui.item(c, "Kalender", cn, Ui.dot(this, cc, 18), this::pickCal);
        if (!e.cal.startsWith("dev:")) {
            Ui.item(c, "Farbe", e.color == 0 ? "Wie der Kalender" : "Eigene Farbe", Ui.dot(this, e.color == 0 ? col : e.color, 18), () -> Ui.color(this, "Farbe des Termins", e.color == 0 ? col : e.color, "Wie der Kalender", x -> { e.color = x; fields(); }));
            Ui.toggle(c, "Anpinnen", e.memo ? "Steht oben in der Liste" : "Steht oben und zeigt einen Countdown", e.pin, on -> e.pin = on);
        }
        Cal sub = st.cal(e.cal);
        if (sub != null && sub.sub()) fields.addView(Ui.tv(this, TimeTree.writes(this, sub) ? "Änderungen gehen auch an TimeTree, alle Mitglieder dort sehen sie. Bilder, eigene Farbe und Anpinnen bleiben in Zeitkreis." : "Deine Änderungen gelten in Zeitkreis und bleiben beim Abgleich erhalten. " + (TimeTree.is(sub) ? "In TimeTree" : "In der Quelle") + " ändert sich nichts.", 14, Ui.onBg(this)), Ui.lp(this, -1, -2, 22, 6, 22, 0));
        if (!e.memo) {
            Ui.header(this, fields, "Erinnerungen");
            c = Ui.card(this, fields);
            for (int m : new ArrayList<>(e.rem)) Ui.item(c, Fmt.rem(m) + (e.allDay ? " (9 Uhr)" : ""), null, Ui.icon(this, R.drawable.ic_close, "Entfernen", Ui.sub(this), () -> { e.rem.remove((Integer) m); fields(); }), null);
            Ui.item(c, "Erinnerung hinzufügen", null, null, () -> SettingsActivity.remind(this, "Erinnerung", false, m -> { if (!e.rem.contains(m)) e.rem.add(m); fields(); }));
        }
    }
    private void pickCal() {
        List<String> id = new ArrayList<>(), n = new ArrayList<>();
        Cal own = st.cal(e.cal);
        if (own != null && own.sub()) { id.add(own.id); n.add(own.emoji + "  " + own.name); }
        if (!e.memo && TimeTree.on(this)) for (Cal c : TimeTree.cals(st)) if (TimeTree.writes(this, c) && !id.contains(c.id)) { id.add(c.id); n.add(c.emoji + "  " + c.name + " (TimeTree)"); }
        for (Cal c : st.writable()) { id.add(c.id); n.add(c.emoji + "  " + c.name + (c.shared() ? " (gemeinsam)" : "")); }
        if (!e.memo && (fresh || dev != 0) && Device.canWrite(this)) for (Device.DCal d : Device.calendars(this)) if (d.write) { id.add("dev:" + d.id); n.add("📱  " + d.name + (d.account.equals(d.name) ? "" : "\n" + d.account)); }
        Ui.choose(this, "Kalender", n, id.indexOf(e.cal), k -> { e.cal = id.get(k); fields(); });
    }
    private void repeat() {
        String wd = Recur.code(at(e.start).getDayOfWeek());
        LocalDate d = at(e.start).toLocalDate();
        int nth = (d.getDayOfMonth() - 1) / 7 + 1;
        boolean last = d.plusDays(7).getMonthValue() != d.getMonthValue();
        String pos = (last ? "-1" : "" + nth) + wd;
        String[] r = {"", "FREQ=DAILY", "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR", "FREQ=WEEKLY;BYDAY=" + wd, "FREQ=WEEKLY;INTERVAL=2;BYDAY=" + wd, "FREQ=MONTHLY", "FREQ=MONTHLY;BYDAY=" + pos, "FREQ=YEARLY"};
        List<String> n = new ArrayList<>(Arrays.asList("Einmalig", "Täglich", "Jeden Werktag (Mo bis Fr)", "Wöchentlich", "Alle 2 Wochen", "Monatlich am " + d.getDayOfMonth() + ".", "Monatlich am " + (last ? "letzten" : nth + ".") + " " + d.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, Fmt.DE), "Jährlich", "Eigene Regel ..."));
        Ui.choose(this, "Wiederholung", n, Arrays.asList(r).indexOf(e.rrule), k -> { if (k < r.length) { e.rrule = r[k]; fields(); } else custom(); });
    }
    private void custom() {
        Ui.Sheet s = Ui.sheet(this, "Eigene Regel");
        Recur q = new Recur();
        if (!e.rrule.isEmpty()) try { q = Recur.parse(e.rrule, e.zone()); } catch (RuntimeException ignored) { }
        String[] f = {"DAILY", "WEEKLY", "MONTHLY", "YEARLY"};
        int[] fi = {Math.max(0, Arrays.asList(f).indexOf(q.freq.isEmpty() ? "WEEKLY" : q.freq))};
        Set<Integer> days = new TreeSet<>();
        for (int[] x : q.byDay) if (x[0] == 0) days.add(x[1]);
        if (days.isEmpty()) days.add(at(e.start).getDayOfWeek().getValue());
        LocalDate[] until = {q.until == Long.MAX_VALUE ? null : Instant.ofEpochMilli(q.until).atZone(ZoneId.systemDefault()).toLocalDate()};
        EditText iv = Ui.input(this, "1", "" + q.interval, false), cnt = Ui.input(this, "ohne Ende", q.count > 0 ? "" + q.count : "", false);
        iv.setInputType(2); cnt.setInputType(2);
        LinearLayout dyn = Ui.col(this);
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            dyn.removeAllViews();
            String[] n = {"Tage", "Wochen", "Monate", "Jahre"};
            LinearLayout r = Ui.pad(Ui.row(this), 14, 4);
            for (int i = 0; i < 4; i++) { int k = i; TextView t = Ui.button(this, n[i], fi[0] == i, () -> { fi[0] = k; draw[0].run(); }); t.setTextSize(13.5f); t.setPadding(0, 0, 0, 0); LinearLayout.LayoutParams p = Ui.lp(0, -2, 1); p.setMargins(3, 0, 3, 0); r.addView(t, p); }
            dyn.addView(r);
            if (fi[0] == 1) { r = Ui.pad(Ui.row(this), 14, 6); String[] w = {"Mo", "Di", "Mi", "Do", "Fr", "Sa", "So"}; for (int i = 1; i <= 7; i++) { int k = i; TextView t = Ui.button(this, w[i - 1], days.contains(i), () -> { if (!days.remove(k)) days.add(k); draw[0].run(); }); t.setTextSize(13); t.setPadding(0, 0, 0, 0); LinearLayout.LayoutParams p = Ui.lp(0, -2, 1); p.setMargins(3, 0, 3, 0); r.addView(t, p); } dyn.addView(r); }
            Ui.item(dyn, "Endet am", until[0] == null ? "Kein Enddatum" : Fmt.date(until[0]), null, () -> { LocalDate d = until[0] == null ? at(e.start).toLocalDate().plusMonths(3) : until[0]; new DatePickerDialog(this, (p, y, m, x) -> { until[0] = LocalDate.of(y, m + 1, x); cnt.setText(""); draw[0].run(); }, d.getYear(), d.getMonthValue() - 1, d.getDayOfMonth()).show(); });
        };
        LinearLayout r = Ui.pad(Ui.row(this), 16, 4); r.addView(Ui.tv(this, "Alle", 16, Ui.text(this)), Ui.lp(0, -2, 1)); r.addView(iv, new LinearLayout.LayoutParams(Ui.dp(this, 110), -2)); s.box.addView(r);
        s.box.addView(dyn);
        r = Ui.pad(Ui.row(this), 16, 4); r.addView(Ui.tv(this, "Anzahl der Termine", 16, Ui.text(this)), Ui.lp(0, -2, 1)); r.addView(cnt, new LinearLayout.LayoutParams(Ui.dp(this, 130), -2)); s.box.addView(r);
        draw[0].run();
        s.box.addView(Ui.button(this, "Übernehmen", true, () -> {
            StringBuilder b = new StringBuilder("FREQ=" + f[fi[0]]);
            int n = num(iv), c = num(cnt);
            if (n > 1) b.append(";INTERVAL=").append(n);
            if (fi[0] == 1 && !days.isEmpty()) { b.append(";BYDAY="); boolean first = true; for (int d : days) { b.append(first ? "" : ",").append(Recur.code(DayOfWeek.of(d))); first = false; } }
            if (c > 0) b.append(";COUNT=").append(c);
            else if (until[0] != null) b.append(";UNTIL=").append(e.allDay ? until[0].toString().replace("-", "") : java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC).format(until[0].plusDays(1).atStartOfDay(ZoneId.systemDefault()).minusSeconds(1).toInstant()));
            e.rrule = b.toString(); s.close(); fields();
        }), Ui.lp(this, -1, -2, 16, 12, 16, 4));
    }
    private static int num(EditText t) { try { return Math.min(999, Integer.parseInt(t.getText().toString().trim())); } catch (NumberFormatException x) { return 0; } }

    private boolean moveOk;
    private void save() {
        if (loading > 0) { Ui.toast(this, "Einen Moment, das Bild wird noch geladen"); return; }
        if (quick != null && title.length() == 0 && quick.length() > 0) understand();
        read();
        if (e.title.isEmpty()) { title.setError("Bitte einen Titel eingeben"); title.requestFocus(); return; }
        // Regel mit festen Wochentagen: der Starttag muss dazugehören, sonst zählt der erste passende Tag
        if (e.rrule.contains("FREQ=WEEKLY") && e.rrule.contains("BYDAY")) { ZonedDateTime z = at(e.start); for (int i = 0; i < 7 && !e.rrule.contains(Recur.code(z.getDayOfWeek())); i++) z = z.plusDays(1); long len = e.end - e.start; e.start = z.toInstant().toEpochMilli(); e.end = e.start + len; }
        if (e.cal.startsWith("dev:") && !e.pics.isEmpty()) { Ui.confirm(this, "Ohne Bilder speichern?", "Dieser Kalender gehört zu einer anderen App und kann keine Bilder speichern.", "Ohne Bilder", () -> { e.pics.clear(); save(); }); return; }
        if (e.cal.startsWith("dev:")) {
            long c = Long.parseLong(e.cal.substring(4));
            try { if (dev != 0) Device.update(this, dev, c, e); else Device.insert(this, c, e); } catch (RuntimeException x) { Ui.toast(this, "Dieser Kalender hat die Änderung nicht angenommen"); return; }
            st.changed(); finish(); return;
        }
        Cal from = fresh || dev != 0 ? null : st.cal(getIntent().getStringExtra("cal"));
        if (!moveOk && from != null && !from.id.equals(e.cal) && TimeTree.writes(this, from)) { Ui.confirm(this, "Aus TimeTree herausnehmen?", "„" + e.title + "“ verschwindet dann in TimeTree bei allen Mitgliedern und steht nur noch im neuen Kalender.", "Verschieben", () -> { moveOk = true; save(); }); return; }
        S.put("lastCal", e.cal);
        if (dev != 0) { e.id = UUID.randomUUID().toString(); e.byName = ""; e.by = ""; st.save(e); Device.delete(this, dev); finish(); return; }
        Ev old = fresh ? null : st.event(getIntent().getStringExtra("cal"), e.id);
        if (old != null && !old.rrule.isEmpty() && occ != 0) {
            Ui.choose(this, "Änderung gilt für", Arrays.asList("Nur diesen Termin", "Diesen und alle folgenden", "Ganze Serie"), -1, k -> { series(old, k); finish(); });
            return;
        }
        if (old != null) { e.comments.clear(); e.comments.addAll(old.comments); e.going.clear(); e.going.putAll(old.going); String to = e.cal; e.cal = old.cal; if (to.equals(old.cal)) st.save(e); else st.move(e, to); }
        else st.save(e);
        finish();
    }
    private void series(Ev old, int k) {
        if (k == 2 || k == 1 && occ <= old.start) {
            // Verschiebung des angetippten Termins auf die ganze Serie übertragen
            long len = e.end - e.start;
            ZonedDateTime o = at(occ), n = at(e.start), s = at(old.start);
            LocalDate d = s.toLocalDate().plusDays(java.time.temporal.ChronoUnit.DAYS.between(o.toLocalDate(), n.toLocalDate()));
            e.start = d.atTime(n.toLocalTime()).atZone(e.allDay ? ZoneOffset.UTC : ZoneId.systemDefault()).toInstant().toEpochMilli(); e.end = e.start + len;
            if (e.start != old.start) { TreeSet<Long> x = new TreeSet<>(); for (long t : e.ex) x.add(t + e.start - old.start); e.ex.clear(); e.ex.addAll(x); }
            String to = e.cal; e.cal = old.cal; if (to.equals(old.cal)) st.save(e); else st.move(e, to);
            return;
        }
        Ev rest = old.copy();
        if (k == 0) { rest.ex.add(occ); if (e.rrule.equals(old.rrule)) e.rrule = ""; }
        else {
            rest.rrule = Recur.endBefore(old.rrule, occ);
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("COUNT=(\\d+)").matcher(e.rrule);
            if (m.find() && e.rrule.equals(old.rrule)) { Ev q = old.copy(); q.ex.clear(); int past = Recur.starts(q, old.start, occ).size(); e.rrule = m.replaceFirst("COUNT=" + Math.max(1, Integer.parseInt(m.group(1)) - past)); }
        }
        st.save(rest);
        e.id = UUID.randomUUID().toString(); e.ex.clear(); if (k == 1) e.ex.addAll(old.ex.tailSet(occ)); e.comments.clear(); e.going.clear(); e.by = ""; e.byName = "";
        st.save(e);
    }
}
