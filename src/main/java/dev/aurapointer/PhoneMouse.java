package dev.aurapointer;

import android.os.Handler;

/** Adds relative wrist and touch travel into the same mouse report on the sensor worker. */
final class PhoneMouse implements PhoneTrackpad.Output {
    private final Handler worker;
    private final PhoneTrackpad.Output output;
    private final Runnable frame = this::flush;
    // Reproduce a short side-to-side mouse shake for the Aura's native cursor recovery.
    // Each cycle has zero total travel and carries no button or wheel input.
    private static final int[] SHAKE_DELTAS = {48, 96, 48, -48, -96, -48};
    private final Runnable shake = this::shakeStep;
    private int shakeIndex = -1;
    private int buttons, x, y, wheel, pan;
    private boolean scheduled, muted;

    PhoneMouse(Handler worker, PhoneTrackpad.Output output) {
        this.worker = worker;
        this.output = output;
    }

    void aim(int dx, int dy) {
        if (shakeIndex < 0) send(buttons, dx, dy, 0);
    }

    void recenter() {
        if (muted || buttons != 0 || shakeIndex >= 0) return;
        clearFrame();
        shakeIndex = 0;
        shakeStep();
    }

    private void shakeStep() {
        output.send(0, SHAKE_DELTAS[shakeIndex % SHAKE_DELTAS.length], 0, 0);
        if (++shakeIndex < 4 * SHAKE_DELTAS.length) worker.postDelayed(shake, 18);
        else shakeIndex = -1;
    }

    private void cancelShake() {
        if (shakeIndex < 0) return;
        worker.removeCallbacks(shake);
        shakeIndex = -1;
    }

    @Override public void send(int pressed, int dx, int dy, int scroll, int horizontal) {
        if (muted) return;
        cancelShake();
        if (pressed != buttons) {
            // Movement before a press or release belongs to the previous button state.
            flush();
            buttons = pressed;
            output.send(buttons, dx, dy, scroll, horizontal);
            return;
        }
        x += dx;
        y += dy;
        wheel += scroll;
        pan += horizontal;
        if (!scheduled && (x != 0 || y != 0 || wheel != 0 || pan != 0)) {
            scheduled = true;
            worker.postDelayed(frame, 12);
        }
    }

    private void flush() {
        int dx = x, dy = y, scroll = wheel, horizontal = pan;
        clearFrame();
        if (dx != 0 || dy != 0 || scroll != 0 || horizontal != 0) output.send(buttons, dx, dy, scroll, horizontal);
    }

    private void clearFrame() {
        if (scheduled) worker.removeCallbacks(frame);
        scheduled = false;
        x = y = wheel = pan = 0;
    }

    void setMuted(boolean value) {
        muted = value;
        cancelShake();
        clearFrame();
        if (buttons != 0) {
            buttons = 0;
            output.send(0, 0, 0, 0);
        }
    }
}
