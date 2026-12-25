package de.zeitkreis.app;

import java.time.LocalDate;
import java.util.*;
import org.json.*;

/** 14-Tage-Wetter von Open-Meteo für den ersten gemerkten Ort. */
final class Weather {
    private static Map<LocalDate, String[]> mem;
    static synchronized Map<LocalDate, String[]> get(Store st) {
        if (!S.on("weather", true)) return Collections.emptyMap();
        if (mem == null) { mem = new HashMap<>(); String s = st.read("weather"); if (s != null) try { mem = parse(s); } catch (Exception ignored) { } }
        return mem;
    }
    static void refresh(Store st) {
        List<JSONObject> c = S.cities();
        if (c.isEmpty() || !S.on("weather", true)) return;
        try {
            String s = Net.get("https://api.open-meteo.com/v1/forecast?daily=weather_code,temperature_2m_max,temperature_2m_min&forecast_days=14&timezone=auto&latitude=" + c.get(0).optDouble("la") + "&longitude=" + c.get(0).optDouble("lo"));
            Map<LocalDate, String[]> m = parse(s);
            st.write("weather", s);
            synchronized (Weather.class) { mem = m; }
            st.changed();
        } catch (Exception ignored) { }
    }
    static Map<LocalDate, String[]> parse(String s) throws JSONException {
        Map<LocalDate, String[]> m = new HashMap<>();
        JSONObject d = new JSONObject(s).getJSONObject("daily");
        JSONArray t = d.getJSONArray("time"), k = d.getJSONArray("weather_code"), hi = d.getJSONArray("temperature_2m_max"), lo = d.getJSONArray("temperature_2m_min");
        for (int i = 0; i < t.length(); i++) if (!k.isNull(i)) m.put(LocalDate.parse(t.getString(i)), new String[]{icon(k.getInt(i)), Math.round(hi.optDouble(i, 0)) + "°", Math.round(lo.optDouble(i, 0)) + "°"});
        return m;
    }
    static String icon(int c) { return c == 0 ? "☀️" : c <= 2 ? "🌤️" : c == 3 ? "☁️" : c <= 48 ? "🌫️" : c <= 57 ? "🌦️" : c <= 67 ? "🌧️" : c <= 77 ? "🌨️" : c <= 82 ? "🌧️" : c <= 86 ? "🌨️" : "⛈️"; }
}
