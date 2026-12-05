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

/** Exercises a paired receiver through the phone activity. Observe the receiving app separately. */
final class BluetoothPadCheck {
    static void run(Instrumentation test, boolean rightClick) {
        PhonePadActivity phone = (PhonePadActivity)test.startActivitySync(new Intent(test.getTargetContext(), PhonePadActivity.class)
                .setAction(PhonePadActivity.BLUETOOTH).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Bundle result = new Bundle();
        try {
            float[] center = new float[2];
            long deadline = SystemClock.elapsedRealtime() + 20000;
            while (center[0] == 0 && SystemClock.elapsedRealtime() < deadline) {
                test.runOnMainSync(() -> {
                    ArrayList<View> views = new ArrayList<>();
                    phone.getWindow().getDecorView().findViewsWithText(views, "Aura trackpad", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
                    if (views.isEmpty() || !views.get(0).isShown() || phone.keyboardOutput() == null) return;
                    View pad = views.get(0);
                    int[] origin = new int[2];
                    pad.getLocationOnScreen(origin);
                    center[0] = origin[0] + pad.getWidth() / 2f;
                    center[1] = origin[1] + pad.getHeight() / 2f;
                });
                if (center[0] == 0) SystemClock.sleep(150);
            }
            if (center[0] == 0) throw new IllegalStateException("Open a paired Bluetooth test receiver first");
            float x = center[0], y = center[1];
            if (rightClick) gesture(test, x, y, 90, 90);
            gesture(test, x, y, x * .18f, x * .62f);
            gesture(test, x, y, x * .62f, x * .12f);
            result.putString("bluetooth-pad", "Sent requested gestures through the active phone trackpad");
        } catch (RuntimeException e) {
            result.putString("error", e.toString());
        } finally {
            test.runOnMainSync(phone::finish);
        }
        test.finish(result.containsKey("error") ? Activity.RESULT_CANCELED : Activity.RESULT_OK, result);
    }

    private static void gesture(Instrumentation test, float x, float y, float from, float to) {
        long down = SystemClock.uptimeMillis();
        send(test, down, MotionEvent.ACTION_DOWN, 1, x, y, from);
        send(test, down, MotionEvent.ACTION_POINTER_DOWN | (1 << 8), 2, x, y, from);
        if (from != to) {
            for (int i = 1; i <= 48; i++) {
                SystemClock.sleep(16);
                send(test, down, MotionEvent.ACTION_MOVE, 2, x, y, from + (to - from) * i / 48);
            }
        }
        send(test, down, MotionEvent.ACTION_POINTER_UP | (1 << 8), 2, x, y, to);
        send(test, down, MotionEvent.ACTION_UP, 1, x, y, to);
        SystemClock.sleep(350);
    }

    private static void send(Instrumentation test, long down, int action, int count, float x, float y, float distance) {
        MotionEvent.PointerProperties[] ids = new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[count];
        for (int i = 0; i < count; i++) {
            ids[i] = new MotionEvent.PointerProperties();
            ids[i].id = i;
            ids[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            coords[i] = new MotionEvent.PointerCoords();
            coords[i].x = x + (i == 0 ? -distance : distance);
            coords[i].y = y;
            coords[i].pressure = 1;
        }
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, count, ids, coords,
                0, 0, 1, 1, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        try { test.sendPointerSync(event); } finally { event.recycle(); }
    }
}
