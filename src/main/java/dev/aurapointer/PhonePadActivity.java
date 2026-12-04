package dev.aurapointer;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class PhonePadActivity extends Activity {
    private PhoneTrackpad pad;
    private TextView status;
    private Button hands, recenter;
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { refresh(); }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int inset = Math.round(16 * getResources().getDisplayMetrics().density);
        page.setPadding(inset, inset, inset, inset);
        page.addView(new ScreenHeader(this, "Phone trackpad"));
        status = new TextView(this);
        status.setTextColor(getColor(R.color.mint));
        status.setAccessibilityLiveRegion(TextView.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(status);
        TextView hint = new TextView(this);
        hint.setText("Slide to aim · Tap to click · Hold and slide to drag · Scroll with two fingers");
        hint.setPadding(0, inset, 0, inset);
        page.addView(hint);
        pad = new PhoneTrackpad(this, (buttons, x, y, wheel) -> {
            PhoneTrackpad.Output sink = PointerService.padOutput;
            if (sink != null) sink.send(buttons, x, y, wheel);
        });
        page.addView(pad, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout actions = new LinearLayout(this);
        page.addView(actions);
        recenter = new Button(this);
        recenter.setText("Recenter");
        recenter.setOnClickListener(v -> {
            pad.cancelGesture();
            startService(new Intent(this, PointerService.class).setAction(PointerService.RECENTER));
        });
        actions.addView(recenter, new LinearLayout.LayoutParams(0, -2, 1));
        hands = new Button(this);
        hands.setOnClickListener(v -> {
            pad.cancelGesture();
            String action = PointerService.session.phase == PointerService.Phase.HANDS ? PointerService.RESUME : PointerService.USE_HANDS;
            startService(new Intent(this, PointerService.class).setAction(action));
        });
        LinearLayout.LayoutParams handsLayout = new LinearLayout.LayoutParams(0, -2, 1);
        handsLayout.setMarginStart(inset / 2);
        actions.addView(hands, handsLayout);
        Button stop = new Button(this);
        stop.setText("Stop phone pointer");
        stop.setOnClickListener(v -> { pad.cancelGesture(); stopService(new Intent(this, PointerService.class)); finish(); });
        page.addView(stop);
        setContentView(page);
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
        hands.setText(usingHands ? "Resume phone pointer" : "Use hands");
        hands.setEnabled(padActive || usingHands);
        if (usingHands) status.setText("Using hands · Phone movement and touch are paused");
        else status.setText(session.phase == PointerService.Phase.PAUSED ? "Wrist aiming paused · Trackpad active" : session.message);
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
        pad.cancelGesture();
        unregisterReceiver(changes);
        super.onStop();
    }
}
