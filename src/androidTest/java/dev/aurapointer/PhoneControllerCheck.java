package dev.aurapointer;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class PhoneControllerCheck {
    static void run(Instrumentation test) {
        Bundle result = new Bundle();
        Context isolated = new ContextWrapper(test.getTargetContext()) {
            @Override public SharedPreferences getSharedPreferences(String name, int mode) {
                return super.getSharedPreferences("tuning_test_" + name, mode);
            }
        };
        SharedPreferences prefs = isolated.getSharedPreferences("system_pointer", 0);
        try {
            prefs.edit().clear().commit();
            PointerSettings settings = new PointerSettings(isolated);
            boolean phone = !RemoteTarget.isXr(isolated);
            checkDefaults(settings, phone);
            settings.setSpeed(20);
            settings.setBoost(1);
            settings.setStability(0);
            PointerSettings reopened = new PointerSettings(isolated);
            require(reopened.speed() == 20 && reopened.boost() == 1 && reopened.stability() == 0, "custom tuning lost");
            reopened.resetTuning();
            checkDefaults(reopened, phone);

            List<String> reports = new ArrayList<>();
            PhoneMouse mouse = new PhoneMouse(new Handler(Looper.getMainLooper()), (b, x, y, w) ->
                    reports.add(b + "," + x + "," + y + "," + w));
            test.runOnMainSync(() -> {
                mouse.aim(20, 4);
                mouse.send(0, -8, 5, 0);
            });
            SystemClock.sleep(60);
            test.runOnMainSync(() -> {
                mouse.send(1, 0, 0, 0);
                mouse.aim(9, 2);
                mouse.send(1, -2, 6, 0);
                mouse.send(0, 0, 0, 0);
                mouse.send(1, 0, 0, 0);
                mouse.aim(32, 16);
                mouse.setMuted(true);
                mouse.aim(15, -10);
                mouse.send(1, 5, 7, 1);
                mouse.send(0, 5, 7, -1);
                mouse.setMuted(false);
                mouse.aim(0, 3);
                mouse.send(0, 2, 0, 0);
            });
            SystemClock.sleep(60);
            test.waitForIdleSync();
            require(reports.equals(Arrays.asList("0,12,9,0", "1,0,0,0", "1,7,8,0", "0,0,0,0",
                    "1,0,0,0", "0,0,0,0", "0,2,3,0")), "unexpected mouse reports " + reports);
            checkTouchDuringRotation(test, reopened);
            result.putString("phone-controller", "Combined travel, held drag, hands mute, release, resume and device defaults passed");
        } catch (RuntimeException error) {
            result.putString("error", error.toString());
        } finally {
            prefs.edit().clear().commit();
        }
        test.finish(result.containsKey("error") ? Activity.RESULT_CANCELED : Activity.RESULT_OK, result);
    }

    private static void checkTouchDuringRotation(Instrumentation test, PointerSettings settings) {
        List<int[]> reports = new ArrayList<>();
        test.runOnMainSync(() -> {
            PhoneMouse mouse = new PhoneMouse(new Handler(Looper.getMainLooper()), (b, x, y, w) ->
                    reports.add(new int[]{b, x, y}));
            PhoneTrackpad pad = new PhoneTrackpad(test.getTargetContext(), mouse);
            WristMotion wrist = new WristMotion(settings, mouse::aim);
            long time = SystemClock.uptimeMillis();
            MotionEvent down = MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, 160, 100, 0);
            MotionEvent move = MotionEvent.obtain(time, time + 9, MotionEvent.ACTION_MOVE, 160, 230, 0);
            try {
                pad.dispatchTouchEvent(down);
                wrist.rotationVector(1_000_000_000L, new float[]{0, 0, 0, 1});
                double halfTurn = Math.toRadians(4) / 2;
                wrist.rotationVector(1_010_000_000L, new float[]{0, 0, (float)Math.sin(halfTurn), (float)Math.cos(halfTurn)});
                pad.dispatchTouchEvent(move);
            } finally {
                pad.cancelGesture();
                down.recycle();
                move.recycle();
            }
        });
        SystemClock.sleep(60);
        test.waitForIdleSync();
        require(reports.size() == 1 && reports.get(0)[0] == 0 && reports.get(0)[1] < 0 && reports.get(0)[2] > 0,
                "one yaw sample and one vertical thumb slide must produce a single two-axis report");
    }

    private static void checkDefaults(PointerSettings settings, boolean phone) {
        require(settings.speed() == (phone ? 6 : 10) && settings.boost() == (phone ? 4 : 3)
                && settings.stability() == (phone ? 3 : 2), "wrong device defaults");
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
