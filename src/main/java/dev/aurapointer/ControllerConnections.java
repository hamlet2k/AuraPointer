package dev.aurapointer;

import android.content.Context;
import android.content.SharedPreferences;
import dev.aurapointer.ControllerSelector.Source;

/** Saved connection entries are independent of Android device bonds and shared cursor access. */
final class ControllerConnections {
    private static SharedPreferences entries(Context context) {
        return context.getSharedPreferences("controller_connections", Context.MODE_PRIVATE);
    }

    static boolean removed(Context context, Source source) {
        SharedPreferences entries = entries(context);
        return entries.contains(source.name()) && !entries.getBoolean(source.name(), false);
    }

    static synchronized boolean has(Context context, Source source) {
        SharedPreferences entries = entries(context);
        boolean puck = AuraHardware.isPuck();
        if (!puck && source == Source.PUCK) return false;
        if (!puck && source == Source.BROWSER)
            return context.getSharedPreferences("browser_link", Context.MODE_PRIVATE).contains("url") && !removed(context, source);
        if (!puck && source == Source.NETWORK) return RemoteTarget.saved(context) != null;
        if (entries.contains(source.name())) return entries.getBoolean(source.name(), false);
        switch (source) {
            case PUCK: return puck;
            case NETWORK: return ControllerProvider.known(context);
            case BLUETOOTH:
                boolean savedPhone = puck ? AuraPhoneControls.prefs(context).contains(AuraPhoneControls.ADDRESS)
                        || context.getSharedPreferences("pointer_ui", 0).getString("source", "").equals("BLUETOOTH")
                        : context.getSharedPreferences("bluetooth_pointer", 0).contains("receiver");
                if (savedPhone) set(context, source, true);
                return savedPhone;
            case BROWSER:
                boolean existing = puck && (BrowserHttps.hasIdentity(context)
                        || context.getSharedPreferences("pointer_ui", 0).getString("source", "").equals("BROWSER"));
                // Snapshot the old selection before the user switches to a different controller.
                set(context, source, existing);
                return existing;
            default: throw new AssertionError(source);
        }
    }

    static synchronized void set(Context context, Source source, boolean saved) {
        entries(context).edit().putBoolean(source.name(), saved).apply();
    }
}
