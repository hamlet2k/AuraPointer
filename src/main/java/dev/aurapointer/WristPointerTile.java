package dev.aurapointer;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.hardware.input.InputManager;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public final class WristPointerTile extends TileService implements InputManager.InputDeviceListener {
    private static final String TILE_PREFS = "quick_settings";
    static final String OFFER_AFTER_PAIRING = "offer_tile_after_pairing";
    private BluetoothPhoneInput phoneInput;
    private boolean listening;
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { updateState(); }
    };

    static boolean isAdded(Context context) {
        return context.getSharedPreferences(TILE_PREFS, MODE_PRIVATE).getBoolean("added", false);
    }

    static void setAdded(Context context, boolean added) {
        if (added == isAdded(context)) return;
        context.getSharedPreferences(TILE_PREFS, MODE_PRIVATE).edit().putBoolean("added", added).apply();
        context.sendBroadcast(new Intent(PointerService.CHANGED).setPackage(context.getPackageName()));
    }

    static ComponentName component(Context context) {
        return new ComponentName(context, WristPointerTile.class);
    }

    @Override public void onTileAdded() {
        super.onTileAdded();
        setAdded(this, true);
    }

    @Override public void onTileRemoved() {
        setAdded(this, false);
        super.onTileRemoved();
    }

    @Override public void onStartListening() {
        super.onStartListening();
        if (listening) { updateState(); return; }
        listening = true;
        getSystemService(InputManager.class).registerInputDeviceListener(this, null);
        IntentFilter filter = new IntentFilter(PointerService.CHANGED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(changes, filter);
        if (AuraHardware.isPuck()) {
            phoneInput = new BluetoothPhoneInput(this);
            BluetoothTracking.observe(this, true);
        }
        inputsChanged();
    }

    @Override public void onStopListening() {
        if (listening) {
            listening = false;
            if (phoneInput != null) BluetoothTracking.observe(this, false);
            getSystemService(InputManager.class).unregisterInputDeviceListener(this);
            unregisterReceiver(changes);
        }
        super.onStopListening();
    }

    @Override public void onInputDeviceAdded(int id) { inputsChanged(); }
    @Override public void onInputDeviceChanged(int id) { inputsChanged(); }
    @Override public void onInputDeviceRemoved(int id) { inputsChanged(); }
    private void inputsChanged() {
        if (phoneInput != null) phoneInput.refresh(this, getSystemService(InputManager.class));
        updateState();
    }

    /** A live session remains stoppable while its user temporarily pauses wrist input. */
    private static final class PuckSessions {
        int count;
        String detail;
        void add(String name) { add(name, 1); }
        void add(String name, int sessions) {
            count += sessions;
            detail = count == 1 ? name : count + " pointer sessions";
        }
    }
    private PuckSessions puckSessions() {
        PuckSessions result = new PuckSessions();
        PointerService.Session session = PointerService.session;
        if (PointerService.browserMode) {
            ControllerSelector.Status status = PointerService.browserStatus();
            if (status == ControllerSelector.Status.ACTIVE) result.add("Browser trackpad active");
            else if (status == ControllerSelector.Status.HANDS) result.add("Browser · Using hands");
            else result.detail = status.label;
        } else if (session.started()) {
            if (session.phase == PointerService.Phase.CONNECTING) result.detail = "Starting wrist pointer…";
            else result.add(session.message);
        }
        if (PointerService.hasMouse(this, PointerService.PHONE_MOUSE))
            result.add("Wi-Fi · " + ControllerProvider.mouseStatus().label);
        int bt = BluetoothTracking.state();
        if (bt != 0 || AuraPhoneControls.tracking()) {
            String status = bt == BluetoothTracking.HANDS ? "Bluetooth · Using hands" :
                    bt == BluetoothTracking.PAUSED ? "Bluetooth · Wrist paused" : "Bluetooth pointer active";
            result.add(status, Math.max(1, BluetoothTracking.sessions()));
        }
        if (BluetoothTracking.olderPhoneStillRunning()) result.detail = "Stop on phone · Update phone app";
        return result;
    }

    private void updateState() {
        Tile tile = getQsTile();
        if (tile == null) return;
        PointerService.Session session = PointerService.session;
        int state = session.running() ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE;
        String detail = session.message.isEmpty() ? getString(R.string.wrist_control_off) : session.message;
        if (AuraHardware.isPuck()) {
            PuckSessions sessions = puckSessions();
            state = sessions.count > 0 ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE;
            if (sessions.detail != null) detail = sessions.detail;
            else if (phoneInput != null && phoneInput.connected) detail = "Bluetooth phone connected";
            else if (PointerService.hasLegacyMouse(this)) { state = Tile.STATE_UNAVAILABLE; detail = "Developer test running"; }
            else if (!ControllerConnections.has(this, ControllerSelector.Source.PUCK)) detail = "Open pointers";
            else if (!RemoteTarget.ready(this)) detail = "Set up puck pointer";
            else if (PairActivity.wirelessOff(this)) detail = "Wireless debugging off";
            else if (PointerService.puckNeedsConnection) detail = "Check connection";
            else detail = getString(R.string.wrist_control_off);
        } else if (!session.started()) {
            detail = phoneWifiSelected() ? "Start Wi-Fi pointer" : ControllerConnections.has(this, ControllerSelector.Source.BLUETOOTH) ? "Open Bluetooth trackpad" : "Add connection";
        }
        tile.setLabel(getString(R.string.app_name));
        tile.setState(state);
        tile.setSubtitle(detail);
        tile.updateTile();
    }

    @Override public void onClick() {
        super.onClick();
        if (isLocked()) unlockAndRun(this::toggle);
        else toggle();
    }

    private void toggle() {
        Intent service = new Intent(this, PointerService.class);
        PointerService.Session session = PointerService.session;
        if (AuraHardware.isPuck()) {
            Tile tile = getQsTile();
            if (puckSessions().count > 0 || (tile != null && tile.getState() == Tile.STATE_ACTIVE)) {
                // Fan out even if the other controllers are paused or between status reports.
                BluetoothTracking.stopSessions();
                if (AuraPhoneControls.tracking()) AuraPhoneControls.stopTracking();
                ControllerProvider.stopTracking(this);
                if (session.started() || PointerService.browserMode) stopService(service);
                updateState();
            } else if (PointerService.browserMode || session.started() || (phoneInput != null && phoneInput.connected) ||
                      !ControllerConnections.has(this, ControllerSelector.Source.PUCK) || !RemoteTarget.ready(this)
                      || PairActivity.wirelessOff(this) || PointerService.puckNeedsConnection) {
                launch(SettingsActivity.class);
            } else if (!PointerService.hasLegacyMouse(this)) launch(TileStartActivity.class);
        } else if (session.canResume()) {
            startService(service.setAction(PointerService.RESUME));
        } else if (session.started()) {
            stopService(service);
        } else {
            launch(phoneWifiSelected() ? TileStartActivity.class : ControllerConnections.has(this, ControllerSelector.Source.BLUETOOTH) ? PhonePadActivity.class : SettingsActivity.class);
        }
    }

    private boolean phoneWifiSelected() {
        return "NETWORK".equals(getSharedPreferences("pointer_ui",0).getString("source","")) && RemoteTarget.saved(this) != null;
    }

    @SuppressWarnings("deprecation")
    private void launch(Class<? extends Activity> activity) {
        Intent intent = new Intent(this, activity)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        if (activity == PhonePadActivity.class) intent.setAction(PhonePadActivity.BLUETOOTH);
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE));
        } else {
            startActivityAndCollapse(intent);
        }
    }
}
