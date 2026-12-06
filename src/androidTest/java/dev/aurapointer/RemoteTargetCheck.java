package dev.aurapointer;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.net.InetAddresses;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.os.Bundle;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

final class RemoteTargetCheck {
    private static void checkBrowserLinks(Context context) {
        String http = "http://192.168.1.7:8765", https = "https://aura.example:8765";
        require(http.equals(BrowserLinks.origin(http + "/")), "HTTP browser address");
        for (String invalid : new String[]{"https://aura.example", "intent://open:8765",
                http + "/other", https + "?code=123", "https://a@aura.example:8765"})
            require(BrowserLinks.origin(invalid) == null, "invalid browser origin " + invalid);
        NsdServiceInfo announced = new NsdServiceInfo();
        announced.setPort(8765);
        announced.setHost(InetAddresses.parseNumericAddress("192.168.1.7"));
        announced.setAttribute("id", "89873a03-58e5-43d7-99c0-390691a4b365");
        announced.setAttribute("url", http);
        announced.setAttribute("active", "0");
        require(BrowserLinks.read(announced).stopped, "configured puck is idle");
        announced.setAttribute("url", "http://192.168.1.8:8765");
        require(BrowserLinks.read(announced) == null, "HTTP host must match discovery");
        announced.setAttribute("url", https);
        announced.setAttribute("active", "1");
        BrowserLinks.Link ready = BrowserLinks.read(announced);
        require(!ready.stopped && https.equals(ready.url), "advertised HTTPS certificate hostname");
        BrowserLinks links = new BrowserLinks(context, () -> {});
        links.save(ready);
        require(links.available() && https.equals(new BrowserLinks(context, () -> {}).selected().url), "saved browser URL");
        links.forget();
        require(!links.available(), "remove saved browser URL");
    }

    static void run(Instrumentation test) {
        Context isolated = new ContextWrapper(test.getTargetContext()) {
            @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                return super.getSharedPreferences("remote_test_" + name, mode);
            }
        };
        SharedPreferences local = isolated.getSharedPreferences("local_pairing", 0);
        SharedPreferences phone = isolated.getSharedPreferences("phone_pointer", 0);
        Bundle result = new Bundle();
        try {
            local.edit().clear().commit();
            phone.edit().clear().commit();
            isolated.getSharedPreferences("controller_connections", 0).edit().clear().commit();
            isolated.getSharedPreferences("browser_link", 0).edit().clear().commit();
            require(!ControllerConnections.has(isolated, ControllerSelector.Source.BROWSER), "browser opt-in");
            checkBrowserLinks(isolated);
            require(RemoteTarget.active(isolated) == null && !RemoteTarget.ready(isolated), "fresh install");
            require(AuraHardware.matches("XREAL", "axrpuck"), "Aura puck identifiers");
            require(!AuraHardware.matches("XREAL", "other") && !AuraHardware.matches("other", "axrpuck"),
                    "only the XREAL puck uses local controls");
            for (String invalid : new String[]{"", "my-aura", "192.168.1.3:43000", "127.0.0.1", "::", "224.0.0.1"}) {
                require(RemoteTarget.parseAddress(invalid) == null, "invalid address " + invalid);
            }
            require(RemoteTarget.parseAddress("fd12::1") != null, "IPv6 address");
            RemoteTarget remote = new RemoteTarget(RemoteTarget.parseAddress(" 192.168.1.3 "), 43210);
            local.edit().putBoolean("paired", true).putInt("port", 32145).commit();
            ControllerConnections.set(isolated, ControllerSelector.Source.BROWSER, true);
            require(ControllerConnections.has(isolated, ControllerSelector.Source.BROWSER) == AuraHardware.isPuck(), "browser host is a puck");
            ControllerConnections.set(isolated, ControllerSelector.Source.BROWSER, false);
            require(!ControllerConnections.has(isolated, ControllerSelector.Source.BROWSER) && local.getBoolean("paired", false), "browser removal preserves cursor authorization");
            require(RemoteTarget.ready(isolated) == AuraHardware.isPuck(), "local pairing applies only to puck");
            local.edit().remove("paired").commit();
            remote.select(isolated);
            phone.edit().putBoolean("enabled", false).commit();
            require(RemoteTarget.ready(isolated) != AuraHardware.isPuck(), "saved phone pairing follows hardware");
            require((RemoteTarget.active(isolated) == null) == AuraHardware.isPuck(), "legacy mode cannot override hardware");
            local.edit().putBoolean("paired", true).commit();
            NsdServiceInfo announced = new NsdServiceInfo();
            java.net.InetAddress aura = InetAddresses.parseNumericAddress(remote.address);
            java.net.InetAddress other = InetAddresses.parseNumericAddress("192.168.1.9");
            if (Build.VERSION.SDK_INT >= 34) announced.setHostAddresses(java.util.Arrays.asList(
                    InetAddresses.parseNumericAddress("fd12::1"), aura));
            else announced.setHost(aura);
            announced.setPort(43211);
            require(AuraPortDiscovery.matchingPort(other, announced) == 0, "ignore a different receiver");
            require(AuraPortDiscovery.matchingPort(aura, announced) == 43211, "match Aura among all advertised addresses");
            remote.rememberPort(isolated, 43211);
            int expectedPort = AuraHardware.isPuck() ? 43210 : 43211;
            require(RemoteTarget.saved(isolated).port == expectedPort, "only the external controller updates the remote port");
            remote.rememberPort(isolated, 43212);
            require(RemoteTarget.saved(isolated).port == expectedPort, "ignore a superseded connection");
            require(RemoteTarget.ready(isolated) && local.getInt("port", 0) == 32145, "existing pairings preserved");
            checkUnpair(isolated, remote);
            checkRegistrationProbe(true);
            checkRegistrationProbe(false);
            checkOwnership(test.getTargetContext());
            result.putString("remote-target", "Validated addresses, independent pairings, registration and exclusive mouse ownership");
        } catch (Exception error) {
            result.putString("error", error.toString());
        } finally {
            local.edit().clear().commit();
            phone.edit().clear().commit();
        }
        test.finish(result.containsKey("error") ? Activity.RESULT_CANCELED : Activity.RESULT_OK, result);
    }

    private static void checkUnpair(Context context, RemoteTarget saved) throws Exception {
        android.content.SharedPreferences phone = context.getSharedPreferences("phone_pointer", 0);
        RemoteTarget unrelated = new RemoteTarget(saved.address, saved.port);
        require(RemoteTarget.forPairing(context, saved.address, 42000).keyAlias.equals(saved.keyAlias),
                "re-pair the same Aura without adding duplicate Android entries");
        try (PuckConnection first = new PuckConnection(saved);
             PuckConnection second = new PuckConnection(unrelated)) {
            java.security.KeyStore keys = java.security.KeyStore.getInstance("AndroidKeyStore");
            keys.load(null);
            try {
                PairingAccess.forget(context, unrelated);
                throw new AssertionError("stale Unpair confirmation accepted");
            } catch (IllegalStateException expected) { }
            require(keys.containsAlias(saved.keyAlias), "original pairing survived stale confirmation");
            phone.edit().putBoolean("session_requested", true).putString("controller_id", "keep").commit();
            PairingAccess.forget(context, saved);
            require(!keys.containsAlias(saved.keyAlias) && keys.containsAlias(unrelated.keyAlias), "delete selected key only");
            require(RemoteTarget.saved(context) == null && !phone.contains("session_requested")
                    && "keep".equals(phone.getString("controller_id", "")), "forget target and stop reconnecting");
            require(context.getSharedPreferences("local_pairing", 0).getBoolean("paired", false), "preserve puck pairing");
            phone.edit().putString("address", saved.address).putInt("port", saved.port).commit();
            RemoteTarget legacy = RemoteTarget.saved(context);
            require(RemoteTarget.LEGACY_PHONE_KEY.equals(legacy.withPort(45001).keyAlias), "retain old identity on upgrade and port changes");
            require(!RemoteTarget.LEGACY_PHONE_KEY.equals(RemoteTarget.forPairing(context, saved.address, 45001).keyAlias),
                    "explicit re-pair upgrades the shared phone identity");
            PairingAccess.forget(context, legacy);
            require(RemoteTarget.saved(context) == null, "forget upgraded pairing");
        } finally {
            PuckConnection.deleteIdentity(unrelated.keyAlias);
            PuckConnection.deleteIdentity(saved.keyAlias);
        }
    }

    private static void checkOwnership(Context context) throws Exception {
        File lock = File.createTempFile("controller", ".lock", context.getCacheDir());
        // Run the production lock and status protocol with the app's test directory and simulated HID.
        ProcessBuilder client = testController(lock, "abc");
        ProcessBuilder puck = testController(lock, "def");
        Process first = client.start();
        try {
            require(first.getInputStream().read() == 'R', "first controller acquired mouse");
            Process second = puck.start();
            try {
                require(second.getInputStream().read() == 'B' && second.waitFor() == 0, "second controller excluded");
            } finally { second.destroy(); }
            Process returning = client.start();
            try {
                require(returning.getInputStream().read() == 'W' && returning.waitFor() == 0, "same phone can wait for its session");
            } finally { returning.destroy(); }
            first.getOutputStream().write((PuckConnection.RELEASE + "\n").getBytes(StandardCharsets.US_ASCII));
            first.getOutputStream().flush();
            require(first.waitFor(3, java.util.concurrent.TimeUnit.SECONDS) && first.exitValue() == 0,
                    "phone explicitly released without waiting for ADB EOF");
            Process next = puck.start();
            try {
                require(next.getInputStream().read() == 'R', "released mouse available to next controller");
                next.getOutputStream().write((PuckConnection.RELEASE + "\n").getBytes(StandardCharsets.US_ASCII));
                next.getOutputStream().flush();
                require(next.waitFor(3, java.util.concurrent.TimeUnit.SECONDS) && next.exitValue() == 0,
                        "puck explicitly released without waiting for ADB EOF");
            } finally { next.destroy(); }
            client.environment().put("DUMP", "  Device 31: " + PointerService.MOUSE);
            Process legacy = client.start();
            try {
                require(legacy.getInputStream().read() == 'B' && legacy.waitFor() == 0, "existing wrist mouse respected");
            } finally { legacy.destroy(); }
        } finally {
            first.destroy();
            lock.delete();
        }
    }

    private static ProcessBuilder testController(File lock, String fingerprint) {
        String gate = PuckConnection.mouseCommand(fingerprint).replace(PuckConnection.LOCK_PATH, "\"$1\"");
        String script = "dumpsys() { echo \"$DUMP\"; }; hid() { cat >/dev/null; }; " + gate;
        return new ProcessBuilder("sh", "-c", script, "controller", lock.getPath());
    }

    private static void checkRegistrationProbe(boolean present) throws Exception {
        String name = present ? PointerService.PHONE_MOUSE : PointerService.MOUSE;
        // The physical Aura can write diagnostics to the same exec stream before the result.
        String dump = "dumpsys() { echo 'Failed to write while dumping service input: Broken pipe' >&2; "
                + "echo '  Device 21: " + name + "'; }; ";
        Process process = new ProcessBuilder("sh", "-c", dump + PuckConnection.PHONE_MOUSE_PROBE)
                .redirectErrorStream(true).start();
        try (BufferedReader output = new BufferedReader(new InputStreamReader(
                process.getInputStream(), StandardCharsets.US_ASCII))) {
            require((present ? "1" : "0").equals(output.readLine()) && output.readLine() == null
                    && process.waitFor() == 0, "registration result with diagnostic, present=" + present);
        } finally {
            process.destroy();
        }
    }

    private static void require(boolean condition, String detail) {
        if (!condition) throw new IllegalStateException(detail);
    }
}
