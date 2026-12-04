package dev.aurapointer;

import android.app.Activity;
import android.content.Intent;
import android.widget.Toast;

/** Android XR requires a foreground user action to start the motion service. */
public final class TileStartActivity extends Activity {
    @Override protected void onResume() {
        super.onResume();
        try {
            if (!PointerService.session.started() && RemoteTarget.ready(this)
                    && (!AuraHardware.isPuck() || !PointerService.hasLegacyMouse(this))) {
                Intent start = new Intent(this, PointerService.class);
                if (RemoteTarget.active(this) != null) start.setAction(PointerService.START_FROM_PHONE);
                startForegroundService(start);
                if (RemoteTarget.active(this) != null) {
                    startActivity(new Intent(this, SettingsActivity.class).setAction(SettingsActivity.OPEN_TRACKPAD)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                }
            }
        } catch (IllegalStateException restricted) {
            Toast.makeText(this, "Android could not start wrist control. Open Aura Pointer to start it.", Toast.LENGTH_LONG).show();
        } finally {
            finish();
        }
    }
}
