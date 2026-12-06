package dev.aurapointer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class PhonePadActivity extends Activity {
    static final String BLUETOOTH = "dev.aurapointer.BLUETOOTH_TRACKPAD";
    static final String SETUP = "dev.aurapointer.SETUP_BLUETOOTH";
    private ImageButton tuningButton;
    private BluetoothController bluetooth;
    private LinearLayout connection, navigationBar;
    private TextView connectionStatus;
    private Button connect;
    private PhoneTrackpad pad;
    private TextView status;
    private ImageButton hands, recenter, keyboardButton, resume;
    private PhoneKeyboard keyboard;
    private PhoneDictation dictation;
    private ImageButton microphone;
    private FrameLayout surface;
    private boolean allowPaste;
    private int padButtons;
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { refresh(); }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if ((BLUETOOTH.equals(getIntent().getAction()) || setupOnly()) && !AuraHardware.isPuck()) {
            bluetooth = new BluetoothController(this, state);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int inset = Math.round(16 * getResources().getDisplayMetrics().density);
        page.setPadding(0, inset, 0, inset);
        ScreenHeader heading = new ScreenHeader(this, setupOnly() ? "Set up Bluetooth" : bluetooth == null ? "Wi-Fi trackpad" : "Bluetooth trackpad");
        heading.setPadding(inset, 0, inset, 0);
        page.addView(heading);
        ImageButton help = icon("Trackpad help", R.drawable.ic_pad_help, this::showHelp);
        if (bluetooth != null) {
            dictation = new PhoneDictation(this);
            microphone = icon("Dictate on the Aura", R.drawable.ic_pad_mic, () -> {
                if (keyboard == null) {
                    PhoneKeyboard.Output peer = keyboardOutput();
                    if (peer == null) return;
                    keyboard = new PhoneKeyboard(this, surface, peer, true);
                }
                dictation.start(keyboard);
            });
            heading.addView(microphone, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        tuningButton = icon("Pointer settings", R.drawable.ic_tuning, this::showTuning);
        heading.addView(tuningButton, new LinearLayout.LayoutParams(dp(48), dp(48)));
        heading.addView(help, new LinearLayout.LayoutParams(dp(48), dp(48)));

        if (bluetooth != null) {
            connection = new LinearLayout(this);
            connection.setOrientation(LinearLayout.VERTICAL);
            connection.setPadding(inset, dp(12), inset, dp(12));
            connectionStatus = new TextView(this);
            connectionStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            connection.addView(connectionStatus);
            connect = new Button(this);
            connect.setOnClickListener(v -> bluetooth.primary());
            connection.addView(connect);
            page.addView(connection);
        }

        surface = new FrameLayout(this);
        // A second finger landing over a button still belongs to the gesture already on the pad.
        surface.setMotionEventSplittingEnabled(false);
        page.addView(surface, new LinearLayout.LayoutParams(-1, 0, 1));
        pad = new PhoneTrackpad(this, this::sendPad, this::navigate, span -> {
            TwoFingerGesture.Pinch pinch = PointerService.padPinch;
            if (bluetooth != null) bluetooth.pinch(span);
            else if (pinch != null) pinch.span(span);
        });
        surface.addView(pad, new FrameLayout.LayoutParams(-1, -1));
        resume = icon("Resume wrist tracking", R.drawable.ic_pad_pause, () -> serviceAction(PointerService.RESUME));
        GradientDrawable disc = new GradientDrawable();
        disc.setShape(GradientDrawable.OVAL);
        disc.setColor(getColor(R.color.panel));
        disc.setStroke(dp(2), getColor(R.color.mint));
        resume.setBackground(new RippleDrawable(ColorStateList.valueOf(0x448AE7CA), disc, null));
        resume.setScaleType(ImageView.ScaleType.FIT_CENTER);
        resume.setPadding(dp(23), dp(23), dp(23), dp(23));
        resume.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        surface.addView(resume, new FrameLayout.LayoutParams(dp(92), dp(92), Gravity.CENTER));
        status = new TextView(this);
        status.setGravity(Gravity.CENTER);
        status.setPadding(inset, 0, inset, 0);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        surface.addView(status, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));

        recenter = icon("Recenter", R.drawable.ic_pad_recenter, () -> serviceAction(PointerService.RECENTER));
        keyboardButton = icon("Keyboard", R.drawable.ic_pad_keyboard, () -> {
            if (keyboard != null && keyboard.editing() && imeVisible()) { keyboard.hide(); return; }
            if (keyboard == null) {
                PhoneKeyboard.Output peer = keyboardOutput();
                if (peer == null) return;
                keyboard = new PhoneKeyboard(this, surface, peer, bluetooth != null);
                keyboard.allowPaste(allowPaste);
            }
            keyboard.show();
        });
        hands = icon("Use hands", R.drawable.ic_pad_hand, () -> serviceAction(PointerService.USE_HANDS));
        addPadButton(recenter, Gravity.LEFT);
        addPadButton(keyboardButton, Gravity.CENTER_HORIZONTAL);
        addPadButton(hands, Gravity.RIGHT);

        navigationBar = new LinearLayout(this);
        navigationBar.setPadding(inset, dp(4), inset, 0);
        page.addView(navigationBar);
        addNavigationButton("Back on Aura", R.drawable.ic_pad_back, AuraNavigation.BACK);
        addNavigationButton("Home on Aura", R.drawable.ic_pad_home, AuraNavigation.HOME);
        addNavigationButton("Recent apps on Aura", R.drawable.ic_pad_recents, AuraNavigation.RECENTS);
        setContentView(page);
    }

    boolean setupOnly() { return SETUP.equals(getIntent().getAction()); }

    private void showTuning() {
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        TuningControls controls = new TuningControls(this, true);
        controls.networkSelection(bluetooth == null);
        controls.setPadding(dp(20), dp(12), dp(20), dp(10));
        scroll.addView(controls);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Pointer settings").setView(scroll)
                .setPositiveButton("Done", null).create();
        dialog.show();
        dialog.getWindow().setGravity(Gravity.BOTTOM);
    }

    private void addPadButton(ImageButton button, int gravity) {
        FrameLayout.LayoutParams bounds = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.BOTTOM | gravity);
        bounds.setMargins(dp(8), 0, dp(8), dp(6));
        surface.addView(button, bounds);
    }

    private void addNavigationButton(String label, int drawable, AuraNavigation action) {
        ImageButton button = icon(label, drawable, () -> navigate(action));
        navigationBar.addView(button, new LinearLayout.LayoutParams(0, dp(52), 1));
    }

    PhoneKeyboard.Output keyboardOutput() {
        if (bluetooth != null) return bluetooth.keyboard();
        PuckConnection peer = PointerService.keyboardConnection();
        if (peer == null) return null;
        return (remove, text, paste, enter) -> {
            if (peer != PointerService.keyboardConnection()) throw new IllegalStateException("Phone session ended");
            peer.type(remove, text, paste, enter);
        };
    }

    boolean imeVisible() {
        View root = getWindow().getDecorView();
        if (Build.VERSION.SDK_INT >= 30 && root.getRootWindowInsets() != null)
            return root.getRootWindowInsets().isVisible(android.view.WindowInsets.Type.ime());
        android.graphics.Rect visible = new android.graphics.Rect();
        root.getWindowVisibleDisplayFrame(visible);
        return root.getHeight() - visible.bottom > dp(100);
    }

    void keyboardFailed(PhoneKeyboard source) {
        if (keyboard == source) closeKeyboard();
    }

    boolean nativeTyping() { return bluetooth != null && bluetooth.nativeTyping(); }

    private void closeKeyboard() {
        if (dictation != null) dictation.cancel();
        if (keyboard != null) keyboard.close();
        keyboard = null;
    }

    private void sendPad(int buttons, int x, int y, int wheel, int pan) {
        if (buttons != 0 && padButtons == 0 && keyboard != null) {
            if (dictation != null) dictation.cancel();
            keyboard.newTarget();
        }
        padButtons = buttons;
        Runnable move = () -> {
            if (bluetooth != null) bluetooth.pad(buttons, x, y, wheel, pan);
            else {
                PhoneTrackpad.Output sink = PointerService.padOutput;
                if (sink != null) sink.send(buttons, x, y, wheel, pan);
            }
        };
        if (keyboard != null) keyboard.afterTyping(move);
        else move.run();
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private ImageButton icon(String label, int resource, Runnable action) {
        ImageButton button = new ImageButton(this, null, android.R.attr.borderlessButtonStyle);
        button.setImageResource(resource);
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setImageTintList(new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{getColor(R.color.panel_border), getColor(R.color.ink)}));
        button.setContentDescription(label);
        button.setTooltipText(label);
        button.setOnClickListener(v -> { if (pad != null) pad.cancelGesture(); action.run(); });
        return button;
    }

    private void serviceAction(String action) {
        if (bluetooth != null) {
            if (PointerService.RECENTER.equals(action)) bluetooth.recenter();
            else bluetooth.useHands(PointerService.USE_HANDS.equals(action));
            return;
        }
        startService(new Intent(this, PointerService.class).setAction(action));
    }

    private void showHelp() {
        AlertDialog.Builder help = new AlertDialog.Builder(this).setTitle("Trackpad help").setMessage(
                "Slide one finger to aim, tap to click, or hold and slide to drag. Tap with two fingers to right-click. Slide both fingers together to scroll vertically or horizontally.\n\n"
                + "Point at a photo, map, or page that supports zoom. Spread two fingers to zoom in or pinch them together to zoom out.\n\n"
                + (bluetooth == null ? "From either side mark, swipe inward for Back, up for Recent apps, or down for Quick Settings. "
                + "You can also swipe up or down with three fingers in the middle.\n\n"
                : "If an app ignores pinch, try keyboard zoom below. For native pinch after updating an older pairing, you may need to forget the phone on the Aura and pair again.\n\n"
                + "Swipe three fingers up for Recent apps or down for Quick Settings. If your phone takes those gestures, use one finger on either pair of arrows. Swipe inward from either side for Back. "
                + "Tap a text field in the glasses, then tap Keyboard or the microphone on your phone.\n\n")
                + "The hand switches to hands mode. After a flip pause or hands mode, tap the symbol in the middle to resume.\n\n"
                + "The bottom row controls Back, Home, and Recent apps on the Aura. The top-left arrow closes the phone trackpad and stops tracking. "
                + "Tap Keyboard to type. The trackpad stays active above your phone keyboard. Click another field to continue there. Tap Keyboard again to hide it.")
                .setPositiveButton("Done", null);
        if (bluetooth == null) {
            CheckBox paste = new CheckBox(this);
            paste.setText("Allow Unicode paste (replaces the Aura clipboard)");
            paste.setChecked(allowPaste);
            paste.setOnCheckedChangeListener((button, checked) -> {
                allowPaste = checked;
                if (keyboard != null) keyboard.allowPaste(checked);
            });
            help.setView(paste);
        } else {
            CheckBox zoom = new CheckBox(this);
            zoom.setText("Use keyboard zoom shortcuts for pinch");
            zoom.setChecked(bluetooth.zoomKeys());
            zoom.setOnCheckedChangeListener((button, checked) -> bluetooth.setZoomKeys(checked));
            help.setView(zoom);
        }
        if (bluetooth != null && (bluetooth.state == BluetoothController.State.READY || bluetooth.state == BluetoothController.State.ACTIVE
                || bluetooth.state == BluetoothController.State.CONNECTING))
            help.setNeutralButton("Choose paired Aura", (dialog, which) -> bluetooth.chooseHost());
        help.show();
    }

    private void navigate(AuraNavigation action) {
        if (dictation != null) dictation.cancel();
        Runnable navigation = () -> {
            if (bluetooth != null) bluetooth.navigate(action);
            else startService(new Intent(this, PointerService.class).setAction(PointerService.NAVIGATE)
                    .putExtra(PointerService.NAVIGATE, action));
        };
        if (keyboard == null) navigation.run();
        else { keyboard.newTarget(); keyboard.afterTyping(navigation); }
    }

    void refresh() {
        PointerService.Session session = PointerService.session;
        if (bluetooth != null) {
            if (session.started() || ControllerConnections.removed(this, ControllerSelector.Source.BLUETOOTH)) { finish(); return; }
            boolean active = bluetooth.state == BluetoothController.State.ACTIVE;
            connection.setVisibility(active ? View.GONE : View.VISIBLE);
            connectionStatus.setText(bluetooth.message);
            String button = null;
            switch (bluetooth.state) {
                case PERMISSION: button = "Allow Nearby devices"; break;
                case RADIO_OFF: button = "Turn on Bluetooth"; break;
                case READY: button = bluetooth.setupButton(); break;
                case ERROR: button = "Retry"; break;
                default: break;
            }
            connect.setVisibility(button == null ? View.GONE : View.VISIBLE);
            if (button != null) connect.setText(button);
            tuningButton.setVisibility(active ? View.VISIBLE : View.GONE);
            microphone.setVisibility(active ? View.VISIBLE : View.GONE);
            microphone.setEnabled(active && !bluetooth.hands);
            navigationBar.setVisibility(active ? View.VISIBLE : View.GONE);
            surface.setVisibility(active ? View.VISIBLE : View.GONE);
            status.setVisibility(View.GONE);
            renderPad(active && !bluetooth.hands, active && (bluetooth.hands || bluetooth.paused), bluetooth.hands);
            return;
        }
        if (!session.started() || RemoteTarget.active(this) == null) { finish(); return; }
        boolean padActive = session.running() || session.phase == PointerService.Phase.PAUSED;
        renderPad(padActive, session.canResume(), session.phase == PointerService.Phase.HANDS);
        boolean connecting = session.phase == PointerService.Phase.CONNECTING;
        status.setVisibility(connecting ? View.VISIBLE : View.GONE);
        if (connecting) status.setText(session.message);
    }

    private void renderPad(boolean padActive, boolean canResume, boolean usingHands) {
        if (!padActive) pad.cancelGesture();
        pad.setEnabled(padActive);
        pad.setAlpha(padActive ? 1f : .45f);
        recenter.setEnabled(padActive);
        for (int i = 0; i < navigationBar.getChildCount(); i++)
            navigationBar.getChildAt(i).setEnabled(padActive);
        keyboardButton.setEnabled(padActive);
        if (!padActive) closeKeyboard();
        hands.setEnabled(padActive);
        resume.setVisibility(canResume ? View.VISIBLE : View.GONE);
        if (canResume) {
            String label = usingHands ? "Hands mode. Resume wrist tracking" : "Wrist aiming paused. Resume wrist tracking";
            resume.setImageResource(usingHands ? R.drawable.ic_pad_hand : R.drawable.ic_pad_pause);
            resume.setContentDescription(label);
            resume.setTooltipText(label);
        }
    }

    @Override protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(PointerService.CHANGED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(changes, filter);
        if (bluetooth != null && !PointerService.session.started() && !ControllerConnections.removed(this, ControllerSelector.Source.BLUETOOTH)) bluetooth.start();
        refresh();
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (dictation != null && code == PhoneDictation.PERMISSION) dictation.permissionResult(results);
        if (bluetooth != null && code == BluetoothController.PERMISSIONS) bluetooth.permissionResult();
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (bluetooth != null) bluetooth.systemResult(code, result);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (bluetooth != null) bluetooth.save(state);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused && pad != null) pad.cancelGesture();
    }

    @Override protected void onStop() {
        pad.cancelGesture();
        closeKeyboard();
        if (bluetooth != null) bluetooth.stop();
        else if (isFinishing() && RemoteTarget.active(this) != null && PointerService.session.started())
            stopService(new Intent(this, PointerService.class));
        unregisterReceiver(changes);
        super.onStop();
    }
}
