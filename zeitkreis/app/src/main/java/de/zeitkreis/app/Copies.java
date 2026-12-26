package de.zeitkreis.app;

import android.content.*;
import java.util.*;
import org.json.*;

/**
 * Ein Eintrag in mehreren Kalendern: in jedem liegt eine eigene Kopie, alle tragen dieselbe Gruppe (Ev.grp).
 * Kopien in Gerätekalendern (Google, Samsung ...) können das nicht speichern, sie stehen in einer Liste nur auf diesem Handy.
 */
final class Copies {
    /** Alle Kopien in Kalenda, die gefragte zuerst. */
    static List<Ev> of(Store st, Ev e) {
        List<Ev> l = new ArrayList<>();
        Ev me = st.event(e.cal, e.id);
        if (me != null && !me.del) l.add(me);
        if (!e.grp.isEmpty()) l.addAll(of(st, e.grp, e.cal));
        return l;
    }
    static List<Ev> of(Store st, String grp, String notCal) {
        List<Ev> l = new ArrayList<>();
        if (!grp.isEmpty()) for (Cal c : st.cals()) if (!c.id.equals(notCal)) for (Ev x : st.events(c.id)) if (!x.del && x.grp.equals(grp)) { l.add(x); break; }
        return l;
    }

    // ---- Gerätekalender ----
    // Eigene Datei, vom Backup ausgenommen: auf einem anderen Handy gehören die Nummern zu fremden Terminen.
    private static JSONObject links(Context c) { try { return new JSONObject(c.getSharedPreferences("geraet", 0).getString("links", "{}")); } catch (JSONException e) { return new JSONObject(); } }
    private static synchronized void link(Context c, String grp, long cal, JSONObject to) {
        if (grp.isEmpty()) return;
        try {
            JSONObject all = links(c), g = all.optJSONObject(grp);
            if (g == null) g = new JSONObject();
            if (to == null) g.remove("" + cal); else g.put("" + cal, to);
            if (g.length() == 0) all.remove(grp); else all.put(grp, g);
            c.getSharedPreferences("geraet", 0).edit().putString("links", all.toString()).commit();
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }
    /** Kalender -> Termin. Nur was wirklich noch der verknüpfte Termin ist, nie ein fremder mit derselben Nummer. */
    static Map<Long, Long> device(Context c, String grp) {
        Map<Long, Long> m = new LinkedHashMap<>();
        JSONObject g = grp.isEmpty() ? null : links(c).optJSONObject(grp);
        if (g != null) for (Iterator<String> i = g.keys(); i.hasNext(); ) {
            String k = i.next(); JSONObject o = g.optJSONObject(k);
            Ev e = o == null ? null : Device.event(c, o.optLong("id"));
            if (e != null && e.cal.equals("dev:" + k) && (e.title.equals(o.optString("t")) || e.start == o.optLong("s"))) m.put(Long.parseLong(k), o.optLong("id"));
        }
        return m;
    }
    static String groupOf(Context c, long dev) {
        JSONObject all = links(c);
        for (Iterator<String> i = all.keys(); i.hasNext(); ) { String g = i.next(); if (device(c, g).containsValue(dev)) return g; }
        return "";
    }
    /** Schreibt den Stand in einen Gerätekalender. remind = false: Kalenda erinnert schon selbst. */
    private static void write(Context c, long cal, Long id, Ev e, boolean remind) {
        Ev x = e.copy();
        if (!remind) x.rem.clear();
        String h = Sync.hex(Sync.sha(x.body(true).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        JSONObject g = links(c).optJSONObject(e.grp), o = g == null ? null : g.optJSONObject("" + cal);
        if (id != null && o != null && h.equals(o.optString("h"))) return;
        long n = id == null ? Device.insert(c, cal, x) : id;
        if (id != null) Device.update(c, id, cal, x);
        try { link(c, e.grp, cal, new JSONObject().put("id", n).put("t", x.title).put("s", x.start).put("h", h)); } catch (JSONException y) { throw new IllegalStateException(y); }
    }
    /** Eine Kopie in Kalenda hat sich geändert: die in den Gerätekalendern folgen. */
    static void follow(Context c, Ev e) {
        for (Map.Entry<Long, Long> d : device(c, e.grp).entrySet()) try { write(c, d.getKey(), d.getValue(), e, false); } catch (RuntimeException ignored) { }
    }

    static Set<String> cals(Store st, Ev e) {
        Set<String> s = new LinkedHashSet<>();
        for (Ev x : of(st, e)) s.add(x.cal);
        for (long d : device(st.ctx, e.grp).keySet()) s.add("dev:" + d);
        return s;
    }

    /**
     * Speichert den neuen Stand in genau diesen Kalendern: vorhandene Kopien ändern, fehlende anlegen, abgewählte löschen.
     * old = die geöffnete Kopie in Kalenda, dev = der geöffnete Termin eines Gerätekalenders.
     */
    static void save(Store st, Ev e, Ev old, long dev, String devCal, Set<String> in) {
        Context c = st.ctx;
        if (old != null && !old.grp.isEmpty()) e.grp = old.grp;
        if (e.grp.isEmpty() && in.size() > 1) e.grp = UUID.randomUUID().toString();
        List<Ev> have = old != null ? of(st, old) : of(st, e.grp, null);
        Map<Long, Long> gone = device(c, e.grp);
        if (dev != 0) gone.put(Long.parseLong(devCal.substring(4)), dev);
        List<String> own = new ArrayList<>();
        for (String k : in) if (!k.startsWith("dev:")) own.add(k);
        // Zuerst die fremden Kalender: lehnt einer ab, ist hier noch nichts verändert.
        boolean first = own.isEmpty();
        for (String k : in) if (k.startsWith("dev:")) { long d = Long.parseLong(k.substring(4)); write(c, d, gone.remove(d), e, first); first = false; }
        boolean moved = !have.isEmpty();
        for (Ev h : have) if (own.contains(h.cal)) moved = false;
        for (Ev h : have) if (!own.contains(h.cal)) st.delete(h);
        for (Map.Entry<Long, Long> d : gone.entrySet()) { Device.delete(c, d.getValue()); link(c, e.grp, d.getKey(), null); }
        boolean done = false;
        for (Ev h : have) if (own.remove(h.cal) && !done) { Ev x = h.copy(); x.take(e, true); x.grp = e.grp; st.save(x); done = true; } // die übrigen zieht save nach
        for (String k : own) {
            Ev x = e.copy();
            x.cal = k; x.del = false; x.orig = ""; x.ref = ""; x.push = false;
            if (!have.isEmpty() || k != own.get(0)) x.id = UUID.randomUUID().toString();
            x.comments.clear(); x.going.clear();
            if (moved) { x.comments.addAll(have.get(0).comments); x.going.putAll(have.get(0).going); moved = false; } else { x.by = ""; x.byName = ""; }
            st.save(x);
        }
        st.changed();
    }

    /** Überall löschen. */
    static void delete(Store st, String grp, Ev e, long dev) {
        for (Ev x : e != null ? of(st, e) : of(st, grp, null)) st.delete(x);
        Map<Long, Long> d = device(st.ctx, grp);
        for (Map.Entry<Long, Long> x : d.entrySet()) { Device.delete(st.ctx, x.getValue()); link(st.ctx, grp, x.getKey(), null); }
        if (dev != 0 && !d.containsValue(dev)) Device.delete(st.ctx, dev);
        st.changed();
    }
}
