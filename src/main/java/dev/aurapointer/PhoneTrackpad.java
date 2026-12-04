package dev.aurapointer;

import android.content.Context;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/** A relative touchpad. Output is serialized with gyroscope input by the pointer service. */
final class PhoneTrackpad extends View {
    interface Output { void send(int buttons, int x, int y, int wheel); }
    private final Output output;
    private final float density;
    private final int slop;
    private float startX, startY, lastX, lastY, remainderX, remainderY, scrollRemainder;
    private boolean touching, moved, held, multi;
    private final Runnable hold = this::beginHold;

    PhoneTrackpad(Context context, Output output) {
        super(context);
        this.output = output;
        density = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setBackgroundResource(R.drawable.pointer_panel);
        setContentDescription("Aura trackpad");
        setClickable(true);
        setFocusable(true);
    }

    private void beginHold() {
        if (!touching || multi || moved || held) return;
        held = true;
        output.send(1, 0, 0, 0);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    }

    void cancelGesture() {
        removeCallbacks(hold);
        if (held) output.send(0, 0, 0, 0);
        touching = moved = held = multi = false;
        remainderX = remainderY = scrollRemainder = 0;
        setPressed(false);
    }

    @Override public boolean performClick() {
        super.performClick();
        if (!isEnabled()) return false;
        output.send(1, 0, 0, 0);
        output.send(0, 0, 0, 0);
        return true;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return false;
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                cancelGesture();
                touching = true;
                startX = lastX = x;
                startY = lastY = y;
                setPressed(true);
                postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                removeCallbacks(hold);
                if (held) output.send(0, 0, 0, 0);
                held = false;
                multi = true;
                scrollRemainder = 0;
                lastY = centroidY(e, -1);
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                lastY = centroidY(e, e.getActionIndex());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (multi && e.getPointerCount() >= 2) {
                    float center = centroidY(e, -1);
                    scrollRemainder += (center - lastY) / (density * 22);
                    lastY = center;
                    int wheel = (int) scrollRemainder;
                    scrollRemainder -= wheel;
                    if (wheel != 0) output.send(0, 0, 0, wheel);
                } else if (!multi) {
                    moveFinger(x, y);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (!multi) moveFinger(x, y);
                if (touching && !held && !moved && !multi) performClick();
                cancelGesture();
                return true;
            case MotionEvent.ACTION_CANCEL:
                cancelGesture();
                return true;
            default: return true;
        }
    }

    private void moveFinger(float x, float y) {
        if (!touching || (!held && !moved && Math.hypot(x - startX, y - startY) <= slop)) return;
        moved = true;
        removeCallbacks(hold);
        remainderX += (x - lastX) / density * 1.6f;
        remainderY += (y - lastY) / density * 1.6f;
        lastX = x;
        lastY = y;
        int dx = (int) remainderX, dy = (int) remainderY;
        remainderX -= dx;
        remainderY -= dy;
        if (dx != 0 || dy != 0) output.send(held ? 1 : 0, dx, dy, 0);
    }

    private static float centroidY(MotionEvent e, int skip) {
        float total = 0;
        for (int i = 0; i < e.getPointerCount(); i++) if (i != skip) total += e.getY(i);
        return total / (e.getPointerCount() - (skip < 0 ? 0 : 1));
    }

    @Override protected void onDetachedFromWindow() {
        cancelGesture();
        super.onDetachedFromWindow();
    }
}
