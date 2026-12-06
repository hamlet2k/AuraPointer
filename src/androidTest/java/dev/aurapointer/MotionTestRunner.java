package dev.aurapointer;

import android.app.Activity;
import android.app.Instrumentation;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/** A bounded, developer-started motion source for the system pointer. */
public final class MotionTestRunner extends Instrumentation {

    private String check;
    private long durationMs;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        check = arguments.getString("check");
        int seconds = Integer.parseInt(arguments.getString("seconds", "120"));
        durationMs = 1000L * Math.max(1, Math.min(600, seconds));
        start();
    }

    @Override public void onStart() {
        if ("puck-screens".equals(check) || "phone-screens".equals(check)) {
            new PointerScreensCheck(this).run("puck-screens".equals(check)); return;
        }
        if ("bluetooth-pad".equals(check) || "bluetooth-zoom".equals(check)) {
            BluetoothPadCheck.run(this, "bluetooth-pad".equals(check));
            return;
        }
        if ("bluetooth-dictation".equals(check) || "bluetooth-key-release".equals(check)) {
            BluetoothDictationCheck.run(this, "bluetooth-key-release".equals(check));
            return;
        }
        if ("bluetooth-setup".equals(check)) {
            SettingsCheck.checkBluetoothSetup(this);
            return;
        }
        if ("network-setup".equals(check)) {
            SettingsCheck.checkNetworkSetup(this);
            return;
        }
        if ("browser-server".equals(check)) {
            BrowserServerCheck.run(this);
            return;
        }
        if ("tidy-shortcut".equals(check)) {
            TidyShortcutCheck.run(this);
            return;
        }
        if ("phone-controller".equals(check)) {
            PhoneControllerCheck.run(this);
            return;
        }
        if ("phone-trackpad".equals(check)) {
            PhoneTrackpadCheck.run(this);
            return;
        }
        if ("remote-target".equals(check)) {
            RemoteTargetCheck.run(this);
            return;
        }
        if ("flip".equals(check)) {
            FlipCheck.run(this);
            return;
        }
        if ("quick-settings".equals(check)) {
            QuickSettingsCheck.run(this);
            return;
        }
        if ("quick-settings-stop-all".equals(check)) {
            QuickSettingsCheck.stopAll(this);
            return;
        }
        if ("stabilization".equals(check)) {
            StabilizationCheck.run(this);
            return;
        }
        if ("updates".equals(check)) {
            UpdateCheck.run(this);
            return;
        }
        if ("pairing-tls".equals(check)) {
            LocalTlsCheck.run(this);
            return;
        }
        if ("rings".equals(check)) {
            RingCheck.run(this);
            return;
        }
        if ("tuning-steps".equals(check)) {
            SettingsCheck.checkSteps(this);
            return;
        }
        if ("settings".equals(check)) {
            SettingsCheck.run(this);
            return;
        }
        if ("paired-controls".equals(check)) {
            SettingsCheck.checkPairedControls(this);
            return;
        }
        WristMotion motion = new WristMotion(new PointerSettings(getTargetContext()), (x, y) -> {
            Bundle update = new Bundle();
            update.putString("motion", x + " " + y);
            sendStatus(1, update);
        });
        SensorManager sensors = getTargetContext().getSystemService(SensorManager.class);
        Sensor orientation = sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
        Bundle result = new Bundle();
        if (orientation == null || !sensors.registerListener(motion, orientation,
                SensorManager.SENSOR_DELAY_GAME, new Handler(Looper.getMainLooper()))) {
            result.putString("error", "Rotation sensor unavailable");
            finish(Activity.RESULT_CANCELED, result);
            return;
        }
        try {
            long deadline = SystemClock.elapsedRealtime() + durationMs;
            while (SystemClock.elapsedRealtime() < deadline) {
                SystemClock.sleep(Math.min(1000, deadline - SystemClock.elapsedRealtime()));
                Bundle status = new Bundle();
                status.putInt("samples", motion.samples());
                sendStatus(1, status);
            }
        } finally {
            sensors.unregisterListener(motion);
        }
        result.putInt("samples", motion.samples());
        finish(motion.samples() > 0 ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }
}
