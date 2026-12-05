package dev.aurapointer;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.SeekBar;

import java.util.ArrayList;

/** Exercises the native aiming controls and the settings read by a live motion session. */
final class SettingsCheck {
    /** Run on an Aura build whose Settings app hides downloaded services. */
    static void checkHiddenPhoneControls(Instrumentation test) {
        Bundle result = new Bundle();
        if (!PhoneControlSetup.downloadedServicesHidden(test.getTargetContext()) || AuraPhoneControls.enabled()) {
            result.putString("error", "This check requires hidden downloaded services and inactive phone controls.");
            test.finish(Activity.RESULT_CANCELED, result);
            return;
        }
        Activity activity = test.startActivitySync(new Intent(test.getTargetContext(), SettingsActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        test.runOnMainSync(() -> {
            PhoneControlSetup.open(activity);
            for (View root : android.view.inspector.WindowInspector.getGlobalWindowViews()) {
                android.widget.TextView message = root.findViewById(android.R.id.message);
                if (message != null && message.getText().toString().contains("hides downloaded accessibility services")) {
                    result.putBoolean("shows_firmware_limit", true);
                    break;
                }
            }
            activity.finish();
        });
        test.finish(result.getBoolean("shows_firmware_limit") ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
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
        return (SeekBar) matches.get(0);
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
        return matches.size() == 1 && matches.get(0).isShown() && matches.get(0).performClick();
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
