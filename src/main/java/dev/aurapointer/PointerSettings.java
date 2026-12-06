package dev.aurapointer;

import android.content.Context;
import android.content.SharedPreferences;

public final class PointerSettings {
    private static final String SPEED = "speed_quarters";
    private static final String BOOST = "boost_quarters";
    private static final String STABILITY = "stabilization";
    private static final String THUMB_SPEED = "thumb_speed_quarters";
    private static final String SCROLL = "bluetooth_scroll_quarters";
    private static final String REVERSE_SCROLL = "reverse_trackpad_scroll";
    private static final String FLIP_ENABLED = "flip_to_pause";
    static final int DEFAULT_STABILITY = 2, MAX_STABILITY = 3;
    static final int MIN_SPEED = 2, MAX_SPEED = 24, MAX_BOOST = 8;
    private final SharedPreferences prefs;
    private final boolean phone;

    public PointerSettings(Context context) {
        prefs = context.getSharedPreferences("system_pointer", Context.MODE_PRIVATE);
        phone = !AuraHardware.isPuck();
    }

    private PointerTuning defaults() { return phone ? PointerTuning.PHONE_DEFAULT : PointerTuning.PUCK_DEFAULT; }
    int speed() { return prefs.getInt(SPEED, defaults().get(PointerTuning.SPEED)); }
    int boost() { return prefs.getInt(BOOST, defaults().get(PointerTuning.BOOST)); }
    boolean flipEnabled() { return prefs.getBoolean(FLIP_ENABLED, true); }
    void setFlipEnabled(boolean value) { prefs.edit().putBoolean(FLIP_ENABLED, value).apply(); }
    int stability() {
        return Math.max(0, Math.min(MAX_STABILITY, prefs.getInt(STABILITY, phone ? MAX_STABILITY : DEFAULT_STABILITY)));
    }
    void setStability(int value) { prefs.edit().putInt(STABILITY, value).apply(); }
    void setSpeed(int value) { prefs.edit().putInt(SPEED, value).apply(); }
    int thumbSpeed() { return prefs.getInt(THUMB_SPEED, phone ? PointerTuning.PHONE_DEFAULT.get(PointerTuning.THUMB) : 4); }
    void setThumbSpeed(int value) { prefs.edit().putInt(THUMB_SPEED, value).apply(); }
    void setBoost(int value) { prefs.edit().putInt(BOOST, value).apply(); }
    boolean reverseScroll() { return prefs.getBoolean(REVERSE_SCROLL, false); }
    void setReverseScroll(boolean value) { prefs.edit().putBoolean(REVERSE_SCROLL, value).apply(); }

    int scrollSpeed() { return prefs.getInt(SCROLL, 4); }
    void setScrollSpeed(int value) { prefs.edit().putInt(SCROLL, Math.max(1, Math.min(12, value))).apply(); }

    PointerTuning profile() { return new PointerTuning(speed(), boost(), stability(), thumbSpeed()); }

    void applyTuning(PointerTuning edit, int mask) {
        SharedPreferences.Editor e = prefs.edit();
        if ((mask & 1 << PointerTuning.SPEED) != 0) e.putInt(SPEED, edit.get(PointerTuning.SPEED));
        if ((mask & 1 << PointerTuning.BOOST) != 0) e.putInt(BOOST, edit.get(PointerTuning.BOOST));
        if ((mask & 1 << PointerTuning.STABILITY) != 0) e.putInt(STABILITY, edit.get(PointerTuning.STABILITY));
        if ((mask & 1 << PointerTuning.THUMB) != 0) e.putInt(THUMB_SPEED, edit.get(PointerTuning.THUMB));
        e.apply();
    }

    void resetTuning() {
        prefs.edit().remove(SPEED).remove(BOOST).remove(STABILITY).remove(THUMB_SPEED).remove(SCROLL).remove(REVERSE_SCROLL).apply();
    }

    void registerListener(SharedPreferences.OnSharedPreferenceChangeListener listener) {
        prefs.registerOnSharedPreferenceChangeListener(listener);
    }

    void unregisterListener(SharedPreferences.OnSharedPreferenceChangeListener listener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener);
    }

    public double countsPerRadian(double radiansPerSecond) {
        return gain(speed(), boost(), radiansPerSecond);
    }

    static double gain(int speedQuarters, int boostQuarters, double radiansPerSecond) {
        // Preserve fine aim below 15 degrees/second; reach full boost at 120.
        double ramp = Math.max(0, Math.min(1, (Math.toDegrees(radiansPerSecond) - 15) / 105));
        return 850 * (speedQuarters / 4.0) * (1 + boostQuarters / 4.0 * ramp);
    }
}
