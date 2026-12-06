package dev.aurapointer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

final class PairingAccess {
    private PairingAccess() {}

    // Pairing and forgetting change both the credentials and the saved connection.
    static synchronized boolean pairPuck(Context context, int port, String code, int connectionPort,
                                         boolean offerWristTile) throws Exception {
        try (PuckConnection connection = new PuckConnection()) {
            if (!connection.pair(port, code)) return false;
            SharedPreferences prefs = context.getSharedPreferences("local_pairing", 0);
            SharedPreferences.Editor edit = prefs.edit().putBoolean("paired", true);
            if (connectionPort > 0) edit.putInt("port", connectionPort);
            if (offerWristTile && !prefs.getBoolean("paired", false) && android.os.Build.VERSION.SDK_INT >= 33)
                edit.putBoolean(WristPointerTile.OFFER_AFTER_PAIRING, true);
            edit.apply();
            PointerService.puckNeedsConnection=false;
            return true;
        }
    }

    static synchronized boolean pairPhone(Context context, RemoteTarget target, int port, String code) throws Exception {
        RemoteTarget previous = RemoteTarget.saved(context);
        boolean saved = false;
        try (PuckConnection connection = new PuckConnection(target)) {
            if (!connection.pair(port, code) || PointerService.session.started()) return false;
            target.select(context);
            saved = true;
            return true;
        } finally {
            // A replacement is committed only once the receiver accepted the fresh key.
            RemoteTarget unused = saved ? previous : target;
            boolean sameKey = previous != null && previous.keyAlias.equals(target.keyAlias);
            if (!sameKey && unused != null && !RemoteTarget.LEGACY_PHONE_KEY.equals(unused.keyAlias)) {
                try { PuckConnection.deleteIdentity(unused.keyAlias); }
                catch (Exception error) { android.util.Log.w("AuraPair", "Couldn’t retire unused phone key"); }
            }
        }
    }

    static synchronized void forget(Context context, RemoteTarget target) throws Exception {
        if (target == null) {
            PuckConnection.deleteIdentity(PuckConnection.ALIAS);
            context.getSharedPreferences("local_pairing", 0).edit().remove("paired").remove("port")
                    .remove(WristPointerTile.OFFER_AFTER_PAIRING).apply();
        } else {
            RemoteTarget saved = RemoteTarget.saved(context);
            if (saved == null || !saved.address.equals(target.address) || !saved.keyAlias.equals(target.keyAlias))
                throw new IllegalStateException("Saved Aura changed");
            // Prior versions shared one key across receivers. Android's per-device Forget
            // removes that trust on this Aura. Fresh pairings always use a receiver-specific key.
            if (!RemoteTarget.LEGACY_PHONE_KEY.equals(target.keyAlias)) PuckConnection.deleteIdentity(target.keyAlias);
            RemoteTarget.forget(context);
        }
    }

    static Button addUnpair(Activity activity, LinearLayout parent, RemoteTarget target) {
        Button button = new Button(activity, null, android.R.attr.borderlessButtonStyle);
        button.setAllCaps(false);
        String label = target == null ? "Unpair this puck" : "Unpair this Aura";
        button.setText(label);
        parent.addView(button, -2, -2);
        button.setOnClickListener(v -> new AlertDialog.Builder(activity)
                .setTitle(target == null ? "Unpair this puck?" : "Unpair Aura at " + target.address + "?")
                .setMessage((target == null ? "This removes cursor access for both the browser trackpad and puck wrist tracking." : "This stops tracking from this phone.") + " You’ll need a new Android pairing code to use it again. "
                        + "To remove the Android entry as well, open Wireless debugging on the puck, select this controller under Paired devices, and tap Forget.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Unpair", (dialog, which) -> unpair(activity, button, target)).show());
        return button;
    }

    private static void unpair(Activity activity, Button button, RemoteTarget target) {
        Context app = activity.getApplicationContext();
        button.setEnabled(false);
        new Thread(() -> {
            try {
                forget(app, target);
            } catch (Exception error) {
                activity.runOnUiThread(() -> {
                    if (activity.isDestroyed() || activity.isFinishing()) return;
                    button.setEnabled(true);
                    Toast.makeText(activity, "Couldn’t unpair. Reopen Connections and try again.", Toast.LENGTH_LONG).show();
                });
                return;
            }
            activity.runOnUiThread(() -> {
                app.stopService(new Intent(app, PointerService.class));
                if (target != null) PhoneStandby.update(app);
                PointerService.clearStoppedMessage();
                app.sendBroadcast(new Intent(PointerService.CHANGED).setPackage(app.getPackageName()));
                Toast.makeText(app, target == null ? "Puck unpaired" : "Aura unpaired", Toast.LENGTH_SHORT).show();
                if (!activity.isDestroyed() && !activity.isFinishing()) activity.finish();
            });
        }, "Forget Aura pairing").start();
    }
}
