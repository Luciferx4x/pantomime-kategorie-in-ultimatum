package de.zeitkreis.app;

import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import org.json.*;

/** Feiertage nach Wohnort. Deutschland und Österreich offline, andere Länder und Schulferien aus dem Internet. */
final class Holidays {
    static final String[][] COUNTRIES = {{"DE", "Deutschland"}, {"AT", "Österreich"}, {"CH", "Schweiz"}, {"AL", "Albanien"}, {"BE", "Belgien"}, {"BA", "Bosnien und Herzegowina"}, {"BG", "Bulgarien"}, {"DK", "Dänemark"},
            {"EE", "Estland"}, {"FI", "Finnland"}, {"FR", "Frankreich"}, {"GR", "Griechenland"}, {"GB", "Großbritannien"}, {"IE", "Irland"}, {"IS", "Island"}, {"IT", "Italien"}, {"CA", "Kanada"}, {"HR", "Kroatien"},
            {"LV", "Lettland"}, {"LI", "Liechtenstein"}, {"LT", "Litauen"}, {"LU", "Luxemburg"}, {"MT", "Malta"}, {"MK", "Nordmazedonien"}, {"NL", "Niederlande"}, {"NO", "Norwegen"}, {"PL", "Polen"}, {"PT", "Portugal"},
            {"RO", "Rumänien"}, {"SE", "Schweden"}, {"RS", "Serbien"}, {"SK", "Slowakei"}, {"SI", "Slowenien"}, {"ES", "Spanien"}, {"CZ", "Tschechien"}, {"TR", "Türkei"}, {"UA", "Ukraine"}, {"HU", "Ungarn"}, {"US", "USA"}};
    static final String[][] DE = {{"BW", "Baden-Württemberg"}, {"BY", "Bayern"}, {"BE", "Berlin"}, {"BB", "Brandenburg"}, {"HB", "Bremen"}, {"HH", "Hamburg"}, {"HE", "Hessen"}, {"MV", "Mecklenburg-Vorpommern"}, {"NI", "Niedersachsen"},
            {"NW", "Nordrhein-Westfalen"}, {"RP", "Rheinland-Pfalz"}, {"SL", "Saarland"}, {"SN", "Sachsen"}, {"ST", "Sachsen-Anhalt"}, {"SH", "Schleswig-Holstein"}, {"TH", "Thüringen"}};
    static final String[][] AT = {{"BL", "Burgenland"}, {"KÄ", "Kärnten"}, {"NÖ", "Niederösterreich"}, {"OÖ", "Oberösterreich"}, {"SB", "Salzburg"}, {"SM", "Steiermark"}, {"TI", "Tirol"}, {"VA", "Vorarlberg"}, {"WI", "Wien"}};
    static final String[][] CH = {{"AG", "Aargau"}, {"AI", "Appenzell Innerrhoden"}, {"AR", "Appenzell Ausserrhoden"}, {"BE", "Bern"}, {"BL", "Basel-Landschaft"}, {"BS", "Basel-Stadt"}, {"FR", "Freiburg"}, {"GE", "Genf"}, {"GL", "Glarus"}, {"GR", "Graubünden"},
            {"JU", "Jura"}, {"LU", "Luzern"}, {"NE", "Neuenburg"}, {"NW", "Nidwalden"}, {"OW", "Obwalden"}, {"SG", "St. Gallen"}, {"SH", "Schaffhausen"}, {"SO", "Solothurn"}, {"SZ", "Schwyz"}, {"TG", "Thurgau"}, {"TI", "Tessin"}, {"UR", "Uri"}, {"VD", "Waadt"}, {"VS", "Wallis"}, {"ZG", "Zug"}, {"ZH", "Zürich"}};

    static String[][] regions(String c) { return c.equals("DE") ? DE : c.equals("AT") ? AT : c.equals("CH") ? CH : new String[0][]; }
    static String name(String[][] l, String k) { for (String[] x : l) if (x[0].equals(k)) return x[1]; return ""; }

    static final class Day { LocalDate from, to; String name; int src; Day(LocalDate a, LocalDate b, String n, int s) { from = a; to = b; name = n; src = s; } }

    static LocalDate easter(int y) {
        int a = y % 19, b = y / 100, c = y % 100, d = b / 4, e = b % 4, f = (b + 8) / 25, g = (b - f + 1) / 3, h = (19 * a + b - d - g + 15) % 30, i = c / 4, k = c % 4, l = (32 + 2 * e + 2 * i - h - k) % 7, m = (a + 11 * h + 22 * l) / 451;
        return LocalDate.of(y, (h + l - 7 * m + 114) / 31, (h + l - 7 * m + 114) % 31 + 1);
    }

    private static boolean in(String r, String list) { return !r.isEmpty() && Arrays.asList(list.split(",")).contains(r); }

    static List<Day> offline(String c, String r, int y) {
        List<Day> l = new ArrayList<>();
        LocalDate o = easter(y);
        if (c.equals("DE")) {
            add(l, y, 1, 1, "Neujahr");
            if (in(r, "BW,BY,ST")) add(l, y, 1, 6, "Heilige Drei Könige");
            if (in(r, "BE") && y >= 2019 || in(r, "MV") && y >= 2023) add(l, y, 3, 8, "Internationaler Frauentag");
            add(l, o.minusDays(2), "Karfreitag");
            if (in(r, "BB")) add(l, o, "Ostersonntag");
            add(l, o.plusDays(1), "Ostermontag");
            add(l, y, 5, 1, "Tag der Arbeit");
            add(l, o.plusDays(39), "Christi Himmelfahrt");
            if (in(r, "BB")) add(l, o.plusDays(49), "Pfingstsonntag");
            add(l, o.plusDays(50), "Pfingstmontag");
            if (in(r, "BW,BY,HE,NW,RP,SL")) add(l, o.plusDays(60), "Fronleichnam");
            if (in(r, "SL")) add(l, y, 8, 15, "Mariä Himmelfahrt");
            if (in(r, "BY")) add(l, y, 8, 15, "Mariä Himmelfahrt (teilweise)");
            if (in(r, "TH") && y >= 2019) add(l, y, 9, 20, "Weltkindertag");
            add(l, y, 10, 3, "Tag der Deutschen Einheit");
            if (y == 2017 || in(r, "BB,MV,SN,ST,TH") || y >= 2018 && in(r, "HB,HH,NI,SH")) add(l, y, 10, 31, "Reformationstag");
            if (in(r, "BW,BY,NW,RP,SL")) add(l, y, 11, 1, "Allerheiligen");
            if (in(r, "SN")) add(l, LocalDate.of(y, 11, 22).with(TemporalAdjusters.previousOrSame(DayOfWeek.WEDNESDAY)), "Buß- und Bettag");
            add(l, y, 12, 25, "1. Weihnachtstag"); add(l, y, 12, 26, "2. Weihnachtstag");
        } else if (c.equals("AT")) {
            add(l, y, 1, 1, "Neujahr"); add(l, y, 1, 6, "Heilige Drei Könige"); add(l, o.plusDays(1), "Ostermontag"); add(l, y, 5, 1, "Staatsfeiertag"); add(l, o.plusDays(39), "Christi Himmelfahrt"); add(l, o.plusDays(50), "Pfingstmontag");
            add(l, o.plusDays(60), "Fronleichnam"); add(l, y, 8, 15, "Mariä Himmelfahrt"); add(l, y, 10, 26, "Nationalfeiertag"); add(l, y, 11, 1, "Allerheiligen"); add(l, y, 12, 8, "Mariä Empfängnis"); add(l, y, 12, 25, "Christtag"); add(l, y, 12, 26, "Stefanitag");
        }
        return l;
    }
    private static void add(List<Day> l, int y, int m, int d, String n) { add(l, LocalDate.of(y, m, d), n); }
    private static void add(List<Day> l, LocalDate d, String n) { l.add(new Day(d, d, n, Occ.HOLIDAY)); }

    static List<Day> special(int y) {
        List<Day> l = new ArrayList<>();
        LocalDate o = easter(y), adv4 = LocalDate.of(y, 12, 24).with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY));
        Object[] x = {LocalDate.of(y, 2, 14), "Valentinstag", o.minusDays(48), "Rosenmontag", LocalDate.of(y, 5, 1).with(TemporalAdjusters.dayOfWeekInMonth(2, DayOfWeek.SUNDAY)), "Muttertag", o.plusDays(39), "Vatertag",
                LocalDate.of(y, 3, 31).with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY)), "Beginn der Sommerzeit", LocalDate.of(y, 10, 31).with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY)), "Ende der Sommerzeit", LocalDate.of(y, 10, 31), "Halloween",
                LocalDate.of(y, 12, 6), "Nikolaus", adv4.minusWeeks(3), "1. Advent", adv4.minusWeeks(2), "2. Advent", adv4.minusWeeks(1), "3. Advent", adv4, "4. Advent", LocalDate.of(y, 12, 24), "Heiligabend", LocalDate.of(y, 12, 31), "Silvester"};
        for (int i = 0; i < x.length; i += 2) l.add(new Day((LocalDate) x[i], (LocalDate) x[i], (String) x[i + 1], Occ.SPECIAL));
        return l;
    }

    private static final Map<String, List<Day>> mem = new HashMap<>();
    static synchronized void clear() { mem.clear(); }

    static synchronized List<Day> year(Store st, int y) {
        String c = S.country(), r = S.region(), key = c + r + y + S.on("holidays", true) + S.on("school", false) + S.on("special", true);
        List<Day> l = mem.get(key);
        if (l != null) return l;
        l = new ArrayList<>();
        if (S.on("holidays", true)) { l.addAll(offline(c, r, y)); if (l.isEmpty()) l.addAll(cached(st, "hol_" + c + "_" + y, r)); }
        if (S.on("special", true)) l.addAll(special(y));
        if (S.on("school", false)) l.addAll(cached(st, "sch_" + c + "_" + r + "_" + y, r));
        mem.put(key, l);
        return l;
    }

    private static List<Day> cached(Store st, String f, String region) {
        List<Day> l = new ArrayList<>();
        String s = st.read(f);
        if (s != null) try { return f.startsWith("hol") ? nager(s, S.country(), region) : school(s); } catch (Exception ignored) { }
        return l;
    }

    static List<Day> nager(String s, String c, String region) throws JSONException {
        List<Day> l = new ArrayList<>();
        Set<String> have = new HashSet<>();
        JSONArray a = new JSONArray(s);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            JSONArray k = o.optJSONArray("counties");
            if (k != null && k.length() > 0) { boolean ok = false; for (int j = 0; j < k.length(); j++) ok |= k.optString(j).equals(c + "-" + region); if (!ok) continue; }
            String n = o.optString("localName", o.optString("name"));
            if (have.add(o.getString("date") + n)) add(l, LocalDate.parse(o.getString("date")), n);
        }
        return l;
    }

    static List<Day> school(String s) throws JSONException {
        List<Day> l = new ArrayList<>();
        JSONArray a = new JSONArray(s);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            JSONArray n = o.optJSONArray("name");
            String name = "Schulferien";
            if (n != null) for (int j = 0; j < n.length(); j++) if (j == 0 || "DE".equals(n.getJSONObject(j).optString("language"))) name = n.getJSONObject(j).optString("text", name);
            l.add(new Day(LocalDate.parse(o.getString("startDate")), LocalDate.parse(o.getString("endDate")), name, Occ.SCHOOL));
        }
        return l;
    }

    /** Fehlende Jahre laden. Nur im Hintergrund aufrufen. */
    static boolean fetch(Store st, int y) {
        boolean any = false;
        String c = S.country(), r = S.region();
        for (int i = y - 1; i <= y + 2; i++) {
            if (S.on("holidays", true) && !c.equals("DE") && !c.equals("AT") && stale(st, "hol_" + c + "_" + i))
                any |= load(st, "hol_" + c + "_" + i, "https://date.nager.at/api/v3/PublicHolidays/" + i + "/" + c);
            if (S.on("school", false) && !r.isEmpty() && stale(st, "sch_" + c + "_" + r + "_" + i))
                any |= load(st, "sch_" + c + "_" + r + "_" + i, "https://openholidaysapi.org/SchoolHolidays?countryIsoCode=" + c + "&languageIsoCode=DE&validFrom=" + i + "-01-01&validTo=" + i + "-12-31&subdivisionCode=" + Net.enc(c + "-" + r));
        }
        if (any) { clear(); st.changed(); }
        return any;
    }
    private static boolean stale(Store st, String f) { return System.currentTimeMillis() - S.p.getLong("tmp_" + f, 0) > 30L * 86400000 || st.read(f) == null; }
    private static boolean load(Store st, String f, String url) {
        try { String s = Net.get(url); new JSONArray(s); st.write(f, s); S.p.edit().putLong("tmp_" + f, System.currentTimeMillis()).apply(); return true; } catch (Exception e) { return false; }
    }
}
