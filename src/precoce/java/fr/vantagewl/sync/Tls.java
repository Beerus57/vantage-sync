package fr.vantagewl.sync;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import java.io.InputStream;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Le Java 8 fourni par le lanceur officiel pour Minecraft 1.16 et avant (8u51) ignore les autorités de Let's Encrypt
 * (serveur des packs) et de Starfield (Modrinth, CurseForge). Leurs certificats racines publics sont embarqués
 * (vantagesync/racines.pem) et ajoutés à ceux de Java, jamais à leur place : la vérification reste entière.
 */
final class Tls {
    private static volatile SSLSocketFactory usine;

    static SSLSocketFactory usine() {
        if (usine == null) synchronized (Tls.class) {
            if (usine == null) usine = creer();
        }
        return usine;
    }

    private static SSLSocketFactory creer() {
        try {
            X509TrustManager java = gestionnaire(null);
            X509TrustManager embarque = gestionnaire(racines());
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, new TrustManager[] { new Double(java, embarque) }, null);
            return ctx.getSocketFactory();
        } catch (Exception e) {
            Journal.warn("racines embarquées inutilisables, celles de Java seules", e);
            return (SSLSocketFactory) SSLSocketFactory.getDefault();
        }
    }

    private static KeyStore racines() throws Exception {
        KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
        ks.load(null, null);
        try (InputStream in = Tls.class.getResourceAsStream("/vantagesync/racines.pem")) {
            if (in == null) return ks;
            Collection<? extends java.security.cert.Certificate> certs = CertificateFactory.getInstance("X.509").generateCertificates(in);
            int n = 0;
            for (java.security.cert.Certificate c : certs) ks.setCertificateEntry("vs" + n++, c);
        }
        return ks;
    }

    private static X509TrustManager gestionnaire(KeyStore ks) throws Exception {
        TrustManagerFactory f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        f.init(ks);
        for (TrustManager t : f.getTrustManagers()) if (t instanceof X509TrustManager) return (X509TrustManager) t;
        throw new IllegalStateException("pas de gestionnaire X.509");
    }

    /** Accepte une chaîne reconnue par Java, sinon par les racines embarquées. */
    private static final class Double implements X509TrustManager {
        private final X509TrustManager a, b;
        Double(X509TrustManager a, X509TrustManager b) { this.a = a; this.b = b; }

        public void checkClientTrusted(X509Certificate[] c, String t) throws CertificateException { a.checkClientTrusted(c, t); }

        public void checkServerTrusted(X509Certificate[] c, String t) throws CertificateException {
            try { a.checkServerTrusted(c, t); }
            catch (CertificateException e) {
                try { b.checkServerTrusted(c, t); } catch (CertificateException x) { e.addSuppressed(x); throw e; }
            }
        }

        public X509Certificate[] getAcceptedIssuers() {
            List<X509Certificate> l = new ArrayList<X509Certificate>();
            for (X509Certificate c : a.getAcceptedIssuers()) l.add(c);
            for (X509Certificate c : b.getAcceptedIssuers()) l.add(c);
            return l.toArray(new X509Certificate[0]);
        }
    }

    private Tls() { }
}
