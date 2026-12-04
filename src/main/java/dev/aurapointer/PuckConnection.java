package dev.aurapointer;

import android.os.Build;
import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.math.BigInteger;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import javax.security.auth.x500.X500Principal;

import io.github.muntashirakon.adb.AbsAdbConnectionManager;
import io.github.muntashirakon.adb.AdbPairingRequiredException;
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
    static final String LOCK_PATH = "/data/local/tmp/aura-pointer-controller.lock";
    static final String RELEASE = "release";
    static final class ControllerBusy extends java.io.IOException {
        final boolean sameController;
        ControllerBusy(boolean sameController) { this.sameController = sameController; }
    }
    private final AbsAdbConnectionManager manager;
    private final String host;
    private final String owner;

    PuckConnection() throws Exception {
        this(LOOPBACK);
    }

    PuckConnection(String host) throws Exception {
        this.host = host;
        boolean local = LOOPBACK.equals(host);
        KeyStore.PrivateKeyEntry identity = identity(local ? ALIAS : "aura-pointer-phone-tls");
        owner = new BigInteger(1, MessageDigest.getInstance("SHA-256")
                .digest(identity.getCertificate().getEncoded())).toString(16);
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

    String controllerAction(boolean leaving, java.util.UUID phoneId, java.util.UUID sessionId) throws Exception {
        String call = "exec:content call --uri content://" + ControllerProvider.AUTHORITY
                + " --method " + (leaving ? "leave" : "poll") + " --arg " + phoneId + "_" + sessionId;
        try (AdbStream stream = manager.openStream(call)) {
            byte[] buffer = new byte[160];
            ByteArrayOutputStream reply = new ByteArrayOutputStream();
            while (reply.size() < 512) {
                int count = stream.read(buffer, 0, buffer.length);
                if (count <= 0) break;
                reply.write(buffer, 0, count);
                String line = reply.toString(StandardCharsets.UTF_8.name());
                if (line.contains("\n")) {
                    if (leaving) return "leave";
                    for (String action : new String[]{"wait", "start", "stop", "busy"}) {
                        if (line.trim().equals("Result: Bundle[{action=" + action + "}]")) return action;
                    }
                    break;
                }
            }
            throw new IOException("Controller selector unavailable");
        }
    }

    static String mouseCommand(String owner) {
        if (!owner.matches("[0-9a-f]{1,64}")) throw new IllegalArgumentException("Invalid controller fingerprint");
        String occupied = "if [ \"$(cat \"$lock\")\" = " + owner + " ]; then printf W; else printf B; fi; exit";
        // A lost Wi-Fi route can leave an ADB exec shell alive on the receiver. Empty
        // lines renew the session. Explicit release, EOF or silence closes the HID pipe.
        String hid = "while IFS= read -r -t 20 line; do "
                + "[ \"$line\" != " + RELEASE + " ] || break; "
                + "[ -z \"$line\" ] || printf '%s\\n' \"$line\" || break; done | hid -";
        return "umask 077; lock=" + LOCK_PATH + "; (flock -n 9 || { " + occupied + "; }; "
                + "if (dumpsys -t 2 input | grep -E '^  Device [0-9]+: (Aura Pointer Wrist Mouse|Aura Pointer Phone Mouse)$') "
                + ">/dev/null 2>&1; then printf B; exit; fi; printf %s " + owner
                + " > \"$lock\" || exit; printf R; " + hid + ") 9>>\"$lock\"";
    }

    void connect(int port) throws java.io.IOException, InterruptedException, AdbPairingRequiredException {
        if (!manager.connect(host, port)) throw new java.io.IOException("Wireless debugging did not connect");
    }

    AdbStream openMouse() throws Exception {
        AdbStream stream = manager.openStream("exec:" + mouseCommand(owner));
        byte[] status = new byte[1];
        if (stream.read(status, 0, 1) == 1 && status[0] == 'R') return stream;
        stream.close();
        if (status[0] == 'B' || status[0] == 'W') throw new ControllerBusy(status[0] == 'W');
        throw new java.io.IOException("Could not acquire the pointer on the Aura");
    }

    boolean remoteMouseRegistered() throws Exception {
        // Query the target's current input devices. The phone's InputManager only sees its own devices.
        try (AdbStream probe = manager.openStream("exec:" + PHONE_MOUSE_PROBE)) {
            byte[] answer = new byte[1];
            return probe.read(answer, 0, 1) == 1 && answer[0] == '1';
        }
    }

    private String readCommand(String command) throws Exception {
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        Runnable timeout = Thread.currentThread()::interrupt;
        main.postDelayed(timeout, 8000);
        try (AdbStream stream = manager.openStream("exec:" + command + "; printf '\\nEND\\n'")) {
            ByteArrayOutputStream result = new ByteArrayOutputStream();
            byte[] bytes = new byte[128];
            int count;
            while ((count = stream.read(bytes, 0, bytes.length)) > 0) {
                result.write(bytes, 0, count);
                if (result.size() > 512) throw new IOException("Unexpected Aura response");
                String text = result.toString(StandardCharsets.UTF_8.name());
                if (text.endsWith("\nEND\n")) return text.substring(0, text.length() - 5).trim();
            }
            throw new IOException("Incomplete Aura response");
        } finally {
            main.removeCallbacks(timeout);
        }
    }

    void navigate(AuraNavigation action) throws Exception {
        if (LOOPBACK.equals(host) || !"ok".equals(readCommand(action.command + " && printf ok")))
            throw new IOException("Aura navigation unavailable");
    }

    enum Speed {
        PUCK_THUMB("puck_pointer_speed_level"), PUCK_SCROLL("puck_scroll_speed_level"), MOUSE_SCROLL("mouse_scrolling_speed");
        final String key;
        Speed(String key) { this.key = key; }
    }

    int speed(Speed setting) throws Exception {
        String raw = readCommand("settings --user current get system " + setting.key);
        if ("null".equals(raw)) {
            if (setting == Speed.MOUSE_SCROLL) return 0;
            raw = readCommand("cmd overlay lookup com.android.settings com.android.settings:integer/def_" + setting.key);
        }
        int value = Integer.parseInt(raw);
        if (value < -7 || value > 7) throw new IOException("Unsupported speed range");
        return value;
    }

    void setSpeed(Speed setting, int value) throws Exception {
        if (value < -7 || value > 7) throw new IllegalArgumentException("Invalid speed");
        String response = readCommand("settings --user current put system " + setting.key + " " + value);
        if (!response.isEmpty() || speed(setting) != value) throw new IOException("Could not save speed");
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
