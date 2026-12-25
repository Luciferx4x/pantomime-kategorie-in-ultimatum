package de.zeitkreis.app;

import static org.junit.Assert.*;
import java.util.*;
import java.util.concurrent.*;
import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Echter Abgleich über zwei lokale MQTT-Vermittler; das zweite Handy wird von Hand gespielt. */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 34) @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SyncTest {
    static void until(String what, Callable<Boolean> c) throws Exception { for (int i = 0; i < 100; i++) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); if (c.call()) return; Thread.sleep(100); } fail(what); }

    @Test public void twoPhones() throws Exception {
        Assume.assumeTrue("Vermittler läuft nicht", "1".equals(System.getenv("ZK_MQTT")));
        android.app.Application app = RuntimeEnvironment.getApplication();
        Store.resetForTest(); Store st = Store.get(app);
        S.put("broker", "tcp://127.0.0.1:18831,tcp://127.0.0.1:18832"); S.put("myName", "Anna");
        String key = Sync.newKey(), base = Sync.topic(key);
        Map<String, String> net = new ConcurrentHashMap<>();
        int[] count = {0};
        MqttClient b = new MqttClient("tcp://127.0.0.1:18832", "handyB", new MemoryPersistence()); // hört nur am zweiten Vermittler
        b.connect(); b.subscribe(base + "+", 1, (t, m) -> { count[0]++; if (m.getPayload().length == 0) net.remove(t); else if (t.equals(base + S.myId())) net.put(t, Sync.open(key, m.getPayload())); });

        Cal c = new Cal(); c.name = "Familie"; c.key = key; st.putCal(c, true);
        Ev e = new Ev(); e.cal = c.id; e.title = "Grillen"; e.start = System.currentTimeMillis() + 86400000; e.end = e.start + 1; st.save(e);
        Sync.get(app).start();
        until("Stand kommt an", () -> net.containsKey(base + S.myId()) && net.get(base + S.myId()).contains("Grillen"));

        // Handy B: ändert, kommentiert, sagt zu und legt Neues an
        JSONObject o = new JSONObject(net.get(base + S.myId()));
        Ev x = Ev.of(o.getJSONArray("ev").getJSONObject(0), ""); x.title = "Grillen im Park"; x.upd += 5; x.going.put("B", "ja\tBen\t9");
        Ev.Note n = new Ev.Note(); n.id = "k1"; n.by = "B"; n.name = "Ben"; n.text = "Bringe Salat"; n.at = 5; x.comments.add(n);
        Ev y = new Ev(); y.title = "Kino"; y.upd = 1; y.by = "B"; y.byName = "Ben"; y.start = e.start; y.end = e.end;
        o.put("who", new JSONObject().put("n", "Ben").put("c", 1)).put("ev", new JSONArray().put(x.json()).put(y.json()));
        b.publish(base + "B", Sync.seal(key, o.toString()), 1, true);
        until("Änderung wird übernommen", () -> st.events(c.id).size() == 2 && st.event(c.id, e.id).title.equals("Grillen im Park"));
        until("Neuigkeiten", () -> Feed.list(st).size() >= 2);
        Ev z = st.event(c.id, e.id);
        assertEquals("Bringe Salat", z.comments.get(0).text); assertTrue(z.going.containsKey("B")); assertEquals(1, st.cal(c.id).members.size()); assertEquals("Ben: neu – Kino", Feed.list(st).get(0).optString("t").startsWith("Ben: neu") ? Feed.list(st).get(0).optString("t") : Feed.list(st).get(1).optString("t"));

        // Unbefugte Nachricht mit falschem Schlüssel und Müll ändern nichts
        b.publish(base + "X", Sync.seal(Sync.newKey(), o.toString()), 1, false); b.publish(base + "Y", new byte[]{1, 2, 3}, 1, false);
        // Neuer Benutzername kommt gleich bei den anderen an, zusammen mit dem gemeinsamen Stand
        S.put("myName", "Annika"); Sync.get(app).profile();
        until("neuer Name und gleicher Stand", () -> new JSONObject(net.get(base + S.myId())).getJSONObject("who").getString("n").equals("Annika") && net.get(base + S.myId()).contains("Kino"));
        Thread.sleep(1500); int q = count[0]; Thread.sleep(2500); assertEquals("keine Endlosschleife", q, count[0]);
        assertEquals(1, st.cal(c.id).members.size());

        st.delete(st.event(c.id, y.id));
        until("Löschung kommt an", () -> { JSONArray a = new JSONObject(net.get(base + S.myId())).getJSONArray("ev"); for (int i = 0; i < a.length(); i++) if (a.getJSONObject(i).optString("id").equals(y.id)) return a.getJSONObject(i).optInt("d") == 1; return false; });
        // B schickt noch den alten Stand: bleibt gelöscht
        b.publish(base + "B", Sync.seal(key, o.toString() + " "), 1, true); Thread.sleep(800);
        assertTrue(st.event(c.id, y.id).del);

        // Bild von hier: liegt verschlüsselt auf beiden Vermittlern
        String pic = Pics.put(app, UiTest.photo(600, 400, 0xFF2266CC, 0)), other; byte[] foreign = UiTest.photo(500, 500, 0xFFCC2222, 0); other = Pics.id(foreign);
        Map<String, byte[]> pics = new ConcurrentHashMap<>(); int[] queries = {0};
        b.subscribe(base + "p/+", 1, (t, m) -> { if (m.getPayload().length == 0) pics.remove(t); else pics.put(t, m.getPayload()); });
        b.subscribe(base + "q/+", 1, (t, m) -> queries[0]++);
        Ev w = st.event(c.id, e.id).copy(); w.pics.add(pic); st.save(w);
        String pt = base + "p/" + Sync.leaf(key, pic);
        until("Bild kommt an", () -> pics.containsKey(pt)); assertEquals(pic, Pics.id(Sync.unlock(key, pics.get(pt))));
        // Vermittler hat es vergessen, Handy B fragt nach
        b.publish(pt, new byte[0], 1, true); until("weg", () -> pics.isEmpty()); b.publish(base + "q/" + Sync.leaf(key, pic), new byte[]{1}, 1, false);
        until("wird neu abgelegt", () -> pics.containsKey(pt));
        // Bild von B: erst eine Fälschung, dann nach der Nachfrage das echte
        String ot = base + "p/" + Sync.leaf(key, other); b.publish(ot, Sync.lock(key, new byte[]{1, 2, 3}), 1, true);
        Ev v = st.event(c.id, e.id).copy(); v.pics.add(other); v.upd += 5; o.put("ev", new JSONArray().put(v.json()).put(y.json())); b.publish(base + "B", Sync.seal(key, o.toString()), 1, true);
        until("Termin mit zwei Bildern", () -> st.event(c.id, e.id).pics.size() == 2);
        until("fragt nach dem fehlenden Bild", () -> queries[0] >= 2); assertFalse("Fälschung abgelehnt", Pics.has(app, other));
        b.publish(ot, Sync.lock(key, foreign), 1, true); until("fremdes Bild ist da", () -> Pics.has(app, other)); assertArrayEquals(foreign, Pics.read(app, other));
        // Bild entfernt: wird auch beim Vermittler gelöscht
        w = st.event(c.id, e.id).copy(); w.pics.clear(); st.save(w); until("Bilder beim Vermittler gelöscht", () -> pics.isEmpty());

        // Drittes Handy tritt neu bei und füllt sich aus den abgelegten Ständen
        Store.resetForTest(); st.removeCal(c.id);
        until("Austritt entfernt den eigenen Stand", () -> !net.containsKey(base + S.myId()));
        Store s2 = Store.get(app); for (Cal k : s2.cals()) if (k.shared()) s2.removeCal(k.id);
        Cal j = new Cal(); j.key = key; j.name = "?"; s2.putCal(j, false); Sync.get(app).start();
        until("Beitritt lädt alles", () -> s2.cal(j.id).name.equals("Familie") && s2.events(j.id).size() == 2);
        Sync.get(app).stop(); b.disconnect();
    }
}
