package dev.aurapointer;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import java.util.function.Consumer;

/** Relative mouse reports from the puck's forward axis, shared by both transports. */
public final class WristMotion implements SensorEventListener {
    public interface Sink { void move(int dx, int dy); }

    private final PointerSettings settings;
    private final Sink sink;
    private final Consumer<Boolean> pauseChanged;
    private final FlipGesture flip = new FlipGesture();
    private boolean paused, suspended;
    private final float[] rotation = new float[9];
    private long previousTime;
    private double previousYaw, previousPitch;
    private double remainderX, remainderY;
    // Radial wrist travel absorbed around a target, in radians.
    private static final double[] HOLD_RADIUS = {0, Math.toRadians(.13), Math.toRadians(.32), Math.toRadians(.65)};
    private static final double[] SLOW_RESPONSE_SECONDS = {0, .018, .036, .055};
    private double lagYaw, lagPitch, heldYaw, heldPitch;
    private boolean reanchorAfterTurn;
    private long quietNanos;
    private int previousLevel = -1;
    private volatile int sampleCount;

    public WristMotion(PointerSettings settings, Sink sink) {
        this(settings, sink, null);
    }

    WristMotion(PointerSettings settings, Sink sink, Consumer<Boolean> pauseChanged) {
        this.settings = settings;
        this.sink = sink;
        this.pauseChanged = pauseChanged;
    }

    public int samples() { return sampleCount; }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    @Override public void onSensorChanged(SensorEvent event) {
        sampleCount++;
        rotationVector(event.timestamp, event.values);
    }

    void rotationVector(long timestamp, float[] values) {
        if (suspended) return;
        SensorManager.getRotationMatrixFromVector(rotation, values);
        double horizontal = Math.hypot(rotation[1], rotation[4]);
        double yaw = Math.atan2(rotation[1], rotation[4]);
        double pitch = Math.atan2(rotation[7], horizontal);
        // Matrix element 8 is the vertical component of the puck's screen-facing Z axis.
        orientation(timestamp, yaw, pitch, horizontal >= .15, rotation[8]);
    }

    void setSuspended(boolean value) {
        suspended = value;
        previousTime = 0;
        flip.reset();
    }

    private void orientation(long timestamp, double yaw, double pitch, boolean canAim, float faceUp) {
        if (pauseChanged != null) {
            if (settings.flipEnabled()) {
                FlipGesture.Result result = flip.sample(timestamp, faceUp);
                if (result == FlipGesture.Result.TOGGLE) setPaused(!paused);
                if (result != FlipGesture.Result.AIM) canAim = false;
            } else {
                flip.reset();
            }
        }
        sample(timestamp, yaw, pitch, canAim && !paused);
    }

    // Called only on the sensor worker, including manual resume.
    void setPaused(boolean value) {
        if (paused == value) return;
        paused = value;
        previousTime = 0;
        flip.reset();
        pauseChanged.accept(value);
    }

    void sample(long timestamp, double yaw, double pitch, boolean canAim) {
        long gap = timestamp - previousTime;
        int level = settings.stability();
        double turn = yaw - previousYaw;
        double yawDelta = Math.atan2(Math.sin(turn), Math.cos(turn));
        double pitchDelta = pitch - previousPitch;
        boolean continuous = canAim && previousTime != 0 && gap > 0 && gap < 150_000_000L && level == previousLevel;
        previousTime = canAim ? timestamp : 0;
        previousYaw = yaw;
        previousPitch = pitch;
        previousLevel = level;
        if (!continuous) {
            lagYaw = lagPitch = heldYaw = heldPitch = remainderX = remainderY = 0;
            quietNanos = 0;
            reanchorAfterTurn = false;
            return;
        }

        if (level != 0) {
            // Smooth angular position using elapsed time. A large turn shortens the
            // response time so flicks and the system's shake gesture stay responsive.
            lagYaw += yawDelta;
            lagPitch += pitchDelta;
            double turnSize = Math.min(1, Math.hypot(lagYaw, lagPitch) / Math.toRadians(2));
            double response = SLOW_RESPONSE_SECONDS[level] * (1 - turnSize) + .005 * turnSize;
            double blend = -Math.expm1(-gap * 1e-9 / response);
            yawDelta = lagYaw * blend;
            pitchDelta = lagPitch * blend;
            lagYaw -= yawDelta;
            lagPitch -= pitchDelta;

            // After a turn, center the hold zone on the resting wrist once. Keeping
            // this separate from the hold itself lets slow deliberate motion accumulate.
            double angularSpeed = Math.hypot(yawDelta, pitchDelta) * 1e9 / gap;
            if (angularSpeed > Math.toRadians(5)) reanchorAfterTurn = true;
            quietNanos = angularSpeed < Math.toRadians(1.5) && reanchorAfterTurn ? quietNanos + gap : 0;
            if (quietNanos >= 100_000_000L) {
                heldYaw = heldPitch = remainderX = remainderY = 0;
                reanchorAfterTurn = false;
                quietNanos = 0;
            }

            heldYaw += yawDelta;
            heldPitch += pitchDelta;
            double distance = Math.hypot(heldYaw, heldPitch);
            double radius = HOLD_RADIUS[level];
            if (distance <= radius) return;
            double excess = (distance - radius) / distance;
            yawDelta = heldYaw * excess;
            pitchDelta = heldPitch * excess;
            heldYaw -= yawDelta;
            heldPitch -= pitchDelta;
        }
        double gain = settings.countsPerRadian(Math.hypot(yawDelta, pitchDelta) * 1e9 / gap);
        remainderX += gain * yawDelta;
        remainderY -= gain * pitchDelta;
        int dx = (int) remainderX;
        int dy = (int) remainderY;
        remainderX -= dx;
        remainderY -= dy;
        sendMotion(dx, dy);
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
