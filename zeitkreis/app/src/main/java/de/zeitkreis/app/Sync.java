package de.zeitkreis.app;

import android.content.Context;
import android.os.Build;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.json.*;

/**
 * Gemeinsame Kalender ohne eigenen Server: Jedes Gerät legt seinen Stand verschlüsselt (AES-GCM) bei einem
 * MQTT-Vermittler ab, die anderen holen ihn und führen zusammen. Der Schlüssel steckt nur im Einladungscode.
 */
final class Sync {
    static final String DEFAULT = "ssl://broker.hivemq.com:8883,ssl://broker.emqx.io:8883";
    private static final String B32 = "ABCDEFGHJKMNPQRSTVWXYZ0123456789";
    private static Sync me;
    static synchronized Sync get(Context c) { if (me == null) me = new Sync(c.getApplicationContext()); return me; }

    private final Context ctx;
    private final ScheduledExecutorService ex = Executors.newSingleThreadScheduledExecutor();
    private final Map<String, MqttAsyncClient> clients = new LinkedHashMap<>();
    private final Map<String, String> pub = new HashMap<>();
    private final Map<String, ScheduledFuture<?>> soon = new HashMap<>();
    private boolean active;
    volatile String status = "Nicht verbunden";

    private Sync(Context c) { ctx = c; }

    // ---- Einladungscode ----
    static String newKey() { byte[] b = new byte[16]; new SecureRandom().nextBytes(b); return hex(b); }
    static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }
    static byte[] unhex(String s) { byte[] b = new byte[s.length() / 2]; for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16); return b; }

    /** 16 Byte Schlüssel + 1 Byte Prüfsumme als 28 Zeichen in Vierergruppen. */
    static String code(String key) {
        byte[] k = unhex(key), b = Arrays.copyOf(k, 18);
        b[16] = sha(k)[0];
        StringBuilder s = new StringBuilder();
        int acc = 0, n = 0;
        for (byte x : b) { acc = acc << 8 | x & 255; n += 8; while (n >= 5) { s.append(B32.charAt(acc >> n - 5 & 31)); n -= 5; } acc &= (1 << n) - 1; }
        return s.substring(0, 28).replaceAll("(.{4})(?!$)", "$1-");
    }
    /** Code irgendwo in einem Text finden; null, wenn keiner gültig ist. */
    static String keyFrom(String text) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?<![A-Z0-9])[A-Z0-9]{4}(?:[- ]?[A-Z0-9]{4}){6}(?![A-Z0-9])").matcher(text.toUpperCase(Locale.ROOT));
        while (m.find()) {
            String c = m.group().replaceAll("[- ]", "").replace('O', '0').replace('I', '1').replace('L', '1').replace('U', 'V');
            byte[] b = new byte[17];
            int acc = 0, n = 0, j = 0;
            for (int i = 0; i < c.length() && j < 17; i++) { acc = acc << 5 | B32.indexOf(c.charAt(i)); n += 5; if (n >= 8) { b[j++] = (byte) (acc >> n - 8); n -= 8; } acc &= (1 << n) - 1; }
            byte[] k = Arrays.copyOf(b, 16);
            if (j == 17 && sha(k)[0] == b[16]) return hex(k);
        }
        return null;
    }
    static byte[] sha(byte[] b) { try { return MessageDigest.getInstance("SHA-256").digest(b); } catch (GeneralSecurityException e) { throw new IllegalStateException(e); } }
    static String topic(String key) { return "zeitkreis/1/" + hex(sha(("thema:" + key).getBytes(StandardCharsets.UTF_8))).substring(0, 32) + "/"; }

    static byte[] seal(String key, String text) throws GeneralSecurityException, IOException {
        ByteArrayOutputStream z = new ByteArrayOutputStream();
        try (GZIPOutputStream g = new GZIPOutputStream(z)) { g.write(text.getBytes(StandardCharsets.UTF_8)); }
        return lock(key, z.toByteArray());
    }
    static byte[] lock(String key, byte[] text) throws GeneralSecurityException {
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(unhex(key), "AES"), new GCMParameterSpec(128, iv));
        byte[] d = c.doFinal(text), out = Arrays.copyOf(iv, 12 + d.length);
        System.arraycopy(d, 0, out, 12, d.length);
        return out;
    }
    static String open(String key, byte[] b) throws GeneralSecurityException, IOException {
        try (GZIPInputStream g = new GZIPInputStream(new ByteArrayInputStream(unlock(key, b)))) { return new String(Net.all(g, 16 << 20), StandardCharsets.UTF_8); }
    }
    static byte[] unlock(String key, byte[] b) throws GeneralSecurityException {
        if (b.length < 28) throw new GeneralSecurityException("zu kurz");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(unhex(key), "AES"), new GCMParameterSpec(128, b, 0, 12));
        return c.doFinal(b, 12, b.length - 12);
    }

    // ---- Verbindung ----
    private boolean needed() { for (Cal c : Store.get(ctx).cals()) if (c.shared()) return true; return false; }

    void start() { active = true; ex.execute(this::connect); }
    void stop() { active = false; ex.schedule(() -> { if (!active) disconnect(); }, 20, TimeUnit.SECONDS); }

    private void connect() {
        if (!needed()) { status = "Noch kein gemeinsamer Kalender"; return; }
        for (String url : S.str("broker", DEFAULT).split("[,\\s]+")) {
            if (url.isEmpty()) continue;
            MqttAsyncClient m = clients.get(url);
            if (m != null && m.isConnected()) { subscribe(m); continue; }
            try {
                if (m == null) {
                    m = new MqttAsyncClient(url, "zk" + UUID.randomUUID().toString().replace("-", "").substring(0, 18), new MemoryPersistence());
                    final MqttAsyncClient f = m;
                    m.setCallback(new MqttCallbackExtended() {
                        public void connectComplete(boolean re, String u) { ex.execute(() -> { status = "Verbunden"; sending.clear(); asked.clear(); subscribe(f); publishAll(f); ping(); }); }
                        public void connectionLost(Throwable t) { ex.execute(() -> { for (MqttAsyncClient x : clients.values()) if (x.isConnected()) return; status = "Verbindung verloren, neuer Versuch läuft"; ping(); }); }
                        public void messageArrived(String t, MqttMessage msg) { byte[] p = msg.getPayload(); ex.execute(() -> { if (t.contains("/p/") || t.contains("/q/")) receivePic(t, p); else receive(t, p); }); }
                        public void deliveryComplete(IMqttDeliveryToken t) { }
                    });
                    clients.put(url, m);
                }
                MqttConnectOptions o = new MqttConnectOptions();
                o.setCleanSession(true); o.setAutomaticReconnect(true); o.setConnectionTimeout(15); o.setKeepAliveInterval(45); o.setMaxInflight(50);
                if (Build.VERSION.SDK_INT < 24) o.setHttpsHostnameVerificationEnabled(false); // erst ab Android 7 vorhanden; Inhalte sind ohnehin verschlüsselt
                if (url.startsWith("ssl:") && Tls.factory() != null) o.setSocketFactory(Tls.factory());
                String user = S.str("brokerUser", "");
                if (!user.isEmpty()) { o.setUserName(user); o.setPassword(S.str("brokerPass", "").toCharArray()); }
                status = "Verbinde ...";
                m.connect(o, null, new IMqttActionListener() {
                    public void onSuccess(IMqttToken t) { }
                    public void onFailure(IMqttToken t, Throwable e) { ex.execute(() -> { for (MqttAsyncClient x : clients.values()) if (x.isConnected()) return; status = "Keine Verbindung (Internet prüfen)"; ping(); }); if (active) ex.schedule(Sync.this::connect, 30, TimeUnit.SECONDS); }
                });
            } catch (MqttException | IllegalArgumentException e) { if (clients.isEmpty()) status = "Vermittler-Adresse ungültig"; }
        }
    }
    private void disconnect() {
        for (MqttAsyncClient m : clients.values()) try { m.disconnectForcibly(500, 1000, true); m.close(true); } catch (MqttException ignored) { }
        clients.clear(); pub.clear(); sending.clear(); asked.clear(); status = "Nicht verbunden";
    }
    void restart() { ex.execute(() -> { disconnect(); connect(); }); }
    private void ping() { Store st = Store.get(ctx); st.version++; new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> { if (onStatus != null) onStatus.run(); }); }
    Runnable onStatus;

    private void subscribe(MqttAsyncClient m) {
        for (Cal c : Store.get(ctx).cals()) if (c.shared()) try { m.subscribe(topic(c.key) + "+", 1); m.subscribe(topic(c.key) + "q/+", 1); } catch (MqttException ignored) { }
    }
    private void publishAll(MqttAsyncClient m) { for (Cal c : Store.get(ctx).cals()) if (c.shared()) publish(c.id, m); }

    /** Neuer Name oder neue Farbe: gleich an alle gemeinsamen Kalender. */
    void profile() { for (Cal c : Store.get(ctx).cals()) if (c.shared()) publishSoon(c.id); }

    void publishSoon(String cal) {
        synchronized (soon) {
            ScheduledFuture<?> f = soon.get(cal);
            if (f != null) f.cancel(false);
            soon.put(cal, ex.schedule(() -> { connect(); publish(cal, null); }, 700, TimeUnit.MILLISECONDS));
        }
    }

    static String snapshot(Store st, Cal c) throws JSONException {
        JSONArray a = new JSONArray();
        long old = System.currentTimeMillis() - 90L * 86400000;
        for (Ev e : st.events(c.id)) if (!(e.del && e.upd < old)) a.put(e.json());
        return new JSONObject().put("v", 1).put("name", c.name).put("emoji", c.emoji).put("color", c.color).put("cu", c.upd)
                .put("who", new JSONObject().put("n", S.myName()).put("c", S.num("myColor", 0xFF5B6CFF))).put("ev", a).toString();
    }

    private void publish(String id, MqttAsyncClient only) {
        Cal c = Store.get(ctx).cal(id);
        if (c == null || !c.shared() || c.upd == 0) return; // frisch beigetreten: erst empfangen
        pics(c);
        try {
            String s = snapshot(Store.get(ctx), c);
            byte[] b = null;
            for (MqttAsyncClient m : only != null ? Collections.singletonList(only) : new ArrayList<>(clients.values())) {
                if (!m.isConnected()) continue;
                String k = m.getServerURI() + id;
                if (s.equals(pub.get(k))) continue;
                if (b == null) b = seal(c.key, s);
                m.publish(topic(c.key) + S.myId(), b, 1, true);
                pub.put(k, s);
            }
        } catch (Exception e) { status = "Senden fehlgeschlagen"; }
    }

    void receive(String topic, byte[] body) {
        Store st = Store.get(ctx);
        String who = topic.substring(topic.lastIndexOf('/') + 1), base = topic.substring(0, topic.lastIndexOf('/') + 1);
        if (who.equals(S.myId())) return;
        for (Cal c : st.cals()) {
            if (!c.shared() || !topic(c.key).equals(base)) continue;
            if (body.length == 0) { if (c.members.remove(who) != null) st.putCal(c, false); return; }
            try { apply(st, c, who, open(c.key, body)); } catch (Exception e) { /* fremde oder beschädigte Nachricht */ }
            return;
        }
    }

    void apply(Store st, Cal c, String who, String text) throws JSONException {
        JSONObject o = new JSONObject(text);
        boolean first = c.upd == 0;
        JSONObject w = o.getJSONObject("who");
        c.members.put(who, w.optString("n").replace("\t", " ") + "\t" + w.optInt("c") + "\t" + System.currentTimeMillis());
        if (o.optLong("cu") > c.upd) { c.name = o.optString("name"); c.emoji = o.optString("emoji", "👥"); c.color = o.optInt("color", c.color); c.upd = o.optLong("cu"); }
        List<Ev> in = new ArrayList<>();
        JSONArray a = o.getJSONArray("ev");
        for (int i = 0; i < a.length(); i++) in.add(Ev.of(a.getJSONObject(i), c.id));
        st.putCal(c, false);
        boolean[] same = {false};
        List<Ev[]> diff = st.mergeRemote(c.id, in, same);
        if (!first) for (Ev[] d : diff) report(st, c, d[0], d[1]);
        if (!same[0] || first) publishSoon(c.id);
        pics(c);
    }

    private void report(Store st, Cal c, Ev old, Ev e) {
        String t = null;
        if (old == null) { if (!e.del && Copies.of(st, e.grp, c.id).isEmpty()) t = Cal.who(c, e.by, e.byName) + ": neu – " + e.title; }
        else if (e.del && !old.del) t = "Gelöscht: " + old.title;
        else if (!e.del && e.comments.size() > old.comments.size()) { Ev.Note n = e.comments.get(e.comments.size() - 1); if (!n.by.equals(S.myId())) t = Cal.who(c, n.by, n.name) + " zu „" + e.title + "“: " + n.text; }
        else if (!e.del && !e.going.equals(old.going)) {
            for (Map.Entry<String, String> g : e.going.entrySet()) if (!g.getValue().equals(old.going.get(g.getKey())) && !g.getKey().equals(S.myId())) { String[] x = g.getValue().split("\t"); if (x.length > 1) t = Cal.who(c, g.getKey(), x[1]) + " zu „" + e.title + "“: " + x[0]; }
        } else if (!e.del && e.upd > old.upd) t = "Geändert: " + e.title;
        if (t == null) return;
        Feed.add(st, c, e, t);
        if (c.notify && S.on("notifyShared", true)) Rem.notify(ctx, ("s" + e.id).hashCode(), Rem.CH_SHARED, c.emoji + " " + c.name, t, e, e.start);
    }

    // ---- Bilder ----
    // Jedes Bild liegt verschlüsselt unter einem eigenen Thema (/p/) und wird nur geholt, wo es fehlt.
    // Hat der Vermittler es vergessen, fragt ein Gerät unter /q/ nach und jedes andere mit dem Bild legt es neu ab.
    private static final String SENT = "tmp_picsSent";
    private final Set<String> sending = new HashSet<>();
    private final Map<String, Long> asked = new HashMap<>();

    /** Der Name verrät dem Vermittler nichts über den Inhalt. */
    static String leaf(String key, String id) { return hex(sha(("bild:" + key + id).getBytes(StandardCharsets.UTF_8))).substring(0, 32); }
    private static Set<String> used(Store st, String cal) { Set<String> s = new LinkedHashSet<>(); for (Ev e : st.events(cal)) if (!e.del) s.addAll(e.pics); return s; }

    /** Fehlende Bilder holen, eigene ablegen, nicht mehr gebrauchte beim Vermittler löschen. */
    private void pics(Cal c) {
        if (Store.get(ctx).cal(c.id) == null) return;
        Set<String> use = used(Store.get(ctx), c.id), sent = S.set(SENT);
        long now = System.currentTimeMillis();
        for (MqttAsyncClient m : new ArrayList<>(clients.values())) {
            if (!m.isConnected()) continue;
            String uri = " " + m.getServerURI(), base = topic(c.key);
            int want = 0;
            for (String id : use) {
                String k = c.id + " " + id + uri, leaf = leaf(c.key, id);
                if (Pics.has(ctx, id)) {
                    if (sent.contains(k) || sending.size() >= 4 || !sending.add(k)) continue; // höchstens vier gleichzeitig
                    try {
                        m.publish(base + "p/" + leaf, lock(c.key, Pics.read(ctx, id)), 1, true, null, new IMqttActionListener() {
                            public void onSuccess(IMqttToken t) { ex.execute(() -> { sending.remove(k); if (!S.set(SENT).contains(k)) S.toggle(SENT, k); Cal n = Store.get(ctx).cal(c.id); if (n != null) pics(n); }); }
                            public void onFailure(IMqttToken t, Throwable e) { ex.execute(() -> sending.remove(k)); }
                        });
                    } catch (Exception e) { sending.remove(k); }
                } else {
                    Long a = asked.get(k);
                    if (a != null && now - a < 30000 || ++want > 20) continue;
                    asked.put(k, now);
                    try { m.subscribe(base + "p/" + leaf, 1); } catch (MqttException ignored) { }
                    ex.schedule(() -> { if (!Pics.has(ctx, id) && m.isConnected()) try { m.publish(base + "q/" + leaf, new byte[]{1}, 1, false); } catch (MqttException ignored) { } }, 5, TimeUnit.SECONDS);
                }
            }
            for (String k : sent) if (k.startsWith(c.id + " ") && k.endsWith(uri)) {
                String id = k.split(" ")[1];
                if (!use.contains(id)) try { m.publish(base + "p/" + leaf(c.key, id), new byte[0], 1, true); S.toggle(SENT, k); } catch (MqttException ignored) { }
            }
        }
    }

    void receivePic(String topic, byte[] body) {
        if (body.length == 0) return;
        Store st = Store.get(ctx);
        String leaf = topic.substring(topic.lastIndexOf('/') + 1), base = topic.substring(0, topic.length() - leaf.length() - 2);
        boolean query = topic.startsWith("q/", base.length());
        for (Cal c : st.cals()) {
            if (!c.shared() || !topic(c.key).equals(base)) continue;
            for (String id : used(st, c.id)) {
                if (!leaf(c.key, id).equals(leaf)) continue;
                if (query) {
                    Long a = asked.get("q" + id);
                    if (!Pics.has(ctx, id) || a != null && System.currentTimeMillis() - a < 20000) return;
                    asked.put("q" + id, System.currentTimeMillis());
                    for (String k : S.set(SENT)) if (k.startsWith(c.id + " " + id + " ")) S.toggle(SENT, k);
                    pics(c);
                    return;
                }
                try {
                    boolean had = Pics.has(ctx, id);
                    if (!had && !Pics.accept(ctx, id, unlock(c.key, body))) return;
                    for (MqttAsyncClient m : clients.values()) if (m.isConnected()) { m.unsubscribe(topic); String k = c.id + " " + id + " " + m.getServerURI(); if (!S.set(SENT).contains(k)) S.toggle(SENT, k); } // liegt schon dort
                    if (!had) st.changed();
                } catch (Exception e) { /* fremd oder beschädigt */ }
                return;
            }
        }
    }

    void leave(Cal c) {
        ex.execute(() -> {
            for (String k : S.set(SENT)) if (k.startsWith(c.id + " ")) S.toggle(SENT, k);
            for (MqttAsyncClient m : clients.values()) if (m.isConnected()) try { m.unsubscribe(topic(c.key) + "+"); m.publish(topic(c.key) + S.myId(), new byte[0], 1, true); } catch (MqttException ignored) { }
        });
    }

    /** Einmal kurz verbinden, für den Hintergrund. Blockiert bis zu 20 Sekunden. */
    void once() throws InterruptedException {
        if (active || !needed()) return;
        ex.execute(this::connect);
        Thread.sleep(20000);
        if (!active) ex.execute(() -> { if (!active) disconnect(); });
    }
}
