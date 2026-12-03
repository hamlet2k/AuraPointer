package dev.aurapointer;

import android.app.Activity;
import android.app.StatusBarManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.hardware.input.InputManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

public final class SettingsActivity extends Activity implements InputManager.InputDeviceListener {
    private PointerSettings settings;
    private InputManager input;
    private TextView session;
    private TextView detail;
    private Button run, connectionOptions;
    private Button addTile;
    private UpdatePanel updates;
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { showSession(); }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        settings = new PointerSettings(this);
        input = getSystemService(InputManager.class);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setPadding(dp(24), dp(20), dp(24), dp(20));
        scroll.addView(panel);
        setContentView(scroll);

        LinearLayout columns = new LinearLayout(this);
        panel.addView(columns);
        LinearLayout pointer = card();
        LinearLayout tuning = card();
        columns.addView(pointer);
        columns.addView(tuning);
        scroll.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left == oldRight - oldLeft) return;
            boolean wide = right - left >= dp(620);
            columns.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            pointer.setLayoutParams(wide ? new LinearLayout.LayoutParams(0, -1, 0.85f)
                    : new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams second = wide ? new LinearLayout.LayoutParams(0, -1, 1.15f)
                    : new LinearLayout.LayoutParams(-1, -2);
            if (wide) second.setMarginStart(dp(16)); else second.topMargin = dp(16);
            tuning.setLayoutParams(second);
        });

        TextView title = label(pointer, "Aura Pointer", 30, R.color.ink);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        Drawable mark = getDrawable(R.drawable.aura_mark);
        mark.setBounds(0, 0, dp(32), dp(32));
        title.setCompoundDrawablesRelative(mark, null, null, null);
        title.setCompoundDrawablePadding(dp(10));
        session = label(pointer, "", 18, R.color.mint);
        session.setPadding(0, dp(12), 0, 0);
        detail = label(pointer, "", 16, R.color.muted);
        detail.setPadding(0, dp(6), 0, dp(18));
        run = new Button(this);
        run.setBackgroundResource(R.drawable.control_primary);
        run.setTextColor(getColor(R.color.deep));
        run.setOnClickListener(v -> {
            Intent service = new Intent(this, PointerService.class);
            if (PointerService.active) stopService(service);
            else if (getSharedPreferences("local_pairing", 0).getBoolean("paired", false)) startForegroundService(service);
            else startActivity(new Intent(this, PairActivity.class));
        });
        pointer.addView(run);
        connectionOptions = new Button(this);
        connectionOptions.setText("Connection options");
        connectionOptions.setOnClickListener(v -> startActivity(new Intent(this, PairActivity.class)));
        addSpaced(pointer, connectionOptions, 8);
        if (Build.VERSION.SDK_INT >= 33) {
            addTile = new Button(this);
            addTile.setText(R.string.add_wrist_tile);
            addTile.setOnClickListener(v -> getSystemService(StatusBarManager.class).requestAddTileService(
                    WristPointerTile.component(this), getString(R.string.app_name),
                    Icon.createWithResource(this, R.drawable.ic_wrist_tile), getMainExecutor(), result -> {
                        if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
                                || result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) {
                            WristPointerTile.setAdded(this, true);
                            WristPointerTile.refresh(this);
                        } else if (result != StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED) {
                            Toast.makeText(this, getString(R.string.add_wrist_tile_manually, getString(R.string.app_name)),
                                    Toast.LENGTH_LONG).show();
                        }
                    }));
            addSpaced(pointer, addTile, 8);
        }

        updates = new UpdatePanel(this);
        addSpaced(pointer, updates, 16);

        slider(tuning, "Sensitivity", "Distance per wrist turn",
                PointerSettings.MIN_SPEED, PointerSettings.MAX_SPEED, settings.speed(),
                value -> String.format(Locale.getDefault(), "%.2f×", value / 4.0), settings::setSpeed);
        slider(tuning, "Acceleration", "Extra speed on quick turns",
                0, PointerSettings.MAX_BOOST, settings.boost(),
                value -> (value * 25) + "%", settings::setBoost);
        String[] levels = getResources().getStringArray(R.array.stability_levels);
        slider(tuning, "Stabilization", "Reduce small wrist movements while aiming and tapping",
                0, PointerSettings.MAX_STABILITY, settings.stability(), value -> levels[value], settings::setStability);
        TextView tips = label(tuning, getString(R.string.aiming_tips), 18, R.color.ink);
        tips.setPadding(0, dp(12), 0, dp(4));
        label(tuning, getString(R.string.recenter_tip), 16, R.color.muted);
        TextView fineAim = label(tuning, getString(R.string.touchpad_tip), 16, R.color.muted);
        fineAim.setPadding(0, dp(4), 0, dp(4));
        Button aimTest = new Button(this);
        aimTest.setText("Open ring test");
        aimTest.setOnClickListener(v -> startActivity(new Intent(this, PointerActivity.class)));
        addSpaced(tuning, aimTest, 8);

        Button coffee = new Button(this, null, android.R.attr.borderlessButtonStyle);
        coffee.setAllCaps(false);
        coffee.setText(R.string.support_label);
        coffee.setTextColor(getColor(R.color.mint));
        coffee.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.support_url))));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, getString(R.string.support_url), Toast.LENGTH_LONG).show();
            }
        });
        addSpaced(tuning, coffee, 4);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(20), dp(18), dp(20), dp(18));
        card.setBackgroundResource(R.drawable.pointer_panel);
        return card;
    }

    private void addSpaced(LinearLayout parent, View view, int margin) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(margin);
        parent.addView(view, p);
    }

    private TextView label(LinearLayout parent, String text, int size, int color) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(getColor(color));
        parent.addView(view);
        return view;
    }

    private void slider(LinearLayout panel, String name, String hint, int min, int max, int current,
                        IntFunction<String> format, IntConsumer save) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        panel.addView(row);
        TextView title = label(row, name, 20, R.color.ink);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        TextView number = label(row, format.apply(current), 19, R.color.mint);
        label(panel, hint, 15, R.color.muted);
        SeekBar bar = new SeekBar(this);
        bar.setContentDescription(name);
        bar.setMin(min);
        bar.setMax(max);
        bar.setProgress(current);
        bar.setMinimumHeight(dp(48));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                number.setText(format.apply(value));
                if (fromUser) save.accept(value);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        panel.addView(bar);
    }

    @Override protected void onStart() {
        super.onStart();
        input.registerInputDeviceListener(this, null);
        IntentFilter filter = new IntentFilter(PointerService.CHANGED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(changes, filter);
        showSession();
        updates.onOpen();
        if (WristPointerTile.isAdded(this)) WristPointerTile.refresh(this);
    }

    @Override protected void onStop() {
        input.unregisterInputDeviceListener(this);
        unregisterReceiver(changes);
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        showSession();
    }

    private void showSession() {
        boolean legacy = PointerService.hasLegacyMouse(this);
        boolean paired = getSharedPreferences("local_pairing", 0).getBoolean("paired", false);
        String status = PointerService.status;
        boolean active = PointerService.active;
        if (legacy) {
            session.setText("Developer test running");
            detail.setText("You can start the standalone pointer when the test ends.");
        } else if (active) {
            session.setText(status.isEmpty() ? "Starting pointer…" : status);
            detail.setText("You can leave this window and point in other apps.");
        } else if (!status.isEmpty()) {
            session.setText("Pointer stopped");
            detail.setText(status);
        } else if (paired) {
            session.setText("Paired · Ready to start");
            detail.setText("After a puck restart, start the pointer here. Keep Wireless debugging on.");
        } else {
            session.setText("Set up wrist control");
            detail.setText("Pair once on this puck to use its motion as the system mouse.");
        }
        run.setText(PointerService.active ? "Stop pointer" : paired ? "Start pointer" : "Pair this puck");
        run.setEnabled(PointerService.active || !legacy || !paired);
        connectionOptions.setVisibility(paired && !active ? View.VISIBLE : View.GONE);
        if (addTile != null) addTile.setVisibility(paired && !WristPointerTile.isAdded(this) ? View.VISIBLE : View.GONE);
    }

    @Override public void onInputDeviceAdded(int id) { showSession(); }
    @Override public void onInputDeviceRemoved(int id) { showSession(); }
    @Override public void onInputDeviceChanged(int id) { showSession(); }
}
