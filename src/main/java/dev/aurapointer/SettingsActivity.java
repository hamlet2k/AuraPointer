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
    static final String OPEN_TRACKPAD = "dev.aurapointer.OPEN_TRACKPAD";
    private InputManager input;
    private TextView session;
    private TextView detail;
    private ControllerSelector selector;
    private TuningControls adjustments;
    private LinearLayout aimingTips;
    private Button run, resume, connectionOptions, openPad;
    private boolean openPadWhenReady, resumed;
    private Switch flipControl;
    private Button addTile;
    private Button physicalKeyboard;
    private UpdatePanel updates;
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { showSession(); }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        openPadWhenReady = state != null ? state.getBoolean("open_pad") : OPEN_TRACKPAD.equals(getIntent().getAction());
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
        if (AuraHardware.isPuck()) {
            selector = new ControllerSelector(this, state, this::showSession);
            addSpaced(pointer, selector, 10);
        }
        session = label(pointer, "", 18, R.color.mint);
        session.setPadding(0, dp(12), 0, 0);
        detail = label(pointer, "", 16, R.color.muted);
        detail.setPadding(0, dp(6), 0, dp(18));
        run = new Button(this);
        run.setBackgroundResource(R.drawable.control_primary);
        run.setTextColor(getColor(R.color.deep));
        run.setOnClickListener(v -> {
            Intent service = new Intent(this, PointerService.class);
            if (PointerService.session.started()) {
                openPadWhenReady = false;
                stopService(service);
            }
            else if (selector != null && PointerService.hasMouse(this, PointerService.PHONE_MOUSE)) {
                selector.choosePhoneStop();
            } else if (!AuraHardware.isPuck()) {
                startActivity(new Intent(this, PhonePadActivity.class).setAction(PhonePadActivity.BLUETOOTH));
            } else if (RemoteTarget.ready(this)) {
                startForegroundService(service);
            } else startActivity(new Intent(this, PairActivity.class));
        });
        pointer.addView(run);
        openPad = new Button(this);
        openPad.setText("Open trackpad");
        openPad.setOnClickListener(v -> startActivity(new Intent(this, PhonePadActivity.class)));
        addSpaced(pointer, openPad, 4);
        resume = new Button(this);
        resume.setText(R.string.resume_pointer);
        resume.setOnClickListener(v -> startService(new Intent(this, PointerService.class).setAction(PointerService.RESUME)));
        addSpaced(pointer, resume, 4);
        connectionOptions = new Button(this);
        connectionOptions.setText(AuraHardware.isPuck() ? "Connection options" : "Advanced connections");
        connectionOptions.setOnClickListener(v -> startActivity(new Intent(this,
                AuraHardware.isPuck() ? PairActivity.class : AdvancedActivity.class)));
        addSpaced(pointer, connectionOptions, 8);
        if (Build.VERSION.SDK_INT >= 33) {
            addTile = new Button(this);
            addTile.setText(R.string.add_wrist_tile);
            addTile.setOnClickListener(v -> requestPointerTile());
            addSpaced(pointer, addTile, 8);
        }

        if (AuraHardware.isPuck()) {
            addSpaced(pointer, new WebLinkButton(this, R.string.setup_guide_label, R.string.setup_guide_url), 4);
            physicalKeyboard = new Button(this, null, android.R.attr.borderlessButtonStyle);
            physicalKeyboard.setText("Phone keyboard layout");
            physicalKeyboard.setOnClickListener(v -> {
                String mapping = BluetoothKeyboardLayout.receiverStatus();
                new android.app.AlertDialog.Builder(this).setTitle("Phone keyboard layout")
                        .setMessage(mapping.isEmpty() ? "Connect the phone’s Bluetooth trackpad to check its layout." : mapping)
                        .setPositiveButton("Physical keyboard settings", (d, which) -> {
                            try { startActivity(new Intent(android.provider.Settings.ACTION_HARD_KEYBOARD_SETTINGS)); }
                            catch (android.content.ActivityNotFoundException missing) {
                                Toast.makeText(this, "Open Settings → System → Keyboard → Physical keyboard.", Toast.LENGTH_LONG).show();
                            }
                        }).setNegativeButton("Done", null).show();
            });
            addSpaced(pointer, physicalKeyboard, 0);
        } else {
            Button guide = new Button(this, null, android.R.attr.borderlessButtonStyle);
            guide.setText(R.string.setup_guide_label);
            guide.setOnClickListener(v -> new android.app.AlertDialog.Builder(this).setTitle("Pair over Bluetooth")
                    .setMessage("Open the Bluetooth trackpad and make your phone discoverable. On the Aura, open Settings → Connected devices → Pair new device. Select your phone and confirm the matching code on both devices.\n\nNext time, open the trackpad to reconnect. If you have more than one Aura, use Trackpad help to change receivers.")
                    .setPositiveButton("Done", null).show());
            addSpaced(pointer, guide, 4);
        }

        adjustments = new TuningControls(this, false);
        tuning.addView(adjustments);
        if (AuraHardware.isPuck()) {
            Button aimTest = new Button(this);
            aimTest.setText(R.string.test_pointer_settings);
            aimTest.setOnClickListener(v -> startActivity(new Intent(this, PointerActivity.class)));
            addSpaced(tuning, aimTest, 8);
        }
        aimingTips = new LinearLayout(this);
        aimingTips.setOrientation(LinearLayout.VERTICAL);
        tuning.addView(aimingTips);
        TextView tips = label(aimingTips, getString(R.string.aiming_tips), 18, R.color.ink);
        tips.setPadding(0, dp(12), 0, dp(4));
        PointerSettings pointerSettings = new PointerSettings(this);
        flipControl = new Switch(this);
        flipControl.setText(R.string.flip_control);
        flipControl.setMinHeight(dp(48));
        flipControl.setChecked(pointerSettings.flipEnabled());
        flipControl.setOnCheckedChangeListener((button, checked) -> pointerSettings.setFlipEnabled(checked));
        aimingTips.addView(flipControl);
        label(aimingTips, AuraHardware.isPuck() ? getString(R.string.flip_tip)
                : "Roll the phone screen face down, hold briefly, then roll it face up within two seconds. Repeat to resume.", 16, R.color.muted);
        if (AuraHardware.isPuck()) {
            label(aimingTips, getString(R.string.recenter_tip), 16, R.color.muted);
            TextView fineAim = label(aimingTips, getString(R.string.touchpad_tip), 16, R.color.muted);
            fineAim.setPadding(0, dp(4), 0, dp(4));
        }

        addSpaced(tuning, new WebLinkButton(this, R.string.support_label, R.string.support_url), 4);
        updates = new UpdatePanel(this);
        addSpaced(panel, updates, 4);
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
        if (selector != null) selector.listen(true);
        input.registerInputDeviceListener(this, null);
        IntentFilter filter = new IntentFilter(PointerService.CHANGED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(changes, filter);
        showSession();
        updates.onOpen();
    }

    @Override protected void onStop() {
        if (selector != null) selector.listen(false);
        input.unregisterInputDeviceListener(this);
        unregisterReceiver(changes);
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        flipControl.setChecked(new PointerSettings(this).flipEnabled());
        showSession();
        offerTileAfterPairing();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (OPEN_TRACKPAD.equals(intent.getAction())) {
            openPadWhenReady = true;
            showSession();
        }
    }

    @Override protected void onPause() {
        resumed = false;
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("open_pad", openPadWhenReady);
        if (selector != null) selector.save(state);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) offerTileAfterPairing();
    }

    private void offerTileAfterPairing() {
        if (!AuraHardware.isPuck() || Build.VERSION.SDK_INT < 33 || addTile == null || !hasWindowFocus()) return;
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
        if (physicalKeyboard != null) physicalKeyboard.setVisibility(BluetoothKeyboardLayout.receiverStatus().isEmpty() ? View.GONE : View.VISIBLE);
        RemoteTarget target = RemoteTarget.active(this);
        boolean puck = AuraHardware.isPuck();
        boolean legacy = puck && PointerService.hasLegacyMouse(this);
        boolean paired = RemoteTarget.ready(this);
        PointerService.Session pointer = PointerService.session;
        String status = pointer.message;
        boolean active = pointer.started();
        boolean peer = puck && PointerService.hasMouse(this, PointerService.PHONE_MOUSE);
        run.setVisibility(View.VISIBLE);
        if (peer) {
            session.setText("External phone active");
            detail.setText("To switch controllers, stop the pointer on the phone and start it here.");
        } else if (legacy) {
            session.setText("Developer test running");
            detail.setText("You can start the standalone pointer when the test ends.");
        } else if (pointer.phase == PointerService.Phase.HANDS) {
            session.setText(status);
            detail.setText("Phone movement and touch are paused. Resume when you want to point again.");
        } else if (pointer.phase == PointerService.Phase.PAUSED) {
            session.setText(status);
            detail.setText(target == null ? "The touchpad still works. Resume here or in Quick Settings."
                    : "Phone aiming is paused. Resume here or in Quick Settings.");
        } else if (active) {
            session.setText(status.isEmpty() ? "Starting pointer…" : status);
            detail.setText(target == null ? "You can leave this window and point in other apps."
                    : "Aim with this phone. Use its trackpad for fine movement, clicks and scrolling.");
        } else if (!puck) {
            session.setText(R.string.bluetooth_phone_control);
            detail.setText(R.string.bluetooth_phone_ready);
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
        if (!puck) run.setText(active ? "Stop Wi-Fi pointer" : "Open Bluetooth trackpad");
        else run.setText(active ? "Stop pointer" : paired ? "Start pointer" : "Connection options");
        run.setEnabled(!paired || active || (!peer && !legacy));
        boolean padReady = target != null && (pointer.running() || pointer.canResume());
        openPad.setVisibility(padReady ? View.VISIBLE : View.GONE);
        if (resumed && openPadWhenReady && padReady) {
            openPadWhenReady = false;
            startActivity(new Intent(this, PhonePadActivity.class));
        } else if (!active && !status.isEmpty()) openPadWhenReady = false;
        resume.setText(pointer.phase == PointerService.Phase.HANDS ? "Resume phone pointer" : getString(R.string.resume_pointer));
        resume.setVisibility(pointer.canResume() ? View.VISIBLE : View.GONE);
        if (addTile != null) addTile.setVisibility(puck && paired && !WristPointerTile.isAdded(this) ? View.VISIBLE : View.GONE);
        if (selector != null) selector.render(paired, peer, legacy, session, detail, run);
        connectionOptions.setVisibility(!puck || paired || peer || run.getVisibility() == View.GONE ? View.VISIBLE : View.GONE);
        boolean switching = selector != null && selector.switching();
        adjustments.switching(switching);
        aimingTips.setVisibility(peer || switching ? View.GONE : View.VISIBLE);
    }

    @Override public void onInputDeviceAdded(int id) { showSession(); }
    @Override public void onInputDeviceRemoved(int id) { showSession(); }
    @Override public void onInputDeviceChanged(int id) { showSession(); }
}
