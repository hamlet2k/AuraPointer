package dev.aurapointer;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;

/** Replays game rotation vectors through the production gesture and mouse-report path. */
final class FlipCheck {
    private final WristMotion motion;
    private int toggles, distance;
    private boolean paused;
    private long time = 1_000_000_000L;
    private final long step;

    private FlipCheck(PointerSettings settings, int hz) {
        step = 1_000_000_000L / hz;
        motion = new WristMotion(settings, (dx, dy) -> distance += Math.abs(dx) + Math.abs(dy), value -> {
            paused = value;
            toggles++;
        });
    }

    private void pose(double roll, double yaw, int milliseconds) {
        // World yaw followed by a local roll around the puck's forward (Y) axis.
        double y = Math.toRadians(roll) / 2, z = Math.toRadians(yaw) / 2;
        float[] q = {(float)(-Math.sin(z) * Math.sin(y)), (float)(Math.cos(z) * Math.sin(y)),
                (float)(Math.sin(z) * Math.cos(y)), (float)(Math.cos(z) * Math.cos(y))};
        for (long end = time + milliseconds * 1_000_000L; time < end; ) {
            time += step;
            motion.rotationVector(time, q);
        }
    }

    private void flip(double yaw) {
        pose(0, yaw, 200);
        pose(90, yaw, 70);
        pose(165, yaw, 260);
        pose(90, yaw, 70);
        pose(0, yaw, 220);
    }

    private void check(PointerSettings settings) {
        settings.setFlipEnabled(true);
        pose(180, 0, 300); pose(0, 0, 250); // Starting upside down.
        pose(50, 40, 70); pose(-50, -40, 70); pose(0, 0, 200); // Upright shake.
        pose(180, 0, 50); pose(0, 0, 250); // Too brief.
        pose(180, 0, 3500); pose(0, 0, 250); // Put down, pick up later.
        pose(180, 0, 250); time += 600_000_000L; pose(0, 0, 250); // Lost samples.
        require(toggles == 0 && distance > 0, "Ordinary use or an incomplete flip triggered the gesture");
        flip(0);
        require(toggles == 1 && paused, "Down and back should pause once");
        int parked = distance;
        pose(0, 60, 300); pose(0, -60, 300);
        require(distance == parked, "Paused wrist moved the cursor");
        flip(100);
        require(toggles == 2 && !paused && distance == parked, "Resuming jumped the cursor");
        pose(0, 110, 150);
        require(distance > parked, "Wrist did not move after resume");
        pose(180, 110, 250);
        settings.setFlipEnabled(false);
        pose(0, 110, 250); flip(110);
        require(toggles == 2, "Disabled gesture toggled");
        settings.setFlipEnabled(true);
        flip(110);
        require(toggles == 3 && paused, "Re-enabled gesture did not pause");
        settings.setFlipEnabled(false);
        flip(110);
        require(toggles == 3 && paused, "Disabling the gesture changed the session");
        motion.setPaused(false);
        require(toggles == 4 && !paused, "Manual resume unavailable with gesture disabled");
        settings.setFlipEnabled(true);
        int beforeHands = distance;
        motion.setSuspended(true);
        pose(0, 20, 400);
        flip(170);
        require(distance == beforeHands && toggles == 4, "Hand input interrupted by movement or a flip");
        motion.setSuspended(false);
        pose(0, 170, 180);
        require(distance == beforeHands && toggles == 4, "Aiming jumped on exit from hands mode");
        pose(0, 175, 180);
        require(distance > beforeHands, "Wrist aiming did not resume after hands mode");
    }

    static void run(Instrumentation test) {
        PointerSettings settings = new PointerSettings(test.getTargetContext());
        boolean saved = settings.flipEnabled();
        Bundle result = new Bundle();
        try {
            for (int hz : new int[] {30, 60, 120}) new FlipCheck(settings, hz).check(settings);
            result.putString("flip", "Pause, resume, zero paused motion, no resume jump, live preference and rejected partial gestures at 30/60/120 Hz");
        } catch (AssertionError error) {
            result.putString("error", error.toString());
        } finally {
            settings.setFlipEnabled(saved);
        }
        test.finish(result.containsKey("error") ? Activity.RESULT_CANCELED : Activity.RESULT_OK, result);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
