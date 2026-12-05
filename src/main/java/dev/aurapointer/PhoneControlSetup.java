package dev.aurapointer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.provider.Settings;

final class PhoneControlSetup {
    static void open(Activity activity) {
        Intent bluetooth = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
        String previous = AuraPhoneControls.prefs(activity).getString(AuraPhoneControls.ADDRESS, "");
        if (previous.isEmpty()) {
            activity.startActivity(bluetooth);
            return;
        }
        // Existing installations can revoke their previous companion approval.
        new AlertDialog.Builder(activity).setTitle("Bluetooth phone")
                .setPositiveButton("Bluetooth settings", (d, w) -> activity.startActivity(bluetooth))
                .setNeutralButton("Remove previous approval", (d, w) -> {
                    AuraPhoneControls.stopTracking();
                    AuraPhoneControls.prefs(activity).edit().remove(AuraPhoneControls.ADDRESS).apply();
                    AuraPhoneControls.refreshListener();
                }).setNegativeButton("Close", null).show();
    }
}
