package de.zeitkreis.app;

import java.util.*;
import org.json.*;

/** Ein Kalender der App: eigener, geteilter (key gesetzt) oder abonnierter (url gesetzt). */
final class Cal {
    String id = UUID.randomUUID().toString(), name = "", emoji = "📅", key = "", url = "";
    int color = 0xFF5B6CFF;
    boolean visible = true, notify = true;
    long upd, fetched;
    /** Geräte-ID -> Name + Tab + Farbe + Tab + zuletzt gesehen */
    /** Heutiger Name zu einer Geräte-ID. Alte Termine und Kommentare tragen noch den Namen von damals. */
    static String who(Cal c, String id, String then) {
        if (id.isEmpty()) return then;
        if (id.equals(S.myId())) return S.myName();
        String m = c == null ? null : c.members.get(id), n = m == null ? "" : m.split("\t")[0];
        return n.isEmpty() ? then : n;
    }
    final java.util.concurrent.ConcurrentSkipListMap<String, String> members = new java.util.concurrent.ConcurrentSkipListMap<>();

    boolean shared() { return !key.isEmpty(); }
    boolean sub() { return !url.isEmpty(); }

    JSONObject json() {
        try {
            return new JSONObject().put("id", id).put("name", name).put("emoji", emoji).put("key", key).put("url", url).put("color", color)
                    .put("visible", visible).put("notify", notify).put("upd", upd).put("fetched", fetched).put("members", new JSONObject(members));
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    static Cal of(JSONObject o) {
        Cal c = new Cal();
        c.id = o.optString("id", c.id); c.name = o.optString("name"); c.emoji = o.optString("emoji", c.emoji); c.key = o.optString("key"); c.url = o.optString("url");
        c.color = o.optInt("color", c.color); c.visible = o.optBoolean("visible", true); c.notify = o.optBoolean("notify", true);
        c.upd = o.optLong("upd"); c.fetched = o.optLong("fetched");
        JSONObject m = o.optJSONObject("members");
        if (m != null) for (Iterator<String> it = m.keys(); it.hasNext(); ) { String k = it.next(); c.members.put(k, m.optString(k)); }
        return c;
    }
}
