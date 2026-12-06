package dev.aurapointer;

import java.util.Arrays;

/** Pointer tuning values, in the order exchanged with a paired phone. */
final class PointerTuning {
    static final int SPEED = 0, BOOST = 1, STABILITY = 2, THUMB = 3, ALL = 15;
    static final PointerTuning PUCK_DEFAULT = new PointerTuning(11, 0, PointerSettings.DEFAULT_STABILITY, 4);
    static final PointerTuning PHONE_DEFAULT = new PointerTuning(7, 0, PointerSettings.MAX_STABILITY, 10);
    private final int[] values;

    PointerTuning(int speed, int boost, int stability, int thumb) {
        if (speed < PointerSettings.MIN_SPEED || speed > PointerSettings.MAX_SPEED ||
                boost < 0 || boost > PointerSettings.MAX_BOOST || stability < 0 ||
                stability > PointerSettings.MAX_STABILITY || thumb < 1 || thumb > 12)
            throw new IllegalArgumentException("Invalid phone tuning");
        values = new int[]{speed, boost, stability, thumb};
    }

    int get(int field) { return values[field]; }

    PointerTuning with(int field, int value) {
        int[] next = values.clone();
        next[field] = value;
        return new PointerTuning(next[0], next[1], next[2], next[3]);
    }

    PointerTuning overlay(PointerTuning edits, int mask) {
        PointerTuning result = this;
        for (int i = 0; i < values.length; i++)
            if ((mask & (1 << i)) != 0) result = result.with(i, edits.get(i));
        return result;
    }

    String encode() { return values[0] + "." + values[1] + "." + values[2] + "." + values[3]; }

    static PointerTuning parse(String input) {
        if (input == null || !input.matches("[0-9]{1,2}(\\.[0-9]{1,2}){3}")) return null;
        String[] parts = input.split("\\.");
        try {
            return new PointerTuning(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                    Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
        } catch (IllegalArgumentException invalid) { return null; }
    }

    @Override public boolean equals(Object other) {
        return other instanceof PointerTuning && Arrays.equals(values, ((PointerTuning)other).values);
    }
    @Override public int hashCode() { return Arrays.hashCode(values); }
}
