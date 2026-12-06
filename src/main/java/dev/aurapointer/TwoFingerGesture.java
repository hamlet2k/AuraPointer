package dev.aurapointer;

import android.view.MotionEvent;

/** Keeps a two-finger tap, scroll and pinch mutually exclusive until both fingers lift. */
final class TwoFingerGesture {
    interface Pinch {
        /** Span in dp. Zero lifts both contacts on the receiver. */
        void span(float distance);
    }
    interface Scroll { void move(float dx, float dy); }
    private final Scroll scroll;
    private enum Mode { IDLE, DECIDING, SCROLL, PINCH, LIFTING }
    private final int slop;
    private final float density;
    private final Pinch pinch;
    private Mode mode = Mode.IDLE;
    private int first, second, remaining;
    private float x1, y1, x2, y2, initialSpan, previousX, previousY, liftX, liftY;
    private boolean canTap;

    TwoFingerGesture(int slop, float density, Pinch pinch, Scroll scroll) {
        this.slop = slop;
        this.density = density;
        this.pinch = pinch;
        this.scroll = scroll;
    }

    void start(MotionEvent e, boolean tapAllowed) {
        reset();
        first = e.getPointerId(0);
        second = e.getPointerId(1);
        x1 = e.getX(0);
        y1 = e.getY(0);
        x2 = e.getX(1);
        y2 = e.getY(1);
        initialSpan = (float)Math.hypot(x2 - x1, y2 - y1);
        previousX = (x1 + x2) / 2;
        previousY = (y1 + y2) / 2;
        canTap = tapAllowed;
        mode = Mode.DECIDING;
    }

    void move(MotionEvent e) {
        if (mode == Mode.IDLE) return;
        if (mode == Mode.LIFTING) {
            int i = e.findPointerIndex(remaining);
            if (i < 0 || Math.hypot(e.getX(i) - liftX, e.getY(i) - liftY) > slop) canTap = false;
            return;
        }
        int a = e.findPointerIndex(first), b = e.findPointerIndex(second);
        if (a < 0 || b < 0) { reset(); return; }
        float ax = e.getX(a), ay = e.getY(a), bx = e.getX(b), by = e.getY(b);
        float centerX = (ax + bx) / 2, centerY = (ay + by) / 2;
        float span = (float)Math.hypot(ax - bx, ay - by);
        if (mode == Mode.DECIDING) {
            double translation = Math.hypot(centerX - previousX, centerY - previousY);
            float spread = Math.abs(span - initialSpan);
            if (pinch != null && spread > slop && spread > 1.5 * translation) {
                canTap = false;
                mode = Mode.PINCH;
                pinch.span(Math.max(1, initialSpan / density));
            } else {
                if (Math.max(Math.hypot(ax - x1, ay - y1), Math.hypot(bx - x2, by - y2)) > slop) canTap = false;
                if (translation > slop && translation >= spread * 0.85) mode = Mode.SCROLL;
            }
        }
        if (mode == Mode.PINCH) pinch.span(Math.max(1, span / density));
        if (mode != Mode.SCROLL) return;
        scroll.move(centerX - previousX, centerY - previousY);
        previousX = centerX;
        previousY = centerY;
    }

    void lift(MotionEvent e) {
        if (mode == Mode.IDLE || mode == Mode.LIFTING) return;
        if (mode == Mode.PINCH) pinch.span(0);
        int index = 1 - e.getActionIndex();
        remaining = e.getPointerId(index);
        liftX = e.getX(index);
        liftY = e.getY(index);
        mode = Mode.LIFTING;
    }

    boolean tapped(MotionEvent e) {
        move(e);
        return mode == Mode.LIFTING && canTap && e.getEventTime() - e.getDownTime() <= 300;
    }

    void reset() {
        if (mode == Mode.PINCH) pinch.span(0);
        mode = Mode.IDLE;
        canTap = false;
    }
}
