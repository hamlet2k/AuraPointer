package dev.aurapointer;

import android.os.Build;

final class AuraHardware {
    static boolean isPuck() {
        return matches(Build.MANUFACTURER, Build.DEVICE);
    }

    static boolean matches(String manufacturer, String device) {
        return "XREAL".equalsIgnoreCase(manufacturer) && "axrpuck".equalsIgnoreCase(device);
    }
}
