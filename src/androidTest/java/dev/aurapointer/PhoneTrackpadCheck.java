package dev.aurapointer;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import java.util.ArrayList;

/** Exercises Android touch event transitions on a real, attached trackpad view. */
final class PhoneTrackpadCheck {
    private final ArrayList<int[]> reports = new ArrayList<>();
    private PhoneTrackpad pad;
    private long downTime;

    static void run(Instrumentation test) {
        PhoneTrackpadCheck check = new PhoneTrackpadCheck();
        Activity activity = test.startActivitySync(new Intent(test.getTargetContext(), SettingsActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Bundle result = new Bundle();
        try {
            test.runOnMainSync(() -> {
                check.pad = new PhoneTrackpad(activity, (b, x, y, w) -> check.reports.add(new int[]{b,x,y,w}));
                activity.setContentView(check.pad);
                check.one(MotionEvent.ACTION_DOWN, 80, 80);
                check.one(MotionEvent.ACTION_UP, 81, 80);
            });
            check.require(check.reports.size() == 2 && check.buttons(0) == 1 && check.buttons(1) == 0, "tap");
            test.runOnMainSync(() -> {
                check.reports.clear();
                check.one(MotionEvent.ACTION_DOWN, 80, 80);
                check.one(MotionEvent.ACTION_MOVE, 190, 85);
                check.one(MotionEvent.ACTION_UP, 190, 85);
            });
            check.require(check.reports.size() == 1 && check.buttons(0) == 0 && check.reports.get(0)[1] > 0, "slide");
            test.runOnMainSync(() -> {
                check.reports.clear();
                check.one(MotionEvent.ACTION_DOWN, 80, 80);
            });
            SystemClock.sleep(ViewConfiguration.getLongPressTimeout() + 150);
            test.runOnMainSync(() -> {
                check.one(MotionEvent.ACTION_MOVE, 190, 85);
                check.one(MotionEvent.ACTION_CANCEL, 190, 85);
            });
            check.require(check.reports.size() == 3 && check.buttons(0) == 1 && check.buttons(1) == 1
                    && check.reports.get(1)[1] > 0 && check.buttons(2) == 0, "hold, drag and release on cancel");
            test.runOnMainSync(() -> {
                check.reports.clear();
                check.one(MotionEvent.ACTION_DOWN, 80, 80);
                check.two(MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 80);
                check.two(MotionEvent.ACTION_MOVE, 440);
                check.two(MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT), 440);
                check.one(MotionEvent.ACTION_UP, 80, 440);
            });
            check.require(check.reports.size() == 1 && check.buttons(0) == 0 && check.reports.get(0)[1] == 0
                    && check.reports.get(0)[2] == 0 && check.reports.get(0)[3] > 0, "two-finger scroll without click");
            result.putString("phone-trackpad", "Tap, fine movement, long press, drag, cancel and two-finger scroll passed");
        } catch (RuntimeException error) {
            result.putString("error", error.toString());
        } finally {
            test.runOnMainSync(activity::finish);
        }
        test.finish(result.containsKey("error") ? Activity.RESULT_CANCELED : Activity.RESULT_OK, result);
    }

    private int buttons(int index) { return reports.get(index)[0]; }
    private void require(boolean ok, String gesture) {
        if (!ok) throw new IllegalStateException("Unexpected reports for " + gesture);
    }
    private void one(int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) downTime = now;
        dispatch(MotionEvent.obtain(downTime, now, action, x, y, 0));
    }
    private void two(int action, float y) {
        MotionEvent.PointerProperties[] fingers = new MotionEvent.PointerProperties[2];
        MotionEvent.PointerCoords[] points = new MotionEvent.PointerCoords[2];
        for (int i = 0; i < 2; i++) {
            fingers[i] = new MotionEvent.PointerProperties();
            fingers[i].id = i;
            fingers[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            points[i] = new MotionEvent.PointerCoords();
            points[i].x = 80 + 100 * i;
            points[i].y = y;
        }
        dispatch(MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, 2, fingers, points,
                0, 0, 1, 1, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0));
    }
    private void dispatch(MotionEvent event) {
        try { pad.dispatchTouchEvent(event); } finally { event.recycle(); }
    }
}
