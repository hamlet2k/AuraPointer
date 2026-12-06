package dev.aurapointer;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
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
        PointerSettings live = new PointerSettings(test.getTargetContext());
        int oldSpeed = live.speed(), oldBoost = live.boost(), oldStability = live.stability();
        test.runOnMainSync(() -> {
            SettingsCheck.tune(settings, 6, 4, 1);
            clickButton(settings, settings.getString(R.string.test_pointer_settings));
        });
        Activity activity = test.waitForMonitorWithTimeout(monitor, 4000);
        test.removeMonitor(monitor);
        Bundle result = new Bundle();
        if (activity == null) {
            test.runOnMainSync(() -> {
                SettingsCheck.tune(settings, oldSpeed, oldBoost, oldStability);
                settings.finish();
            });
            result.putString("error", "Pointer settings test did not open");
            test.finish(Activity.RESULT_CANCELED, result);
            return;
        }
        test.waitForIdleSync();
        test.runOnMainSync(() -> {
            result.putBoolean("inherited_tuning", SettingsCheck.showsTuning(activity, 6, 4, 1));
            clickButton(activity, activity.getString(R.string.reset_tuning));
            result.putBoolean("test_reset", SettingsCheck.showsTuning(activity, 11, 0, 2)
                    && live.speed() == 11 && live.boost() == 0 && live.stability() == 2);
            SettingsCheck.tune(activity, 16, 0, 3);
            result.putBoolean("live_tuning", live.speed() == 16 && live.boost() == 0 && live.stability() == 3);
        });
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
                result.putBoolean("zero_in_ring", drawsScore(field, "0", .72f, .5f));
                hover(activity, field, MotionEvent.ACTION_HOVER_ENTER, .72f);
                result.putBoolean("hover_handled", hover(activity, field, MotionEvent.ACTION_HOVER_MOVE, .72f));
            });
            SystemClock.sleep(700);
            test.runOnMainSync(() -> {
                result.putBoolean("hover_scored", "Ring target, hits 1".contentEquals(field.getContentDescription()));
                result.putBoolean("one_in_next_ring", drawsScore(field, "1", .28f, .5f));
                hover(activity, field, MotionEvent.ACTION_HOVER_MOVE, .28f);
                hover(activity, field, MotionEvent.ACTION_HOVER_EXIT, .28f);
            });
            SystemClock.sleep(700);
            test.runOnMainSync(() -> {
                result.putBoolean("exit_cancelled", "Ring target, hits 1".contentEquals(field.getContentDescription()));
                hover(activity, field, MotionEvent.ACTION_HOVER_ENTER, .28f);
            });
            SystemClock.sleep(700);
            test.runOnMainSync(() -> result.putBoolean("two_in_next_ring", drawsScore(field, "2", .5f, .25f)));
        }
        test.runOnMainSync(() -> clickButton(activity, settings.getString(R.string.back_to_main)));
        for (int i = 0; i < 40; i++) {
            test.runOnMainSync(() -> result.putBoolean("back_to_main",
                    activity.isFinishing() && settings.hasWindowFocus()));
            if (result.getBoolean("back_to_main")) break;
            SystemClock.sleep(100);
        }
        test.runOnMainSync(() -> {
            result.putBoolean("main_updated", SettingsCheck.showsTuning(settings, 16, 0, 3));
            clickButton(settings, settings.getString(R.string.reset_tuning));
            result.putBoolean("main_reset", SettingsCheck.showsTuning(settings, 11, 0, 2)
                    && live.speed() == 11 && live.boost() == 0 && live.stability() == 2);
            SettingsCheck.tune(settings, oldSpeed, oldBoost, oldStability);
            settings.finish();
        });
        boolean passed = result.getBoolean("hover_scored") && result.getBoolean("exit_cancelled")
                && result.getBoolean("zero_in_ring") && result.getBoolean("one_in_next_ring")
                && result.getBoolean("two_in_next_ring")
                && result.getBoolean("back_to_main") && result.getBoolean("inherited_tuning")
                && result.getBoolean("test_reset") && result.getBoolean("live_tuning")
                && result.getBoolean("main_updated") && result.getBoolean("main_reset");
        test.finish(passed ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
    }

    private static boolean drawsScore(View field, String expected, float xFraction, float yFraction) {
        class ScoreCanvas extends Canvas {
            boolean centered;
            @Override public void drawText(String text, float x, float baseline, Paint paint) {
                float centerY = baseline + (paint.ascent() + paint.descent()) / 2;
                centered = expected.equals(text) && paint.getTextAlign() == Paint.Align.CENTER
                        && Math.abs(x - field.getWidth() * xFraction) < 1
                        && Math.abs(centerY - field.getHeight() * yFraction) < 1;
            }
        }
        ScoreCanvas canvas = new ScoreCanvas();
        field.draw(canvas);
        return canvas.centered;
    }

    private static void clickButton(Activity activity, String text) {
        ArrayList<View> matches = new ArrayList<>();
        activity.findViewById(android.R.id.content).findViewsWithText(matches, text,
                View.FIND_VIEWS_WITH_TEXT | View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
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
