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
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class PhonePadActivity extends Activity {
    private PhoneTrackpad pad;
    private TextView status;
    private ImageButton hands, recenter, home, keyboardButton, resume;
    private PhoneKeyboard keyboard;
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { refresh(); }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int inset = Math.round(16 * getResources().getDisplayMetrics().density);
        page.setPadding(0, inset, 0, inset);
        ScreenHeader heading = new ScreenHeader(this, "Phone trackpad");
        heading.setPadding(inset, 0, inset, 0);
        page.addView(heading);
        ImageButton help = icon("Trackpad help", R.drawable.ic_pad_help, this::showHelp);
        heading.addView(help, new LinearLayout.LayoutParams(dp(48), dp(48)));

        FrameLayout surface = new FrameLayout(this);
        page.addView(surface, new LinearLayout.LayoutParams(-1, 0, 1));
        pad = new PhoneTrackpad(this, (buttons, x, y, wheel) -> {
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

        LinearLayout actions = new LinearLayout(this);
        actions.setPadding(inset, dp(4), inset, 0);
        page.addView(actions);
        recenter = icon("Recenter", R.drawable.ic_pad_recenter, () -> serviceAction(PointerService.RECENTER));
        home = icon("Start menu", R.drawable.ic_pad_home, () -> navigate(AuraNavigation.HOME));
        keyboardButton = icon("Keyboard", R.drawable.ic_pad_keyboard, () -> {
            PuckConnection peer = PointerService.keyboardConnection();
            if (peer != null) {
                keyboard = new PhoneKeyboard(this, peer);
                keyboard.show();
            }
        });
        hands = icon("Use hands", R.drawable.ic_pad_hand, () -> serviceAction(PointerService.USE_HANDS));
        ImageButton stop = icon("Stop phone pointer", R.drawable.ic_pad_stop, () -> {
            stopService(new Intent(this, PointerService.class));
            finish();
        });
        for (ImageButton button : new ImageButton[]{recenter, home, keyboardButton, hands, stop})
            actions.addView(button, new LinearLayout.LayoutParams(0, dp(52), 1));
        setContentView(page);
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
        startService(new Intent(this, PointerService.class).setAction(action));
    }

    private void showHelp() {
        new AlertDialog.Builder(this).setTitle("Trackpad help").setMessage(
                "Slide one finger to aim, tap to click, or hold and slide to drag. Scroll with two fingers.\n\n"
                + "From either side mark, swipe inward for Back, up for Recent apps, or down for Quick Settings. "
                + "You can also swipe up or down with three fingers in the middle.\n\n"
                + "The hand switches to hands mode. After a flip pause or hands mode, tap the symbol in the middle to resume.\n\n"
                + "Use the crosshair to recenter and the home icon for the Aura launcher. "
                + "Select a text field on the Aura, then tap the keyboard to type. The square stops the session.")
                .setPositiveButton("Done", null).show();
    }

    private void navigate(AuraNavigation action) {
        startService(new Intent(this, PointerService.class).setAction(PointerService.NAVIGATE)
                .putExtra(PointerService.NAVIGATE, action));
    }

    private void refresh() {
        PointerService.Session session = PointerService.session;
        if (!session.started() || RemoteTarget.active(this) == null) { finish(); return; }
        boolean usingHands = session.phase == PointerService.Phase.HANDS;
        boolean padActive = session.running() || session.phase == PointerService.Phase.PAUSED;
        if (!padActive) pad.cancelGesture();
        pad.setEnabled(padActive);
        pad.setAlpha(padActive ? 1f : .45f);
        recenter.setEnabled(padActive);
        home.setEnabled(padActive);
        keyboardButton.setEnabled(padActive);
        if (!padActive && keyboard != null) keyboard.dismiss();
        hands.setEnabled(padActive);
        resume.setVisibility(session.canResume() ? View.VISIBLE : View.GONE);
        if (session.canResume()) {
            String label = usingHands ? "Hands mode. Resume wrist tracking" : "Wrist aiming paused. Resume wrist tracking";
            resume.setImageResource(usingHands ? R.drawable.ic_pad_hand : R.drawable.ic_pad_pause);
            resume.setContentDescription(label);
            resume.setTooltipText(label);
        }
        boolean connecting = session.phase == PointerService.Phase.CONNECTING;
        status.setVisibility(connecting ? View.VISIBLE : View.GONE);
        if (connecting) status.setText(session.message);
    }

    @Override protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(PointerService.CHANGED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(changes, filter);
        refresh();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused && pad != null) pad.cancelGesture();
    }

    @Override protected void onStop() {
        if (keyboard != null) keyboard.dismiss();
        pad.cancelGesture();
        unregisterReceiver(changes);
        super.onStop();
    }
}
