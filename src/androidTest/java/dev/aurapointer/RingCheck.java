package dev.aurapointer;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;

final class RingCheck {
    static void run(Instrumentation test) {
        Activity settings = test.startActivitySync(new Intent(test.getTargetContext(), SettingsActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Instrumentation.ActivityMonitor monitor = test.addMonitor(PointerActivity.class.getName(), null, false);
        test.runOnMainSync(() -> clickButton(settings, "Open ring test"));
        Activity activity = test.waitForMonitorWithTimeout(monitor, 4000);
        test.removeMonitor(monitor);
        Bundle result = new Bundle();
        if (activity == null) {
            result.putString("error", "Ring test did not open from settings");
            test.finish(Activity.RESULT_CANCELED, result);
            return;
        }
        test.waitForIdleSync();
        ArrayList<View> fields = new ArrayList<>();
        test.runOnMainSync(() -> activity.findViewById(android.R.id.content)
                .findViewsWithText(fields, "Ring target", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION));
        if (fields.size() == 1) {
            View field = fields.get(0);
            for (int i = 0; i < 40; i++) {
                test.runOnMainSync(() -> result.putBoolean("ready",
                        field.isShown() && field.getWidth() > 0 && field.getHeight() > 0 && activity.hasWindowFocus()));
                if (result.getBoolean("ready")) break;
                SystemClock.sleep(100);
            }
            test.runOnMainSync(() -> {
                result.putString("field_size", field.getWidth() + "x" + field.getHeight());
                hover(activity, field, MotionEvent.ACTION_HOVER_ENTER, .72f);
                result.putBoolean("hover_handled", hover(activity, field, MotionEvent.ACTION_HOVER_MOVE, .72f));
            });
            SystemClock.sleep(700);
            test.runOnMainSync(() -> {
                result.putBoolean("hover_scored", "Ring target, hits 1".contentEquals(field.getContentDescription()));
                hover(activity, field, MotionEvent.ACTION_HOVER_MOVE, .28f);
                hover(activity, field, MotionEvent.ACTION_HOVER_EXIT, .28f);
            });
            SystemClock.sleep(700);
            test.runOnMainSync(() -> result.putBoolean("exit_cancelled",
                    "Ring target, hits 1".contentEquals(field.getContentDescription())));
        }
        test.runOnMainSync(() -> clickButton(activity, "Back to settings"));
        for (int i = 0; i < 40; i++) {
            test.runOnMainSync(() -> result.putBoolean("back_to_settings",
                    activity.isFinishing() && settings.hasWindowFocus()));
            if (result.getBoolean("back_to_settings")) break;
            SystemClock.sleep(100);
        }
        test.runOnMainSync(settings::finish);
        boolean passed = result.getBoolean("hover_scored") && result.getBoolean("exit_cancelled")
                && result.getBoolean("back_to_settings");
        test.finish(passed ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }

    private static void clickButton(Activity activity, String text) {
        ArrayList<View> matches = new ArrayList<>();
        activity.findViewById(android.R.id.content).findViewsWithText(matches, text, View.FIND_VIEWS_WITH_TEXT);
        if (matches.size() == 1) matches.get(0).performClick();
    }

    private static boolean hover(Activity activity, View field, int action, float xFraction) {
        int[] origin = new int[2];
        field.getLocationInWindow(origin);
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, origin[0] + xFraction * field.getWidth(),
                origin[1] + .5f * field.getHeight(), 0);
        event.setSource(InputDevice.SOURCE_MOUSE);
        try {
            return activity.dispatchGenericMotionEvent(event);
        } finally {
            event.recycle();
        }
    }
}
