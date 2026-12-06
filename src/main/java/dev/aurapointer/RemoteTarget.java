package dev.aurapointer;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.InetAddresses;

import java.net.InetAddress;

/** A phone's optional destination. Local pairing remains in its original preferences. */
final class RemoteTarget {
    final String address;
    final int port;
    final String keyAlias;
    static final String LEGACY_PHONE_KEY = "aura-pointer-phone-tls";

    RemoteTarget(String address, int port) {
        this(address, port, "aura-pointer-phone-" + java.util.UUID.randomUUID());
    }

    private RemoteTarget(String address, int port, String keyAlias) {
        this.address = address;
        this.port = port;
        this.keyAlias = keyAlias;
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("phone_pointer", Context.MODE_PRIVATE);
    }

    static String parseAddress(String input) {
        String value = input.trim();
        if (!InetAddresses.isNumericAddress(value)) return null;
        InetAddress ip = InetAddresses.parseNumericAddress(value);
        if (ip.isAnyLocalAddress() || ip.isLoopbackAddress() || ip.isMulticastAddress()
                || "255.255.255.255".equals(ip.getHostAddress())) return null;
        return ip.getHostAddress();
    }

    static RemoteTarget saved(Context context) {
        SharedPreferences prefs = preferences(context);
        String address = prefs.getString("address", "");
        int port = prefs.getInt("port", 0);
        return address.isEmpty() || port < 1 || port > 65535 ? null : new RemoteTarget(address, port,
                prefs.getString("key_alias", LEGACY_PHONE_KEY));
    }

    static RemoteTarget active(Context context) {
        return AuraHardware.isPuck() ? null : saved(context);
    }

    static RemoteTarget forPairing(Context context, String address, int port) {
        RemoteTarget saved = saved(context);
        if (saved != null && address.equals(saved.address) && !LEGACY_PHONE_KEY.equals(saved.keyAlias))
            return saved.withPort(port);
        return new RemoteTarget(address, port);
    }

    static boolean ready(Context context) {
        if (AuraHardware.isPuck())
            return context.getSharedPreferences("local_pairing", Context.MODE_PRIVATE).getBoolean("paired", false);
        return saved(context) != null;
    }

    void select(Context context) {
        ControllerConnections.set(context, ControllerSelector.Source.NETWORK, true);
        preferences(context).edit().putString("address", address).putInt("port", port)
                .putString("key_alias", keyAlias).putBoolean("enabled", true).apply();
    }

    static void forget(Context context) {
        ControllerConnections.set(context, ControllerSelector.Source.NETWORK, false);
        preferences(context).edit().remove("address").remove("port").remove("key_alias").remove("enabled")
                .remove("session_requested").remove("use_hands").apply();
    }

    RemoteTarget withPort(int currentPort) { return new RemoteTarget(address, currentPort, keyAlias); }

    RemoteTarget rememberPort(Context context, int currentPort) {
        RemoteTarget updated = withPort(currentPort);
        RemoteTarget selected = active(context);
        if (selected != null && keyAlias.equals(selected.keyAlias) && address.equals(selected.address) && selected.port == port) {
            preferences(context).edit().putInt("port", currentPort).apply();
        }
        return updated;
    }

}
