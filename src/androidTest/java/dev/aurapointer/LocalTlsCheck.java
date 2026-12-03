package dev.aurapointer;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;
import java.net.InetAddress;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.KeyManager;
import javax.net.ssl.X509ExtendedKeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/** Checks the pairing client's TLS identity against a loopback-only test peer. */
final class LocalTlsCheck {
    static void run(Instrumentation test) {
        Bundle result = new Bundle();
        try (PuckConnection client = new PuckConnection()) {
            KeyStore keys = KeyStore.getInstance("AndroidKeyStore");
            keys.load(null);
            Certificate expected = keys.getCertificate(PuckConnection.ALIAS);
            KeyStore.PrivateKeyEntry entry = (KeyStore.PrivateKeyEntry) keys.getEntry(PuckConnection.ALIAS, null);
            X509ExtendedKeyManager cert = new X509ExtendedKeyManager() {
                public String chooseServerAlias(String type, java.security.Principal[] issuers, java.net.Socket socket) {
                    return "RSA".equals(type) ? "test" : null;
                }
                public String[] getServerAliases(String type, java.security.Principal[] issuers) { return new String[]{"test"}; }
                public String[] getClientAliases(String type, java.security.Principal[] issuers) { return null; }
                public String chooseClientAlias(String[] types, java.security.Principal[] issuers, java.net.Socket socket) { return null; }
                public X509Certificate[] getCertificateChain(String alias) { return new X509Certificate[]{(X509Certificate) expected}; }
                public java.security.PrivateKey getPrivateKey(String alias) { return entry.getPrivateKey(); }
            };
            X509TrustManager trust = new X509TrustManager() {
                public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                public void checkServerTrusted(X509Certificate[] chain, String auth) throws CertificateException {
                    throw new CertificateException();
                }
                public void checkClientTrusted(X509Certificate[] chain, String auth) throws CertificateException {
                    if (chain.length == 0 || !expected.equals(chain[0])) throw new CertificateException();
                }
            };
            SSLContext tls = SSLContext.getInstance("TLSv1.3");
            tls.init(new KeyManager[]{cert}, new TrustManager[]{trust}, null);
            try (SSLServerSocket server = (SSLServerSocket) tls.getServerSocketFactory()
                    .createServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
                server.setNeedClientAuth(true);
                server.setSoTimeout(6000);
                FutureTask<Boolean> handshake = new FutureTask<>(() -> {
                    try (SSLSocket accepted = (SSLSocket) server.accept()) {
                        accepted.setSoTimeout(6000);
                        accepted.startHandshake();
                        return accepted.getInputStream().read() >= 0;
                    }
                });
                new Thread(handshake, "Pairing TLS test peer").start();
                try { client.pair(server.getLocalPort(), "123456"); }
                catch (Exception expectedEndOfTestPeer) {
                    result.putString("client_end", expectedEndOfTestPeer.getClass().getSimpleName());
                }
                result.putBoolean("authenticated_pairing_frame", handshake.get(8, TimeUnit.SECONDS));
            }
        } catch (Exception e) { result.putString("reason", e.toString()); }
        test.finish(result.getBoolean("authenticated_pairing_frame") ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }
}
