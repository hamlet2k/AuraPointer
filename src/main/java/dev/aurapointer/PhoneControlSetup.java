package dev.aurapointer;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.os.Build;
import android.provider.Settings;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class PhoneControlSetup {
    static final int PERMISSION = 87;

    static boolean downloadedServicesHidden(Context context) {
        PackageManager packages = context.getPackageManager();
        ResolveInfo settings = packages.resolveActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                PackageManager.MATCH_SYSTEM_ONLY | PackageManager.MATCH_DEFAULT_ONLY);
        if (settings == null || settings.activityInfo == null) return false;
        String settingsPackage = settings.activityInfo.packageName;
        try {
            // Read the same overlaid preference used by XR Settings to show its downloaded services list.
            Resources res = packages.getResourcesForApplication(settingsPackage);
            int option = res.getIdentifier("config_show_downloaded_accessibility_services", "bool", settingsPackage);
            return option != 0 && !res.getBoolean(option);
        } catch (PackageManager.NameNotFoundException | Resources.NotFoundException unavailable) {
            return false;
        }
    }

    static void open(Activity activity) {
        String approved = AuraPhoneControls.prefs(activity).getString(AuraPhoneControls.ADDRESS, "");
        if (!AuraPhoneControls.enabled() && downloadedServicesHidden(activity)) {
            AlertDialog.Builder info = new AlertDialog.Builder(activity).setTitle("Bluetooth phone")
                    .setMessage("Start the Bluetooth trackpad on your phone to point, click and scroll.\n\nThis Aura’s software hides downloaded accessibility services. Tidy up and the other actions that need phone controls are unavailable through Settings on this version.")
                    .setNeutralButton("Bluetooth settings", (d, w) -> activity.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)))
                    .setPositiveButton("Done", null);
            if (!approved.isEmpty()) info.setNegativeButton("Remove approval", (d, w) -> removeApproval(activity));
            info.show();
            return;
        }
        if (Build.VERSION.SDK_INT >= 31 && activity.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, PERMISSION);
            return;
        }
        BluetoothManager manager = activity.getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null) return;
        List<BluetoothDevice> devices = new ArrayList<>(adapter.getBondedDevices());
        devices.sort(Comparator.comparing(d -> d.getName() == null ? d.getAddress() : d.getName()));
        String[] labels = new String[devices.size()];
        int selected = -1;
        for (int i = 0; i < labels.length; i++) {
            BluetoothDevice d = devices.get(i);
            labels[i] = (d.getName() == null ? "Bluetooth device" : d.getName()) + " · " + d.getAddress();
            if (d.getAddress().equals(approved)) selected = i;
        }
        AlertDialog.Builder dialog = new AlertDialog.Builder(activity).setTitle("Bluetooth phone")
                .setNegativeButton("Close", null).setNeutralButton("Pair new phone", (d, w) ->
                        activity.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
        if (labels.length == 0) dialog.setMessage("Pair your phone in Android’s Bluetooth settings, then select it here.");
        else dialog.setSingleChoiceItems(labels, selected, (d, which) -> {
            d.dismiss();
            String address = devices.get(which).getAddress();
            new AlertDialog.Builder(activity).setTitle(R.string.phone_controls_title)
                    .setMessage(R.string.phone_controls_disclosure)
                    .setPositiveButton(AuraPhoneControls.enabled() ? "Use this phone" : "Open Accessibility settings", (confirm, w) -> {
                        AuraPhoneControls.prefs(activity).edit().putString(AuraPhoneControls.ADDRESS, address).apply();
                        AuraPhoneControls.refreshListener();
                        if (!AuraPhoneControls.enabled()) activity.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    }).setNegativeButton("Cancel", null).show();
        });
        if (!approved.isEmpty()) dialog.setPositiveButton("Remove approval", (d, w) -> removeApproval(activity));
        dialog.show();
    }

    private static void removeApproval(Activity activity) {
        AuraPhoneControls.stopTracking();
        AuraPhoneControls.prefs(activity).edit().remove(AuraPhoneControls.ADDRESS).apply();
        AuraPhoneControls.refreshListener();
    }
}
