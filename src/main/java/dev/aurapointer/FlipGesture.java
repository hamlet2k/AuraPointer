package dev.aurapointer;

/** Recognizes one upright -> inverted -> upright cycle using the touchpad normal. */
final class FlipGesture {
    enum Result { AIM, HOLD, TOGGLE }
    private enum Step { WAIT_UP, READY, TURN_OVER, RETURN_UP }

    private static final float FACE = .72f;
    private static final long UP_HOLD = 100_000_000L;
    private static final long DOWN_HOLD = 180_000_000L;
    private static final long MAX_CYCLE = 2_000_000_000L;
    private Step step = Step.WAIT_UP;
    private long previous, start, dwell;

    void reset() {
        step = Step.WAIT_UP;
        previous = start = dwell = 0;
    }

    Result sample(long time, float faceUp) {
        if (time <= previous || time - previous > 200_000_000L) reset();
        previous = time;
        if ((step == Step.TURN_OVER || step == Step.RETURN_UP) && time - start > MAX_CYCLE) reset();
        switch (step) {
            case WAIT_UP:
                if (held(faceUp >= FACE, time, UP_HOLD)) step = Step.READY;
                return Result.AIM;
            case READY:
                if (faceUp > -.15f) return Result.AIM;
                start = time;
                dwell = 0;
                step = Step.TURN_OVER;
                // Count this sample when a quick roll has already reached face down.
                return turnOver(time, faceUp);
            case TURN_OVER:
                return turnOver(time, faceUp);
            case RETURN_UP:
                if (held(faceUp >= FACE, time, UP_HOLD)) {
                    reset();
                    return Result.TOGGLE;
                }
                return Result.HOLD;
            default:
                throw new AssertionError(step);
        }
    }

    private Result turnOver(long time, float faceUp) {
        if (faceUp >= FACE) {
            step = Step.READY;
            dwell = 0;
        } else if (held(faceUp <= -FACE, time, DOWN_HOLD)) {
            step = Step.RETURN_UP;
            dwell = 0;
        }
        return Result.HOLD;
    }

    private boolean held(boolean inPose, long time, long duration) {
        if (!inPose) dwell = 0;
        else if (dwell == 0) dwell = time;
        return inPose && time - dwell >= duration;
    }
}
