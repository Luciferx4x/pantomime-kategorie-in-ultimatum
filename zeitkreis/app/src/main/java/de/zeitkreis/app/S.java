package de.zeitkreis.app;

import android.content.*;
import java.util.*;
import org.json.*;

/** Alle Einstellungen. */
final class S {
    static SharedPreferences p;
    private static Context ctx;
    static void init(Context c) { ctx = c.getApplicationContext() == null ? c : c.getApplicationContext(); if (p == null) p = ctx.getSharedPreferences("zeitkreis", 0); }

    static String str(String k, String d) { return p.getString(k, d); }
    static int num(String k, int d) { return p.getInt(k, d); }
    static boolean on(String k, boolean d) { return p.getBoolean(k, d); }
    static void put(String k, String v) { p.edit().putString(k, v).apply(); }
    static void put(String k, int v) { p.edit().putInt(k, v).apply(); }
    static void put(String k, boolean v) { p.edit().putBoolean(k, v).apply(); }

    static boolean h24() { return p == null || on("h24", true); }
    static java.time.DayOfWeek weekStart() { return java.time.DayOfWeek.of(num("weekStart", 1)); }
    static String country() { return str("country", "DE"); }
    static String region() { return str("region", ""); }

    static synchronized String myId() {
        // Eigene Datei, vom Backup ausgenommen: zwei Handys mit derselben ID würden sich gegenseitig ignorieren.
        SharedPreferences d = ctx.getSharedPreferences("geraet", 0);
        String s = d.getString("id", "");
        if (s.isEmpty()) d.edit().putString("id", s = UUID.randomUUID().toString().replace("-", "").substring(0, 16)).commit();
        return s;
    }
    static String myName() { return str("myName", "Ich"); }

    static Set<String> set(String k) { return new TreeSet<>(p.getStringSet(k, Collections.<String>emptySet())); }
    static void toggle(String k, String v) { Set<String> s = set(k); if (!s.remove(v)) s.add(v); p.edit().putStringSet(k, s).apply(); }

    /** Orte: [{n: Name, la, lo, cc: Land, r: Region}] */
    static List<JSONObject> cities() {
        List<JSONObject> l = new ArrayList<>();
        try { JSONArray a = new JSONArray(str("cities", "[]")); for (int i = 0; i < a.length(); i++) l.add(a.getJSONObject(i)); } catch (JSONException ignored) { }
        return l;
    }
    static void cities(List<JSONObject> l) { put("cities", new JSONArray(l).toString()); }

    /** Für die Sicherung: alles außer der Geräte-ID. */
    static JSONObject export() throws JSONException {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
            Object v = e.getValue();
            if (e.getKey().equals("myId") || e.getKey().startsWith("tmp_")) continue;
            o.put(e.getKey(), v instanceof Set ? new JSONArray((Set<?>) v) : v);
        }
        return o;
    }
    static void restore(JSONObject o) {
        SharedPreferences.Editor e = p.edit();
        for (Iterator<String> it = o.keys(); it.hasNext(); ) {
            String k = it.next(); Object v = o.opt(k);
            if (k.equals("myId")) continue;
            if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
            else if (v instanceof Integer) e.putInt(k, (Integer) v);
            else if (v instanceof Long) e.putLong(k, (Long) v);
            else if (v instanceof String) e.putString(k, (String) v);
            else if (v instanceof JSONArray) { Set<String> s = new HashSet<>(); for (int i = 0; i < ((JSONArray) v).length(); i++) s.add(((JSONArray) v).optString(i)); e.putStringSet(k, s); }
        }
        e.apply();
    }
}
