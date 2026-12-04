package dev.aurapointer;

import android.app.Activity;
import android.app.StatusBarManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.hardware.input.InputManager;
import android.os.Bundle;
import android.os.Build;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public final class SettingsActivity extends Activity implements InputManager.InputDeviceListener {
    private InputManager input;
    private TextView session;
    private TextView detail;
    private Button run, resume, connectionOptions, aimTest;
    private TextView fineAim, recenter, flipTip;
    private Switch flipControl;
    private Button addTile;
    private UpdatePanel updates;
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { showSession(); }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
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
            if (PointerService.session.started()) stopService(service);
            else if (RemoteTarget.ready(this)) startForegroundService(service);
            else startActivity(new Intent(this, PairActivity.class));
        });
        pointer.addView(run);
        resume = new Button(this);
        resume.setText(R.string.resume_pointer);
        resume.setOnClickListener(v -> startService(new Intent(this, PointerService.class).setAction(PointerService.RESUME)));
        addSpaced(pointer, resume, 4);
        connectionOptions = new Button(this);
        connectionOptions.setText("Connection options");
        connectionOptions.setOnClickListener(v -> startActivity(new Intent(this, PairActivity.class)));
        addSpaced(pointer, connectionOptions, 8);
        if (Build.VERSION.SDK_INT >= 33) {
            addTile = new Button(this);
            addTile.setText(R.string.add_wrist_tile);
            addTile.setOnClickListener(v -> requestPointerTile());
            addSpaced(pointer, addTile, 8);
        }

        addSpaced(pointer, new WebLinkButton(this, R.string.setup_guide_label, R.string.setup_guide_url), 4);
        updates = new UpdatePanel(this);
        addSpaced(pointer, updates, 16);
        Button advanced = new Button(this, null, android.R.attr.borderlessButtonStyle);
        advanced.setText("Advanced settings");
        advanced.setAllCaps(false);
        advanced.setOnClickListener(v -> startActivity(new Intent(this, AdvancedActivity.class)));
        pointer.addView(advanced, -2, -2);

        tuning.addView(new TuningControls(this, false));
        aimTest = new Button(this);
        aimTest.setText(R.string.test_pointer_settings);
        aimTest.setOnClickListener(v -> startActivity(new Intent(this, PointerActivity.class)));
        addSpaced(tuning, aimTest, 8);
        TextView tips = label(tuning, getString(R.string.aiming_tips), 18, R.color.ink);
        tips.setPadding(0, dp(12), 0, dp(4));
        PointerSettings pointerSettings = new PointerSettings(this);
        flipControl = new Switch(this);
        flipControl.setText(R.string.flip_control);
        flipControl.setMinHeight(dp(48));
        flipControl.setChecked(pointerSettings.flipEnabled());
        flipControl.setOnCheckedChangeListener((button, checked) -> pointerSettings.setFlipEnabled(checked));
        tuning.addView(flipControl);
        flipTip = label(tuning, getString(R.string.flip_tip), 16, R.color.muted);
        recenter = label(tuning, getString(R.string.recenter_tip), 16, R.color.muted);
        fineAim = label(tuning, getString(R.string.touchpad_tip), 16, R.color.muted);
        fineAim.setPadding(0, dp(4), 0, dp(4));

        addSpaced(tuning, new WebLinkButton(this, R.string.support_label, R.string.support_url), 4);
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

    @Override protected void onStart() {
        super.onStart();
        input.registerInputDeviceListener(this, null);
        IntentFilter filter = new IntentFilter(PointerService.CHANGED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(changes, filter);
        showSession();
        updates.onOpen();
    }

    @Override protected void onStop() {
        input.unregisterInputDeviceListener(this);
        unregisterReceiver(changes);
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        flipControl.setChecked(new PointerSettings(this).flipEnabled());
        showSession();
        offerTileAfterPairing();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) offerTileAfterPairing();
    }

    private void offerTileAfterPairing() {
        if (Build.VERSION.SDK_INT < 33 || addTile == null || !hasWindowFocus()) return;
        SharedPreferences prefs = getSharedPreferences("local_pairing", MODE_PRIVATE);
        if (!prefs.getBoolean(WristPointerTile.OFFER_AFTER_PAIRING, false)) return;
        prefs.edit().remove(WristPointerTile.OFFER_AFTER_PAIRING).apply();
        if (!WristPointerTile.isAdded(this)) requestPointerTile();
    }

    @android.annotation.TargetApi(33)
    private void requestPointerTile() {
        getSystemService(StatusBarManager.class).requestAddTileService(
                WristPointerTile.component(this), getString(R.string.app_name),
                Icon.createWithResource(this, R.drawable.ic_wrist_tile), getMainExecutor(), result -> {
                    if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
                            || result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) {
                        WristPointerTile.setAdded(this, true);
                    } else if (result != StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED) {
                        Toast.makeText(this, getString(R.string.add_wrist_tile_manually, getString(R.string.app_name)),
                                Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void showSession() {
        RemoteTarget target = RemoteTarget.active(this);
        boolean legacy = target == null && PointerService.hasLegacyMouse(this);
        boolean paired = RemoteTarget.ready(this);
        PointerService.Session pointer = PointerService.session;
        String status = pointer.message;
        boolean active = pointer.started();
        if (legacy) {
            session.setText("Developer test running");
            detail.setText("You can start the standalone pointer when the test ends.");
        } else if (pointer.phase == PointerService.Phase.PAUSED) {
            session.setText(status);
            detail.setText(target == null ? "The touchpad still works. Resume here or in Quick Settings."
                    : "Phone aiming is paused. Resume here or in Quick Settings.");
        } else if (active) {
            session.setText(status.isEmpty() ? "Starting pointer…" : status);
            detail.setText(target == null ? "You can leave this window and point in other apps."
                    : "Aim this phone at the Aura (" + target.address + "). Tap Click on Aura in Advanced settings.");
        } else if (!status.isEmpty()) {
            session.setText("Pointer stopped");
            detail.setText(status);
        } else if (paired) {
            session.setText("Paired · Ready to start");
            detail.setText(target == null ? "After a puck restart, start the pointer here. Keep Wireless debugging on."
                    : "This phone controls the Aura at " + target.address + ".");
        } else {
            session.setText("Set up wrist control");
            detail.setText("Pair once on this puck to use its motion as the system mouse.");
        }
        run.setText(active ? "Stop pointer" : paired ? "Start pointer" : "Pair this puck");
        run.setEnabled(active || !legacy || !paired);
        resume.setVisibility(pointer.phase == PointerService.Phase.PAUSED ? View.VISIBLE : View.GONE);
        connectionOptions.setVisibility(target == null && paired && !active ? View.VISIBLE : View.GONE);
        aimTest.setVisibility(target == null ? View.VISIBLE : View.GONE);
        recenter.setVisibility(target == null ? View.VISIBLE : View.GONE);
        fineAim.setVisibility(target == null ? View.VISIBLE : View.GONE);
        flipTip.setText(target == null ? getString(R.string.flip_tip)
                : "Roll the phone screen face down, hold briefly, then roll it face up within two seconds. Repeat to resume.");
        if (addTile != null) addTile.setVisibility(paired && !WristPointerTile.isAdded(this) ? View.VISIBLE : View.GONE);
    }

    @Override public void onInputDeviceAdded(int id) { showSession(); }
    @Override public void onInputDeviceRemoved(int id) { showSession(); }
    @Override public void onInputDeviceChanged(int id) { showSession(); }
}
