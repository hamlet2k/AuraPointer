package dev.aurapointer;

import android.os.Handler;

/** Adds relative wrist and touch travel into the same mouse report on the sensor worker. */
final class PhoneMouse implements PhoneTrackpad.Output {
    private final Handler worker;
    private final PhoneTrackpad.Output output;
    private final Runnable frame = this::flush;
    private int buttons, x, y, wheel;
    private boolean scheduled, muted;

    PhoneMouse(Handler worker, PhoneTrackpad.Output output) {
        this.worker = worker;
        this.output = output;
    }

    void aim(int dx, int dy) { send(buttons, dx, dy, 0); }

    @Override public void send(int pressed, int dx, int dy, int scroll) {
        if (muted) return;
        if (pressed != buttons) {
            // Movement before a press or release belongs to the previous button state.
            flush();
            buttons = pressed;
            output.send(buttons, dx, dy, scroll);
            return;
        }
        x += dx;
        y += dy;
        wheel += scroll;
        if (!scheduled && (x != 0 || y != 0 || wheel != 0)) {
            scheduled = true;
            worker.postDelayed(frame, 12);
        }
    }

    private void flush() {
        int dx = x, dy = y, scroll = wheel;
        clearFrame();
        if (dx != 0 || dy != 0 || scroll != 0) output.send(buttons, dx, dy, scroll);
    }

    private void clearFrame() {
        if (scheduled) worker.removeCallbacks(frame);
        scheduled = false;
        x = y = wheel = 0;
    }

    void setMuted(boolean value) {
        muted = value;
        clearFrame();
        if (buttons != 0) {
            buttons = 0;
            output.send(0, 0, 0, 0);
        }
    }
}
