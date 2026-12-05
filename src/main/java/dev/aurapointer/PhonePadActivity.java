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
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class PhonePadActivity extends Activity {
    static final String BLUETOOTH = "dev.aurapointer.BLUETOOTH_TRACKPAD";
    private BluetoothController bluetooth;
    private LinearLayout connection, actions;
    private TextView connectionStatus;
    private Button connect, discover;
    private PhoneTrackpad pad;
    private TextView status;
    private ImageButton hands, recenter, home, keyboardButton, resume;
    private PhoneKeyboard keyboard;
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { refresh(); }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (BLUETOOTH.equals(getIntent().getAction()) && !AuraHardware.isPuck()) {
            bluetooth = new BluetoothController(this, state);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int inset = Math.round(16 * getResources().getDisplayMetrics().density);
        page.setPadding(0, inset, 0, inset);
        ScreenHeader heading = new ScreenHeader(this, bluetooth == null ? "Phone trackpad" : "Bluetooth trackpad");
        heading.setPadding(inset, 0, inset, 0);
        page.addView(heading);
        ImageButton help = icon("Trackpad help", R.drawable.ic_pad_help, this::showHelp);
        heading.addView(help, new LinearLayout.LayoutParams(dp(48), dp(48)));

        if (bluetooth != null) {
            connection = new LinearLayout(this);
            connection.setOrientation(LinearLayout.VERTICAL);
            connection.setPadding(inset, dp(12), inset, dp(12));
            connectionStatus = new TextView(this);
            connectionStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            connection.addView(connectionStatus);
            discover = new Button(this);
            discover.setText(R.string.bluetooth_discoverable);
            discover.setOnClickListener(v -> bluetooth.discover());
            connection.addView(discover);
            connect = new Button(this);
            connect.setOnClickListener(v -> bluetooth.primary());
            connection.addView(connect);
            page.addView(connection);
        }

        FrameLayout surface = new FrameLayout(this);
        page.addView(surface, new LinearLayout.LayoutParams(-1, 0, 1));
        pad = new PhoneTrackpad(this, (buttons, x, y, wheel) -> {
            if (bluetooth != null) { bluetooth.pad(buttons, x, y, wheel); return; }
            PhoneTrackpad.Output sink = PointerService.padOutput;
            if (sink != null) sink.send(buttons, x, y, wheel);
        }, this::navigate);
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

        actions = new LinearLayout(this);
        actions.setPadding(inset, dp(4), inset, 0);
        page.addView(actions);
        recenter = icon("Recenter", R.drawable.ic_pad_recenter, () -> serviceAction(PointerService.RECENTER));
        home = icon("Start menu", R.drawable.ic_pad_home, () -> navigate(AuraNavigation.HOME));
        keyboardButton = icon("Keyboard", R.drawable.ic_pad_keyboard, () -> {
            PhoneKeyboard.Output peer = keyboardOutput();
            if (peer != null) {
                keyboard = new PhoneKeyboard(this, peer, bluetooth == null);
                keyboard.show();
            }
        });
        hands = icon("Use hands", R.drawable.ic_pad_hand, () -> serviceAction(PointerService.USE_HANDS));
        ImageButton stop = icon("Stop phone pointer", R.drawable.ic_pad_stop, () -> {
            if (bluetooth == null) stopService(new Intent(this, PointerService.class));
            finish();
        });
        for (ImageButton button : new ImageButton[]{recenter, home, keyboardButton, hands, stop})
            actions.addView(button, new LinearLayout.LayoutParams(0, dp(52), 1));
        setContentView(page);
    }

    private PhoneKeyboard.Output keyboardOutput() {
        if (bluetooth != null) return bluetooth.keyboard();
        PuckConnection peer = PointerService.keyboardConnection();
        if (peer == null) return null;
        return (remove, text, paste, enter, layout) -> {
            if (peer != PointerService.keyboardConnection()) throw new IllegalStateException("Phone session ended");
            peer.type(remove, text, paste, enter);
        };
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
                "Slide one finger to aim, tap to click, or hold and slide to drag. Scroll with two fingers.\n\n"
                + (bluetooth == null ? "From either side mark, swipe inward for Back, up for Recent apps, or down for Quick Settings. "
                + "You can also swipe up or down with three fingers in the middle.\n\n"
                : "Swipe inward from a side mark for Back, or up for Recent apps. Open Quick Settings on the Aura. "
                + "Match the physical keyboard layout in the typing dialog to the one on the Aura. Keep the trackpad open while using Bluetooth.\n\n")
                + "The hand switches to hands mode. After a flip pause or hands mode, tap the symbol in the middle to resume.\n\n"
                + "Use the crosshair to recenter and the home icon for the Aura launcher. "
                + "Select a text field on the Aura, then tap the keyboard to type. The square stops the session.")
                .setPositiveButton("Done", null);
        if (bluetooth != null && (bluetooth.state == BluetoothController.State.ACTIVE
                || bluetooth.state == BluetoothController.State.CONNECTING))
            help.setNeutralButton("Change receiver", (dialog, which) -> bluetooth.chooseHost());
        help.show();
    }

    private void navigate(AuraNavigation action) {
        if (bluetooth != null) { bluetooth.navigate(action); return; }
        startService(new Intent(this, PointerService.class).setAction(PointerService.NAVIGATE)
                .putExtra(PointerService.NAVIGATE, action));
    }

    void refresh() {
        PointerService.Session session = PointerService.session;
        if (bluetooth != null) {
            if (session.started()) { finish(); return; }
            boolean active = bluetooth.state == BluetoothController.State.ACTIVE;
            connection.setVisibility(active ? View.GONE : View.VISIBLE);
            connectionStatus.setText(bluetooth.message);
            String button = null;
            switch (bluetooth.state) {
                case PERMISSION: button = "Allow Nearby devices"; break;
                case RADIO_OFF: button = "Turn on Bluetooth"; break;
                case READY: button = "Choose paired Aura"; break;
                case ERROR: button = "Retry"; break;
                default: break;
            }
            connect.setVisibility(button == null ? View.GONE : View.VISIBLE);
            if (button != null) connect.setText(button);
            discover.setVisibility(bluetooth.state == BluetoothController.State.READY ? View.VISIBLE : View.GONE);
            actions.setVisibility(active ? View.VISIBLE : View.GONE);
            pad.setVisibility(active ? View.VISIBLE : View.GONE);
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
        home.setEnabled(padActive);
        keyboardButton.setEnabled(padActive);
        if (!padActive && keyboard != null) keyboard.dismiss();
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
        if (bluetooth != null && !PointerService.session.started()) bluetooth.start();
        refresh();
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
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
        if (keyboard != null) keyboard.dismiss();
        pad.cancelGesture();
        if (bluetooth != null) bluetooth.stop();
        unregisterReceiver(changes);
        super.onStop();
    }
}
