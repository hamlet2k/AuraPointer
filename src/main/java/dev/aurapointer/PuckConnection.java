package dev.aurapointer;

import android.os.Build;
import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import javax.security.auth.x500.X500Principal;

import io.github.muntashirakon.adb.AbsAdbConnectionManager;
import io.github.muntashirakon.adb.AdbStream;
import io.github.muntashirakon.adb.android.AdbMdns;

/** Both the standalone puck and the optional phone controller keep their keys in Android Keystore. */
final class PuckConnection implements AutoCloseable {
    private static final String LOOPBACK = "127.0.0.1";
    static final String ALIAS = "aura-pointer-local-tls";
    // ADB exec merges stderr into stdout. Drain the entire dump and keep diagnostics
    // out of the one-byte result: an early grep exit makes the Aura print "Broken pipe".
    static final String PHONE_MOUSE_PROBE = "(dumpsys -t 2 input | grep -E '^  Device [0-9]+: "
            + PointerService.PHONE_MOUSE + "$') >/dev/null 2>&1 && printf 1 || printf 0";
    private final AbsAdbConnectionManager manager;
    private final String host;

    PuckConnection() throws Exception {
        this(LOOPBACK);
    }

    PuckConnection(String host) throws Exception {
        this.host = host;
        boolean local = LOOPBACK.equals(host);
        KeyStore.PrivateKeyEntry identity = identity(local ? ALIAS : "aura-pointer-phone-tls");
        manager = new AbsAdbConnectionManager() {
            @Override protected PrivateKey getPrivateKey() { return identity.getPrivateKey(); }
            @Override protected Certificate getCertificate() { return identity.getCertificate(); }
            @Override protected String getDeviceName() { return local ? "Aura Pointer" : "Aura Pointer phone"; }
        };
        manager.setHostAddress(host);
        manager.setApi(Build.VERSION.SDK_INT);
        manager.setTimeout(6, TimeUnit.SECONDS);
        manager.setThrowOnUnauthorised(true);
    }

    private static synchronized KeyStore.PrivateKeyEntry identity(String alias) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (!store.containsAlias(alias)) {
            KeyPairGenerator keys = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore");
            keys.initialize(new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                    .setKeySize(2048)
                    .setCertificateSubject(new X500Principal("CN=Aura Pointer"))
                    .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256,
                            KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1, KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build());
            keys.generateKeyPair();
        }
        return (KeyStore.PrivateKeyEntry) store.getEntry(alias, null);
    }

    boolean pair(int port, String code) throws Exception { return manager.pair(host, port, code); }

    AdbStream openMouse(int port) throws Exception {
        if (!manager.connect(host, port)) throw new java.io.IOException("Wireless debugging did not connect");
        return manager.openStream("exec:hid -");
    }

    boolean remoteMouseRegistered() throws Exception {
        // Query the target's current input devices. The phone's InputManager only sees its own devices.
        try (AdbStream probe = manager.openStream("exec:" + PHONE_MOUSE_PROBE)) {
            byte[] answer = new byte[1];
            return probe.read(answer, 0, 1) == 1 && answer[0] == '1';
        }
    }

    static int connectionPort(Context context) throws InterruptedException {
        AtomicInteger result = new AtomicInteger();
        CountDownLatch found = new CountDownLatch(1);
        AdbMdns discovery = new AdbMdns(context, AdbMdns.SERVICE_TYPE_TLS_CONNECT, (host, port) -> {
            if (port > 0) { result.set(port); found.countDown(); }
        });
        try {
            discovery.start();
            found.await(3, TimeUnit.SECONDS);
        } finally {
            discovery.stop();
        }
        return result.get() > 0 ? result.get() : context.getSharedPreferences("local_pairing", 0).getInt("port", 0);
    }

    @Override public void close() throws java.io.IOException { manager.disconnect(); }
}
