package de.zeitkreis.app;

import android.content.*;
import android.os.Bundle;
import android.widget.*;
import java.util.*;

/** Einen Kalender einrichten, teilen, exportieren oder löschen. */
public class CalActivity extends Base {
    private static final String[] EMOJI = {"📅", "😀", "👨‍👩‍👧", "❤️", "👥", "🏠", "💼", "🎓", "⚽", "🏋️", "🎉", "✈️", "🐶", "🎵", "🎮", "🍕", "💊", "🚗", "🌱", "⭐"};
    private Cal c;
    private boolean fresh;
    private EditText name;

    /** Beitritt über Code, Link oder ganzen Einladungstext. */
    static void join(Base a, String text) {
        String key = Sync.keyFrom(text);
        if (key == null) { Ui.info(a, "Code nicht erkannt", "Der Code besteht aus 7 Vierergruppen. Am sichersten ist es, die ganze Einladung zu kopieren und hier einzufügen."); return; }
        for (Cal x : a.st.cals()) if (x.key.equals(key)) { Ui.toast(a, "Du bist schon in „" + x.name + "“"); a.go(CalActivity.class, "cal", x.id); return; }
        Runnable r = () -> { Cal n = new Cal(); n.key = key; n.name = "Gemeinsamer Kalender"; n.emoji = "👥"; n.upd = 0; a.st.putCal(n, false); Sync.get(a).start(); a.go(CalActivity.class, "cal", n.id); };
        Ui.confirm(a, "Kalender beitreten?", "Die anderen Mitglieder sehen deinen Namen (" + S.myName() + ") und alles, was du in diesen Kalender einträgst.", "Beitreten", r);
    }
    static void subscribe(Base a, String url, String name) {
        String u = url.trim();
        if (!u.matches("(?i)(https?|webcals?)://.+")) { Ui.toast(a, "Bitte eine Adresse mit https:// oder webcal:// eingeben"); return; }
        Cal n = new Cal(); n.url = u.replaceFirst("(?i)^http://", "https://"); n.name = name.isEmpty() ? android.net.Uri.parse(u).getHost() : name; n.emoji = "🔗"; n.color = Ui.PALETTE[3]; n.upd = System.currentTimeMillis();
        Ui.toast(a, "Kalender wird geladen ...");
        Net.bg.execute(() -> { try { a.st.putCal(n, false); int k = Job.fetch(a.st, n); Ui.toast(a, k + " Termine abonniert"); } catch (Exception e) { a.st.removeCal(n.id); Ui.toast(a, "Abo nicht möglich: " + e.getMessage()); } });
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String n = getIntent().getStringExtra("new");
        if (n != null) { fresh = true; c = new Cal(); c.color = Ui.PALETTE[(st.cals().size() * 3) % 15]; if (n.equals("shared")) { c.key = Sync.newKey(); c.emoji = "👥"; } }
        else c = st.cal(getIntent().getStringExtra("cal"));
        if (c == null) { finish(); return; }
        show();
    }
    @Override public void changed() { if (!fresh && !(name != null && name.hasFocus())) { c = st.cal(c.id); if (c == null) finish(); else show(); } }
    @Override protected void onPause() { super.onPause(); if (!fresh && c != null && name != null && st.cal(c.id) != null && c.upd != 0) { String t = name.getText().toString().trim(); if (!t.isEmpty() && !t.equals(c.name)) { c.name = t; put(); } } }
    private void put() { if (!fresh) st.putCal(c, !c.sub()); }

    private void show() {
        if (name != null) { String t = name.getText().toString(); if (fresh) c.name = t; }
        LinearLayout l = page(fresh ? c.shared() ? "Gemeinsamer Kalender" : "Neuer Kalender" : c.emoji + " " + c.name);
        LinearLayout k = Ui.card(this, l);
        name = Ui.input(this, c.shared() ? "Name, z. B. Familie" : "Name", c.name, false);
        k.addView(name, Ui.lp(this, -1, -2, 14, 14, 14, 8));
        Ui.item(k, "Symbol", null, Ui.tv(this, c.emoji, 24, Ui.text(this)), this::emoji);
        Ui.item(k, "Farbe", null, Ui.dot(this, c.color, 24), () -> Ui.color(this, "Farbe", c.color, null, x -> { c.color = x; put(); show(); }));
        if (fresh) {
            l.addView(Ui.button(this, c.shared() ? "Anlegen und einladen" : "Anlegen", true, () -> {
                c.name = name.getText().toString().trim();
                if (c.name.isEmpty()) { name.setError("Bitte einen Namen eingeben"); return; }
                fresh = false; st.putCal(c, true);
                if (c.shared()) { getIntent().removeExtra("new"); getIntent().putExtra("cal", c.id); Sync.get(this).start(); show(); invite(); } else finish();
            }), Ui.lp(this, -1, -2, 14, 12, 14, 0));
            if (c.shared()) hint(l);
            return;
        }
        Ui.toggle(k, "Im Kalender zeigen", null, c.visible, on -> { c.visible = on; st.putCal(c, false); });
        if (c.shared() || c.sub()) Ui.toggle(k, "Benachrichtigen", c.sub() ? "Erinnerungen aus dem Abo" : "Bei neuen Terminen, Änderungen, Kommentaren", c.notify, on -> { c.notify = on; st.putCal(c, false); });
        if (c.shared()) {
            Ui.header(this, l, "Mitglieder");
            k = Ui.card(this, l);
            Ui.item(k, S.myName(), "Du", Ui.dot(this, S.num("myColor", Ui.accent()), 16), () -> SettingsActivity.open(this, "remind"));
            for (String m : c.members.values()) { String[] v = m.split("\t"); if (v.length > 2) Ui.item(k, v[0], "Zuletzt abgeglichen " + Fmt.ago(Long.parseLong(v[2])), Ui.dot(this, Integer.parseInt(v[1]), 16), null); }
            if (c.upd == 0) Ui.item(k, "Warte auf die anderen ...", "Der Kalender füllt sich, sobald dieses Handy online ist. Abgleich: " + Sync.get(this).status, null, null);
            l.addView(Ui.button(this, "Leute einladen", true, this::invite), Ui.lp(this, -1, -2, 14, 10, 14, 0));
            hint(l);
        }
        k = Ui.card(this, l);
        if (c.sub()) Ui.item(k, "Jetzt aktualisieren", TimeTree.is(c) ? "Aus TimeTree" : c.url, null, () -> Net.bg.execute(() -> { try { Ui.toast(this, Job.fetch(st, c) + " Termine geladen"); } catch (Exception e) { Ui.toast(this, "Nicht möglich: " + e.getMessage()); } }));
        else if (!c.shared()) Ui.item(k, "Mit anderen teilen", "Macht daraus einen gemeinsamen Kalender", null, () -> Ui.confirm(this, "Kalender teilen?", "Alle Termine in „" + c.name + "“ werden für die sichtbar, die du einlädst.", "Teilen", () -> { c.key = Sync.newKey(); st.putCal(c, true); Sync.get(this).start(); show(); invite(); }));
        if (c.sub()) {
            int own = 0; for (Ev x : st.events(c.id)) if (!x.orig.isEmpty() && !x.orig.equals("-")) own++;
            if (own > 0) Ui.item(k, "Eigene Änderungen verwerfen", own + (own == 1 ? " Termin wurde" : " Termine wurden") + " hier geändert oder gelöscht", null, () -> Ui.confirm(this, "Änderungen verwerfen?", "Die Termine sehen danach wieder aus wie in der Quelle.", "Verwerfen", () -> { st.original(c.id, null); show(); }));
        }
        Ui.item(k, "Als Datei exportieren", "ICS, passt zu jeder Kalender-App", null, () -> tryStart(Files.shareIcs(this, c.name, st.events(c.id))));
        Ui.item(k, c.shared() ? "Kalender verlassen" : c.sub() ? "Abo beenden" : "Kalender löschen", null, null, () -> Ui.confirm(this, c.shared() ? "Verlassen?" : "Löschen?", c.shared() ? "Der Kalender verschwindet von diesem Handy. Die anderen behalten ihn." : c.sub() ? "Der Kalender verschwindet von diesem Handy." : "Alle Termine in „" + c.name + "“ werden gelöscht.", c.shared() ? "Verlassen" : "Löschen", () -> { String id = c.id; name = null; st.listen(this, false); st.removeCal(id); finish(); }));
    }
    private void hint(LinearLayout l) { TextView t = Ui.tv(this, "Verschlüsselt mit dem Code. Wer den Code hat, kann alles sehen und ändern.", 13.5f, Ui.onBg(this)); t.setAlpha(.8f); l.addView(t, Ui.lp(this, -1, -2, 22, 10, 22, 4)); }
    private void emoji() {
        Ui.Sheet s = Ui.sheet(this, "Symbol");
        GridLayout g = new GridLayout(this); g.setColumnCount(5);
        LinearLayout w = Ui.row(this); w.setGravity(android.view.Gravity.CENTER); w.addView(g); s.box.addView(w);
        for (String e : EMOJI) { TextView t = Ui.pad(Ui.tv(this, e, 28, Ui.text(this)), 12, 10); t.setOnClickListener(v -> { s.close(); c.emoji = e; put(); show(); }); g.addView(t); }
    }
    private void invite() {
        String code = Sync.code(c.key);
        Ui.Sheet s = Ui.sheet(this, "Einladen zu „" + c.name + "“");
        TextView t = Ui.bold(Ui.tv(this, code.substring(0, 19) + "\n" + code.substring(20), 19, Ui.text(this))); t.setTypeface(android.graphics.Typeface.MONOSPACE); t.setGravity(android.view.Gravity.CENTER); t.setTextIsSelectable(true);
        s.box.addView(t, Ui.lp(this, -1, -2, 16, 6, 16, 12));
        s.box.addView(Ui.button(this, "Einladung verschicken", true, () -> tryStart(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Komm in unseren Kalender „" + c.name + "“ " + c.emoji + "\n\nIn der App Zeitkreis: Mehr > Kalender und Mitglieder > Mit Code beitreten\n\n" + code), "Einladen"))), Ui.lp(this, -1, -2, 16, 0, 16, 8));
        s.box.addView(Ui.button(this, "Code kopieren", false, () -> { ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Zeitkreis", code)); Ui.toast(this, "Kopiert"); }), Ui.lp(this, -1, -2, 16, 0, 16, 8));
        s.box.addView(Ui.button(this, "App mitschicken", false, () -> tryStart(Files.shareApp(this))), Ui.lp(this, -1, -2, 16, 0, 16, 4));
    }
}
