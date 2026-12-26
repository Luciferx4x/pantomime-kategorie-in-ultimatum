package de.zeitkreis.app;

import java.time.*;
import java.util.*;
import org.json.*;

/** Ein Termin oder Merkzettel. Ganztägig: start/end sind UTC-Mitternacht, end ist exklusiv. */
final class Ev {
    static final class Note { String id, by, name, text; long at; }

    String id = UUID.randomUUID().toString(), cal = "", title = "", loc = "", note = "", url = "", rrule = "", by = "", byName = "";
    String tz = ZoneId.systemDefault().getId();
    boolean allDay, pin, del, memo, done;
    long start, end, upd;
    int color;
    final TreeSet<Long> ex = new TreeSet<>();
    final List<Integer> rem = new ArrayList<>();
    final List<Note> comments = new ArrayList<>();
    /** Namen der Bilder in Pics. picsSet = false: kommt von einer Version vor 1.5, die Bilder nicht kennt. */
    final List<String> pics = new ArrayList<>();
    boolean picsSet;
    /** Nur in Abos und TimeTree-Kalendern: der Stand der Quelle, wenn hier etwas geändert wurde. "-" = nur hier angelegt. */
    String orig = "";
    /** TimeTree: Kennung dort, und ob die Änderung noch gesendet werden muss. */
    String ref = "";
    boolean push;
    /** Derselbe Eintrag in mehreren Kalendern: alle Kopien tragen dieselbe Gruppe, siehe Copies. */
    String grp = "";
    /** Mitglied -> "ja|vielleicht|nein" + Tab + Name + Tab + Zeit */
    final TreeMap<String, String> going = new TreeMap<>();

    ZoneId zone() {
        if (allDay) return ZoneOffset.UTC;
        try { return ZoneId.of(tz); } catch (Exception e) { return ZoneId.systemDefault(); }
    }

    JSONObject json() {
        try {
            JSONObject o = new JSONObject().put("id", id).put("t", title).put("s", start).put("e", end).put("u", upd).put("tz", tz);
            if (!loc.isEmpty()) o.put("l", loc);
            if (!note.isEmpty()) o.put("n", note);
            if (!url.isEmpty()) o.put("w", url);
            if (!rrule.isEmpty()) o.put("r", rrule);
            if (!by.isEmpty()) o.put("b", by).put("bn", byName);
            if (allDay) o.put("a", 1);
            if (pin) o.put("p", 1);
            if (del) o.put("d", 1);
            if (memo) o.put("m", 1);
            if (done) o.put("x", 1);
            if (color != 0) o.put("c", color);
            if (!ex.isEmpty()) o.put("ex", new JSONArray(ex));
            if (!rem.isEmpty()) o.put("rm", new JSONArray(rem));
            if (picsSet || !pics.isEmpty()) o.put("pi", new JSONArray(pics));
            if (!ref.isEmpty()) o.put("rf", ref);
            if (!grp.isEmpty()) o.put("gr", grp);
            if (push) o.put("pu", 1);
            if (orig.equals("-")) o.put("o", "-"); else if (!orig.isEmpty()) o.put("o", new JSONObject(orig));
            if (!going.isEmpty()) o.put("g", new JSONObject(going));
            if (!comments.isEmpty()) {
                JSONArray a = new JSONArray();
                for (Note n : comments) a.put(new JSONObject().put("i", n.id).put("b", n.by).put("n", n.name).put("t", n.text).put("a", n.at));
                o.put("k", a);
            }
            return o;
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    static Ev of(JSONObject o, String cal) {
        Ev e = new Ev();
        e.cal = cal;
        e.id = o.optString("id", e.id); e.title = o.optString("t"); e.start = o.optLong("s"); e.end = o.optLong("e"); e.upd = o.optLong("u");
        e.tz = o.optString("tz", e.tz); e.loc = o.optString("l"); e.note = o.optString("n"); e.url = o.optString("w"); e.rrule = o.optString("r");
        e.by = o.optString("b"); e.byName = o.optString("bn"); e.color = o.optInt("c");
        e.allDay = o.optInt("a") == 1; e.pin = o.optInt("p") == 1; e.del = o.optInt("d") == 1; e.memo = o.optInt("m") == 1; e.done = o.optInt("x") == 1;
        JSONArray a = o.optJSONArray("ex");
        if (a != null) for (int i = 0; i < a.length(); i++) e.ex.add(a.optLong(i));
        a = o.optJSONArray("rm");
        if (a != null) for (int i = 0; i < a.length(); i++) e.rem.add(a.optInt(i));
        e.ref = o.optString("rf"); e.grp = o.optString("gr"); e.push = o.optInt("pu") == 1;
        if (o.has("o")) e.orig = String.valueOf(o.opt("o"));
        a = o.optJSONArray("pi");
        e.picsSet = a != null;
        if (a != null) for (int i = 0; i < a.length() && e.pics.size() < 20; i++) { String p = a.optString(i); if (Pics.valid(p) && !e.pics.contains(p)) e.pics.add(p); }
        a = o.optJSONArray("k");
        if (a != null) for (int i = 0; i < a.length(); i++) {
            JSONObject c = a.optJSONObject(i);
            if (c == null) continue;
            Note n = new Note();
            n.id = c.optString("i"); n.by = c.optString("b"); n.name = c.optString("n"); n.text = c.optString("t"); n.at = c.optLong("a");
            e.comments.add(n);
        }
        JSONObject g = o.optJSONObject("g");
        if (g != null) for (Iterator<String> it = g.keys(); it.hasNext(); ) { String k = it.next(); e.going.put(k, g.optString(k)); }
        return e;
    }

    static boolean same(JSONObject a, JSONObject b, String k) { return String.valueOf(a.opt(k)).equals(String.valueOf(b.opt(k))); }
    /** Neuer Stand der Quelle plus eigene Änderungen: Was hier geändert wurde, bleibt; der Rest folgt der Quelle. Zeit und Wiederholung gehören zusammen. */
    static Ev rebase(Ev mine, Ev in) {
        try {
            JSONObject m = mine.json(), b = new JSONObject(mine.orig), n = in.json(), o = in.json();
            List<String> when = Arrays.asList("s", "e", "a", "tz", "r");
            boolean time = false;
            for (String k : when) time |= !same(m, b, k);
            Set<String> keys = new HashSet<>();
            for (Iterator<String> i = m.keys(); i.hasNext(); ) keys.add(i.next());
            for (Iterator<String> i = b.keys(); i.hasNext(); ) keys.add(i.next());
            keys.removeAll(Arrays.asList("id", "o", "u", "ex"));
            for (String k : keys) if (when.contains(k) ? time : !same(m, b, k)) { if (m.has(k)) o.put(k, m.get(k)); else o.remove(k); }
            Ev e = of(o, in.cal);
            if (time) { e.ex.clear(); e.ex.addAll(mine.ex); } else { TreeSet<Long> x = new TreeSet<>(mine.ex); x.removeAll(of(b, "").ex); e.ex.addAll(x); } // hier gelöschte Einzeltermine
            e.upd = Math.max(mine.upd, in.upd); e.orig = n.toString();
            return e;
        } catch (JSONException x) { return in; }
    }
    /** Eigene Erinnerung in einem Kalender, dessen Erinnerungen sonst aus sind. */
    boolean ownRem() { try { return !orig.isEmpty() && (orig.equals("-") || !same(json(), new JSONObject(orig), "rm")); } catch (JSONException e) { return false; } }

    /** Inhalt einer anderen Kopie übernehmen. all = false: nur, was jeder Kalender kennt. Kommentare und Zusagen gehören zum einzelnen Kalender. */
    void take(Ev s, boolean all) {
        title = s.title; loc = s.loc; note = s.note; url = s.url; rrule = s.rrule; tz = s.tz; allDay = s.allDay; start = s.start; end = s.end;
        TreeSet<Long> x = new TreeSet<>(s.ex); ex.clear(); ex.addAll(x);
        if (!all) return;
        pin = s.pin; memo = s.memo; done = s.done; color = s.color; picsSet = true;
        List<Integer> r = new ArrayList<>(s.rem); rem.clear(); rem.addAll(r);
        List<String> p = new ArrayList<>(s.pics); pics.clear(); pics.addAll(p);
    }
    /** Der Inhalt als Text, zum Vergleich zweier Kopien. */
    String body(boolean all) {
        JSONObject o = json();
        StringBuilder s = new StringBuilder(allDay ? "" : tz);
        for (String k : (all ? "t s e l n w r a ex p m x c rm" : "t s e l n w r a ex").split(" ")) s.append(k).append('=').append(o.opt(k)).append(';');
        return s.append(all ? pics : "").toString();
    }

    Ev copy() { return of(json(), cal); }

    private static long goingAt(String s) {
        try { return Long.parseLong(s.substring(s.lastIndexOf('\t') + 1)); } catch (Exception e) { return 0; }
    }

    /** Zusammenführen zweier Stände: Felder nach Zeitstempel, Kommentare und Zusagen vereinigt. Reihenfolge egal. */
    static Ev merge(Ev a, Ev b) {
        boolean first = a.upd != b.upd ? a.upd > b.upd : core(a).compareTo(core(b)) >= 0;
        Ev w = (first ? a : b).copy(), l = first ? b : a;
        if (!w.picsSet && l.picsSet && !w.del) { w.picsSet = true; w.pics.addAll(l.pics); } // ältere Version hat geändert: Bilder behalten
        if (w.grp.isEmpty() && !w.del || a.upd == b.upd && l.grp.compareTo(w.grp) > 0) w.grp = l.grp; // ältere Versionen kennen die Gruppe nicht
        Set<String> have = new HashSet<>();
        for (Note n : w.comments) have.add(n.id);
        for (Note n : l.comments) if (have.add(n.id)) w.comments.add(n);
        Collections.sort(w.comments, (x, y) -> x.at != y.at ? Long.compare(x.at, y.at) : x.id.compareTo(y.id));
        for (Map.Entry<String, String> g : l.going.entrySet()) {
            String o = w.going.get(g.getKey());
            long x = goingAt(g.getValue()), y = o == null ? -1 : goingAt(o);
            if (x > y || x == y && g.getValue().compareTo(o) > 0) w.going.put(g.getKey(), g.getValue());
        }
        return w;
    }

    private static String core(Ev e) {
        Ev c = e.copy(); c.comments.clear(); c.going.clear();
        return c.canon();
    }

    /** Vergleichbare Textform, unabhängig von der Schlüsselreihenfolge. */
    String canon() {
        JSONObject o = json();
        StringBuilder s = new StringBuilder();
        for (String k : "id t s e u tz l n w r b bn a p d m x c ex rm k".split(" ")) s.append(k).append('=').append(o.opt(k)).append(';');
        return s.append(going).append(pics.isEmpty() ? "" : "|" + pics).toString();
    }

    boolean matches(String q) {
        q = q.toLowerCase(Locale.ROOT);
        return (title + "\n" + loc + "\n" + note).toLowerCase(Locale.ROOT).contains(q);
    }
}
