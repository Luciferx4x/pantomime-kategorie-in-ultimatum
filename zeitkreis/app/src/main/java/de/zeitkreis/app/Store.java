package de.zeitkreis.app;

import android.content.Context;
import android.os.*;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Kalender und Termine der App, liegen als Dateien auf dem Handy. */
final class Store {
    interface Listener { void changed(); }
    private static Store me;
    static synchronized Store get(Context c) { if (me == null) me = new Store(c.getApplicationContext()); return me; }
    static synchronized void resetForTest() { me = null; }

    final Context ctx;
    private final File dir;
    private final LinkedHashMap<String, Cal> cals = new LinkedHashMap<>();
    private final Map<String, LinkedHashMap<String, Ev>> evs = new HashMap<>();
    private final Set<Listener> listeners = new LinkedHashSet<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    volatile int version;

    private Store(Context c) {
        ctx = c; S.init(c);
        dir = new File(c.getFilesDir(), "data");
        dir.mkdirs();
        try {
            String s = read("calendars");
            if (s != null) { JSONArray a = new JSONArray(s); for (int i = 0; i < a.length(); i++) { Cal x = Cal.of(a.getJSONObject(i)); cals.put(x.id, x); } }
        } catch (JSONException ignored) { }
        for (Cal x : cals.values()) {
            LinkedHashMap<String, Ev> m = new LinkedHashMap<>();
            try { String s = read("ev_" + x.id); if (s != null) { JSONArray a = new JSONArray(s); for (int i = 0; i < a.length(); i++) { Ev e = Ev.of(a.getJSONObject(i), x.id); m.put(e.id, e); } } } catch (JSONException ignored) { }
            evs.put(x.id, m);
        }
        if (cals.isEmpty()) { Cal x = new Cal(); x.name = "Privat"; x.emoji = "😀"; x.upd = 1; cals.put(x.id, x); evs.put(x.id, new LinkedHashMap<>()); saveCals(); }
    }

    String read(String n) {
        try { return new String(new AtomicFile(new File(dir, n)).readFully(), StandardCharsets.UTF_8); } catch (IOException e) { return null; }
    }
    synchronized void write(String n, String s) {
        AtomicFile f = new AtomicFile(new File(dir, n));
        FileOutputStream o = null;
        try { o = f.startWrite(); o.write(s.getBytes(StandardCharsets.UTF_8)); f.finishWrite(o); } catch (IOException e) { if (o != null) f.failWrite(o); }
    }
    private void saveCals() { JSONArray a = new JSONArray(); for (Cal c : cals.values()) a.put(c.json()); write("calendars", a.toString()); }
    private void saveEvs(String cal) {
        JSONArray a = new JSONArray();
        Map<String, Ev> m = evs.get(cal);
        if (m != null) for (Ev e : m.values()) a.put(e.json());
        write("ev_" + cal, a.toString());
    }

    void listen(Listener l, boolean on) { if (on) listeners.add(l); else listeners.remove(l); }
    void changed() {
        version++;
        main.post(() -> { for (Listener l : new ArrayList<>(listeners)) l.changed(); });
        Rem.schedule(ctx);
        Widgets.update(ctx);
    }

    synchronized List<Cal> cals() { return new ArrayList<>(cals.values()); }
    synchronized Cal cal(String id) { return cals.get(id); }
    synchronized List<Cal> writable() { List<Cal> l = new ArrayList<>(); for (Cal c : cals.values()) if (!c.sub()) l.add(c); return l; }
    synchronized List<Ev> events(String cal) { Map<String, Ev> m = evs.get(cal); return m == null ? new ArrayList<>() : new ArrayList<>(m.values()); }
    synchronized Ev event(String cal, String id) { Map<String, Ev> m = evs.get(cal); return m == null ? null : m.get(id); }

    void putCal(Cal c, boolean edited) {
        synchronized (this) {
            if (edited) c.upd = System.currentTimeMillis();
            cals.put(c.id, c);
            if (!evs.containsKey(c.id)) evs.put(c.id, new LinkedHashMap<>());
            saveCals();
        }
        changed();
        if (edited && c.shared()) Sync.get(ctx).publishSoon(c.id);
    }
    void removeCal(String id) {
        Cal c;
        synchronized (this) { c = cals.remove(id); evs.remove(id); new AtomicFile(new File(dir, "ev_" + id)).delete(); saveCals(); }
        if (c != null && c.shared()) Sync.get(ctx).leave(c);
        changed();
    }

    /** Eigene Änderung speichern und an geteilte Kalender schicken. Kopien in anderen Kalendern ziehen mit. */
    void save(Ev e) {
        synchronized (this) {
            Map<String, Ev> m = evs.get(e.cal);
            if (m == null) return;
            Ev old = m.get(e.id);
            put(m, e, Math.max(System.currentTimeMillis(), old == null ? 0 : old.upd + 1));
        }
        sent(e);
        mirror(e, true, true);
    }
    private void put(Map<String, Ev> m, Ev e, long upd) {
        Ev old = m.get(e.id);
        e.upd = upd;
        Cal k = cals.get(e.cal);
        boolean sub = k != null && k.sub();
        e.orig = !sub ? "" : old == null ? "-" : !old.orig.isEmpty() ? old.orig : !e.del && old.body(true).equals(e.body(true)) ? "" : old.json().toString();
        e.ref = sub && old != null ? old.ref : "";
        e.push = sub && TimeTree.writes(ctx, k) && TimeTree.differs(e);
        if (!sub && e.by.isEmpty()) { e.by = S.myId(); e.byName = S.myName(); }
        e.picsSet = true;
        m.put(e.id, e);
        saveEvs(e.cal);
    }
    private void sent(Ev e) {
        changed();
        Cal c = cal(e.cal);
        if (c != null && c.shared()) Sync.get(ctx).publishSoon(e.cal);
        if (e.push) TimeTree.pushSoon(ctx);
    }
    /**
     * Die Kopien in anderen Kalendern übernehmen den Inhalt. local = false: Die Änderung kam von jemand anderem, dann zählt die neuere.
     * Der Zeitstempel wird übernommen, damit zwei Handys mit denselben Kalendern zum selben Ergebnis kommen und sich nicht hochschaukeln.
     */
    private void mirror(Ev e, boolean local, boolean all) {
        if (e.grp.isEmpty() || e.del) return;
        List<Ev> l = new ArrayList<>();
        synchronized (this) {
            for (Map.Entry<String, LinkedHashMap<String, Ev>> k : evs.entrySet()) if (!k.getKey().equals(e.cal)) for (Ev x : new ArrayList<>(k.getValue().values())) {
                if (x.del || !x.grp.equals(e.grp) || !local && x.upd >= e.upd || x.body(all).equals(e.body(all))) continue;
                Ev n = x.copy(); n.take(e, all);
                put(k.getValue(), n, local ? Math.max(e.upd, x.upd + 1) : e.upd);
                l.add(n);
            }
        }
        for (Ev n : l) sent(n);
        Copies.follow(ctx, e);
    }
    void delete(Ev e) {
        Ev d = e.copy();
        Cal c = cal(e.cal);
        Ev now = event(e.cal, e.id); // die Ansicht kann älter sein als das letzte Senden
        if (c != null && (c.shared() || c.sub() && !(now == null ? e : now).orig.equals("-"))) { // im Abo gemerkt, sonst käme er beim nächsten Abgleich zurück
            d.del = true; d.title = ""; d.note = ""; d.loc = ""; d.url = ""; d.rrule = ""; d.comments.clear(); d.going.clear(); d.ex.clear(); d.rem.clear(); d.pics.clear();
            save(d);
        } else {
            synchronized (this) { Map<String, Ev> m = evs.get(e.cal); if (m != null) m.remove(e.id); saveEvs(e.cal); }
            changed();
        }
    }

    /** TimeTree hat den Stand sent angenommen. Die Kennung hier bleibt, ref ist die dort. Seitdem Geändertes bleibt vorgemerkt. */
    boolean pushed(Ev sent, String ref) {
        synchronized (this) {
            LinkedHashMap<String, Ev> m = evs.get(sent.cal);
            Ev e = m == null ? null : m.get(sent.id);
            if (e == null) return false;
            if (e.del && sent.del) m.remove(e.id);
            else {
                e = e.copy(); e.ref = ref; e.orig = TimeTree.known(sent, ref);
                e.push = TimeTree.differs(e);
                try { JSONObject a = e.json(), b = new JSONObject(e.orig); boolean eq = true; for (String k : "t s e tz l n w r a p d c ex rm pi".split(" ")) eq &= Ev.same(a, b, k) || k.equals("pi") && e.pics.isEmpty(); if (eq) e.orig = ""; } catch (JSONException ignored) { }
                m.put(e.id, e);
            }
            saveEvs(sent.cal);
        }
        changed();
        return true;
    }
    /** Abgelehnt oder zurückgestellt: bleibt nur hier. */
    void setPush(Ev e, boolean on) {
        synchronized (this) { Map<String, Ev> m = evs.get(e.cal); Ev x = m == null ? null : m.get(e.id); if (x == null || x.upd != e.upd) return; x = x.copy(); x.push = on; m.put(x.id, x); saveEvs(e.cal); }
        changed();
    }

    /** Eigene Änderungen in einem Abo verwerfen; id = null: im ganzen Kalender. */
    void original(String cal, String id) {
        synchronized (this) {
            Map<String, Ev> m = evs.get(cal);
            if (m == null) return;
            for (Ev e : new ArrayList<>(m.values())) if ((id == null || id.equals(e.id)) && !e.orig.isEmpty() && !e.orig.equals("-")) try { m.put(e.id, Ev.of(new JSONObject(e.orig), cal)); } catch (JSONException ignored) { }
            saveEvs(cal);
        }
        changed();
    }

    /** Kommentar oder Zusage: ändert den Zeitstempel des Termins nicht, damit nichts überschrieben wird. */
    void touch(Ev e) {
        synchronized (this) { Map<String, Ev> m = evs.get(e.cal); if (m == null) return; m.put(e.id, e); saveEvs(e.cal); }
        changed();
        Cal c = cal(e.cal);
        if (c != null && c.shared()) Sync.get(ctx).publishSoon(e.cal);
    }

    /** Import oder Abo: ersetzt bei Abos alles, ergänzt sonst. Rückgabe: Anzahl neuer Termine. */
    int importAll(String cal, List<Ev> l, boolean replace) {
        int n = 0;
        List<Ev> linked = new ArrayList<>(); // die Quelle hat einen Eintrag geändert, der auch in anderen Kalendern steht
        synchronized (this) {
            LinkedHashMap<String, Ev> m = evs.get(cal);
            if (m == null) return 0;
            Map<String, Ev> prev = new LinkedHashMap<>();
            Map<String, String> known = new HashMap<>(); // hier angelegte Termine behalten ihre Kennung
            if (replace) { prev.putAll(m); m.clear(); for (Ev p : prev.values()) if (!p.ref.isEmpty()) known.put(p.ref, p.id); }
            for (Ev e : l) {
                e.cal = cal;
                if (known.containsKey(e.ref)) e.id = known.get(e.ref);
                Ev p = prev.remove(e.id);
                if (p != null) { e.comments.clear(); e.comments.addAll(p.comments); }
                if (p != null && !p.orig.isEmpty() && !p.orig.equals("-")) e = Ev.rebase(p, e);
                if (p != null && !p.grp.isEmpty()) { e.grp = p.grp; if (!e.body(false).equals(p.body(false))) linked.add(e); }
                if (e.upd == 0) e.upd = System.currentTimeMillis(); if (m.put(e.id, e) == null) n++; }
            for (Ev p : prev.values()) if (!p.orig.isEmpty() && !p.del && (p.ref.isEmpty() || !p.pics.isEmpty() || TimeTree.differs(p))) m.put(p.id, p); // hier Angelegtes oder Geändertes nie wegwerfen; Gesendetes folgt TimeTree
            saveEvs(cal);
        }
        changed();
        for (Ev e : linked) mirror(e, true, false);
        Cal c = cal(cal);
        if (c != null && c.shared()) Sync.get(ctx).publishSoon(cal);
        return n;
    }

    /** Stand eines anderen Geräts einmischen. Gibt neue oder geänderte Termine zurück; same[0] = beide Stände sind jetzt gleich. */
    List<Ev[]> mergeRemote(String cal, List<Ev> in, boolean[] same) {
        List<Ev[]> diff = new ArrayList<>();
        synchronized (this) {
            LinkedHashMap<String, Ev> m = evs.get(cal);
            if (m == null) return diff;
            Set<String> seen = new HashSet<>();
            same[0] = true;
            boolean group = false;
            for (Ev r : in) {
                seen.add(r.id);
                Ev mine = m.get(r.id);
                Ev w = mine == null ? r : Ev.merge(mine, r);
                String wc = w.canon();
                if (!wc.equals(r.canon())) same[0] = false;
                if (mine == null || !wc.equals(mine.canon())) { m.put(r.id, w); diff.add(new Ev[]{mine, w}); }
                else if (!w.grp.equals(mine.grp)) { m.put(r.id, w); group = true; }
            }
            long old = System.currentTimeMillis() - 90L * 86400000;
            for (Ev e : m.values()) if (!seen.contains(e.id) && !(e.del && e.upd < old)) same[0] = false;
            if (!diff.isEmpty() || group) saveEvs(cal);
        }
        if (!diff.isEmpty()) changed();
        for (Ev[] d : diff) if (d[0] == null || !d[0].body(true).equals(d[1].body(true))) mirror(d[1], false, true);
        return diff;
    }

    String backup() throws JSONException {
        JSONObject o = new JSONObject().put("zeitkreis", 1).put("settings", S.export());
        JSONArray a = new JSONArray();
        for (Cal c : cals()) { JSONArray x = new JSONArray(); for (Ev e : events(c.id)) x.put(e.json()); a.put(new JSONObject().put("cal", c.json()).put("events", x)); }
        JSONObject p = new JSONObject();
        long sum = 0;
        missing = 0;
        for (Cal c : cals()) for (Ev e : events(c.id)) for (String id : e.pics) if (!p.has(id)) try {
            if (sum + Pics.file(ctx, id).length() > PICS || !Pics.has(ctx, id)) { missing++; continue; }
            byte[] b = Pics.read(ctx, id); sum += b.length;
            p.put(id, android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP));
        } catch (IOException x) { missing++; }
        if (p.length() > 0) o.put("pics", p);
        return o.put("cals", a).toString();
    }
    /** So viele Bilder passen in eine Sicherung; missing = beim letzten Mal ausgelassen. */
    private static final long PICS = 24 << 20;
    int missing;
    void restore(String s) throws JSONException {
        JSONObject o = new JSONObject(s);
        if (o.optInt("zeitkreis") != 1) throw new JSONException("Keine Kalenda-Sicherung");
        S.restore(o.getJSONObject("settings"));
        JSONObject p = o.optJSONObject("pics");
        if (p != null) for (Iterator<String> it = p.keys(); it.hasNext(); ) { String id = it.next(); try { if (Pics.valid(id)) Pics.accept(ctx, id, android.util.Base64.decode(p.getString(id), 0)); } catch (IOException | IllegalArgumentException ignored) { } }
        JSONArray a = o.getJSONArray("cals");
        for (int i = 0; i < a.length(); i++) {
            Cal c = Cal.of(a.getJSONObject(i).getJSONObject("cal"));
            JSONArray x = a.getJSONObject(i).getJSONArray("events");
            List<Ev> l = new ArrayList<>();
            for (int j = 0; j < x.length(); j++) { Ev e = Ev.of(x.getJSONObject(j), c.id); e.push = false; l.add(e); } // Altes nicht von selbst an TimeTree senden
            putCal(c, false);
            boolean[] same = {false};
            mergeRemote(c.id, l, same);
        }
        changed();
    }
}
