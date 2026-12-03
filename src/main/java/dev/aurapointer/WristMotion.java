package dev.aurapointer;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

/** Relative mouse reports from the puck's forward axis, shared by both transports. */
public final class WristMotion implements SensorEventListener {
    public interface Sink { void move(int dx, int dy); }

    private final PointerSettings settings;
    private final Sink sink;
    private final float[] rotation = new float[9];
    private long previousTime;
    private double previousYaw, previousPitch;
    private double remainderX, remainderY;
    private volatile int sampleCount;

    public WristMotion(PointerSettings settings, Sink sink) {
        this.settings = settings;
        this.sink = sink;
    }

    public int samples() { return sampleCount; }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    @Override public void onSensorChanged(SensorEvent event) {
        sampleCount++;
        SensorManager.getRotationMatrixFromVector(rotation, event.values);
        double horizontal = Math.hypot(rotation[1], rotation[4]);
        double yaw = Math.atan2(rotation[1], rotation[4]);
        double pitch = Math.atan2(rotation[7], horizontal);
        long gap = event.timestamp - previousTime;
        boolean canAim = horizontal >= .15;
        if (canAim && previousTime != 0 && gap > 0 && gap < 150_000_000L) {
            double turn = yaw - previousYaw;
            double yawDelta = Math.atan2(Math.sin(turn), Math.cos(turn));
            double pitchDelta = pitch - previousPitch;
            double gain = settings.countsPerRadian(Math.hypot(yawDelta, pitchDelta) * 1e9 / gap);
            remainderX += gain * yawDelta;
            remainderY -= gain * pitchDelta;
            int dx = (int) remainderX;
            int dy = (int) remainderY;
            remainderX -= dx;
            remainderY -= dy;
            sendMotion(dx, dy);
        } else {
            remainderX = 0;
            remainderY = 0;
        }
        previousTime = canAim ? event.timestamp : 0;
        previousYaw = yaw;
        previousPitch = pitch;
    }

    private void sendMotion(int dx, int dy) {
        if (dx == 0 && dy == 0) return;
        // The test mouse accepts signed 8-bit axes. Split fast turns without
        // distorting their direction, and bound discontinuities to four reports.
        int largest = Math.max(Math.abs(dx), Math.abs(dy));
        if (largest > 4 * 127) {
            dx = (int) Math.round(dx * (4.0 * 127 / largest));
            dy = (int) Math.round(dy * (4.0 * 127 / largest));
            largest = 4 * 127;
        }
        for (int left = (largest + 126) / 127; left > 0; left--) {
            int x = dx / left;
            int y = dy / left;
            sink.move(x, y);
            dx -= x;
            dy -= y;
        }
    }
}
