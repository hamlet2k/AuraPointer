package dev.aurapointer;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.input.InputManager;
import android.os.Build;
import android.os.ParcelUuid;
import android.view.InputDevice;
import java.util.Set;

/** Identifies a registered mouse belonging to a paired phone, including older controllers. */
final class BluetoothPhoneInput {
    final BluetoothAdapter adapter;
    boolean permitted, connected;

    BluetoothPhoneInput(Context context) {
        BluetoothManager manager = context.getSystemService(BluetoothManager.class);
        adapter = manager == null ? null : manager.getAdapter();
    }
    void refresh(Context context, InputManager inputs) {
        connected = false;
        permitted = Build.VERSION.SDK_INT < 31 || context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED;
        if (adapter == null) return;
        try {
            Set<BluetoothDevice> bonded = permitted ? adapter.getBondedDevices() : java.util.Collections.emptySet();
            String approved = AuraPhoneControls.prefs(context).getString(AuraPhoneControls.ADDRESS, "");
            for (int id : inputs.getInputDeviceIds()) {
                InputDevice input = inputs.getInputDevice(id);
                if (input == null || input.isVirtual() || !input.isExternal() || !input.supportsSource(InputDevice.SOURCE_MOUSE)) continue;
                for (BluetoothDevice device : bonded) {
                    if (matchesName(input.getName(), device.getName()) &&
                            (approved.equals(device.getAddress()) || isPhone(device))) {
                        connected = true;
                        return;
                    }
                }
            }
        } catch (SecurityException revoked) { permitted = false; connected = false; }
    }
    static boolean matchesName(String input, String name) {
        if (name == null || name.isEmpty()) return false;
        return input.equalsIgnoreCase(name) || input.equalsIgnoreCase(name + " Keyboard")
                || input.equalsIgnoreCase(name + " Mouse") || input.equalsIgnoreCase(name + " Touchpad");
    }
    private static boolean isPhone(BluetoothDevice device) {
        BluetoothClass type = device.getBluetoothClass();
        if (type != null && type.getMajorDeviceClass() == BluetoothClass.Device.Major.PHONE) return true;
        // Some phones change their device class to a peripheral while serving HID.
        ParcelUuid[] services = device.getUuids();
        if (services != null) for (ParcelUuid service : services) {
            String uuid = service.toString();
            if (uuid.equals("0000111f-0000-1000-8000-00805f9b34fb") // Hands-Free Audio Gateway
                    || uuid.equals("0000112f-0000-1000-8000-00805f9b34fb")) return true; // Phone Book Server
        }
        return false;
    }
}
