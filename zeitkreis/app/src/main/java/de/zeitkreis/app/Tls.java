package de.zeitkreis.app;

import android.content.Context;
import android.os.Build;
import java.io.InputStream;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.util.*;
import javax.net.ssl.*;

/** Android bis 7.0 kennt das Stammzertifikat von Let's Encrypt nicht. Es wird zusätzlich zu denen des Systems anerkannt. */
final class Tls {
    private static SSLSocketFactory f;
    static void init(Context c) { if (Build.VERSION.SDK_INT < 25) try { f = build(c); HttpsURLConnection.setDefaultSSLSocketFactory(f); } catch (Exception e) { android.util.Log.w("Zeitkreis", "TLS", e); } }
    /** null = die Einstellung des Systems benutzen. */
    static SSLSocketFactory factory() { return f; }

    static SSLSocketFactory build(Context c) throws Exception {
        KeyStore sys = KeyStore.getInstance("AndroidCAStore"), all = KeyStore.getInstance(KeyStore.getDefaultType());
        sys.load(null, null); all.load(null, null);
        for (String a : Collections.list(sys.aliases())) if (a.startsWith("system:")) all.setCertificateEntry(a, sys.getCertificate(a));
        try (InputStream i = c.getResources().openRawResource(R.raw.isrg_x1)) { all.setCertificateEntry("isrg", CertificateFactory.getInstance("X.509").generateCertificate(i)); }
        TrustManagerFactory t = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        t.init(all);
        SSLContext s = SSLContext.getInstance("TLS");
        s.init(null, t.getTrustManagers(), null);
        return s.getSocketFactory();
    }
}
