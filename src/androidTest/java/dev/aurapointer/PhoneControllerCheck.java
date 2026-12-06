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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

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
            BluetoothReportsCheck.run();
            test.runOnMainSync(() -> checkPointerList(isolated));
            prefs.edit().clear().commit();
            PointerSettings settings = new PointerSettings(isolated);
            boolean phone = !AuraHardware.isPuck();
            checkDefaults(settings, phone);
            settings.setSpeed(20);
            settings.setBoost(1);
            settings.setStability(0);
            settings.setThumbSpeed(4);
            PointerSettings reopened = new PointerSettings(isolated);
            require(reopened.speed() == 20 && reopened.boost() == 1 && reopened.stability() == 0
                    && reopened.thumbSpeed() == 4, "custom tuning lost");
            reopened.resetTuning();
            checkDefaults(reopened, phone);
            PointerTuning original = reopened.profile();
            PointerTuning edited = new PointerTuning(22, 8, 1, 11);
            int mask = (1 << PointerTuning.STABILITY) | (1 << PointerTuning.THUMB);
            reopened.applyTuning(edited, mask);
            require(reopened.profile().equals(original.overlay(edited, mask)), "applying a phone edit changed another setting");
            require(edited.equals(PointerTuning.parse(edited.encode())) && PointerTuning.parse("22.8.1.13") == null,
                    "profile transport validation");
            reopened.resetTuning();

            List<String> reports = new ArrayList<>();
            PhoneMouse mouse = new PhoneMouse(new Handler(Looper.getMainLooper()), (b, x, y, w, pan) ->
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
            checkRecenter(test);
            require(PhoneKeyboard.commonPrefix("teh ", "the ") == 1, "correction erased the shared prefix");
            require(PhoneKeyboard.commonPrefix("a\u0301", "a\u0300") == 0, "correction split a grapheme");
            require(PhoneKeyboard.deletions("x\ud83d\ude42a\u0301", 1) == 2, "wrong number of Backspaces");
            require(!PhoneKeyboard.needsPaste("100%s $5") && PhoneKeyboard.needsPaste("caf\u00e9"), "wrong typing mode");
            result.putString("phone-controller", "Combined travel, drag, hands mute, recenter, resume and device defaults passed");
        } catch (RuntimeException | InterruptedException error) {
            result.putString("error", error.toString());
        } finally {
            prefs.edit().clear().commit();
        }
        test.finish(result.containsKey("error") ? Activity.RESULT_CANCELED : Activity.RESULT_OK, result);
    }

    private static void checkPointerList(Context context) {
        ControllerSelector.Source phone = ControllerSelector.Source.BLUETOOTH;
        ControllerSelector.Source puck = ControllerSelector.Source.PUCK;
        List<ControllerSelector.Source> visits = new ArrayList<>();
        ControllerSelector list = new ControllerSelector(context, visits::add);
        list.row(puck, "Aura puck", ControllerSelector.Status.READY, true);
        list.row(phone, "Bluetooth phone", ControllerSelector.Status.ACTIVE, true);
        list.viewDetails(puck);
        android.view.View phoneRow = list.getChildAt(phone.ordinal());
        require(!phoneRow.isActivated() && "Bluetooth phone, Active".contentEquals(phoneRow.getContentDescription()),
                "viewing puck hid the active phone");
        phoneRow.performClick();
        list.viewDetails(phone);
        list.row(phone, "Bluetooth phone", ControllerSelector.Status.OFFLINE, true);
        require(visits.equals(java.util.Collections.singletonList(phone)) && phoneRow.isActivated()
                && "Bluetooth phone, Offline".contentEquals(phoneRow.getContentDescription()), "viewing phone implied tracking");
        require(BluetoothPhoneInput.matchesName("Vivo Keyboard", "Vivo") && !BluetoothPhoneInput.matchesName("Vivo Remote", "Vivo"),
                "unrelated Bluetooth input matched the phone");
    }

    private static void checkRecenter(Instrumentation test) throws InterruptedException {
        List<int[]> reports = new ArrayList<>();
        CountDownLatch complete = new CountDownLatch(24);
        PhoneMouse mouse = new PhoneMouse(new Handler(Looper.getMainLooper()), (b, x, y, wheel, pan) -> {
            reports.add(new int[]{b, x, y, wheel});
            complete.countDown();
        });
        test.runOnMainSync(() -> {
            mouse.recenter();
            mouse.aim(0, 90);
            mouse.recenter();
        });
        require(complete.await(3, TimeUnit.SECONDS), "incomplete shake gesture");
        test.runOnMainSync(() -> {
            int total = 0, changes = 0, last = 0;
            for (int[] r : reports) {
                require(r[0] == 0 && r[2] == 0 && r[3] == 0, "unexpected click, vertical travel or scroll");
                int direction = Integer.signum(r[1]);
                if (last != 0 && last != direction) changes++;
                last = direction;
                total += r[1];
            }
            require(total == 0 && changes >= 5 && reports.size() == 24, "expected one balanced shake");
            reports.clear();
            mouse.recenter();
            mouse.setMuted(true);
            mouse.recenter();
        });
        SystemClock.sleep(100);
        test.runOnMainSync(() -> require(reports.size() == 1, "recenter continued in hands mode"));
    }

    private static void checkTouchDuringRotation(Instrumentation test, PointerSettings settings) {
        List<int[]> reports = new ArrayList<>();
        test.runOnMainSync(() -> {
            PhoneMouse mouse = new PhoneMouse(new Handler(Looper.getMainLooper()), (b, x, y, w, pan) ->
                    reports.add(new int[]{b, x, y}));
            PhoneTrackpad pad = new PhoneTrackpad(test.getTargetContext(), mouse, action -> {
                throw new AssertionError("Unexpected navigation during aiming");
            }, null);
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
                && settings.stability() == (phone ? 3 : 2) && settings.thumbSpeed() == (phone ? 10 : 4), "wrong device defaults");
        if (phone) require(settings.profile().equals(PointerTuning.PHONE_DEFAULT), "phone and remote reset defaults differ");
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
