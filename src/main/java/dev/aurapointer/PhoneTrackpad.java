package dev.aurapointer;

import android.content.Context;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import java.util.function.Consumer;

/** A relative touchpad. Output is serialized with gyroscope input by the pointer service. */
final class PhoneTrackpad extends View {
    interface Output { void send(int buttons, int x, int y, int wheel); }
    private final Output output;
    private final Consumer<AuraNavigation> navigate;
    private final PointerSettings settings;
    private final float density;
    private final int slop;
    private float startX, startY, lastX, lastY, remainderX, remainderY, scrollRemainder;
    private boolean touching, moved, held, multi;
    private int edge;
    private boolean threeFinger, navigationConsumed;
    private float threeX, threeY, thumbGain;
    private final Runnable hold = this::beginHold;

    PhoneTrackpad(Context context, Output output, Consumer<AuraNavigation> navigate) {
        super(context);
        this.output = output;
        this.navigate = navigate;
        settings = new PointerSettings(context);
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
        edge = 0;
        output.send(1, 0, 0, 0);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    }

    void cancelGesture() {
        removeCallbacks(hold);
        if (held) output.send(0, 0, 0, 0);
        touching = moved = held = multi = false;
        threeFinger = navigationConsumed = false;
        edge = 0;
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
                thumbGain = 1.6f * settings.thumbSpeed() / 4f;
                if (getWidth() > 0) {
                    float band = Math.min(28 * density, getWidth() / 5f);
                    edge = x < band ? 1 : x > getWidth() - band ? -1 : 0;
                }
                setPressed(true);
                postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                removeCallbacks(hold);
                if (held) output.send(0, 0, 0, 0);
                held = false;
                multi = true;
                edge = 0;
                if (e.getPointerCount() == 3 && !threeFinger) {
                    threeFinger = true;
                    threeY = centroidY(e, -1);
                    threeX = (x + e.getX(1) + e.getX(2)) / 3f;
                } else if (e.getPointerCount() > 3) navigationConsumed = true;
                scrollRemainder = 0;
                lastY = centroidY(e, -1);
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                if (threeFinger) {
                    checkThreeFingers(e);
                    navigationConsumed = true;
                }
                lastY = centroidY(e, e.getActionIndex());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (navigationConsumed) return true;
                if (threeFinger) {
                    checkThreeFingers(e);
                } else if (multi && e.getPointerCount() == 2) {
                    float center = centroidY(e, -1);
                    scrollRemainder += (center - lastY) / (density * 22);
                    lastY = center;
                    int wheel = (int) scrollRemainder;
                    scrollRemainder -= wheel;
                    if (wheel != 0) output.send(0, 0, 0, wheel);
                } else if (!multi && !edgeSwipe(x, y)) {
                    moveFinger(x, y);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (!multi && !navigationConsumed) {
                    edgeSwipe(x, y);
                    if (!navigationConsumed) moveFinger(x, y);
                    if (!navigationConsumed && touching && !held && !moved) performClick();
                }
                cancelGesture();
                return true;
            case MotionEvent.ACTION_CANCEL:
                cancelGesture();
                return true;
            default: return true;
        }
    }

    private void checkThreeFingers(MotionEvent e) {
        if (navigationConsumed || e.getPointerCount() != 3) return;
        float dy = centroidY(e, -1) - threeY;
        float dx = (e.getX() + e.getX(1) + e.getX(2)) / 3f - threeX;
        if (Math.abs(dy) >= 48 * density && Math.abs(dy) > 1.5f * Math.abs(dx)) {
            navigationConsumed = true;
            navigate.accept(dy < 0 ? AuraNavigation.RECENTS : AuraNavigation.QUICK_SETTINGS);
        }
    }

    private boolean edgeSwipe(float x, float y) {
        if (navigationConsumed) return true;
        if (edge == 0) return false;
        float inward = (x - startX) * edge, vertical = Math.abs(y - startY);
        if (Math.max(Math.abs(inward), vertical) <= slop) return true;
        removeCallbacks(hold);
        if (inward <= 1.5f * vertical) { edge = 0; return false; }
        if (inward >= 48 * density) {
            navigationConsumed = true;
            navigate.accept(AuraNavigation.BACK);
        }
        return true;
    }

    private void moveFinger(float x, float y) {
        if (!touching || (!held && !moved && Math.hypot(x - startX, y - startY) <= slop)) return;
        moved = true;
        removeCallbacks(hold);
        remainderX += (x - lastX) / density * thumbGain;
        remainderY += (y - lastY) / density * thumbGain;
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
