package de.zeitkreis.app;

import java.time.*;
import java.util.*;
import org.json.*;

/** Veranstaltungen in der Nähe: destination.one (offene Daten der Städte und Regionen), PRINZ und urbanite (Clubs und Konzerte in Großstädten), Mobilizon (offen), OpenLigaDB (Fußball) und Ticketmaster (mit eigenem Gratis-Schlüssel). */
final class Discover {
    static final class Item {
        String id = "", title = "", place = "", city = "", url = "", src = "", cat = "", lic = "";
        /** Eintritt als Text, leer wenn die Quelle nichts sagt. */
        String price = "";
        /** Alle Ticketstufen, eine je Zeile. */
        String fees = "";
        /** Der Eintritt wurde schon nachgesehen. */
        boolean seen;
        /** So steht es in der Liste, leer solange noch geladen wird. */
        String cost() { return !price.isEmpty() ? price : src.equals(CLUBS) && !seen ? "" : "Preis nicht angegeben"; }
        /** Läuft an vielen Tagen: gezeigt wird nur der nächste, und nicht im Kalender. */
        boolean rep;
        long start, end;
        JSONObject json() throws JSONException { return new JSONObject().put("i", id).put("t", title).put("p", place).put("c", city).put("u", url).put("q", src).put("k", cat).put("l", lic).put("r", rep).put("m", price).put("x", fees).put("z", seen).put("s", start).put("e", end); }
        static Item of(JSONObject o) { Item d = new Item(); d.id = o.optString("i"); d.title = o.optString("t"); d.place = o.optString("p"); d.city = o.optString("c"); d.url = o.optString("u"); d.src = o.optString("q"); d.start = o.optLong("s"); d.end = o.optLong("e"); d.cat = o.optString("k"); d.lic = o.optString("l"); d.rep = o.optBoolean("r"); d.price = o.optString("m"); d.fees = o.optString("x"); d.seen = o.optBoolean("z"); if (d.cat.isEmpty()) d.cat = category(d.src.equals("Fußball") ? "SPORT" : "", d.title); return d; }
        /** Märkte und Ausstellungen über viele Tage: nur unter Entdecken, sonst wäre der Kalender voll davon. */
        boolean lasting() { return end - start > 3 * 86400000L; }
        boolean on() { return !S.set("discCatOff").contains(cat); }
        Occ occ() { Occ o = new Occ(); o.src = Occ.DISCOVER; o.title = title; o.loc = place; o.start = start; o.end = end; o.info = url; o.color = S.num("discColor", 0xFFF59E0B); return o; }
        Ev ev() { Ev e = new Ev(); e.title = title; e.loc = place; e.url = url; e.note = price.isEmpty() ? "" : "Eintritt: " + price; e.start = start; e.end = end; return e; }
    }

    static final String[][] CATS = {{"konzert", "🎵", "Konzerte"}, {"party", "🎉", "Partys"}, {"fest", "🎪", "Feste und Kultur"}, {"sport", "🏅", "Sport"}, {"sonst", "👥", "Treffen und mehr"}};
    static String catName(String id) { for (String[] c : CATS) if (c[0].equals(id)) return c[1] + " " + c[2]; return ""; }
    private static final java.util.regex.Pattern[] WORDS = {
            java.util.regex.Pattern.compile("konzert|concert|live.?musik|musikfest|orchester|philharmoni|sinfoni|symphoni|(?<!\\p{L})(jazz|jam.?session|open.?air|liederabend|oratorium|chorabend|live.?music)", 66),
            java.util.regex.Pattern.compile("party|(?<!\\p{L})(dis[ck]o(?!ver|unt|gra)|rave(?!\\p{L})|techno(?!\\p{L})|club.?night|tanznacht|aftershow|silvesterball|ü ?[34]0|djs?(?!\\p{L})|soirée)", 66),
            java.util.regex.Pattern.compile("(?<!mani)fest(e|s|ival|ivals)?(?!\\p{L})|festival|karneval|kirmes|rummel(?!\\p{L})|(weihnachts|floh|oster|mittelalter|kunst|kunsthandwerker|trödel|herbst|frühlings|jahr|advents)markt|basar(?!\\p{L})|theater|théâtre|musical|(?<!\\p{L})oper(?!\\p{L})|ballett|kabarett|comedy|ausstellung|(?<!\\p{L})expos?(?!\\p{L})|vernissage|museum|(?<!vor)lesung|(?<!\\p{L})kino|(?<!\\p{L})film|poetry|kultur|umzug|kunst", 66),
            java.util.regex.Pattern.compile("fu(ß|ss)ball|football|handball|basketball|volleyball|eishockey|marathon|triathlon|radrennen|stadtlauf|volkslauf|lauftreff|wettkampf|turnier|tennis|fitness|(?<!\\p{L})(sport|yoga|boxen|klettern|schwimmen)(?!\\p{L})", 66)};
    /** Kategorie der Quelle, wenn sie etwas aussagt, sonst nach Wörtern im Titel. */
    static String category(String src, String title) {
        switch (src.toUpperCase(Locale.ROOT)) {
            case "MUSIC": return WORDS[1].matcher(title).find() ? "party" : "konzert";
            case "KONZERT": return "konzert";
            case "PARTY": case "KNEIPE": return "party";
            case "SPORTS": case "SPORT": case "FUSSBALL": return "sport";
            case "ARTS": case "ARTS & THEATRE": case "THEATRE": case "THEATER": case "PERFORMING_VISUAL_ARTS": case "FILM": case "FILM_MEDIA": case "FILMVORFUEHRUNG": case "AUSSTELLUNG": case "COMEDY": case "KUENSTLERISCHES": case "LESUNG": case "LANGUAGE_CULTURE": case "PHOTOGRAPHY": case "FEST":
                return WORDS[0].matcher(title).find() ? "konzert" : "fest";
            default:
        }
        if (title.toLowerCase(Locale.ROOT).matches(".*(vorlese|kamishibai).*")) return "sonst"; // Vorlesestunden, kein Theater
        for (int i = 0; i < WORDS.length; i++) if (WORDS[i].matcher(title).find()) return CATS[i][0];
        return "sonst";
    }

    /** Eigener Schlüssel aus den Einstellungen, sonst der beim Bauen eingesetzte. */
    static String tmKey() { String k = S.str("tmKey", ""); return k.isEmpty() ? BuildConfig.TM_KEY : k; }

    private static List<Item> mem;
    static volatile String error = "";
    static synchronized List<Item> cached(Store st) {
        if (mem != null) return mem;
        List<Item> l = new ArrayList<>();
        String s = st.read("discover");
        // "f": Entferntes aus Version 2.0
        if (s != null) try { JSONArray a = new JSONArray(s); for (int i = 0; i < a.length(); i++) { if (a.getJSONObject(i).optInt("f") == 0) l.add(Item.of(a.getJSONObject(i))); } } catch (JSONException ignored) { }
        return mem = l;
    }

    /** Lädt für alle gemerkten Orte neu. Nur im Hintergrund aufrufen. */
    static void refresh(Store st) {
        int my = ++turn;
        page.clear();
        Map<String, Item> all = new LinkedHashMap<>();
        StringBuilder err = new StringBuilder();
        Set<String> off = S.set("discOff"), failed = new HashSet<>();
        for (JSONObject c : S.cities()) {
            String n = c.optString("n");
            Map<String, Item> town = new LinkedHashMap<>();
            for (String src : new String[]{SITES, CLUBS, REGION, RADAR, "Mobilizon", "Fußball", "Stadtkalender", "Ticketmaster"}) {
                if (off.contains(src) || src.equals("Ticketmaster") && tmKey().isEmpty()) continue;
                try {
                    for (Item i : src.equals(SITES) ? sites(c) : src.equals(CLUBS) ? clubs(c, st) : src.equals(REGION) ? region(c) : src.equals(RADAR) ? radar(c) : src.equals("Mobilizon") ? mobilizon(c) : src.equals("Fußball") ? football(n) : src.equals("Stadtkalender") ? cities(c) : ticketmaster(c)) { i.city = n; i.src = src; if (i.end < i.start + 60000) i.end = i.start + 2 * 3600000L; if (i.end > System.currentTimeMillis()) town.put(src + i.id, i); }
                } catch (Exception e) { failed.add(src); if (err.indexOf(src) < 0) err.append(err.length() > 0 ? ", " : "").append(src); }
            }
            for (Map.Entry<String, Item> e : town.entrySet()) all.putIfAbsent(e.getKey(), e.getValue());
        }
        // Fällt eine Quelle aus, bleiben ihre letzten Ergebnisse stehen.
        for (Item i : cached(st)) if (failed.contains(i.src) && i.end > System.currentTimeMillis()) all.putIfAbsent(i.src + i.id, i);
        // Dieselbe Veranstaltung steht oft in mehreren Quellen.
        Map<String, Item> one = new LinkedHashMap<>();
        for (Item i : all.values()) one.putIfAbsent(i.title.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\d]", "") + i.start, i);
        // Was der Club selbst meldet, gilt. Andere Quellen nennen denselben Abend oft anders.
        List<Item> own = new ArrayList<>(), l = new ArrayList<>();
        for (Item i : one.values()) if (i.src.equals(SITES)) own.add(i);
        for (Item i : one.values()) { boolean twice = false; for (Item o : own) if (o != i && !i.src.equals(SITES) && o.start == i.start && venue(o).equals(venue(i))) twice = true; if (!twice) l.add(i); }
        Collections.sort(l, (a, b) -> Long.compare(a.start, b.start));
        error = err.length() == 0 ? "" : "Nicht erreichbar: " + err;
        JSONObject got = known(st);
        for (Item i : l) if (i.src.equals(CLUBS)) apply(i, got.optJSONObject(i.id));
        keep(st, l);
        page.clear();
        S.p.edit().putLong("tmp_disc", System.currentTimeMillis()).apply();
        // Die Liste steht schon. Preise und Ende kommen nach.
        details(l, st, my);
    }
    private static void keep(Store st, List<Item> l) {
        JSONArray a = new JSONArray();
        try { for (Item i : l) a.put(i.json()); } catch (JSONException ignored) { }
        st.write("discover", a.toString());
        synchronized (Discover.class) { mem = l; }
        st.changed();
    }

    // ---- Webseiten der Clubs: Termine im Format schema.org, das auch Google liest ----
    static final String SITES = "Club-Webseite";
    /** Seiten, die ihre Termine so anbieten: Adresse und Lage. */
    private static final Object[][] SITE = {{"https://www.leipzig-beatzz.de/club/events", 51.34, 12.37}, {"https://clubn39.ticket.io/", 51.34, 12.37}};
    static List<String> ownSites() { List<String> l = new ArrayList<>(); for (String x : S.str("clubSites", "").split("\n")) if (!x.isEmpty()) l.add(x); return l; }
    private static String venue(Item i) { return i.place.toLowerCase(Locale.ROOT).replaceAll(",.*", "").replaceAll("[^\\p{L}\\d]", ""); }
    static List<Item> sites(JSONObject c) throws Exception {
        double la = c.optDouble("la"), lo = c.optDouble("lo");
        int r = S.num("discKm", KM), ok = 0;
        List<String> urls = new ArrayList<>(ownSites());
        for (Object[] x : SITE) if (km(la, lo, (double) x[1], (double) x[2]) <= r + 5) urls.add((String) x[0]);
        Exception last = null;
        Map<String, Item> l = new LinkedHashMap<>();
        for (String u : urls) try { for (Item i : parseSite(page(u), c.optString("n"), la, lo, r)) l.put(i.id, i); ok++; } catch (Exception e) { last = e; }
        if (ok == 0 && last != null) throw last;
        return new ArrayList<>(l.values());
    }
    private static final java.util.regex.Pattern LD = java.util.regex.Pattern.compile("<script[^>]*application/ld\\+json[^>]*>(.*?)</script>", 34);
    /** Alle Veranstaltungen einer Webseite im Umkreis. Mit r = 0 egal wo. */
    static List<Item> parseSite(String html, String city, double la, double lo, int r) {
        List<Item> l = new ArrayList<>();
        for (java.util.regex.Matcher m = LD.matcher(html); m.find(); ) try { walk(new JSONTokener(m.group(1).trim()).nextValue(), city, la, lo, r, l, 0); } catch (JSONException ignored) { }
        return l;
    }
    private static void walk(Object v, String city, double la, double lo, int r, List<Item> l, int deep) {
        if (deep > 12) return;
        if (v instanceof JSONArray) { for (int i = 0; i < ((JSONArray) v).length(); i++) walk(((JSONArray) v).opt(i), city, la, lo, r, l, deep + 1); return; }
        if (!(v instanceof JSONObject)) return;
        JSONObject o = (JSONObject) v;
        if (!String.valueOf(o.opt("@type")).matches(".*(Event|Festival)\\W*") || o.optString("startDate").length() < 10) { for (Iterator<String> k = o.keys(); k.hasNext(); ) walk(o.opt(k.next()), city, la, lo, r, l, deep + 1); return; }
        if (o.optString("eventStatus").contains("Cancelled")) return;
        Item d = new Item();
        d.title = text(o.optString("name")); d.url = o.optString("url");
        JSONObject p = o.optJSONObject("location"), g;
        if (p == null && o.optJSONArray("location") != null) p = o.optJSONArray("location").optJSONObject(0);
        JSONObject a = p == null ? null : p.optJSONObject("address");
        String town = a == null ? "" : text(plain(a, "addressLocality"));
        g = p == null ? null : p.optJSONObject("geo");
        double y = g == null ? Double.NaN : g.optDouble("latitude"), x = g == null ? Double.NaN : g.optDouble("longitude");
        if (r > 0 && (!Double.isNaN(y) && !Double.isNaN(x) ? km(la, lo, y, x) > r : !town.isEmpty() && !town.equalsIgnoreCase(city))) return;
        d.place = join(p == null ? "" : text(plain(p, "name")), join(a == null ? "" : text(plain(a, "streetAddress")), town));
        String s = o.optString("startDate"), e = o.optString("endDate");
        if (s.length() == 10) { if (!when(d, s, e.length() >= 10 ? e.substring(0, 10) : "", "")) return; } else { d.start = local(s); d.end = local(e); }
        String t = category("", d.title);
        d.cat = t.equals("sonst") ? "party" : t;
        if (d.end <= d.start) d.end = d.start + (d.cat.equals("party") ? 6 : 2) * 3600000L;
        offers(d, o.opt("offers"));
        d.id = d.url + "/" + d.start + d.title;
        if (d.start > 0 && !d.title.isEmpty() && d.start < System.currentTimeMillis() + DAYS * 86400000L) l.add(d);
    }
    /** Ohne Zeitzone ist die Ortszeit gemeint. */
    private static long local(String s) {
        try { return OffsetDateTime.parse(s).toInstant().toEpochMilli(); } catch (RuntimeException e) {
            try { return LocalDateTime.parse(s.substring(0, 16).replace(' ', 'T')).atZone(ZoneId.of("Europe/Berlin")).toInstant().toEpochMilli(); } catch (RuntimeException x) { return time(s); }
        }
    }

    // ---- PRINZ und urbanite: was in den Clubs und auf den Bühnen der Großstädte läuft ----
    static final String CLUBS = "PRINZ/urbanite";
    /** Umkreis in km, wenn nichts eingestellt ist. */
    static final int KM = 15;
    private static final Object[][] PORTALS = {{"leipzig", 51.34, 12.37}, {"berlin", 52.52, 13.40}, {"bremen", 53.08, 8.80}, {"dresden", 51.05, 13.74}, {"duesseldorf", 51.23, 6.78}, {"erfurt", 50.98, 11.03}, {"frankfurt", 50.11, 8.68}, {"hamburg", 53.55, 9.99}, {"hannover", 52.37, 9.73}, {"kiel", 54.32, 10.13}, {"koeln", 50.94, 6.96}, {"magdeburg", 52.13, 11.63},
            {"mainz", 50.00, 8.27}, {"muenchen", 48.14, 11.58}, {"nuernberg", 49.45, 11.08}, {"potsdam", 52.40, 13.06}, {"rostock", 54.09, 12.14}, {"saarbruecken", 49.23, 7.00}, {"stuttgart", 48.78, 9.18}, {"halle", 51.48, 11.97}};
    /** Nächste Großstadt mit eigenem Programm oder null. */
    static Object[] portal(double la, double lo, int r) {
        Object[] best = null; double min = r + 10;
        for (Object[] p : PORTALS) { double d = km(la, lo, (double) p[1], (double) p[2]); if (d < min) { min = d; best = p; } }
        return best;
    }
    static List<Item> clubs(JSONObject c, Store st) throws Exception {
        double la = c.optDouble("la"), lo = c.optDouble("lo");
        int r = S.num("discKm", KM), asked = 0;
        Object[] p = portal(la, lo, r);
        if (p == null) return new ArrayList<>();
        String base = (p[0].equals("halle") ? "https://www.urbanite.net/" : "https://prinz.de/") + p[0] + "/events/kategorie/";
        long to = System.currentTimeMillis() + DAYS * 86400000L;
        List<Item> l = new ArrayList<>();
        for (String k : new String[]{"party-nachtleben", "konzerte-livemusik"}) for (int i = 1; i <= 8; i++) {
            List<Item> x;
            try { x = parseClubs(page(base + k + "/" + (i > 1 ? "page/" + i + "/" : ""))); } catch (java.io.IOException e) { if (i == 1) throw e; break; } // hinter der letzten Seite
            l.addAll(x);
            if (x.isEmpty() || x.get(x.size() - 1).start > to) break;
        }
        // Die Seiten nennen nur den Ortsnamen. Seine Lage wird einmal nachgeschlagen und gemerkt.
        JSONObject known;
        try { known = new JSONObject(st.read("towns")); } catch (Exception e) { known = new JSONObject(); }
        List<Item> near = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Item i : l) {
            String key = p[0] + "|" + i.city;
            if (!known.has(key) && asked++ < 40) try {
                JSONObject best = null; double min = 1e9;
                for (JSONObject g : search(i.city)) { double d = km((double) p[1], (double) p[2], g.optDouble("la"), g.optDouble("lo")); if (d < min) { min = d; best = g; } }
                known.put(key, best == null ? new JSONArray() : new JSONArray().put(best.optDouble("la")).put(best.optDouble("lo")));
            } catch (Exception ignored) { }
            JSONArray g = known.optJSONArray(key);
            if (g == null || g.length() < 2 || km(la, lo, g.optDouble(0), g.optDouble(1)) > r || i.start > to) continue;
            String t = i.title.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\d]", ""); // dieselbe Show steht dort manchmal zweimal
            if (seen.add(i.start + i.place + t.substring(0, Math.min(10, t.length())))) near.add(i);
        }
        st.write("towns", known.toString());
        return calm(near);
    }
    /** Zählt hoch, sobald neu geladen wird. Ältere Läufe hören dann auf. */
    private static volatile int turn, loading = -1;
    private static JSONObject known(Store st) { try { return new JSONObject(st.read("details")); } catch (Exception e) { return new JSONObject(); } }
    private static final int DETAIL = 3; // höher, wenn parseDetail mehr versteht
    private static boolean fresh(JSONObject o) { return o != null && o.optInt("v") == DETAIL && System.currentTimeMillis() / 86400000L - o.optLong("d") <= 10; }
    private static void apply(Item i, JSONObject o) {
        if (o == null) return;
        i.seen = true; i.price = o.optString("p"); i.fees = o.optString("x"); if (o.optLong("e") > i.start) i.end = o.optLong("e");
    }
    /** Weiter mit den Preisen, die beim letzten Mal nicht mehr geladen wurden. */
    static void more(Store st) { details(cached(st), st, turn); }
    /** Eintritt und Ende stehen nur auf der Seite der einzelnen Veranstaltung. Jede wird einmal gelesen und gemerkt, das Nächste zuerst. */
    private static void details(List<Item> l, Store st, int my) {
        JSONObject all = known(st);
        List<Item> q = new ArrayList<>();
        for (Item i : l) if (i.src.equals(CLUBS) && i.end > System.currentTimeMillis() && !fresh(all.optJSONObject(i.id))) q.add(i);
        synchronized (Discover.class) { if (q.isEmpty() || loading == my) return; loading = my; }
        int n = 0, bad = 0;
        try {
            for (Item i : q) {
                if (turn != my || bad > 3) break;
                try {
                    JSONObject o = parseDetail(Net.get(i.url), i.start).put("d", System.currentTimeMillis() / 86400000L).put("v", DETAIL);
                    all.put(i.id, o); apply(i, o); n++;
                    if (n % 12 == 0 && turn == my) { st.write("details", all.toString()); keep(st, l); } // wer die App jetzt schließt, verliert nichts
                    Thread.sleep(100);
                } catch (java.io.IOException e) { bad++; } catch (JSONException | RuntimeException ignored) { }
            }
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        List<String> old = new ArrayList<>();
        for (Iterator<String> k = all.keys(); k.hasNext(); ) { String x = k.next(); if (Long.parseLong(x.substring(x.indexOf('/') + 1)) < System.currentTimeMillis() - 86400000L) old.add(x); }
        for (String x : old) all.remove(x);
        st.write("details", all.toString());
        if (turn == my && n > 0) keep(st, l);
        synchronized (Discover.class) { if (loading == my) loading = -1; }
    }
    private static final String AMT = "(?<![\\d.,])(\\d{1,3}(?:[.,]\\d\\d)?)(?:,-+|,–)?(?:\\s*(?:–|-|bis)\\s*(\\d{1,3}(?:[.,]\\d\\d)?)(?:,-+|,–)?)?\\s*(?:€|euro|eur)(?!\\p{L})";
    private static final java.util.regex.Pattern F_AMT = re(AMT), F_VVK = re("(?:(?<!\\p{L})vvk|vorverkauf)[^\\d;]{0,25}" + AMT), F_FULL = re("(?:regulär|erwachsene|vollzahler|normalpreis|vollpreis)(?!\\p{L})(?! in gruppen)[^\\d;]{0,15}" + AMT), F_AK = re("(?:(?<!\\p{L})ak(?!\\p{L})|abendkasse)[^\\d;]{0,25}" + AMT),
            F_LESS = re("ermäßig|erm\\.|kind|jugend|gruppe|schüler|studi|azubi|mindest|pass(?!t)|gebühr|lfm|mitglied|pfand|parken|garderobe|restaurant"), F_FEE = re("^\\s*(?:service|vvk|vorverkaufs)?-?\\s?gebühr|^\\s*(?:mindest|pfand)"),
            F_FREE = re("(?:eintritt|teilnahme|veranstaltung|zutritt|besuch)[^.;!?]{0,40}?(?<!\\p{L})(?:frei|kostenlos|kostenfrei)(?!\\p{L})|(?:freier|kostenloser|kostenfreier) eintritt|^\\W*(?:kostenlos|kostenfrei|frei)(?!\\p{L})");
    private static double num(String s) { return Double.parseDouble(s.replace(',', '.')); }
    /** Freier Preistext eines Veranstalters: kurz in price, der ganze Text in fees. free: die Quelle sagt „Eintritt frei“. */
    static void fee(Item d, String raw, boolean free) {
        String t = text(raw.replaceAll("[\\r\\n]+|<br[^>]*>", " ; ")).replaceAll("(?: ?; ?)+", "; ").replaceAll("^; |; ?$", "");
        d.fees = t.length() > 500 ? t.substring(0, 500) + " …" : t; d.price = "";
        java.util.regex.Matcher m = F_VVK.matcher(t);
        String vvk = m.find() ? money(num(m.group(1))) : "", ak = "";
        int skip = -1;
        if ((m = F_AK.matcher(t)).find()) { ak = money(num(m.group(1))); skip = m.start(1); }
        TreeSet<Double> full = new TreeSet<>();
        boolean range = false; int end = 0;
        for (m = F_AMT.matcher(t); m.find(); end = m.end()) {
            String before = t.substring(Math.max(end, m.start() - 45), m.start()), after = t.substring(m.end(), Math.min(t.length(), m.end() + 30));
            if (m.start(1) == skip || F_LESS.matcher(before.substring(before.lastIndexOf(';') + 1)).find() || F_FEE.matcher(after).find()) continue;
            full.add(num(m.group(1))); range |= m.group(2) != null;
        }
        full.remove(0.0);
        if ((m = F_FULL.matcher(t)).find() && num(m.group(1)) > 0) { full.clear(); full.add(num(m.group(1))); range = m.group(2) != null; } // der normale Preis steht ausdrücklich da
        for (m = F_FREE.matcher(t); !free && m.find(); ) { int a = Math.max(t.lastIndexOf(". ", m.start()), t.lastIndexOf(';', m.start())); String part = t.substring(Math.max(0, a), m.end()); free = !re("mitglied|kinder|jugend|begleit|bis \\d|\\d uhr").matcher(part).find(); }
        String p = !vvk.isEmpty() ? "Vorverkauf " + vvk : full.isEmpty() ? "" : (full.size() > 1 || range ? "ab " : "") + money(full.first());
        if (!ak.isEmpty() && ak.equals(vvk)) p = ak; else if (!ak.isEmpty()) p += (p.isEmpty() ? "" : ", ") + "Abendkasse " + ak;
        d.price = free ? p.isEmpty() ? "frei" : "teils frei, sonst " + p : p;
        if (d.fees.replaceAll("[.\\s]", "").equalsIgnoreCase(("Eintritt" + d.price).replaceAll("[.\\s]", "")) || d.fees.length() < 12) d.fees = "";
    }
    private static final java.util.regex.Pattern P_END = java.util.regex.Pattern.compile("itemprop=\"endDate\" content=\"([^\"]+)\""), P_FEE = java.util.regex.Pattern.compile(">\\s*(Vorverkauf|Abendkasse)\\s*</h4>(?:(?!</h4>).){0,600}?(\\d+(?:[.,]\\d\\d)?)\\s*EUR", 32),
            P_TEXT = re("(?:eintritt(?:spreis)?|kulturbeitrag)(?:[^\\d€.!?]|\\d{1,2}[:.]\\d\\d|\\d{1,2} uhr){0,45}?(?<!\\d)(\\d{1,3}(?:[.,]\\d\\d)?)(?:,-+|,–)?\\s*(?:€|euro|eur)"), P_FREE = re("(?<!uhr )(?<!uhr: )(?:eintritt (?:ist )?frei|freier eintritt|kostenloser eintritt)(?! bis| für| ab)");
    private static final java.util.regex.Pattern P_NOTE = java.util.regex.Pattern.compile(">\\s*Eintritt(?: Hinweise)?\\s*</h4>\\s*<div[^>]*>(.*?)</div>", 34);
    /** {p: Eintritt, x: Hinweise dazu, e: Ende} einer Veranstaltungsseite. */
    static JSONObject parseDetail(String h, long start) throws JSONException {
        JSONObject r = new JSONObject();
        java.util.regex.Matcher m = P_END.matcher(h);
        if (m.find()) { long e = local(m.group(1)); if (e <= start && e > start - 86400000L) e += 86400000L; if (e > start && e < start + 20 * 3600000L) r.put("e", e); } // manchmal steht dort der falsche Tag
        Map<String, String> fee = new TreeMap<>(Collections.reverseOrder());
        for (m = P_FEE.matcher(h); m.find(); ) if (!fee.containsKey(m.group(1))) fee.put(m.group(1), money(Double.parseDouble(m.group(2).replace(',', '.'))));
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, String> e : fee.entrySet()) s.append(s.length() > 0 ? ", " : "").append(e.getKey()).append(' ').append(e.getValue());
        if (fee.size() == 2 && new HashSet<>(fee.values()).size() == 1) s = new StringBuilder(fee.get("Vorverkauf"));
        if (s.length() == 0) {
            int cut = h.indexOf("id=\"event-teaser-"); // darunter stehen andere Veranstaltungen
            String t = text((cut > 0 ? h.substring(0, cut) : h).replaceAll("(?s)<(script|style).*?</\\1>", " "));
            if ((m = P_TEXT.matcher(t)).find()) s.append(money(Double.parseDouble(m.group(1).replace(',', '.')))); else if (P_FREE.matcher(t).find()) s.append("frei");
        }
        Item f = new Item();
        java.util.regex.Matcher n = P_NOTE.matcher(h.substring(0, h.indexOf("id=\"event-teaser-") > 0 ? h.indexOf("id=\"event-teaser-") : h.length()));
        if (n.find()) fee(f, n.group(1), false);
        return r.put("p", fee.isEmpty() && !f.price.isEmpty() ? f.price : s.toString()).put("x", f.fees);
    }
    static String money(double d) { return d == 0 ? "frei" : (d == Math.rint(d) ? String.valueOf((long) d) : String.format(Locale.GERMANY, "%.2f", d)) + " €"; }
    private static final java.util.regex.Pattern STUDENT = re("studi|student|schüler|ermäßigt|azubi"), EXTRA = re("\\d ?\\+ ?\\d|gruppe|group|girls|lounge|vip|tisch|paket|bundle|kind|garderobe|parken|spende|gutschein");
    /** Tickets aus schema.org: kurz in price, alle Stufen in fees. Gezählt wird nur, was es noch gibt. */
    static void offers(Item d, Object v) {
        JSONArray a = v instanceof JSONArray ? (JSONArray) v : new JSONArray().put(v);
        TreeSet<Double> full = new TreeSet<>(), all = new TreeSet<>();
        double less = -1; int sold = 0, n = 0;
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            n++;
            String at = o.optString("availability"), name = text(plain(o, "name"));
            double p = o.optDouble("price", o.optDouble("lowPrice"));
            boolean out = at.endsWith("SoldOut");
            if (out) sold++;
            if (at.endsWith("OutOfStock") || at.endsWith("Discontinued") || !o.optString("priceCurrency", "EUR").equals("EUR") || Double.isNaN(p)) continue;
            if (!name.isEmpty()) s.append(s.length() > 0 ? "\n" : "").append(name).append(": ").append(money(p)).append(out ? " (ausverkauft)" : "");
            if (out) continue;
            all.add(p);
            if (STUDENT.matcher(name).find()) less = less < 0 ? p : Math.min(less, p); else if (!EXTRA.matcher(name).find()) full.add(p);
        }
        boolean only = full.isEmpty();
        if (only) full = all;
        d.fees = n > 1 ? s.toString() : "";
        d.price = full.isEmpty() ? n > 0 && sold == n ? "Vorverkauf ausverkauft" : "" : (full.size() > 1 ? "ab " : "") + money(full.first()) + (!only && less >= 0 ? ", Studierende " + money(less) : "");
    }
    /** Eintritt zu einem Termin, der aus Kalender, Suche oder Widget geöffnet wurde. */
    static Item find(Store st, String url, long start) { for (Item i : cached(st)) if (i.start == start && !url.isEmpty() && i.url.equals(url)) return i; return new Item(); }
    /** Lokale, die fast jeden Tag dasselbe anbieten, kommen je Titel nur einmal und nicht in den Kalender. */
    static List<Item> calm(List<Item> l) {
        Map<String, Set<DayOfWeek>> m = new HashMap<>();
        for (Item i : l) { Set<DayOfWeek> d = m.get(i.place); if (d == null) m.put(i.place, d = new HashSet<>()); d.add(Instant.ofEpochMilli(i.start).atZone(ZoneId.of("Europe/Berlin")).getDayOfWeek()); }
        Map<String, Integer> n = new HashMap<>();
        for (Item i : l) n.merge(i.place, 1, Integer::sum);
        List<Item> o = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Item i : l) { if (m.get(i.place).size() >= 6 && n.get(i.place) > 12) { if (!seen.add(i.place + i.title)) continue; i.rep = true; } o.add(i); }
        return o;
    }
    private static final java.util.regex.Pattern C_ITEM = java.util.regex.Pattern.compile("<article id=\"event-teaser-(\\d+)\" class=\"([^\"]*)\".*?</article>", 32),
            C_LINK = java.util.regex.Pattern.compile("event-teaser-title.*?<a href=\"(https://[^\"]*/(\\d{4}-\\d\\d-\\d\\d)/)\"[^>]*>(.*?)</a>", 32), C_PLACE = java.util.regex.Pattern.compile("event-teaser-(?:meta|location)\" title=\"([^\"]*)\""),
            C_TIME = java.util.regex.Pattern.compile("<(?:span class=\"fw-bold\"|div class=\"fs-6\")>\\s*(\\d\\d):(\\d\\d)\\s*<");
    private static String text(String h) { return android.text.Html.fromHtml(h).toString().replaceAll("\\s+", " ").trim(); }
    /** Eine Übersichtsseite. city ist hier der Ort der Veranstaltung. */
    static List<Item> parseClubs(String s) {
        List<Item> l = new ArrayList<>();
        for (java.util.regex.Matcher m = C_ITEM.matcher(s); m.find(); ) {
            String h = m.group(), k = m.group(2);
            java.util.regex.Matcher u = C_LINK.matcher(h), w = C_PLACE.matcher(h), t = C_TIME.matcher(h);
            if (!u.find() || !w.find() || h.contains("Abgesagt")) continue;
            Item d = new Item();
            d.title = text(u.group(3)); d.url = u.group(1);
            String[] x = text(w.group(1)).split(",\\s*", 2);
            boolean party = k.contains("party-nachtleben"), music = k.contains("konzerte-livemusik");
            if (d.title.isEmpty() || x[0].isEmpty() || re("workshop|tanzkurs|speeddating|voucher|gutschein").matcher(d.title).find()) continue;
            d.cat = k.contains("kinder-familie") ? "fest" : music ? category("MUSIC", d.title) : party ? "party" : category("", d.title);
            d.city = x[0]; d.place = x.length < 2 ? x[0] : join(x[1], x[0]);
            boolean at = t.find();
            LocalDateTime a = LocalDate.parse(u.group(2)).atTime(at ? Integer.parseInt(t.group(1)) : 10, at ? Integer.parseInt(t.group(2)) : 0);
            ZoneId z = ZoneId.of("Europe/Berlin");
            // Das Ende steht hier nicht, höchstens in details(). Partynächte gehen bis in den Morgen.
            d.start = a.atZone(z).toInstant().toEpochMilli(); d.end = d.start + (!at ? 8 : !d.cat.equals("party") ? 2 : a.getHour() >= 20 ? 6 : 4) * 3600000L;
            d.id = m.group(1) + "/" + d.start;
            l.add(d);
        }
        return l;
    }

    // ---- destination.one: offene Veranstaltungskalender von Städten, Regionen und Bundesländern ----
    static final String REGION = "destination.one";
    private static final int PAGE = 400;
    static List<Item> region(JSONObject c) throws Exception {
        List<Item> l = new ArrayList<>();
        LocalDate n = LocalDate.now();
        // Zwei Nachkommastellen reichen für einen Umkreis und verraten die Adresse nicht.
        String u = String.format(Locale.ROOT, "https://meta.et4.de/rest.ashx/search/?experience=open-data&type=Event&template=ET2014A.json&sort=start%%20asc&limit=%d&startdate=%s&enddate=%s&latitude=%.2f&longitude=%.2f&distance=%d",
                PAGE, n, n.plusDays(DAYS), c.optDouble("la"), c.optDouble("lo"), S.num("discKm", KM) * 1000);
        for (int p = 0; p < 5; p++) {
            String s = Net.get(u + "&offset=" + p * PAGE);
            l.addAll(parseRegion(s, System.currentTimeMillis()));
            if (new JSONObject(s).getJSONArray("items").length() < PAGE) break;
        }
        return l;
    }

    // ---- Radar: Konzerte und Partys alternativer Clubs und Kulturzentren, offene Schnittstelle ----
    static final String RADAR = "Radar";
    static List<Item> radar(JSONObject c) throws Exception {
        List<Item> l = new ArrayList<>();
        String cc = c.optString("cc", "DE").toUpperCase(Locale.ROOT);
        // Kleiner Server: das ganze Land einmal je Durchgang, auch bei mehreren Orten.
        for (String k : new String[]{"music-concert", "party"}) l.addAll(parseRadar(page("https://radar.squat.net/api/1.2/search/events.json?facets%5Bcountry%5D%5B%5D=" + Net.enc(cc.matches("[A-Z]{2}") ? cc : "DE") + "&facets%5Bcategory%5D%5B%5D=" + k
                + "&fields=title,date_time,offline:title,offline:map,offline:address,category,url,event_status&limit=100"), k.equals("party") ? "PARTY" : "MUSIC", c.optString("n"), c.optDouble("la"), c.optDouble("lo"), S.num("discKm", KM)));
        return l;
    }
    static List<Item> parseRadar(String s, String kind, String city, double la, double lo, int r) throws JSONException {
        List<Item> l = new ArrayList<>();
        JSONObject all = new JSONObject(s).optJSONObject("result"); // leer ist es eine Liste
        long now = System.currentTimeMillis();
        for (Iterator<String> it = all == null ? Collections.<String>emptyIterator() : all.keys(); it.hasNext(); ) {
            String id = it.next();
            JSONObject o = all.getJSONObject(id);
            JSONArray t = o.optJSONArray("date_time"), w = o.optJSONArray("offline");
            JSONObject p = w == null ? null : w.optJSONObject(0), m = p == null ? null : p.optJSONObject("map"), ad = p == null ? null : p.optJSONObject("address");
            boolean map = m != null && !m.isNull("lat") && m.optDouble("lat") != 0;
            // Ohne Koordinaten zählt der Ortsname.
            if (t == null || !map && (p == null || city.isEmpty() || !(ad != null && plain(ad, "locality").equalsIgnoreCase(city) || plain(p, "title").matches("(?i).*\\s" + java.util.regex.Pattern.quote(city) + "(\\s+(Germany|Deutschland))?"))) || o.optString("event_status").equals("cancelled")) continue;
            double d = map ? km(la, lo, m.optDouble("lat"), m.optDouble("lon")) : 0;
            if (!(d <= r)) continue;
            for (int i = 0; i < t.length(); i++) {
                Item x = new Item();
                x.title = o.optString("title").trim(); x.start = time(t.getJSONObject(i).optString("time_start")); x.end = time(t.getJSONObject(i).optString("time_end"));
                if (x.title.isEmpty() || Math.max(x.end, x.start) < now || x.start > now + DAYS * 86400000L) continue;
                x.id = id + "/" + x.start; x.cat = category(kind, x.title); x.url = o.optString("url").replace("/en/node/", "/de/node/");
                x.place = ad == null ? "" : join(plain(ad, "name_line"), join(plain(ad, "thoroughfare"), plain(ad, "locality")));
                l.add(x);
            }
        }
        return l;
    }
    static final int DAYS = 90;
    private static java.util.regex.Pattern re(String s) { return java.util.regex.Pattern.compile(s, 66); }
    private static final java.util.regex.Pattern R_PARTY = re("party|nightlife|nachtleben|disco|bälle"), R_MUSIC = re("konzert|musik(?!theater)|klassi(k|sch)|(?<!\\p{L})(rock|pop|jazz|blues|metal|punk|chor|folk|schlager|hip.?hop|techno)(?!\\p{L})"),
            R_STAGE = re("theater|bühne|schauspiel|musical|(?<!\\p{L})oper|ballett|comedy|kabarett|show|variet|zirkus"),
            R_FEST = re("fest|kirmes|markt|märkte|karneval|umzug|brauchtum|ausstellung|kultur|film|lichtspiel|kunst|zauber"), R_SPORT = re("^sport(?!/freizeit)"),
            R_DULL = re("führung|rundfahrt|rundgang|ausflug|ausflüge|exkursion|kurs(?!aal)|seminar|workshop|gesundheit|wellness|gottesdienst|wochenmarkt|bauernmarkt|wander|vortrag|vorträge|lesung|beratung|bürgerangebote|yoga|messe$|kongress|geführte|touren");
    /** Jede Region benennt ihre Rubriken anders. Leer heißt: Führung, Kurs, Vortrag und Ähnliches, wird weggelassen. */
    static String regionCat(String cats, String title) {
        String t = category("", title);
        if (t.equals("konzert") || t.equals("party")) return t;
        boolean party = false, music = false, stage = false, fest = false, sport = false, dull = re("wochenmarkt|führung|rundgang|workshop|sprechstunde").matcher(title).find();
        for (String x : cats.split("\n")) {
            if (R_DULL.matcher(x).find()) { dull = true; continue; }
            party |= R_PARTY.matcher(x).find(); stage |= R_STAGE.matcher(x).find(); music |= R_MUSIC.matcher(x).find() && !R_STAGE.matcher(x).find() || x.startsWith("Klassisches Konzert"); fest |= R_FEST.matcher(x).find(); sport |= R_SPORT.matcher(x).find();
        }
        if (party && !fest && !sport && !dull) return "party";
        if (music && !(stage && t.equals("fest"))) return "konzert";
        if (stage) return "fest";
        if (dull) return "";
        if (sport && !fest) return "sport";
        return fest || party ? "fest" : t.equals("sonst") ? "" : t;
    }
    static List<Item> parseRegion(String s, long now) throws JSONException {
        List<Item> l = new ArrayList<>();
        JSONArray a = new JSONObject(s).getJSONArray("items");
        long to = now + DAYS * 86400000L;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            Item d = new Item();
            StringBuilder cats = new StringBuilder();
            JSONArray q = o.optJSONArray("categories"), at = o.optJSONArray("attributes"), iv = o.optJSONArray("timeIntervals");
            for (int k = 0; q != null && k < q.length(); k++) cats.append(q.optString(k)).append('\n');
            d.title = o.optString("title").trim(); d.cat = regionCat(cats.toString(), d.title);
            if (d.cat.isEmpty() || d.title.isEmpty() || iv == null || d.title.matches("(?i)test([ -]?(event|va|veranstaltung)?\\d*)?([ :(-].*)?")) continue;
            for (int k = 0; at != null && k < at.length(); k++) if (at.getJSONObject(k).optString("key").equals("license")) { String x = at.getJSONObject(k).optString("value"); if (x.startsWith("CC-")) d.lic = x.replaceFirst("-", " "); }
            d.url = o.isNull("web") ? "" : o.optString("web").trim();
            if (!d.url.startsWith("http")) d.url = d.url.isEmpty() ? "" : "https://" + d.url;
            String at1 = plain(o, "name"), at2 = plain(o, "street");
            d.place = join(at1.equals(at2) ? "" : at1, join(at2, plain(o, "city")));
            StringBuilder cost = new StringBuilder();
            JSONArray tx = o.optJSONArray("texts");
            for (String w : new String[]{"PRICE_INFO", "PRICE_REDUCEDINFO"}) for (int k = 0; tx != null && k < tx.length(); k++) if (tx.getJSONObject(k).optString("rel").equals(w)) { String v = tx.getJSONObject(k).isNull("value") ? "" : tx.getJSONObject(k).optString("value"); if (cost.indexOf(v) < 0) cost.append(cost.length() == 0 ? "" : w.endsWith("REDUCEDINFO") ? "\nErmäßigt: " : "\n").append(v); }
            fee(d, cost.toString(), re("\"(eintritt frei|kostenfrei|kostenlos)").matcher(String.valueOf(o.optJSONArray("features"))).find());
            TreeMap<Long, Long> t = new TreeMap<>();
            for (int k = 0; k < iv.length(); k++) try { dates(iv.getJSONObject(k), now, to, t); } catch (RuntimeException ignored) { }
            boolean rep = t.size() > 4 || t.size() > 1 && re("ausstellung").matcher(cats).find();
            for (Map.Entry<Long, Long> e : t.entrySet()) {
                Item x = new Item();
                x.id = o.optString("global_id") + "/" + e.getKey(); x.title = d.title; x.cat = d.cat; x.lic = d.lic; x.url = d.url; x.place = d.place; x.start = e.getKey(); x.end = e.getValue(); x.rep = rep; x.price = d.price; x.fees = d.fees;
                l.add(x);
                if (rep) break;
            }
        }
        return l;
    }
    private static String plain(JSONObject o, String k) { return o.isNull(k) ? "" : o.optString(k).replaceAll("<[^>]*>", " ").replaceAll("[\\s,]+$", "").replaceAll("\\s+", " ").trim(); }
    /** Alle Termine einer Zeitangabe zwischen now und to, auch bei Serien. */
    private static void dates(JSONObject o, long now, long to, TreeMap<Long, Long> out) {
        ZoneId z = ZoneId.of("Europe/Berlin");
        LocalDateTime a = OffsetDateTime.parse(o.optString("start")).atZoneSameInstant(z).toLocalDateTime(), b = o.optString("end").length() < 16 ? a.plusHours(2) : OffsetDateTime.parse(o.optString("end")).atZoneSameInstant(z).toLocalDateTime();
        if (a.toLocalTime().equals(LocalTime.MIDNIGHT) && !(b.isAfter(a) && b.isBefore(a.plusHours(8)))) { // ohne Uhrzeit
            if (!b.isAfter(a.withHour(10)) || b.isBefore(a.plusHours(25))) b = a.withHour(18);
            a = a.withHour(10);
        }
        if (!b.isAfter(a)) b = a.plusHours(2);
        Duration len = Duration.between(a, b);
        if (len.toDays() > 200) return; // Dauerangebot, kein Event
        String f = o.optString("freq"), u = o.optString("repeatUntil"), w = String.valueOf(o.optJSONArray("weekdays")).toUpperCase(Locale.ROOT);
        long end = u.length() < 16 ? to : Math.min(to, OffsetDateTime.parse(u).atZoneSameInstant(z).toLocalDate().plusDays(1).atStartOfDay(z).toInstant().toEpochMilli() - 1);
        int step = Math.max(1, o.optInt("interval", 1));
        LocalDate d0 = a.toLocalDate(), week = d0.minusDays(d0.getDayOfWeek().getValue() - 1);
        boolean days = w.contains("DAY");
        for (int i = 0; i < 4000; i++) {
            LocalDate d = f.equals("Monthly") ? d0.plusMonths((long) i * step) : f.equals("Yearly") ? d0.plusYears((long) i * step) : d0.plusDays(i);
            long s = d.atTime(a.toLocalTime()).atZone(z).toInstant().toEpochMilli(), e = d.atTime(a.toLocalTime()).plus(len).atZone(z).toInstant().toEpochMilli();
            if (s > end && i > 0 || s > to) return;
            boolean hit = i == 0 && !f.equals("Weekly") || !f.isEmpty() && !f.equals("Daily") && !f.equals("Weekly") || f.equals("Daily") && i % step == 0
                    || f.equals("Weekly") && java.time.temporal.ChronoUnit.DAYS.between(week, d) / 7 % step == 0 && (days ? w.contains("\"" + d.getDayOfWeek() + "\"") : d.getDayOfWeek() == d0.getDayOfWeek());
            if (hit && e > now) out.put(s, e);
            if (f.isEmpty()) return;
        }
    }

    static final String SERVERS = "mobilizon.fr mobilize.berlin";
    /** Die zentrale Mobilizon-Suche ist eingestellt, darum werden einzelne Server gefragt. Sie kennen auch Termine verbundener Server. */
    static List<Item> mobilizon(JSONObject c) throws Exception {
        String q = "query($l:String,$r:Float,$b:DateTime){searchEvents(location:$l,radius:$r,beginsOn:$b,limit:80,sortBy:START_TIME_ASC){elements{uuid title category url beginsOn endsOn physicalAddress{description street locality}}}}";
        String body = new JSONObject().put("query", q).put("variables", new JSONObject().put("l", geohash(c.optDouble("la"), c.optDouble("lo"))).put("r", S.num("discKm", KM)).put("b", Instant.ofEpochSecond(System.currentTimeMillis() / 1000).toString())).toString();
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
            d.id = o.optString("uuid"); d.title = o.optString("title"); d.url = o.optString("url"); d.cat = category(o.optString("category"), d.title);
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
        for (String lg : new String[]{"bl1", "bl2", "bl3", "ffb1", "dfb", "del", "DEL2"}) try { l.addAll(parseLiga(page("https://api.openligadb.de/getmatchdata/" + lg + "/" + season), city, lg.toLowerCase(Locale.ROOT).startsWith("del") ? "🏒 " : "⚽ ")); ok++; } catch (Exception e) { last = e; }
        if (ok == 0 && last != null) throw last;
        return l;
    }
    /** Bei mehreren Orten wird jede Seite nur einmal je Durchgang geladen. */
    private static final Map<String, String> page = new java.util.concurrent.ConcurrentHashMap<>();
    private static String page(String url) throws Exception { String s = page.get(url); if (s == null) page.put(url, s = Net.get(url)); return s; }

    // ---- Offene Veranstaltungskalender von Städten ----
    private static double km(double a, double b, double c, double d) { double x = Math.toRadians(d - b) * Math.cos(Math.toRadians((a + c) / 2)), y = Math.toRadians(c - a); return 6371 * Math.sqrt(x * x + y * y); }
    static List<Item> cities(JSONObject c) throws Exception {
        List<Item> l = new ArrayList<>();
        double la = c.optDouble("la"), lo = c.optDouble("lo");
        int r = S.num("discKm", KM);
        if (km(la, lo, 50.94, 6.96) < r + 15) l.addAll(parseKoeln(page("https://www.stadt-koeln.de/externe-dienste/open-data/events-od.php?ndays=90"), la, lo, r));
        if (km(la, lo, 52.52, 13.40) < r + 15) for (String x : new String[]{"strassen-volksfeste", "weihnachtsmaerkte"}) l.addAll(parseBerlin(page("https://www.berlin.de/sen/web/service/maerkte-feste/" + x + "/index.php/index/all.json?q=")));
        return l;
    }
    /** Meist Bibliothekskurse, darum nur, was in eine der ersten vier Kategorien passt. */
    static List<Item> parseKoeln(String s, double la, double lo, int r) throws JSONException {
        List<Item> l = new ArrayList<>();
        JSONArray a = new JSONObject(s).getJSONArray("items");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            Item d = new Item();
            d.title = o.optString("title").trim(); d.cat = category("", d.title); d.url = o.optString("link").replaceFirst("^http:", "https:"); d.id = "k" + d.url + o.optString("beginndatum");
            if (d.cat.equals("sonst") || o.has("latitude") && !Double.isNaN(o.optDouble("latitude")) && km(la, lo, o.optDouble("latitude"), o.optDouble("longitude")) > r) continue;
            d.place = join(o.optString("veranstaltungsort"), join((o.optString("strasse") + " " + o.optString("hausnummer")).trim(), o.optString("ort")));
            fee(d, o.isNull("preis") ? "" : o.optString("preis"), false);
            if (when(d, o.optString("beginndatum"), o.optString("endedatum"), o.optString("uhrzeit"))) l.add(d);
        }
        return l;
    }
    static List<Item> parseBerlin(String s) throws JSONException {
        List<Item> l = new ArrayList<>();
        JSONArray a = new JSONObject(s).getJSONArray("index");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            Item d = new Item();
            boolean xmas = o.has("name");
            d.title = o.optString(xmas ? "name" : "bezeichnung").trim(); d.cat = category("FEST", d.title); d.id = (xmas ? "w" : "b") + o.optString("id") + o.optString("von"); d.url = o.isNull("www") ? "" : o.optString("www");
            if (!d.url.startsWith("http")) d.url = d.url.isEmpty() ? "" : "https://" + d.url;
            d.place = join(o.optString("strasse"), "Berlin");
            if (!d.title.isEmpty() && when(d, iso(o.optString("von")), iso(o.optString("bis")), o.optString(xmas ? "oeffnungszeiten" : "zeit"))) l.add(d);
        }
        return l;
    }
    private static String iso(String d) { return d.matches("\\d{2}\\.\\d{2}\\.\\d{4}") ? d.substring(6) + "-" + d.substring(3, 5) + "-" + d.substring(0, 2) : ""; }
    private static final java.util.regex.Pattern CLOCK = java.util.regex.Pattern.compile("(?<![\\d.])(\\d{1,2})(?:[:.](\\d{2}))?(?:\\s*(?:bis|-|–)\\s*(\\d{1,2})(?:[:.](\\d{2}))?)?(?![\\d.]*\\d)\\s*(?:Uhr|$)", 10);
    /** Tag und freie Uhrzeit wie „15:30 bis 17 Uhr“. Ohne erkennbare Zeit gilt 10 bis 18 Uhr. */
    static boolean when(Item d, String from, String to, String clock) {
        try {
            LocalDate a = LocalDate.parse(from), b = to.isEmpty() ? a : LocalDate.parse(to);
            java.util.regex.Matcher m = CLOCK.matcher(clock.replaceAll("<[^>]*>", "\n"));
            if (b.isAfter(a.plusDays(200))) b = a; // Tippfehler beim Jahr
            int h = 600, g = 1080;
            if (m.find()) { h = Integer.parseInt(m.group(1)) * 60 + (m.group(2) == null ? 0 : Integer.parseInt(m.group(2))); g = m.group(3) == null ? h + 120 : Integer.parseInt(m.group(3)) * 60 + (m.group(4) == null ? 0 : Integer.parseInt(m.group(4))); }
            if (h > 1440 || g > 1600) { h = 600; g = 1080; }
            if (g <= h) g += 1440;
            ZoneId z = ZoneId.of("Europe/Berlin");
            d.start = a.atStartOfDay().plusMinutes(h).atZone(z).toInstant().toEpochMilli(); d.end = (b.isBefore(a) ? a : b).atStartOfDay().plusMinutes(g).atZone(z).toInstant().toEpochMilli();
            return true;
        } catch (RuntimeException e) { return false; }
    }

    static List<Item> parseLiga(String s, String city) throws JSONException { return parseLiga(s, city, "⚽ "); }
    static List<Item> parseLiga(String s, String city, String icon) throws JSONException {
        List<Item> l = new ArrayList<>();
        String key = city.toLowerCase(Locale.ROOT).replaceAll("[ (,/].*", "");
        JSONArray a = new JSONArray(s);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i), h = o.getJSONObject("team1"), g = o.getJSONObject("team2"), loc = o.optJSONObject("location");
            String lc = loc == null || loc.isNull("locationCity") ? "" : loc.optString("locationCity");
            if (key.length() < 3 || !h.optString("teamName").toLowerCase(Locale.ROOT).contains(key) && !lc.toLowerCase(Locale.ROOT).startsWith(key)) continue;
            Item d = new Item();
            d.id = o.optString("matchID"); d.cat = "sport"; d.title = icon + h.optString("teamName") + " – " + g.optString("teamName");
            d.place = join(loc == null || loc.isNull("locationStadium") ? "" : loc.optString("locationStadium"), lc);
            d.start = time(o.optString("matchDateTimeUTC")); d.end = d.start + 105 * 60000L;
            if (d.start > 0) l.add(d);
        }
        return l;
    }
    static List<Item> ticketmaster(JSONObject c) throws Exception {
        return parseTm(Net.get("https://app.ticketmaster.com/discovery/v2/events.json?size=100&sort=date,asc&locale=*&unit=km&radius=" + S.num("discKm", KM) + "&latlong=" + c.optDouble("la") + "," + c.optDouble("lo")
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
            JSONArray q = o.optJSONArray("classifications");
            JSONObject seg = q == null || q.length() == 0 ? null : q.getJSONObject(0).optJSONObject("segment");
            d.cat = category(seg == null ? "" : seg.optString("name"), d.title);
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
