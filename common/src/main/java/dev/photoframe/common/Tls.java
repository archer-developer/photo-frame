package dev.photoframe.common;

import android.content.Context;

import org.conscrypt.Conscrypt;

import java.io.InputStream;
import java.security.KeyStore;
import java.security.Provider;
import java.security.cert.CertificateFactory;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;

/**
 * Android 5.1 has neither TLS 1.3 nor the ISRG (Let's Encrypt) roots.
 * Conscrypt brings a modern TLS stack; the roots are bundled as trust anchors.
 * Certificate and host name verification stay fully enabled.
 */
public final class Tls {
    private static SSLSocketFactory cached;

    private Tls() {}

    public static synchronized SSLSocketFactory factory(Context c) throws Exception {
        if (cached != null) return cached;
        Provider conscrypt = Conscrypt.newProvider();

        KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
        ks.load(null, null);
        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        int[] roots = {R.raw.isrg_root_x1, R.raw.isrg_root_x2};
        for (int i = 0; i < roots.length; i++) {
            try (InputStream in = c.getResources().openRawResource(roots[i])) {
                ks.setCertificateEntry("isrg" + i, cf.generateCertificate(in));
            }
        }
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(ks);

        SSLContext ctx = SSLContext.getInstance("TLS", conscrypt);
        ctx.init(null, tmf.getTrustManagers(), null);
        cached = ctx.getSocketFactory();
        return cached;
    }
}
