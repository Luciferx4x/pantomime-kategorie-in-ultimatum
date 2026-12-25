package de.zeitkreis.app;

import java.time.*;
import java.util.*;
import org.json.*;

/** Veranstaltungen in der Nähe: Mobilizon (offen), OpenLigaDB (Fußball) und Ticketmaster (mit eigenem Gratis-Schlüssel). */
final class Discover {
    static final class Item {
        String id = "", title = "", place = "", city = "", url = "", src = "";
        long start, end;
        JSONObject json() throws JSONException { return new JSONObject().put("i", id).put("t", title).put("p", place).put("c", city).put("u", url).put("q", src).put("s", start).put("e", end); }
        static Item of(JSONObject o) { Item d = new Item(); d.id = o.optString("i"); d.title = o.optString("t"); d.place = o.optString("p"); d.city = o.optString("c"); d.url = o.optString("u"); d.src = o.optString("q"); d.start = o.optLong("s"); d.end = o.optLong("e"); return d; }
        Occ occ() { Occ o = new Occ(); o.src = Occ.DISCOVER; o.title = title; o.loc = place; o.start = start; o.end = end; o.info = url; o.color = S.num("discColor", 0xFFF59E0B); return o; }
        Ev ev() { Ev e = new Ev(); e.title = title; e.loc = place; e.url = url; e.start = start; e.end = end; return e; }
    }

    /** Eigener Schlüssel aus den Einstellungen, sonst der beim Bauen eingesetzte. */
    static String tmKey() { String k = S.str("tmKey", ""); return k.isEmpty() ? BuildConfig.TM_KEY : k; }

    private static List<Item> mem;
    static volatile String error = "";
    static synchronized List<Item> cached(Store st) {
        if (mem != null) return mem;
        List<Item> l = new ArrayList<>();
        String s = st.read("discover");
        if (s != null) try { JSONArray a = new JSONArray(s); for (int i = 0; i < a.length(); i++) l.add(Item.of(a.getJSONObject(i))); } catch (JSONException ignored) { }
        return mem = l;
    }

    /** Lädt für alle gemerkten Orte neu. Nur im Hintergrund aufrufen. */
    static void refresh(Store st) {
        Map<String, Item> all = new LinkedHashMap<>();
        StringBuilder err = new StringBuilder();
        Set<String> off = S.set("discOff"), failed = new HashSet<>();
        for (JSONObject c : S.cities()) {
            String n = c.optString("n");
            for (String src : new String[]{"Mobilizon", "Fußball", "Ticketmaster"}) {
                if (off.contains(src) || src.equals("Ticketmaster") && tmKey().isEmpty()) continue;
                try {
                    for (Item i : src.equals("Mobilizon") ? mobilizon(c) : src.equals("Fußball") ? football(n) : ticketmaster(c)) { i.city = n; i.src = src; if (i.end < i.start + 60000) i.end = i.start + 2 * 3600000L; if (i.end > System.currentTimeMillis()) all.put(src + i.id, i); }
                } catch (Exception e) { failed.add(src); if (err.indexOf(src) < 0) err.append(err.length() > 0 ? ", " : "").append(src); }
            }
        }
        // Fällt eine Quelle aus, bleiben ihre letzten Ergebnisse stehen.
        for (Item i : cached(st)) if (failed.contains(i.src) && i.end > System.currentTimeMillis()) all.putIfAbsent(i.src + i.id, i);
        List<Item> l = new ArrayList<>(all.values());
        Collections.sort(l, (a, b) -> Long.compare(a.start, b.start));
        error = err.length() == 0 ? "" : "Nicht erreichbar: " + err;
        JSONArray a = new JSONArray();
        try { for (Item i : l) a.put(i.json()); } catch (JSONException ignored) { }
        st.write("discover", a.toString());
        synchronized (Discover.class) { mem = l; }
        S.p.edit().putLong("tmp_disc", System.currentTimeMillis()).apply();
        st.changed();
    }

    static final String SERVERS = "mobilizon.fr mobilize.berlin";
    /** Die zentrale Mobilizon-Suche ist eingestellt, darum werden einzelne Server gefragt. Sie kennen auch Termine verbundener Server. */
    static List<Item> mobilizon(JSONObject c) throws Exception {
        String q = "query($l:String,$r:Float,$b:DateTime){searchEvents(location:$l,radius:$r,beginsOn:$b,limit:80,sortBy:START_TIME_ASC){elements{uuid title url beginsOn endsOn physicalAddress{description street locality}}}}";
        String body = new JSONObject().put("query", q).put("variables", new JSONObject().put("l", geohash(c.optDouble("la"), c.optDouble("lo"))).put("r", S.num("discKm", 30)).put("b", Instant.ofEpochSecond(System.currentTimeMillis() / 1000).toString())).toString();
        Map<String, Item> all = new LinkedHashMap<>();
        Exception last = null;
        int ok = 0;
        for (String h : S.str("mobServers", SERVERS).trim().split("[,\\s]+")) try { for (Item i : parseMobilizon(Net.post("https://" + h.replaceFirst("^https?://", "").replaceAll("/.*", "") + "/api", body))) all.put(i.id, i); ok++; } catch (Exception e) { last = e; }
        if (ok == 0 && last != null) throw last;
        return new ArrayList<>(all.values());
    }
    static String geohash(double la, double lo) {
        double[] y = {-90, 90}, x = {-180, 180};
        StringBuilder s = new StringBuilder();
        for (int i = 0, v = 0; s.length() < 7; ) {
            double[] r = i % 2 == 0 ? x : y;
            double m = (r[0] + r[1]) / 2, p = i % 2 == 0 ? lo : la;
            v <<= 1;
            if (p >= m) { v |= 1; r[0] = m; } else r[1] = m;
            if (++i % 5 == 0) { s.append("0123456789bcdefghjkmnpqrstuvwxyz".charAt(v)); v = 0; }
        }
        return s.toString();
    }
    static List<Item> parseMobilizon(String s) throws JSONException {
        List<Item> l = new ArrayList<>();
        JSONArray a = new JSONObject(s).getJSONObject("data").getJSONObject("searchEvents").getJSONArray("elements");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            Item d = new Item();
            d.id = o.optString("uuid"); d.title = o.optString("title"); d.url = o.optString("url");
            d.start = time(o.optString("beginsOn")); d.end = time(o.optString("endsOn"));
            JSONObject p = o.optJSONObject("physicalAddress");
            if (p != null) d.place = join(p.optString("description"), join(p.optString("street"), p.optString("locality")));
            if (d.start > 0 && !d.title.isEmpty()) l.add(d);
        }
        return l;
    }
    static List<Item> football(String city) throws Exception {
        List<Item> l = new ArrayList<>();
        LocalDate n = LocalDate.now();
        int season = n.getMonthValue() >= 7 ? n.getYear() : n.getYear() - 1;
        int ok = 0;
        Exception last = null;
        for (String lg : new String[]{"bl1", "bl2", "bl3"}) try { l.addAll(parseLiga(Net.get("https://api.openligadb.de/getmatchdata/" + lg + "/" + season), city)); ok++; } catch (Exception e) { last = e; }
        if (ok == 0 && last != null) throw last;
        return l;
    }
    static List<Item> parseLiga(String s, String city) throws JSONException {
        List<Item> l = new ArrayList<>();
        String key = city.toLowerCase(Locale.ROOT).replaceAll("[ (,/].*", "");
        JSONArray a = new JSONArray(s);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i), h = o.getJSONObject("team1"), g = o.getJSONObject("team2"), loc = o.optJSONObject("location");
            String lc = loc == null || loc.isNull("locationCity") ? "" : loc.optString("locationCity");
            if (key.length() < 3 || !h.optString("teamName").toLowerCase(Locale.ROOT).contains(key) && !lc.toLowerCase(Locale.ROOT).startsWith(key)) continue;
            Item d = new Item();
            d.id = o.optString("matchID"); d.title = "⚽ " + h.optString("teamName") + " – " + g.optString("teamName");
            d.place = join(loc == null || loc.isNull("locationStadium") ? "" : loc.optString("locationStadium"), lc);
            d.start = time(o.optString("matchDateTimeUTC")); d.end = d.start + 105 * 60000L;
            if (d.start > 0) l.add(d);
        }
        return l;
    }
    static List<Item> ticketmaster(JSONObject c) throws Exception {
        return parseTm(Net.get("https://app.ticketmaster.com/discovery/v2/events.json?size=100&sort=date,asc&locale=*&unit=km&radius=" + S.num("discKm", 30) + "&latlong=" + c.optDouble("la") + "," + c.optDouble("lo")
                + "&startDateTime=" + Net.enc(Instant.ofEpochSecond(System.currentTimeMillis() / 1000).toString()) + "&apikey=" + Net.enc(tmKey())));
    }
    static List<Item> parseTm(String s) throws JSONException {
        List<Item> l = new ArrayList<>();
        JSONObject em = new JSONObject(s).optJSONObject("_embedded");
        JSONArray a = em == null ? null : em.optJSONArray("events");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i), st = o.getJSONObject("dates").getJSONObject("start");
            Item d = new Item();
            d.id = o.optString("id"); d.title = o.optString("name"); d.url = o.optString("url");
            d.start = time(st.optString("dateTime"));
            if (d.start == 0 && st.has("localDate")) d.start = LocalDate.parse(st.getString("localDate")).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            JSONObject v = o.optJSONObject("_embedded");
            JSONArray vs = v == null ? null : v.optJSONArray("venues");
            if (vs != null && vs.length() > 0) { JSONObject x = vs.getJSONObject(0), ct = x.optJSONObject("city"); d.place = join(x.optString("name"), ct == null ? "" : ct.optString("name")); }
            if (d.start > 0) l.add(d);
        }
        return l;
    }

    private static String join(String a, String b) { return a.isEmpty() || a.equals("null") ? b.equals("null") ? "" : b : b.isEmpty() || b.equals("null") || a.contains(b) ? a : a + ", " + b; }
    static long time(String s) {
        if (s == null || s.length() < 16) return 0;
        try { return OffsetDateTime.parse(s).toInstant().toEpochMilli(); } catch (Exception e) {
            try { return LocalDateTime.parse(s.substring(0, 16)).atZone(ZoneOffset.UTC).toInstant().toEpochMilli(); } catch (Exception x) { return 0; }
        }
    }

    /** Ortssuche: [{n, la, lo, cc, r, info}] */
    static List<JSONObject> search(String q) throws Exception { return parseGeo(Net.get("https://geocoding-api.open-meteo.com/v1/search?count=10&language=de&name=" + Net.enc(q))); }
    static List<JSONObject> parseGeo(String s) throws JSONException {
        List<JSONObject> l = new ArrayList<>();
        JSONArray a = new JSONObject(s).optJSONArray("results");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            String cc = o.optString("country_code"), a1 = o.optString("admin1"), r = "";
            for (String[] x : Holidays.regions(cc)) if (a1.equalsIgnoreCase(x[1]) || a1.toLowerCase(Locale.ROOT).contains(x[1].toLowerCase(Locale.ROOT))) r = x[0];
            l.add(new JSONObject().put("n", o.optString("name")).put("la", o.getDouble("latitude")).put("lo", o.getDouble("longitude")).put("cc", cc).put("r", r).put("info", a1 + (a1.isEmpty() ? "" : ", ") + o.optString("country")));
        }
        return l;
    }
}
