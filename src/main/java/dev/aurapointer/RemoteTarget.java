package dev.aurapointer;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.InetAddresses;

import java.net.InetAddress;

/** A phone's optional destination. Local pairing remains in its original preferences. */
final class RemoteTarget {
    final String address;
    final int port;

    RemoteTarget(String address, int port) {
        this.address = address;
        this.port = port;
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
        return address.isEmpty() || port < 1 || port > 65535 ? null : new RemoteTarget(address, port);
    }

    static RemoteTarget active(Context context) {
        return preferences(context).getBoolean("enabled", false) ? saved(context) : null;
    }

    static boolean ready(Context context) {
        return active(context) != null || context.getSharedPreferences("local_pairing", Context.MODE_PRIVATE)
                .getBoolean("paired", false);
    }

    static boolean isXr(Context context) {
        return context.getPackageManager().hasSystemFeature("android.software.xr.api.spatial");
    }

    static boolean needsPhoneSetup(Context context) {
        return !isXr(context) && !ready(context);
    }

    void select(Context context) {
        preferences(context).edit().putString("address", address).putInt("port", port)
                .putBoolean("enabled", true).apply();
    }

    RemoteTarget rememberPort(Context context, int currentPort) {
        RemoteTarget updated = new RemoteTarget(address, currentPort);
        RemoteTarget selected = active(context);
        if (selected != null && address.equals(selected.address) && selected.port == port) {
            preferences(context).edit().putInt("port", currentPort).apply();
        }
        return updated;
    }

    static void useLocal(Context context) {
        preferences(context).edit().putBoolean("enabled", false).apply();
    }
}
