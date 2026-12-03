package dev.aurapointer;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public final class WristPointerTile extends TileService {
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
        IntentFilter filter = new IntentFilter(PointerService.CHANGED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(changes, filter);
        updateState();
    }

    @Override public void onStopListening() {
        unregisterReceiver(changes);
        super.onStopListening();
    }

    private void updateState() {
        Tile tile = getQsTile();
        if (tile == null) return;
        PointerService.Session session = PointerService.session;
        boolean active = session.started();
        boolean legacy = !active && PointerService.hasLegacyMouse(this);
        boolean paired = getSharedPreferences("local_pairing", MODE_PRIVATE).getBoolean("paired", false);
        int state = session.running() ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE;
        String detail = session.message.isEmpty() ? getString(R.string.wrist_control_off) : session.message;
        if (legacy) {
            state = Tile.STATE_UNAVAILABLE;
            detail = "Developer test running";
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
        if (session.phase == PointerService.Phase.PAUSED) {
            startService(service.setAction(PointerService.RESUME));
        } else if (session.started()) {
            stopService(service);
        } else if (PointerService.hasLegacyMouse(this)) {
            updateState();
        } else if (!getSharedPreferences("local_pairing", MODE_PRIVATE).getBoolean("paired", false)) {
            launch(SettingsActivity.class);
        } else {
            launch(TileStartActivity.class);
        }
    }

    @SuppressWarnings("deprecation")
    private void launch(Class<? extends Activity> activity) {
        Intent intent = new Intent(this, activity)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE));
        } else {
            startActivityAndCollapse(intent);
        }
    }
}
