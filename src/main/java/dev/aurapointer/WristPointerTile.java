package dev.aurapointer;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public final class WristPointerTile extends TileService {
    private static final String TILE_PREFS = "quick_settings";
    static final String OFFER_AFTER_PAIRING = "offer_tile_after_pairing";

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

    static void refresh(Context context) {
        requestListeningState(context, component(context));
    }

    public static final class AfterUpdate extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) refresh(context);
        }
    }

    @Override public void onTileAdded() {
        super.onTileAdded();
        setAdded(this, true);
        refresh(this);
    }

    @Override public void onTileRemoved() {
        setAdded(this, false);
        super.onTileRemoved();
    }

    @Override public void onStartListening() {
        super.onStartListening();
        updateState();
    }

    private void updateState() {
        Tile tile = getQsTile();
        if (tile == null) return;
        boolean active = PointerService.active;
        boolean legacy = !active && PointerService.hasLegacyMouse(this);
        boolean paired = getSharedPreferences("local_pairing", MODE_PRIVATE).getBoolean("paired", false);
        int state = active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE;
        String detail = active ? PointerService.status : getString(R.string.wrist_control_off);
        if (legacy) {
            state = Tile.STATE_UNAVAILABLE;
            detail = "Developer test running";
        } else if (!active && !paired) {
            detail = "Pair this puck";
        } else if (!active && !PointerService.status.isEmpty()) {
            detail = PointerService.status;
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
        if (PointerService.active) {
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
