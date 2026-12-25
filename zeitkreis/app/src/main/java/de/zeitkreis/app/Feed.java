package de.zeitkreis.app;

import java.util.*;
import org.json.*;

/** Neuigkeiten aus gemeinsamen Kalendern. */
final class Feed {
    static synchronized List<JSONObject> list(Store st) {
        List<JSONObject> l = new ArrayList<>();
        String s = st.read("feed");
        if (s != null) try { JSONArray a = new JSONArray(s); for (int i = 0; i < a.length(); i++) l.add(a.getJSONObject(i)); } catch (JSONException ignored) { }
        return l;
    }
    static synchronized void add(Store st, Cal c, Ev e, String text) {
        List<JSONObject> l = list(st);
        try { l.add(0, new JSONObject().put("at", System.currentTimeMillis()).put("t", text).put("c", c.id).put("e", e.id).put("s", e.start)); } catch (JSONException ignored) { }
        st.write("feed", new JSONArray(l.subList(0, Math.min(100, l.size()))).toString());
    }
}
