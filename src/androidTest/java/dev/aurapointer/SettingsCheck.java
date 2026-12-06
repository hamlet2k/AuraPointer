package dev.aurapointer;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.SeekBar;

import java.util.ArrayList;

/** Exercises the native aiming controls and the settings read by a live motion session. */
final class SettingsCheck {
    static void checkNetworkSetup(Instrumentation test) {
        Activity main = test.startActivitySync(new Intent(test.getTargetContext(), SettingsActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Instrumentation.ActivityMonitor monitor = test.addMonitor(AdvancedActivity.class.getName(), null, false);
        Bundle result = new Bundle();
        test.runOnMainSync(() -> {
            result.putBoolean("connection_options", clickVisible(main, "Connections"));
            if (RemoteTarget.saved(main) != null) clickVisible(main,"Connection details");
            else {
                clickVisible(main,"Add connection");
                for (View window : android.view.inspector.WindowInspector.getGlobalWindowViews()) {
                    android.widget.ListView options = window.findViewById(android.content.res.Resources.getSystem()
                            .getIdentifier("select_dialog_listview","id","android"));
                    if (options == null) continue;
                    for (int i=0; i<options.getCount(); i++) if ("Aura puck · Wi-Fi".equals(options.getItemAtPosition(i)))
                        options.performItemClick(options.getChildAt(i),i,options.getItemIdAtPosition(i));
                }
            }
        });
        Activity form = test.waitForMonitorWithTimeout(monitor, 3000);
        test.removeMonitor(monitor);
        if (form != null) test.runOnMainSync(() -> {
            if (RemoteTarget.saved(form) != null) clickVisible(form, "Pair again or change Aura");
            for (String field : new String[]{"Aura IP address", "Connection port", "Pairing port", "Six-digit pairing code"}) {
                ArrayList<View> matches = new ArrayList<>();
                form.findViewById(android.R.id.content).findViewsWithText(matches, field, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
                result.putBoolean(field, matches.stream().anyMatch(view -> view instanceof android.widget.EditText
                        && field.contentEquals(view.getContentDescription()) && view.isShown() && view.isEnabled()));
            }
            form.finish();
        });
        test.runOnMainSync(main::finish);
        boolean passed = form != null && result.size() == 5;
        for (String key : result.keySet()) passed &= result.getBoolean(key);
        test.finish(passed ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }

    static void checkBluetoothSetup(Instrumentation test) {
        Bundle result = new Bundle();
        Activity activity = test.startActivitySync(new Intent(test.getTargetContext(), SettingsActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Instrumentation.ActivityMonitor monitor = test.addMonitor(
                new android.content.IntentFilter(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS),
                new Instrumentation.ActivityResult(Activity.RESULT_OK, null), true);
        test.runOnMainSync(() -> {
            PhoneControlSetup.open(activity);
            for (View root : android.view.inspector.WindowInspector.getGlobalWindowViews()) {
                View button = root.findViewById(android.R.id.button1);
                if (button instanceof android.widget.Button
                        && "Bluetooth settings".contentEquals(((android.widget.Button) button).getText())) button.performClick();
            }
            activity.finish();
        });
        result.putBoolean("opened_bluetooth_settings", monitor.getHits() == 1);
        test.removeMonitor(monitor);
        test.finish(result.getBoolean("opened_bluetooth_settings") ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }

    static void run(Instrumentation test) {
        Intent intent = new Intent(test.getTargetContext(), SettingsActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity activity = test.startActivitySync(intent);
        Bundle result = new Bundle();
        test.runOnMainSync(() -> {
            PointerSettings live = new PointerSettings(test.getTargetContext());
            SeekBar sensitivity = findSlider(activity, "Sensitivity");
            SeekBar acceleration = findSlider(activity, "Acceleration");
            SeekBar stability = findSlider(activity, "Stabilization");
            int savedStability = stability.getProgress();
            int savedSensitivity = sensitivity.getProgress(), savedAcceleration = acceleration.getProgress();
            try {
                adjust(sensitivity, 4);
                adjust(acceleration, 0);
                double unboosted = live.countsPerRadian(4);
                adjust(sensitivity, 12);
                adjust(acceleration, 4);
                double slow = live.countsPerRadian(0);
                double fast = live.countsPerRadian(4);
                adjust(stability, PointerSettings.MAX_STABILITY);
                if (unboosted == 850 && slow == 2550 && fast == 5100 && live.stability() == PointerSettings.MAX_STABILITY) {
                    result.putString("settings", "Live sensitivity, acceleration and stabilization passed");
                } else {
                    result.putString("error", "Unexpected gains " + unboosted + ", " + slow + ", " + fast);
                }
            } finally {
                adjust(stability, savedStability);
                adjust(sensitivity, savedSensitivity);
                adjust(acceleration, savedAcceleration);
                activity.finish();
            }
        });
        test.finish(result.containsKey("settings") ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }

    private static SeekBar findSlider(Activity activity, String label) {
        ArrayList<View> matches = new ArrayList<>();
        activity.findViewById(android.R.id.content).findViewsWithText(matches, label,
                View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        for (View view : matches)
            if (view instanceof SeekBar && label.contentEquals(view.getContentDescription())) return (SeekBar) view;
        throw new AssertionError("Missing slider: " + label);
    }

    static void checkSteps(Instrumentation test) {
        Activity activity = test.startActivitySync(new Intent(test.getTargetContext(), SettingsActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        PointerSettings settings = new PointerSettings(activity);
        int before = settings.speed(), boost = settings.boost();
        test.runOnMainSync(() -> {
            settings.setSpeed(10);
            activity.setContentView(new TuningControls(activity, false));
        });
        test.waitForIdleSync();
        Bundle result = new Bundle();
        test.runOnMainSync(() -> {
            try {
                SeekBar bar = findSlider(activity, "Sensitivity");
                StepSlider row = (StepSlider) bar.getParent();
                View minus = row.getChildAt(0), plus = row.getChildAt(2);
                long start = SystemClock.uptimeMillis();
                touch(bar, start, MotionEvent.ACTION_DOWN, .4f);
                touch(bar, start, MotionEvent.ACTION_MOVE, .8f);
                int preview = bar.getProgress();
                settings.setBoost(boost == 0 ? 1 : 0); // Refresh while dragging.
                result.putBoolean("preview_holds_current_speed", preview > 10 && bar.getProgress() == preview
                        && settings.speed() == 10 && !plus.isEnabled());
                touch(bar, start, MotionEvent.ACTION_UP, .8f);
                result.putBoolean("release_persists", new PointerSettings(activity).speed() == preview);
                start = SystemClock.uptimeMillis();
                touch(bar, start, MotionEvent.ACTION_DOWN, .8f);
                touch(bar, start, MotionEvent.ACTION_MOVE, .1f);
                touch(bar, start, MotionEvent.ACTION_CANCEL, .1f);
                result.putBoolean("cancel_discards", settings.speed() == preview && bar.getProgress() == preview);
                adjust(bar, bar.getMin());
                boolean atMinimum = !minus.isEnabled() && plus.isEnabled();
                plus.performClick();
                result.putBoolean("recover_one_step", atMinimum && settings.speed() == PointerSettings.MIN_SPEED + 1);
                adjust(bar, bar.getMax());
                boolean atMaximum = !plus.isEnabled() && minus.isEnabled();
                minus.performClick();
                result.putBoolean("decrease_one_step", atMaximum && settings.speed() == PointerSettings.MAX_SPEED - 1);
                if (!AuraHardware.isPuck()) {
                    SystemSpeedControls system = new SystemSpeedControls(activity,
                            new ControllerProvider.PhoneProfile("test-receiver", settings.profile()));
                    activity.setContentView(system);
                    system.phoneWheel(0);
                    SeekBar wheel = findSlider(activity, "Mouse scrolling speed");
                    StepSlider speedRow = (StepSlider) wheel.getParent();
                    View saveButton = system.getChildAt(system.getChildCount() - 1);
                    boolean clean = saveButton.getVisibility() == View.GONE;
                    speedRow.getChildAt(2).performClick();
                    system.phoneWheel(0);
                    boolean staged = wheel.getProgress() == 1 && saveButton.getVisibility() == View.VISIBLE;
                    speedRow.getChildAt(0).performClick();
                    result.putBoolean("system_steps_wait_for_save", clean && staged
                            && wheel.getProgress() == 0 && saveButton.getVisibility() == View.GONE);
                }
            } finally {
                settings.setSpeed(before);
                settings.setBoost(boost);
                activity.finish();
            }
        });
        boolean passed = true;
        for (String key : result.keySet()) passed &= result.getBoolean(key);
        test.finish(passed ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }

    private static void touch(View bar, long down, int action, float fraction) {
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                bar.getWidth() * fraction, bar.getHeight() / 2f, 0);
        try { bar.dispatchTouchEvent(event); } finally { event.recycle(); }
    }

    static void tune(Activity activity, int speed, int boost, int stability) {
        adjust(findSlider(activity, "Sensitivity"), speed);
        adjust(findSlider(activity, "Acceleration"), boost);
        adjust(findSlider(activity, "Stabilization"), stability);
    }

    static boolean showsTuning(Activity activity, int speed, int boost, int stability) {
        return findSlider(activity, "Sensitivity").getProgress() == speed
                && findSlider(activity, "Acceleration").getProgress() == boost
                && findSlider(activity, "Stabilization").getProgress() == stability;
    }

    static void checkPairedControls(Instrumentation test) {
        Activity activity = test.startActivitySync(new Intent(test.getTargetContext(), SettingsActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Bundle result = new Bundle();
        test.runOnMainSync(() -> {
            result.putBoolean("saved_pairing", activity.getSharedPreferences("local_pairing", 0).getBoolean("paired", false));
            View sensitivity = findSlider(activity, "Sensitivity");
            result.putBoolean("slider_visible", sensitivity.isShown());
            result.putBoolean("start_button", clickVisible(activity, "Start pointer"));
        });
        boolean started = awaitMouse(activity, true);
        result.putBoolean("mouse_started", started);
        if (started) {
            test.runOnMainSync(() -> result.putBoolean("stop_button", clickVisible(activity, "Stop pointer")));
            result.putBoolean("mouse_stopped", awaitMouse(activity, false));
        }
        test.runOnMainSync(activity::finish);
        boolean passed = result.getBoolean("saved_pairing") && result.getBoolean("start_button")
                && started && result.getBoolean("stop_button") && result.getBoolean("mouse_stopped");
        test.finish(passed ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }

    static boolean clickVisible(Activity activity, String label) {
        ArrayList<View> matches = new ArrayList<>();
        activity.findViewById(android.R.id.content).findViewsWithText(matches, label, View.FIND_VIEWS_WITH_TEXT);
        View action = null;
        for (View match : matches) {
            if (!(match instanceof android.widget.TextView) || !match.isShown() || !match.isClickable()
                    || !label.contentEquals(((android.widget.TextView)match).getText())) continue;
            if (action != null) return false;
            action = match;
        }
        return action != null && action.performClick();
    }

    private static boolean awaitMouse(Activity activity, boolean expected) {
        for (int attempt = 0; attempt < 100; attempt++) {
            if (PointerService.hasMouse(activity, PointerService.MOUSE) == expected) return true;
            SystemClock.sleep(120);
        }
        return false;
    }

    private static void adjust(SeekBar slider, int value) {
        Bundle args = new Bundle();
        args.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, value);
        slider.performAccessibilityAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId(), args);
    }
}
