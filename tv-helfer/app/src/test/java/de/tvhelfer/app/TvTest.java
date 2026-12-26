package de.tvhelfer.app;

import static org.junit.Assert.*;
import android.graphics.*;
import android.view.View;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.net.ssl.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Gegen einen nachgebauten Fernseher: HTTP und verschlüsselte Fernbedienung. */
@RunWith(RobolectricTestRunner.class) @Config(sdk = 34, qualifiers = "de-w393dp-h873dp-440dpi") @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TvTest {
    ServerSocket http, tls; volatile boolean running = true, noDelete, noPost, silent, deny; volatile String wantToken = ""; final List<String> log = Collections.synchronizedList(new ArrayList<>());

    static String line(InputStream i) throws IOException { StringBuilder b = new StringBuilder(); for (int c; (c = i.read()) >= 0 && c != 10; ) if (c != 13) b.append((char) c); return b.toString(); }
    void serve(ServerSocket s) { Thread t = new Thread(() -> { while (!s.isClosed()) try { Socket k = s.accept(); Thread q = new Thread(() -> { try (Socket x = k) { answer(x); } catch (Exception ignored) { } }); q.setDaemon(true); q.start(); } catch (IOException ignored) { } }); t.setDaemon(true); t.start(); }
    void answer(Socket k) throws Exception {
        DataInputStream in = new DataInputStream(new BufferedInputStream(k.getInputStream())); OutputStream out = k.getOutputStream();
        String[] f = line(in).split(" "); String key = ""; for (String l; !(l = line(in)).isEmpty(); ) if (l.startsWith("Sec-WebSocket-Key: ")) key = l.substring(19);
        if (!key.isEmpty()) {
            log.add("WS " + f[1]);
            String acc = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes()));
            out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + acc + "\r\n\r\n").getBytes());
            byte[] ping = {(byte) 0x89, 1, 7}; out.write(ping);
            StringBuilder pad = new StringBuilder(); for (int i = 0; i < 200; i++) pad.append('x'); // langes Paket
            send(out, "{\"event\":\"ed.edenTV.update\"}");
            send(out, deny ? "{\"event\":\"ms.channel.unauthorized\"}" : "{\"event\":\"ms.channel.connect\",\"data\":{\"token\":\"4711\",\"p\":\"" + pad + "\"}}");
            while (true) {
                int a = in.readUnsignedByte(), n = in.readUnsignedByte() & 127; if (n == 126) n = in.readUnsignedShort(); byte[] m = new byte[4], d = new byte[n]; in.readFully(m); in.readFully(d); for (int i = 0; i < n; i++) d[i] ^= m[i & 3];
                if ((a & 15) == 10) { log.add("PONG " + d[0]); continue; }
                JSONObject p = new JSONObject(new String(d, StandardCharsets.UTF_8)).getJSONObject("params");
                if (p.has("event")) { log.add("START " + p.getJSONObject("data").getString("appId")); running = true; } else { log.add(p.getString("Cmd") + " " + p.getString("DataOfCmd")); if (p.getString("Cmd").equals("Release") && p.getString("DataOfCmd").equals("KEY_RETURN")) running = false; }
            }
        }
        log.add(f[0] + " " + f[1]); int code = 200; String o = "{\"ok\":true}";
        if (f[1].equals("/api/v2/")) o = "{\"device\":{\"name\":\"[TV] Wohnzimmer\",\"modelName\":\"GQ55Q80\",\"type\":\"Samsung SmartTV\"}}";
        else if (!f[1].endsWith(Tv.SPOTIFY)) code = 404;
        else if (f[0].equals("GET")) { if (silent) code = 404; o = "{\"id\":\"x\",\"name\":\"Spotify\",\"running\":" + running + ",\"visible\":" + running + "}"; }
        else if (f[0].equals("DELETE")) { if (noDelete) code = 403; else running = false; }
        else if (f[0].equals("POST")) { if (noPost) code = 403; else running = true; }
        byte[] b = o.getBytes(StandardCharsets.UTF_8); out.write(("HTTP/1.1 " + code + " X\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes()); out.write(b); out.flush();
    }
    static void send(OutputStream o, String s) throws IOException { byte[] b = s.getBytes(StandardCharsets.UTF_8); o.write(0x81); if (b.length < 126) o.write(b.length); else { o.write(126); o.write(b.length >> 8); o.write(b.length); } o.write(b); o.flush(); }

    Tv tv;
    @Before public void up() throws Exception {
        Tv.step = 10;
        InetAddress l = InetAddress.getByName("127.0.0.1"); http = new ServerSocket(0, 50, l); serve(http);
        KeyStore ks = KeyStore.getInstance("PKCS12"); try (InputStream i = new FileInputStream(System.getenv("TV_P12"))) { ks.load(i, "testtest".toCharArray()); }
        KeyManagerFactory k = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()); k.init(ks, "testtest".toCharArray()); SSLContext c = SSLContext.getInstance("TLS"); c.init(k.getKeyManagers(), null, null);
        tls = c.getServerSocketFactory().createServerSocket(0, 50, l); serve(tls);
        tv = new Tv("127.0.0.1", http.getLocalPort(), tls.getLocalPort());
    }
    @After public void down() throws Exception { http.close(); tls.close(); }
    int at(String s) { synchronized (log) { for (int i = 0; i < log.size(); i++) if (log.get(i).startsWith(s)) return i; } return -1; }

    @Test public void normal() throws Exception {
        assertTrue(tv.info()); assertEquals("GQ55Q80", tv.model);
        assertEquals(true, tv.repair(x -> { })); assertTrue(running); assertTrue(at("DELETE") >= 0 && at("DELETE") < at("POST")); assertEquals("keine Fernbedienung nötig", -1, at("WS"));
    }
    @Test public void closedBefore() throws Exception { running = false; assertEquals(true, tv.repair(x -> { })); assertTrue(running); assertEquals(-1, at("DELETE")); }
    @Test public void viaRemote() throws Exception {
        noDelete = noPost = true; assertEquals(true, tv.repair(x -> { })); Thread.sleep(100);
        assertTrue(log.toString(), at("Press KEY_RETURN") >= 0 && at("Release KEY_RETURN") < at("START " + Tv.SPOTIFY)); assertTrue(at("PONG 7") >= 0); assertEquals("4711", tv.token); assertTrue("zweites Mal mit Schlüssel", log.toString().contains("&token=4711"));
    }
    @Test public void silentTv() throws Exception { silent = true; assertNull("nicht als sicher melden", tv.repair(x -> { })); assertTrue(at("POST") >= 0); }
    @Test public void denied() throws Exception { deny = noDelete = true; try { tv.repair(x -> { }); fail(); } catch (IOException e) { assertTrue(e.getMessage(), e.getMessage().contains("Zulassen")); } }
    @Test public void reboot() throws Exception { assertTrue(tv.reboot(x -> { })); Thread.sleep(50); assertTrue(at("Press KEY_POWER") >= 0 && at("Press KEY_POWER") < at("Release KEY_POWER")); }

    @Test public void screen() throws Exception {
        Main.auto = false; Main a = Robolectric.buildActivity(Main.class).setup().get(); assertEquals(View.GONE, a.fix.getVisibility());
        tv.info(); a.set(tv); assertEquals(View.VISIBLE, a.fix.getVisibility()); a.fix.performClick();
        for (int i = 0; i < 100 && !a.state.getText().toString().startsWith("Fertig"); i++) { Thread.sleep(50); org.robolectric.shadows.ShadowLooper.idleMainLooper(); }
        Thread.sleep(100); org.robolectric.shadows.ShadowLooper.idleMainLooper(); assertTrue(a.state.getText().toString(), a.state.getText().toString().startsWith("Fertig")); assertTrue(a.fix.isEnabled());
        View v = a.getWindow().getDecorView(); Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888); v.draw(new Canvas(b)); try (FileOutputStream o = new FileOutputStream("build/bild.png")) { b.compress(Bitmap.CompressFormat.PNG, 90, o); }
    }
}
