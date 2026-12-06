package dev.aurapointer;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import java.util.ArrayList;

/** Exercises Android touch event transitions on a real, attached trackpad view. */
final class PhoneTrackpadCheck {
    private final ArrayList<int[]> reports = new ArrayList<>();
    private final ArrayList<AuraNavigation> navigation = new ArrayList<>();
    private final ArrayList<Float> spans = new ArrayList<>();
    private PhoneTrackpad pad;
    private long downTime;

    static void run(Instrumentation test) {
        PhoneTrackpadCheck check = new PhoneTrackpadCheck();
        Activity activity = test.startActivitySync(new Intent(test.getTargetContext(), SettingsActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Bundle result = new Bundle();
        try {
            test.runOnMainSync(() -> {
                check.pad = new PhoneTrackpad(activity, (b, x, y, w, pan) -> check.reports.add(new int[]{b,x,y,w,pan}), check.navigation::add, check.spans::add);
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
            test.runOnMainSync(check::checkTwoFingers);
            test.runOnMainSync(check::checkNavigation);
            test.runOnMainSync(check::checkProtectedEdges);
            test.runOnMainSync(check::checkThumbSpeed);
            test.runOnMainSync(check::checkScrollSpeed);
            test.runOnMainSync(check::checkScrollDirection);
            result.putString("phone-trackpad", "Pointer, right-click, scroll, pinch in and out, scoped gesture exclusions and navigation passed");
        } catch (RuntimeException error) {
            result.putString("error", error.toString());
        } finally {
            test.runOnMainSync(activity::finish);
        }
        test.finish(result.containsKey("error") ? Activity.RESULT_CANCELED : Activity.RESULT_OK, result);
    }

    private int buttons(int index) { return reports.get(index)[0]; }
    private void checkTwoFingers() {
        reports.clear();
        one(MotionEvent.ACTION_DOWN, 80, 300);
        two(MotionEvent.ACTION_POINTER_DOWN | (1 << 8), 300);
        two(MotionEvent.ACTION_POINTER_UP, 300);
        // Last remaining contact has ID 1 after the first finger lifts.
        contactEvent(MotionEvent.ACTION_UP, new int[]{1}, new float[]{180}, 300);
        require(reports.size() == 2 && buttons(0) == 2 && buttons(1) == 0, "right-click once, either lift order");
        reports.clear();
        int slop = ViewConfiguration.get(pad.getContext()).getScaledTouchSlop();
        int left = 120, right = left + 4 * slop + 100;
        for (int delta : new int[]{3 * slop + 16, -3 * slop - 16}) {
            one(MotionEvent.ACTION_DOWN, left, 300);
            contactEvent(MotionEvent.ACTION_POINTER_DOWN | (1 << 8), new int[]{0,1}, new float[]{left,right}, 300);
            contactEvent(MotionEvent.ACTION_MOVE, new int[]{1,0}, new float[]{right + delta / 2, left - delta / 2}, 302);
            contactEvent(MotionEvent.ACTION_POINTER_UP | (1 << 8), new int[]{1,0}, new float[]{right + delta / 2, left - delta / 2}, 302);
            contactEvent(MotionEvent.ACTION_UP, new int[]{1}, new float[]{right + delta / 2}, 302);
            require(spans.size() >= 3 && (spans.get(1) - spans.get(0)) * delta > 0
                    && spans.get(spans.size()-1) == 0 && reports.isEmpty(), "pinch "+delta+" spans="+spans+" reports="+reports.size()+" slop="+ViewConfiguration.get(pad.getContext()).getScaledTouchSlop());
            spans.clear();
        }
        one(MotionEvent.ACTION_DOWN, 80, 300);
        two(MotionEvent.ACTION_POINTER_DOWN | (1 << 8), 300);
        two(MotionEvent.ACTION_POINTER_UP | (1 << 8), 300);
        one(MotionEvent.ACTION_MOVE, 230, 300);
        one(MotionEvent.ACTION_UP, 80, 300);
        require(reports.isEmpty(), "moving the remaining finger cancels right-click");
        one(MotionEvent.ACTION_DOWN, 80, 300);
        two(MotionEvent.ACTION_POINTER_DOWN | (1 << 8), 300);
        contactEvent(MotionEvent.ACTION_MOVE, new int[]{0,1}, new float[]{80 - 2*slop,180 + 2*slop}, 300);
        two(MotionEvent.ACTION_CANCEL, 300);
        require(!spans.isEmpty() && spans.get(spans.size()-1) == 0 && reports.isEmpty(), "cancel lifts both pinch contacts");
    }
    private void checkThumbSpeed() {
        PointerSettings settings = new PointerSettings(pad.getContext());
        int before = settings.thumbSpeed();
        int[] travel = new int[2], wheel = new int[2];
        try {
            for (int i = 0; i < 2; i++) {
                settings.setThumbSpeed(4 * (i + 1));
                reports.clear();
                float x = pad.getWidth() / 2f;
                one(MotionEvent.ACTION_DOWN, x, 200);
                one(MotionEvent.ACTION_UP, x + 160, 200);
                travel[i] = reports.get(0)[1];
                reports.clear();
                one(MotionEvent.ACTION_DOWN, 80, 80);
                two(MotionEvent.ACTION_POINTER_DOWN | (1 << 8), 80);
                two(MotionEvent.ACTION_MOVE, 440);
                wheel[i] = reports.get(0)[3];
                pad.cancelGesture();
            }
            require(travel[0] > 0 && Math.abs(2 * travel[0] - travel[1]) <= 1 && wheel[0] == wheel[1],
                    "doubling thumb speed doubles pointer travel without changing scroll");
        } finally { settings.setThumbSpeed(before); }
    }
    private void checkScrollSpeed() {
        PointerSettings settings = new PointerSettings(pad.getContext());
        int previous = settings.scrollSpeed();
        int[] wheel = new int[2];
        try {
            for (int i = 0; i < 2; i++) {
                settings.setScrollSpeed(4 * (i + 1));
                reports.clear();
                one(MotionEvent.ACTION_DOWN, 80, 80);
                two(MotionEvent.ACTION_POINTER_DOWN | (1 << 8), 80);
                two(MotionEvent.ACTION_MOVE, 440);
                wheel[i] = reports.get(0)[3];
                pad.cancelGesture();
            }
            require(wheel[0] > 0 && Math.abs(wheel[1] - 2 * wheel[0]) <= 1,
                    "doubling Bluetooth scroll speed doubles wheel travel");
        } finally { settings.setScrollSpeed(previous); }
    }

    private void checkScrollDirection() {
        PointerSettings settings = new PointerSettings(pad.getContext());
        boolean previous = settings.reverseScroll();
        try {
            for (boolean reverse : new boolean[]{false, true}) {
                settings.setReverseScroll(reverse);
                require(new PointerSettings(pad.getContext()).reverseScroll() == reverse, "persist scroll direction");
                for (int dx : new int[]{-200, 0, 200}) {
                    reports.clear();
                    one(MotionEvent.ACTION_DOWN, 80, 300);
                    two(MotionEvent.ACTION_POINTER_DOWN | (1 << 8), 300);
                    int dy = dx == 0 ? 200 : 0;
                    int[] ids = {0, 1};
                    float[] xs = {80+dx, 180+dx};
                    contactEvent(MotionEvent.ACTION_MOVE, ids, xs, 300+dy);
                    contactEvent(MotionEvent.ACTION_POINTER_UP | (1 << 8), ids, xs, 300+dy);
                    one(MotionEvent.ACTION_UP, 80+dx, 300+dy);
                    require(reports.size() == 1, "single two-finger scroll");
                    int[] frame = reports.get(0);
                    int sign = reverse ? -1 : 1;
                    require(frame[0] == 0 && frame[1] == 0 && frame[2] == 0
                            && Integer.signum(frame[3]) == sign * Integer.signum(dy)
                            && Integer.signum(frame[4]) == sign * Integer.signum(dx), "scroll axes and direction");
                }
            }
        } finally { settings.setReverseScroll(previous); reports.clear(); }
    }

    private void checkNavigation() {
        reports.clear();
        for (boolean left : new boolean[]{true, false}) {
            float start = left ? 1 : pad.getWidth() - 1;
            float end = start + (left ? 1 : -1) * 75 * pad.getResources().getDisplayMetrics().density;
            one(MotionEvent.ACTION_DOWN, start, 100);
            one(MotionEvent.ACTION_MOVE, end, 100);
            one(MotionEvent.ACTION_UP, end, 100);
        }
        for (int direction : new int[]{-1, 1}) {
            float end = 500 + direction * 250;
            one(MotionEvent.ACTION_DOWN, 80, 500);
            two(MotionEvent.ACTION_POINTER_DOWN | (1 << 8), 500);
            fingers(MotionEvent.ACTION_POINTER_DOWN | (2 << 8), 3, 500);
            fingers(MotionEvent.ACTION_MOVE, 3, end);
            fingers(MotionEvent.ACTION_MOVE, 3, end + direction * 10);
            fingers(MotionEvent.ACTION_POINTER_UP | (2 << 8), 3, end);
            two(MotionEvent.ACTION_MOVE, end + 100);
            two(MotionEvent.ACTION_POINTER_UP | (1 << 8), end);
            one(MotionEvent.ACTION_UP, 80, end);
        }
        require(reports.isEmpty() && navigation.equals(java.util.Arrays.asList(AuraNavigation.BACK, AuraNavigation.BACK,
                AuraNavigation.RECENTS, AuraNavigation.QUICK_SETTINGS)), "one action per gesture without mouse input");
    }

    private void checkProtectedEdges() {
        java.util.List<Rect> zones = pad.getSystemGestureExclusionRects();
        require(zones.size() == 2, "two protected edges on active pad");
        Rect left = zones.get(0), right = zones.get(1);
        require(left.left == 0 && right.right == pad.getWidth() && left.right < right.left
                && left.top > 0 && left.bottom < pad.getHeight()
                && left.height() <= 2 * Math.round(80 * pad.getResources().getDisplayMetrics().density),
                "only a short part of each edge is reserved");
        reports.clear();
        navigation.clear();
        for (Rect zone : zones) {
            for (int sign : new int[]{-1, 1}) {
                int x = zone.centerX(), y = zone.centerY(), end = y + sign * zone.height();
                one(MotionEvent.ACTION_DOWN, x, y);
                int before = navigation.size();
                one(MotionEvent.ACTION_MOVE, x, end);
                require(navigation.size() == before, "navigation waits for release");
                one(MotionEvent.ACTION_UP, x, end);
                require(navigation.size() == before + 1 && navigation.get(before) ==
                        (sign < 0 ? AuraNavigation.RECENTS : AuraNavigation.QUICK_SETTINGS), "single-finger side swipe");
            }
        }
        navigation.clear();
        int x = left.centerX(), y = left.centerY();
        one(MotionEvent.ACTION_DOWN, x, y);
        one(MotionEvent.ACTION_MOVE, x, y + left.height());
        one(MotionEvent.ACTION_CANCEL, x, y + left.height());
        one(MotionEvent.ACTION_DOWN, 80, 500);
        two(MotionEvent.ACTION_POINTER_DOWN | (1 << 8), 500);
        fingers(MotionEvent.ACTION_POINTER_DOWN | (2 << 8), 3, 500);
        fingers(MotionEvent.ACTION_MOVE, 3, 100);
        fingers(MotionEvent.ACTION_CANCEL, 3, 100);
        one(MotionEvent.ACTION_UP, 80, 100);
        require(reports.isEmpty() && navigation.isEmpty(), "intercepted gestures emit no mouse or navigation action");
        pad.setEnabled(false);
        require(pad.getSystemGestureExclusionRects().isEmpty(), "hands mode releases edges");
        pad.setEnabled(true);
        require(pad.getSystemGestureExclusionRects().equals(zones), "active pad reclaims its edges");
    }
    private void require(boolean ok, String gesture) {
        if (!ok) throw new IllegalStateException("Unexpected reports for " + gesture);
    }
    private void one(int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) downTime = now;
        dispatch(MotionEvent.obtain(downTime, now, action, x, y, 0));
    }
    private void two(int action, float y) {
        fingers(action, 2, y);
    }
    private void fingers(int action, int count, float y) {
        int[] ids = new int[count];
        float[] xs = new float[count];
        for (int i = 0; i < count; i++) { ids[i] = i; xs[i] = 80 + 100 * i; }
        contactEvent(action, ids, xs, y);
    }
    private void contactEvent(int action, int[] ids, float[] xs, float y) {
        int count = ids.length;
        MotionEvent.PointerProperties[] fingers = new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] points = new MotionEvent.PointerCoords[count];
        for (int i = 0; i < count; i++) {
            fingers[i] = new MotionEvent.PointerProperties();
            fingers[i].id = ids[i];
            fingers[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            points[i] = new MotionEvent.PointerCoords();
            points[i].x = xs[i];
            points[i].y = y;
        }
        dispatch(MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, count, fingers, points,
                0, 0, 1, 1, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0));
    }
    private void dispatch(MotionEvent event) {
        try { pad.dispatchTouchEvent(event); } finally { event.recycle(); }
    }
}
