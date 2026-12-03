package dev.aurapointer;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;

/** Replays controlled poses through the wrist-to-HID path, including its integer rounding. */
final class StabilizationCheck {
    private static final class Trace {
        final WristMotion motion;
        int x, y, path;
        long time = 1_000_000_000L;
        final long step;

        Trace(PointerSettings settings, int hz) {
            step = 1_000_000_000L / hz;
            motion = new WristMotion(settings, (dx, dy) -> {
                x += dx;
                y += dy;
                path += Math.abs(dx) + Math.abs(dy);
            });
        }

        void pose(double yaw, double pitch) {
            time += step;
            motion.sample(time, Math.toRadians(yaw), Math.toRadians(pitch), true);
        }
    }

    private static int tapTrace(PointerSettings settings, int hz) {
        Trace t = new Trace(settings, hz);
        for (int i = 0; i <= hz; i++) t.pose(Math.min(8, i * 20.0 / hz), 0);
        t.path = 0;
        for (int i = 0; i < hz; i++) {
            double sec = (double) i / hz;
            double tremor = .14 * Math.sin(2 * Math.PI * 9 * sec);
            double bump = sec >= .4 && sec < .42 ? .54 : 0;
            t.pose(8 + tremor + bump, .5 * tremor + .35 * bump);
        }
        for (int i = 0; i < hz / 2; i++) t.pose(8, 0);
        return t.path;
    }

    static void run(Instrumentation test) {
        PointerSettings settings = new PointerSettings(test.getTargetContext());
        int savedLevel = settings.stability(), savedSpeed = settings.speed(), savedBoost = settings.boost();
        Bundle result = new Bundle();
        try {
            settings.setSpeed(10);
            settings.setBoost(3);
            for (int hz : new int[] {50, 100, 200}) {
                settings.setStability(0);
                int raw = tapTrace(settings, hz);
                settings.setStability(PointerSettings.DEFAULT_STABILITY);
                int steady = tapTrace(settings, hz);
                result.putString("tap_trace_" + hz + "Hz", raw + " raw, " + steady + " stabilized HID counts travelled");
                require(raw >= 20 && steady <= 3, "Tremor or tap impulse at " + hz + " Hz");
                Trace slow = new Trace(settings, hz);
                for (int i = 0; i <= 2 * hz; i++) slow.pose((double)i / hz, (double)i / hz);
                require(slow.x > 55 && slow.y == -slow.x, "Slow diagonal aim at " + hz + " Hz");
                Trace fast = new Trace(settings, hz);
                Trace baseline = new Trace(settings, hz);
                for (int i = 0; i <= hz / 4; i++) fast.pose(120.0 * i / hz, 0);
                settings.setStability(0);
                for (int i = 0; i <= hz / 4; i++) baseline.pose(120.0 * i / hz, 0);
                require(fast.x >= .92 * baseline.x && fast.x <= baseline.x, "Fast sweep at " + hz + " Hz");
            }
            Trace reset = new Trace(settings, 100);
            reset.pose(179, 0);
            reset.pose(-179, 0);
            require(reset.x == (int)(settings.countsPerRadian(Math.toRadians(200)) * Math.toRadians(2)), "Off mode and yaw wrap");
            reset.path = 0;
            settings.setStability(PointerSettings.MAX_STABILITY);
            reset.pose(-175, 30);
            reset.time += 500_000_000L;
            reset.pose(-120, 10);
            reset.motion.sample(reset.time + 1, 0, 0, false);
            reset.pose(-30, -15);
            require(reset.path == 0, "Reset after a level change, sensor gap or vertical orientation");
            result.putBoolean("slow_aim_fast_sweeps_reset", true);
        } catch (AssertionError error) {
            result.putString("error", error.toString());
        } finally {
            settings.setStability(savedLevel);
            settings.setSpeed(savedSpeed);
            settings.setBoost(savedBoost);
        }
        test.finish(result.containsKey("error") ? Activity.RESULT_CANCELED : Activity.RESULT_OK, result);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
