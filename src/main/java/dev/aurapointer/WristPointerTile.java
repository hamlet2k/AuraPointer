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
        getSystemService(InputManager.class).registerInputDeviceListener(this, null);
        IntentFilter filter = new IntentFilter(PointerService.CHANGED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(changes, filter);
        updateState();
    }

    @Override public void onStopListening() {
        getSystemService(InputManager.class).unregisterInputDeviceListener(this);
        unregisterReceiver(changes);
        super.onStopListening();
    }

    @Override public void onInputDeviceAdded(int id) { updateState(); }
    @Override public void onInputDeviceChanged(int id) { updateState(); }
    @Override public void onInputDeviceRemoved(int id) { updateState(); }

    private void updateState() {
        Tile tile = getQsTile();
        if (tile == null) return;
        PointerService.Session session = PointerService.session;
        boolean active = session.started();
        boolean legacy = !active && AuraHardware.isPuck() && PointerService.hasLegacyMouse(this);
        boolean paired = RemoteTarget.ready(this);
        int state = session.running() ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE;
        String detail = session.message.isEmpty() ? getString(R.string.wrist_control_off) : session.message;
        if (PointerService.browserMode && AuraHardware.isPuck()) {
            state = Tile.STATE_INACTIVE;
            detail = "Browser trackpad active";
        } else if (!active && AuraHardware.isPuck() && PointerService.hasMouse(this, PointerService.PHONE_MOUSE)) {
            state = Tile.STATE_UNAVAILABLE;
            detail = "External phone active";
        } else if (legacy) {
            state = Tile.STATE_UNAVAILABLE;
            detail = "Developer test running";
        } else if (!active && !AuraHardware.isPuck()) {
            detail = phoneWifiSelected() ? "Start Wi-Fi pointer" : ControllerConnections.has(this, ControllerSelector.Source.BLUETOOTH) ? "Open Bluetooth trackpad" : "Add connection";
        } else if (!active && !ControllerConnections.has(this, ControllerSelector.Source.PUCK)) {
            detail = "Add Aura puck connection";
        } else if (!active && !paired) {
            detail = "Pair this puck";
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
        if (AuraHardware.isPuck() && (PointerService.browserMode || !ControllerConnections.has(this, ControllerSelector.Source.PUCK))) {
            launch(SettingsActivity.class);
        } else if (session.canResume()) {
            startService(service.setAction(PointerService.RESUME));
        } else if (session.started()) {
            stopService(service);
        } else if (AuraHardware.isPuck() && (PointerService.hasLegacyMouse(this)
                || PointerService.hasMouse(this, PointerService.PHONE_MOUSE))) {
            updateState();
        } else if (!AuraHardware.isPuck()) {
            launch(phoneWifiSelected() ? TileStartActivity.class : ControllerConnections.has(this, ControllerSelector.Source.BLUETOOTH) ? PhonePadActivity.class : SettingsActivity.class);
        } else if (!RemoteTarget.ready(this)) {
            launch(SettingsActivity.class);
        } else {
            launch(TileStartActivity.class);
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
