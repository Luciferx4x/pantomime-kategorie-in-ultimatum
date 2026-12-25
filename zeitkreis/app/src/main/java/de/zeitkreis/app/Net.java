package de.zeitkreis.app;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.zip.GZIPInputStream;

final class Net {
    static final ExecutorService bg = Executors.newFixedThreadPool(3);
    static String enc(String s) { try { return URLEncoder.encode(s, "UTF-8"); } catch (UnsupportedEncodingException e) { throw new IllegalStateException(e); } }

    static HttpURLConnection open(String url) throws IOException {
        for (int hop = 0; ; hop++) {
            URL u = new URL(url);
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(12000); c.setReadTimeout(20000); c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "Zeitkreis-Android/" + BuildConfig.VERSION_NAME);
            int s = c.getResponseCode();
            if (s >= 301 && s <= 308 && s != 304 && c.getHeaderField("Location") != null && hop < 6) {
                String n = new URL(u, c.getHeaderField("Location")).toString();
                c.disconnect();
                if (url.startsWith("https:") && !n.startsWith("https:")) throw new IOException("Unsichere Weiterleitung");
                url = n; continue;
            }
            if (s != 200) { c.disconnect(); throw new IOException("Server antwortet mit Fehler " + s); }
            return c;
        }
    }
    static String get(String url) throws IOException {
        HttpURLConnection c = open(url);
        try (InputStream i = c.getInputStream()) { return new String(all(i, 20 << 20), StandardCharsets.UTF_8); } finally { c.disconnect(); }
    }
    static String post(String url, String json) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(12000); c.setReadTimeout(20000); c.setInstanceFollowRedirects(false); c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("User-Agent", "Zeitkreis-Android/" + BuildConfig.VERSION_NAME);
            try (OutputStream o = c.getOutputStream()) { o.write(json.getBytes(StandardCharsets.UTF_8)); }
            if (c.getResponseCode() != 200) throw new IOException("Server antwortet mit Fehler " + c.getResponseCode());
            try (InputStream i = c.getInputStream()) { return new String(all(i, 20 << 20), StandardCharsets.UTF_8); }
        } finally { c.disconnect(); }
    }
    static byte[] all(InputStream i, int max) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        for (int n; (n = i.read(b)) > 0; ) { o.write(b, 0, n); if (o.size() > max) throw new IOException("Datei zu groß"); }
        return o.toByteArray();
    }
}
