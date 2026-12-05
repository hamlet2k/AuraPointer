package dev.aurapointer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.hardware.input.InputManager;
import android.os.Build;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/** Main and test windows follow the mouse that is actually registered on the Aura. */
final class TuningControls extends LinearLayout implements SharedPreferences.OnSharedPreferenceChangeListener,
        InputManager.InputDeviceListener {
    private final PointerSettings settings;
    private final boolean compact, puck;
    private final SeekBar[] bars = new SeekBar[4];
    private SeekBar scrollSpeed;
    private String bound;
    private boolean switching;
    private SystemSpeedControls systemSpeeds;
    private final Runnable expiry = this::refresh;
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent.hasExtra("mouse_scroll") && systemSpeeds != null) {
                RemoteTarget target = RemoteTarget.active(context);
                if (target != null && target.address.equals(intent.getStringExtra("receiver")))
                    systemSpeeds.phoneWheel(intent.getIntExtra("mouse_scroll", 8));
            } else refresh();
        }
    };

    TuningControls(Context context, boolean compact) {
        super(context);
        this.compact = compact;
        puck = AuraHardware.isPuck();
        settings = new PointerSettings(context);
        setOrientation(VERTICAL);
        refresh();
    }

    void switching(boolean value) {
        if (switching != value) { switching = value; refresh(); }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        settings.registerListener(this);
        if (puck) getContext().getSystemService(InputManager.class).registerInputDeviceListener(this, null);
        IntentFilter filter = new IntentFilter(PointerService.CHANGED);
        if (Build.VERSION.SDK_INT >= 33) getContext().registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED);
        else getContext().registerReceiver(changes, filter);
        refresh();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(expiry);
        getContext().unregisterReceiver(changes);
        if (puck) getContext().getSystemService(InputManager.class).unregisterInputDeviceListener(this);
        settings.unregisterListener(this);
        super.onDetachedFromWindow();
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences prefs, String key) { refresh(); }
    @Override public void onInputDeviceAdded(int id) { refresh(); }
    @Override public void onInputDeviceRemoved(int id) { refresh(); }
    @Override public void onInputDeviceChanged(int id) { refresh(); }

    private void refresh() {
        boolean remote = puck && PointerService.hasMouse(getContext(), PointerService.PHONE_MOUSE);
        ControllerProvider.PhoneProfile phone = remote ? ControllerProvider.phoneProfile() : null;
        boolean wifiActive = !puck && PointerService.session.started();
        String local = wifiActive ? "phone-wifi" : "local";
        String id = switching ? "switching" : !remote ? local : phone == null ? "unavailable" : phone.session;
        PointerTuning values = remote ? (phone == null ? null : phone.values) : settings.profile();
        removeCallbacks(expiry);
        if (phone != null && isAttachedToWindow()) postDelayed(expiry, ControllerProvider.remaining() + 100);
        if (!id.equals(bound)) {
            bound = id;
            removeAllViews();
            systemSpeeds = null;
            scrollSpeed = null;
            java.util.Arrays.fill(bars, null);
            String title = switching ? "Switching controllers…" : (remote || !puck ? "Phone settings" : "Aura puck settings");
            TextView heading = label(title, 21, R.color.ink);
            heading.setAccessibilityHeading(true);
            heading.setPadding(0, 0, 0, Math.round(8 * getResources().getDisplayMetrics().density));
            addView(heading);
            if (switching) return;
            if (values == null) {
                addView(label("Waiting for the phone’s settings. Both devices need version 0.17 or later.", 15, R.color.muted));
                return;
            }
            buildControls(phone, values);
            if (puck || wifiActive) {
                systemSpeeds = new SystemSpeedControls(getContext(), phone);
                addView(systemSpeeds);
            }
        }
        if (scrollSpeed != null) scrollSpeed.setProgress(settings.scrollSpeed());
        if (systemSpeeds != null && phone != null) systemSpeeds.remote(phone);
        if (values != null) for (int i = 0; i < bars.length; i++)
            if (bars[i] != null) bars[i].setProgress(values.get(i));
    }

    private void buildControls(ControllerProvider.PhoneProfile phone, PointerTuning values) {
        bars[PointerTuning.SPEED] = slider("Sensitivity", "Distance per wrist turn",
                PointerSettings.MIN_SPEED, PointerSettings.MAX_SPEED, values.get(PointerTuning.SPEED),
                value -> String.format(Locale.getDefault(), "%.2f×", value / 4.0),
                value -> save(phone, PointerTuning.SPEED, value));
        bars[PointerTuning.BOOST] = slider("Acceleration", "Extra speed on quick turns",
                0, PointerSettings.MAX_BOOST, values.get(PointerTuning.BOOST),
                value -> (value * 25) + "%", value -> save(phone, PointerTuning.BOOST, value));
        String[] levels = getResources().getStringArray(R.array.stability_levels);
        bars[PointerTuning.STABILITY] = slider("Stabilization", "Reduce small wrist movements while aiming and tapping",
                0, PointerSettings.MAX_STABILITY, values.get(PointerTuning.STABILITY),
                value -> levels[value], value -> save(phone, PointerTuning.STABILITY, value));
        if (!puck || phone != null)
            bars[PointerTuning.THUMB] = slider("Thumb speed", "Distance per finger slide on the phone trackpad",
                    1, 12, values.get(PointerTuning.THUMB), value -> String.format(Locale.getDefault(), "%.2f×", value / 4.0),
                    value -> save(phone, PointerTuning.THUMB, value));
        if (!puck && !PointerService.session.started())
            scrollSpeed = slider("Scroll speed", "Distance per two-finger swipe", 1, 12, settings.scrollSpeed(),
                    value -> String.format(Locale.getDefault(), "%.2f×", value / 4.0), settings::setScrollSpeed);
        Button reset = new Button(getContext());
        reset.setText(R.string.reset_tuning);
        reset.setOnClickListener(v -> save(phone, -1, 0));
        LayoutParams params = new LayoutParams(compact ? LayoutParams.WRAP_CONTENT : LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT);
        params.gravity = Gravity.END;
        addView(reset, params);
    }

    private void save(ControllerProvider.PhoneProfile phone, int field, int value) {
        if (!switching) {
            if (phone != null) ControllerProvider.editPhone(getContext(), phone, field, value);
            else if (!puck || !PointerService.hasMouse(getContext(), PointerService.PHONE_MOUSE)) {
                if (field < 0) settings.resetTuning();
                else settings.applyTuning(settings.profile().with(field, value), 1 << field);
            }
        }
        refresh();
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
