package de.tvhelfer.app;

import android.annotation.SuppressLint;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javax.net.ssl.*;
import org.json.*;

/** Spricht mit einem Samsung-Fernseher (Tizen, ab etwa 2016) im selben WLAN. */
final class Tv {
    static final String SPOTIFY = "3201606009684";
    final String host; final int port, tls;
    String name = "Samsung-Fernseher", model = "", token = "";
    /** Wartezeiten in Millisekunden, im Test kürzer. */
    static int step = 1000;

    Tv(String host, int port, int tls) { this.host = host; this.port = port; this.tls = tls; }

    // ---- Finden ----
    /** Eigene Adressen im Heimnetz. */
    static List<Inet4Address> mine() {
        List<Inet4Address> l = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) if (n.isUp() && !n.isLoopback())
                for (InetAddress a : Collections.list(n.getInetAddresses())) if (a instanceof Inet4Address && a.isSiteLocalAddress()) { if (n.getName().startsWith("wlan")) l.add(0, (Inet4Address) a); else l.add((Inet4Address) a); }
        } catch (SocketException ignored) { }
        return l;
    }
    /** Fragt alle 254 Nachbarn, ob sie ein Samsung-Fernseher sind. */
    static List<Tv> find() throws InterruptedException {
        Set<String> all = new LinkedHashSet<>();
        for (Inet4Address a : mine()) { String s = a.getHostAddress(), p = s.substring(0, s.lastIndexOf('.') + 1); for (int i = 1; i < 255; i++) if (!s.equals(p + i)) all.add(p + i); }
        ExecutorService ex = Executors.newFixedThreadPool(48);
        List<Tv> out = Collections.synchronizedList(new ArrayList<>());
        for (String h : all) ex.execute(() -> {
            for (int i = 0; i < 2; i++) try (Socket k = new Socket()) { k.connect(new InetSocketAddress(h, 8001), 900); Tv t = new Tv(h, 8001, 8002); if (t.info()) out.add(t); return; } catch (IOException ignored) { }
        });
        ex.shutdown(); ex.awaitTermination(30, TimeUnit.SECONDS);
        return new ArrayList<>(out);
    }
    boolean info() {
        try {
            JSONObject d = new JSONObject(http("GET", "")).optJSONObject("device");
            if (d == null) return false;
            name = d.optString("name", name); model = d.optString("modelName", d.optString("model"));
            return true;
        } catch (IOException | JSONException e) { return false; }
    }

    // ---- HTTP ----
    String http(String verb, String path) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL("http://" + host + ":" + port + "/api/v2/" + path).openConnection();
        c.setRequestMethod(verb); c.setConnectTimeout(4000); c.setReadTimeout(8000);
        try {
            int s = c.getResponseCode();
            if (s < 200 || s > 299) throw new IOException("Antwort " + s);
            try (InputStream i = c.getInputStream()) { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[4096]; for (int n; (n = i.read(b)) > 0 && o.size() < 1 << 20; ) o.write(b, 0, n); return o.toString("UTF-8"); }
        } finally { c.disconnect(); }
    }
    /** true/false = läuft oder nicht, null = der Fernseher sagt es nicht. */
    Boolean running(String app) { try { JSONObject o = new JSONObject(http("GET", "applications/" + app)); return o.has("running") ? (Boolean) o.optBoolean("running") : null; } catch (IOException | JSONException e) { return null; } }

    // ---- Reparieren ----
    /** Schließt Spotify ganz und startet es neu. Rückgabe: true = neu gestartet und bestätigt, null = gestartet, aber nicht bestätigt. */
    Boolean repair(Consumer<String> log) throws IOException, InterruptedException {
        Boolean was = running(SPOTIFY);
        log.accept(was == null ? "Der Fernseher verrät nicht, ob Spotify läuft." : was ? "Spotify läuft gerade." : "Spotify ist gerade nicht offen.");
        boolean closed = Boolean.FALSE.equals(was);
        if (!closed) {
            try { http("DELETE", "applications/" + SPOTIFY); log.accept("Schließen angefordert."); } catch (IOException e) { log.accept("Direktes Schließen lehnt er ab (" + e.getMessage() + ")."); }
            closed = until(false, 8);
            if (!closed) {
                log.accept("Ich halte jetzt die Zurück-Taste gedrückt, das beendet Apps auch.");
                try (Remote r = remote(log)) { r.hold("KEY_RETURN", 4 * step); r.key("KEY_HOME"); }
                closed = until(false, 5);
            }
            log.accept(closed ? "Spotify ist geschlossen." : "Ob es ganz geschlossen ist, kann ich nicht sicher sehen.");
            Thread.sleep(2L * step);
        }
        try { http("POST", "applications/" + SPOTIFY); log.accept("Start angefordert."); }
        catch (IOException e) {
            log.accept("Direktes Starten lehnt er ab (" + e.getMessage() + "), ich nehme den Weg der Fernbedienung.");
            try (Remote r = remote(log)) { r.launch(SPOTIFY); }
        }
        boolean up = until(true, 12);
        if (!up && running(SPOTIFY) != null) throw new IOException("Spotify ist nicht wieder angegangen. Öffne es einmal mit der Fernbedienung");
        return up && closed ? true : null;
    }
    private boolean until(boolean on, int tries) throws InterruptedException {
        for (int i = 0; i < tries; i++) { Boolean b = running(SPOTIFY); if (b != null && b == on) return true; if (b == null && i > 1) return false; Thread.sleep(step); }
        return false;
    }
    /** Hält die Ein/Aus-Taste lange gedrückt. Je nach Modell startet er neu oder geht ganz aus. Rückgabe: ist er wieder da? */
    boolean reboot(Consumer<String> log) throws IOException, InterruptedException {
        try (Remote r = remote(log)) { log.accept("Ich halte die Ein/Aus-Taste gedrückt ..."); try { r.hold("KEY_POWER", 10 * step); } catch (IOException e) { /* er ist schon aus */ } }
        log.accept("Warte, bis er wieder da ist. Das dauert bis zu zwei Minuten.");
        Thread.sleep(10L * step);
        for (int i = 0; i < 30; i++) { if (info()) return true; Thread.sleep(3L * step); }
        return false;
    }

    // ---- Fernbedienung ----
    Remote remote(Consumer<String> log) throws IOException {
        IOException last = null;
        for (int way = 0; way < 2; way++) try { return new Remote(way == 0, log); } catch (Denied e) { throw e; } catch (IOException e) { last = e; }
        throw new IOException("Die Fernbedienung über WLAN geht nicht: " + last.getMessage(), last);
    }
    static final class Denied extends IOException { Denied() { super("Der Fernseher hat die Verbindung abgelehnt. Wähle auf ihm „Zulassen“ und versuche es noch einmal"); } }

    /** Kleine WebSocket-Verbindung. Der Fernseher zeigt beim ersten Mal eine Frage, die man dort bestätigen muss. */
    final class Remote implements Closeable {
        private final Socket k; private final DataInputStream in; private final OutputStream out;
        private final SecureRandom rnd = new SecureRandom();

        Remote(boolean secure, Consumer<String> log) throws IOException {
            Socket s = new Socket();
            try {
                s.connect(new InetSocketAddress(host, secure ? tls : port), 4000); s.setSoTimeout(45000);
                if (secure) { SSLSocket x = (SSLSocket) selfSigned().createSocket(s, host, tls, true); x.startHandshake(); s = x; }
                k = s; in = new DataInputStream(new BufferedInputStream(s.getInputStream())); out = s.getOutputStream();
                byte[] n = new byte[16]; rnd.nextBytes(n);
                String q = "/api/v2/channels/samsung.remote.control?name=" + URLEncoder.encode(Base64.getEncoder().encodeToString("TV-Helfer".getBytes(StandardCharsets.UTF_8)), "UTF-8") + (secure && !token.isEmpty() ? "&token=" + URLEncoder.encode(token, "UTF-8") : "");
                out.write(("GET " + q + " HTTP/1.1\r\nHost: " + host + ":" + (secure ? tls : port) + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Version: 13\r\nSec-WebSocket-Key: " + Base64.getEncoder().encodeToString(n) + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII)); out.flush();
                String first = line(); while (!line().isEmpty()) { /* Kopfzeilen */ }
                if (!first.contains(" 101")) throw new IOException(first.isEmpty() ? "keine Antwort" : first);
                if (token.isEmpty()) log.accept("Schau auf den Fernseher: Erscheint dort eine Frage, wähle „Zulassen“.");
                for (int i = 0; i < 20; i++) {
                    JSONObject o; try { o = new JSONObject(read()); } catch (JSONException e) { continue; }
                    String ev = o.optString("event");
                    if (ev.equals("ms.channel.connect")) { JSONObject d = o.optJSONObject("data"); if (d != null && !d.optString("token").isEmpty()) token = d.optString("token"); return; }
                    if (ev.equals("ms.channel.unauthorized")) { token = ""; throw new Denied(); }
                    if (ev.equals("ms.channel.timeOut")) throw new Denied();
                }
                throw new IOException("unerwartete Antwort");
            } catch (SocketTimeoutException e) { s.close(); throw new IOException("keine Antwort, vielleicht wartet am Fernseher noch die Frage", e); }
            catch (IOException e) { s.close(); throw e; }
        }
        private String line() throws IOException { StringBuilder b = new StringBuilder(); for (int c; (c = in.read()) >= 0 && c != 10 && b.length() < 8192; ) if (c != 13) b.append((char) c); return b.toString(); }
        private String read() throws IOException {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            while (true) {
                int a = in.readUnsignedByte(), b = in.readUnsignedByte(), op = a & 15; long n = b & 127;
                if (n == 126) n = in.readUnsignedShort(); else if (n == 127) n = in.readLong();
                if (n < 0 || n > 1 << 22) throw new IOException("Antwort zu groß");
                byte[] d = new byte[(int) n]; in.readFully(d);
                if (op == 8) throw new Denied();
                if (op == 9) { frame(10, d); continue; }
                if (op == 10) continue;
                all.write(d);
                if ((a & 128) != 0) return all.toString("UTF-8");
            }
        }
        private void frame(int op, byte[] d) throws IOException {
            ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] m = new byte[4]; rnd.nextBytes(m);
            o.write(128 | op); if (d.length < 126) o.write(128 | d.length); else { o.write(128 | 126); o.write(d.length >> 8); o.write(d.length); }
            o.write(m); for (int i = 0; i < d.length; i++) o.write(d[i] ^ m[i & 3]);
            out.write(o.toByteArray()); out.flush();
        }
        private void send(String method, JSONObject p) throws IOException { try { frame(1, new JSONObject().put("method", method).put("params", p).toString().getBytes(StandardCharsets.UTF_8)); } catch (JSONException e) { throw new IOException(e); } }
        private void key(String cmd, String key) throws IOException { try { send("ms.remote.control", new JSONObject().put("Cmd", cmd).put("DataOfCmd", key).put("Option", "false").put("TypeOfRemote", "SendRemoteKey")); } catch (JSONException e) { throw new IOException(e); } }
        void key(String key) throws IOException, InterruptedException { key("Click", key); Thread.sleep(step); }
        void hold(String key, int ms) throws IOException, InterruptedException { key("Press", key); Thread.sleep(ms); key("Release", key); Thread.sleep(step); }
        void launch(String app) throws IOException, InterruptedException { try { send("ms.channel.emit", new JSONObject().put("event", "ed.apps.launch").put("to", "host").put("data", new JSONObject().put("action_type", "DEEP_LINK").put("appId", app).put("metaTag", ""))); } catch (JSONException e) { throw new IOException(e); } Thread.sleep(step); }
        @Override public void close() { try { k.close(); } catch (IOException ignored) { } }
    }

    /** Samsung-Fernseher haben ein selbst ausgestelltes Zertifikat. Gilt nur für diese Verbindung im Heimnetz, übertragen werden nur Tastendrücke. */
    private static SSLSocketFactory selfSigned() throws IOException {
        try {
            SSLContext c = SSLContext.getInstance("TLS");
            c.init(null, new TrustManager[]{new AnyCert()}, null);
            return c.getSocketFactory();
        } catch (GeneralSecurityException e) { throw new IOException(e); }
    }
    @SuppressLint({"CustomX509TrustManager", "TrustAllX509TrustManager"})
    private static final class AnyCert implements X509TrustManager {
        public void checkClientTrusted(X509Certificate[] c, String a) { }
        public void checkServerTrusted(X509Certificate[] c, String a) { }
        public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
    }
}
