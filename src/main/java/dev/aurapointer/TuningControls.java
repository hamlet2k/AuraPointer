package dev.aurapointer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.hardware.input.InputManager;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/** Main and test windows follow the mouse that is actually registered on the Aura. */
final class TuningControls extends LinearLayout implements SharedPreferences.OnSharedPreferenceChangeListener,
        InputManager.InputDeviceListener {
    private final PointerSettings settings;
    private final boolean compact, puck;
    private final StepSlider[] bars = new StepSlider[4];
    private StepSlider scrollSpeed;
    private android.widget.Switch reverseScroll;
    private boolean updatingReverse;
    private GridLayout grid;
    private LinearLayout tuning;
    private boolean wide;
    private String bound;
    private Boolean selectedNetwork;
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

    void networkSelection(boolean value) {
        if (selectedNetwork == null || selectedNetwork != value) { selectedNetwork = value; refresh(); }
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
        boolean remote = puck && (selectedNetwork != null ? selectedNetwork : PointerService.hasMouse(getContext(), PointerService.PHONE_MOUSE));
        ControllerProvider.PhoneProfile phone = remote ? ControllerProvider.phoneProfile() : null;
        boolean wifiActive = !puck && (selectedNetwork != null ? selectedNetwork : PointerService.session.started());
        String local = wifiActive ? "phone-wifi" : "local";
        String id = !remote ? local : phone == null ? "unavailable" : phone.session;
        PointerTuning values = remote ? (phone == null ? null : phone.values) : settings.profile();
        removeCallbacks(expiry);
        if (phone != null && isAttachedToWindow()) postDelayed(expiry, ControllerProvider.remaining() + 100);
        if (!id.equals(bound)) {
            bound = id;
            removeAllViews();
            grid = null;
            systemSpeeds = null;
            scrollSpeed = null;
            reverseScroll = null;
            java.util.Arrays.fill(bars, null);
            tuning=new LinearLayout(getContext());
            tuning.setOrientation(VERTICAL);
            if (!compact) {
                tuning.setBackgroundResource(R.drawable.pointer_panel);
                tuning.setPadding(dp(16),dp(14),dp(16),dp(6));
            }
            addView(tuning,-1,-2);
            String title = puck ? "Pointer settings" : "This phone’s settings";
            TextView heading = label(title, 21, R.color.ink);
            heading.setAccessibilityHeading(true);
            heading.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
            heading.setPadding(0, 0, 0, dp(6));
            tuning.addView(heading);
            if (!puck) tuning.addView(label("Shared by Bluetooth and Wi-Fi.", 14, R.color.muted));
            if (values == null) {
                tuning.addView(label("Start the Wi-Fi pointer to adjust the connected controller’s settings here.", 15, R.color.muted));
                return;
            }
            buildControls(phone, values);
            if (puck || wifiActive) {
                systemSpeeds = new SystemSpeedControls(getContext(), phone);
                if (!compact) {
                    systemSpeeds.setPadding(dp(16),dp(14),dp(16),dp(12));
                    systemSpeeds.setBackgroundResource(R.drawable.pointer_panel);
                }
                LayoutParams systemLayout=new LayoutParams(-1,-2);
                systemLayout.topMargin=dp(12);
                addView(systemSpeeds,systemLayout);
            }
        }
        if (reverseScroll != null) {
            Boolean direction = remote ? (phone == null ? null : phone.reverse) : Boolean.valueOf(settings.reverseScroll());
            reverseScroll.setVisibility(direction == null ? GONE : VISIBLE);
            if (direction != null) {
                updatingReverse = true;
                reverseScroll.setChecked(direction);
                updatingReverse = false;
            }
        }
        if (scrollSpeed != null) scrollSpeed.setProgress(settings.scrollSpeed());
        if (systemSpeeds != null && phone != null) systemSpeeds.remote(phone);
        if (values != null) for (int i = 0; i < bars.length; i++)
            if (bars[i] != null) bars[i].setProgress(values.get(i));
    }

    private void buildControls(ControllerProvider.PhoneProfile phone, PointerTuning values) {
        grid = new GridLayout(getContext());
        grid.setColumnCount(wide ? 2 : 1);
        grid.setPadding(0, dp(compact ? 4 : 10), 0, 0);
        tuning.addView(grid);
        bars[PointerTuning.SPEED] = slider("Pointer speed", "Distance per wrist turn",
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
        if (!puck && !(selectedNetwork != null ? selectedNetwork : PointerService.session.started()))
            scrollSpeed = slider("Bluetooth scroll speed", "Distance per two-finger swipe", 1, 12, settings.scrollSpeed(),
                    value -> String.format(Locale.getDefault(), "%.2f×", value / 4.0), settings::setScrollSpeed);
        if (!puck || phone != null) {
            reverseScroll = new android.widget.Switch(getContext());
            reverseScroll.setText("Reverse scroll direction");
            reverseScroll.setMinimumHeight(Math.round(48 * getResources().getDisplayMetrics().density));
            reverseScroll.setOnCheckedChangeListener((button, checked) -> {
                if (updatingReverse) return;
                if (phone != null) {
                    ControllerProvider.editReverse(getContext(), phone.session, checked);
                    refresh();
                } else if (settings.reverseScroll() != checked) settings.setReverseScroll(checked);
            });
            tuning.addView(reverseScroll);
        }
        Button reset = new Button(getContext());
        reset.setText(R.string.reset_tuning);
        reset.setOnClickListener(v -> save(phone, -1, 0));
        ControllerUi.line(tuning);
        ActionRow commands=new ActionRow(getContext());
        tuning.addView(commands);
        ControllerUi.textAction(reset);
        ControllerUi.buttonIcon(reset,R.drawable.ic_nav_reset,16,getContext().getColor(R.color.mint));
        commands.addView(reset);
        if (!compact && puck && phone==null) {
            Button test=new Button(getContext());
            test.setText(R.string.test_pointer_settings);
            ControllerUi.textAction(test);
            ControllerUi.buttonIcon(test,R.drawable.ic_pad_recenter,16,getContext().getColor(R.color.mint));
            test.setOnClickListener(v->getContext().startActivity(new Intent(getContext(),PointerActivity.class)));
            commands.addView(test);
        }
    }

    private void save(ControllerProvider.PhoneProfile phone, int field, int value) {
        if (phone != null) ControllerProvider.editPhone(getContext(), phone, field, value);
        else if (field < 0) settings.resetTuning();
        else settings.applyTuning(settings.profile().with(field, value), 1 << field);
        refresh();
    }

    private StepSlider slider(String name, String hint, int min, int max, int current,
                           IntFunction<String> format, IntConsumer save) {
        LinearLayout cell = new LinearLayout(getContext());
        cell.setOrientation(VERTICAL);
        addCell(cell);
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        cell.addView(row);
        row.addView(label(name, 16, R.color.ink), new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        TextView number = label(format.apply(current), 15, R.color.mint);
        row.addView(number);
        StepSlider bar = new StepSlider(getContext(), name, min, max, current,
                value -> number.setText(format.apply(value)), save);
        bar.setTooltipText(hint);
        cell.addView(bar);
        return bar;
    }

    private void addCell(View cell) {
        int index = grid.getChildCount(), columns = grid.getColumnCount();
        GridLayout.LayoutParams layout = new GridLayout.LayoutParams(
                GridLayout.spec(index / columns), GridLayout.spec(index % columns, 1f));
        layout.width = 0;
        layout.setGravity(Gravity.FILL_HORIZONTAL);
        int col = index % columns;
        cell.setPaddingRelative(col > 0 ? dp(8) : 0, 0, col < columns - 1 ? dp(8) : 0, compact ? 0 : dp(6));
        grid.addView(cell, layout);
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        boolean next = width >= 545 * getResources().getDisplayMetrics().density;
        if (wide == next) return;
        wide = next;
        post(() -> {
            int columns = wide ? 2 : 1;
            if (grid == null || grid.getColumnCount() == columns) return;
            View[] cells = new View[grid.getChildCount()];
            for (int i = 0; i < cells.length; i++) cells[i] = grid.getChildAt(i);
            grid.removeAllViews();
            grid.setColumnCount(columns);
            for (View cell : cells) addCell(cell);
        });
    }

    private TextView label(String text, int size, int color) {
        TextView label = new TextView(getContext());
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(getContext().getColor(color));
        return label;
    }
}
