package dev.aurapointer;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/** The two screens edit the same live pointer settings, including in separate XR windows. */
final class TuningControls extends LinearLayout implements SharedPreferences.OnSharedPreferenceChangeListener {
    private final PointerSettings settings;
    private final SeekBar sensitivity, acceleration, stabilization, thumb;
    private final boolean compact;

    TuningControls(Context context, boolean compact) {
        super(context);
        this.compact = compact;
        setOrientation(VERTICAL);
        if (compact) {
            TextView heading = label("Adjustments", 21, R.color.ink);
            heading.setAccessibilityHeading(true);
            heading.setPadding(0, 0, 0, Math.round(12 * getResources().getDisplayMetrics().density));
            addView(heading);
        }
        settings = new PointerSettings(context);
        sensitivity = slider("Sensitivity", "Distance per wrist turn",
                PointerSettings.MIN_SPEED, PointerSettings.MAX_SPEED, settings.speed(),
                value -> String.format(Locale.getDefault(), "%.2f×", value / 4.0), settings::setSpeed);
        acceleration = slider("Acceleration", "Extra speed on quick turns",
                0, PointerSettings.MAX_BOOST, settings.boost(),
                value -> (value * 25) + "%", settings::setBoost);
        String[] levels = getResources().getStringArray(R.array.stability_levels);
        stabilization = slider("Stabilization", "Reduce small wrist movements while aiming and tapping",
                0, PointerSettings.MAX_STABILITY, settings.stability(),
                value -> levels[value], settings::setStability);
        thumb = AuraHardware.isPuck() ? null : slider("Thumb speed", "Distance per finger slide on the phone trackpad",
                1, 12, settings.thumbSpeed(), value -> String.format(Locale.getDefault(), "%.2f×", value / 4.0),
                settings::setThumbSpeed);
        Button reset = new Button(context);
        reset.setText(R.string.reset_tuning);
        reset.setOnClickListener(v -> settings.resetTuning());
        LayoutParams resetLayout = new LayoutParams(compact ? LayoutParams.WRAP_CONTENT : LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT);
        resetLayout.gravity = Gravity.END;
        addView(reset, resetLayout);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        settings.registerListener(this);
        refresh();
    }

    @Override protected void onDetachedFromWindow() {
        settings.unregisterListener(this);
        super.onDetachedFromWindow();
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        refresh();
    }

    private void refresh() {
        sensitivity.setProgress(settings.speed());
        acceleration.setProgress(settings.boost());
        stabilization.setProgress(settings.stability());
        if (thumb != null) thumb.setProgress(settings.thumbSpeed());
    }

    private SeekBar slider(String name, String hint, int min, int max, int current,
                           IntFunction<String> format, IntConsumer save) {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        addView(row);
        row.addView(label(name, 20, R.color.ink), new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        TextView number = label(format.apply(current), 19, R.color.mint);
        row.addView(number);
        if (!compact) addView(label(hint, 15, R.color.muted));
        SeekBar bar = new SeekBar(getContext());
        bar.setContentDescription(name);
        bar.setMin(min);
        bar.setMax(max);
        bar.setProgress(current);
        bar.setMinimumHeight(Math.round(48 * getResources().getDisplayMetrics().density));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar slider, int value, boolean fromUser) {
                number.setText(format.apply(value));
                if (fromUser) save.accept(value);
            }
            @Override public void onStartTrackingTouch(SeekBar slider) {}
            @Override public void onStopTrackingTouch(SeekBar slider) {}
        });
        addView(bar);
        return bar;
    }

    private TextView label(String text, int size, int color) {
        TextView label = new TextView(getContext());
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(getContext().getColor(color));
        return label;
    }
}
