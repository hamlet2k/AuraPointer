package dev.aurapointer;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/** A relative touchpad. Output is serialized with gyroscope input by the pointer service. */
final class PhoneTrackpad extends View {
    interface Output { void send(int buttons, int x, int y, int wheel); }
    private final Output output;
    private final Consumer<AuraNavigation> navigate;
    private final PointerSettings settings;
    private final float density;
    private final int slop;
    private final Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect leftZone = new Rect(), rightZone = new Rect();
    private float startX, startY, lastX, lastY, remainderX, remainderY, scrollRemainder;
    private boolean touching, moved, held, multi;
    private int edge;
    private boolean startedOnMark;
    private boolean threeFinger, navigationConsumed;
    private AuraNavigation pendingNavigation;
    private float threeX, threeY, thumbGain, scrollGain = 1f;
    private final Runnable hold = this::beginHold;

    PhoneTrackpad(Context context, Output output, Consumer<AuraNavigation> navigate) {
        super(context);
        this.output = output;
        this.navigate = navigate;
        settings = new PointerSettings(context);
        density = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        mark.setColor(context.getColor(R.color.mint));
        mark.setAlpha(175);
        setBackgroundResource(R.drawable.pointer_panel);
        setContentDescription("Aura trackpad");
        setClickable(true);
        setFocusable(true);
    }

    private void updateGestureZones() {
        if (leftZone == null) return; // View can deliver visibility callbacks during construction.
        int w = getWidth(), h = getHeight();
        WindowInsets insets = getRootWindowInsets();
        int leftInset = insets == null ? 0 : insets.getSystemGestureInsets().left;
        int rightInset = insets == null ? 0 : insets.getSystemGestureInsets().right;
        int half = Math.min(Math.round(80 * density), h / 3);
        int top = h / 2 - half, bottom = h / 2 + half;
        int inner = Math.round(16 * density), minimum = Math.round(32 * density);
        leftZone.set(0, top, Math.min(w / 5, Math.max(minimum, leftInset + inner)), bottom);
        rightZone.set(w - Math.min(w / 5, Math.max(minimum, rightInset + inner)), top, w, bottom);
        List<Rect> requested = isEnabled() && isShown() && hasWindowFocus() && !leftZone.isEmpty()
                ? Arrays.asList(new Rect(leftZone), new Rect(rightZone)) : Collections.emptyList();
        if (!requested.equals(getSystemGestureExclusionRects())) setSystemGestureExclusionRects(requested);
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateGestureZones();
    }

    @Override public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        updateGestureZones();
        return super.onApplyWindowInsets(insets);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        updateGestureZones();
        if (!focused) cancelGesture();
    }

    @Override protected void onVisibilityChanged(View view, int visibility) {
        super.onVisibilityChanged(view, visibility);
        updateGestureZones();
    }

    @Override public void setEnabled(boolean enabled) {
        if (enabled == isEnabled()) return;
        super.setEnabled(enabled);
        if (!enabled && touching) cancelGesture();
        updateGestureZones();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!isEnabled() || leftZone.isEmpty()) return;
        float halfWidth = 2 * density;
        // Put the marks inside the touch surface so they also work away from the system edge.
        float left = leftZone.right - 6 * density, right = rightZone.left + 6 * density;
        canvas.drawRoundRect(left - halfWidth, leftZone.top, left + halfWidth, leftZone.bottom, halfWidth, halfWidth, mark);
        canvas.drawRoundRect(right - halfWidth, rightZone.top, right + halfWidth, rightZone.bottom, halfWidth, halfWidth, mark);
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
        pendingNavigation = null;
        startedOnMark = false;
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
        if ((e.getFlags() & MotionEvent.FLAG_CANCELED) != 0 || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            cancelGesture();
            return true;
        }
        if (e.getActionMasked() != MotionEvent.ACTION_DOWN && !touching) return false;
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                cancelGesture();
                touching = true;
                startX = lastX = x;
                startY = lastY = y;
                thumbGain = 1.6f * settings.thumbSpeed() / 4f;
                scrollGain = PointerService.session.started() ? 1f : settings.scrollSpeed() / 4f;
                startedOnMark = leftZone.contains((int)x, (int)y) || rightZone.contains((int)x, (int)y);
                if (startedOnMark) {
                    edge = x < getWidth() / 2f ? 1 : -1;
                } else if (getWidth() > 0) {
                    float band = Math.min(28 * density, getWidth() / 5f);
                    edge = x < band ? 1 : x > getWidth() - band ? -1 : 0;
                }
                setPressed(true);
                postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                removeCallbacks(hold);
                pendingNavigation = null;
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
                    scrollRemainder += scrollGain * (center - lastY) / (density * 22);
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
                AuraNavigation completed = pendingNavigation;
                cancelGesture();
                if (completed != null) navigate.accept(completed);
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
            pendingNavigation = dy < 0 ? AuraNavigation.RECENTS : AuraNavigation.QUICK_SETTINGS;
        }
    }

    private boolean edgeSwipe(float x, float y) {
        if (navigationConsumed) return true;
        if (edge == 0) return false;
        float inward = (x - startX) * edge, vertical = Math.abs(y - startY);
        if (Math.max(Math.abs(inward), vertical) <= slop) return true;
        removeCallbacks(hold);
        if (startedOnMark && vertical > 1.5f * Math.abs(inward)) {
            if (vertical >= 48 * density) {
                navigationConsumed = true;
                pendingNavigation = y < startY ? AuraNavigation.RECENTS : AuraNavigation.QUICK_SETTINGS;
            }
            return true;
        }
        if (inward <= 1.5f * vertical) { edge = 0; return false; }
        if (inward >= 48 * density) {
            navigationConsumed = true;
            pendingNavigation = AuraNavigation.BACK;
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
        setSystemGestureExclusionRects(Collections.emptyList());
        super.onDetachedFromWindow();
    }
}
