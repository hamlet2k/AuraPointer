package dev.aurapointer;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public final class AdvancedActivity extends Activity {
    private LinearLayout card, form, pairingFields;
    private EditText address, connectPort, pairPort, code;
    private Button submit, replace, local, click;
    private TextView help, status;
    private boolean pairing, busy;
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { refresh(); }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        RemoteTarget saved = RemoteTarget.saved(this);
        pairing = saved == null || (state != null && state.getBoolean("pairing"));
        LinearLayout page = column();
        page.setPadding(dp(18), dp(18), dp(18), dp(18));
        page.addView(new ScreenHeader(this, "Advanced settings"));
        ScrollView scroll = new ScrollView(this);
        page.addView(scroll);
        LinearLayout center = column();
        center.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        scroll.addView(center);
        card = column();
        card.setBackgroundResource(R.drawable.pointer_panel);
        card.setPadding(dp(20), dp(18), dp(20), dp(18));
        center.addView(card);
        center.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol) card.setLayoutParams(new LinearLayout.LayoutParams(Math.min(r - l, dp(560)), -2));
        });
        setContentView(page);
        text("Use this phone as a pointer", 21).setAccessibilityHeading(true);
        help = text("", 16);
        form = column();
        card.addView(form);
        address = ConnectionFields.add(form, "Aura IP address", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 64);
        connectPort = ConnectionFields.number(form, "Connection port", 5, false);
        pairingFields = column();
        form.addView(pairingFields);
        pairPort = ConnectionFields.number(pairingFields, "Pairing port", 5, false);
        code = ConnectionFields.number(pairingFields, "Six-digit pairing code", 6, true);
        code.setSaveEnabled(false);
        address.setText(state != null ? state.getString("address") : saved == null ? "" : saved.address);
        connectPort.setText(state != null ? state.getString("port") : saved == null ? "" : Integer.toString(saved.port));
        if (state != null) pairPort.setText(state.getString("pair_port"));
        submit = button("", this::submit);
        replace = button("Pair again or change Aura", () -> { pairing = true; refresh(); });
        local = button("Use this device instead", () -> {
            if (busy || PointerService.session.started()) return;
            RemoteTarget.useLocal(this);
            finishSelection();
        });
        click = button("Click on Aura", () -> startService(new Intent(this, PointerService.class)
                .setAction(PointerService.CLICK)));
        status = text("", 16);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        refresh();
    }

    private void refresh() {
        boolean started = PointerService.session.started();
        boolean remote = RemoteTarget.active(this) != null;
        form.setVisibility(started ? View.GONE : View.VISIBLE);
        address.setEnabled(pairing && !busy);
        connectPort.setEnabled(!busy);
        pairingFields.setVisibility(pairing ? View.VISIBLE : View.GONE);
        pairPort.setEnabled(!busy);
        code.setEnabled(!busy);
        help.setText(started ? (remote ? "Aim with your phone. Tap below to click on the Aura. Stop the pointer on the main screen to change devices."
                : "Stop the pointer on the main screen before changing devices.")
                : pairing ? "Connect both devices to the same Wi-Fi. On the Aura, open Wireless debugging and copy its IP address and connection port. Then open Pair device with pairing code for the pairing port and code."
                : "Use this phone’s motion to aim on your paired Aura. If Wireless debugging shows a new connection port, enter it here.");
        submit.setText(pairing ? "Pair with Aura" : "Use this Aura");
        submit.setVisibility(started ? View.GONE : View.VISIBLE);
        submit.setEnabled(!busy);
        replace.setVisibility(!started && !pairing ? View.VISIBLE : View.GONE);
        local.setVisibility(!started && remote ? View.VISIBLE : View.GONE);
        local.setEnabled(!busy);
        click.setVisibility(started && remote ? View.VISIBLE : View.GONE);
        click.setEnabled(PointerService.session.phase == PointerService.Phase.RUNNING
                || PointerService.session.phase == PointerService.Phase.PAUSED);
    }

    private void submit() {
        if (busy || PointerService.session.started()) return;
        String ip = RemoteTarget.parseAddress(address.getText().toString());
        if (ip == null) { address.setError("Enter the IP address shown on your Aura."); return; }
        int port = ConnectionFields.port(connectPort);
        if (port == 0) return;
        RemoteTarget target = new RemoteTarget(ip, port);
        if (!pairing) {
            target.select(this);
            finishSelection();
            return;
        }
        int pairingPort = ConnectionFields.port(pairPort);
        if (pairingPort == 0) return;
        String pin = code.getText().toString();
        if (!pin.matches("[0-9]{6}")) { code.setError("Enter all six digits."); return; }
        code.setText("");
        busy = true;
        status.setText("Pairing with your Aura…");
        refresh();
        new Thread(() -> {
            boolean paired = false;
            try (PuckConnection connection = new PuckConnection(ip)) {
                paired = connection.pair(pairingPort, pin);
            } catch (Exception error) {
                android.util.Log.w("AuraPair", "Phone pairing failed (" + error.getClass().getSimpleName() + ")");
            }
            final boolean success = paired;
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                busy = false;
                if (success && !PointerService.session.started()) {
                    target.select(this);
                    finishSelection();
                    return;
                }
                status.setText(success ? "Stop the current pointer session before changing devices."
                        : "Pairing failed. Check the Aura’s IP address and use a fresh pairing port and code.");
                refresh();
            });
        }, "Pair phone with Aura").start();
    }

    private void finishSelection() {
        PointerService.clearStoppedMessage();
        sendBroadcast(new Intent(PointerService.CHANGED).setPackage(getPackageName()));
        finish();
    }

    @Override protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(PointerService.CHANGED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(changes, filter);
        refresh();
    }

    @Override protected void onStop() {
        unregisterReceiver(changes);
        super.onStop();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("pairing", pairing);
        state.putString("address", address.getText().toString());
        state.putString("port", connectPort.getText().toString());
        state.putString("pair_port", pairPort.getText().toString());
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private LinearLayout column() {
        LinearLayout result = new LinearLayout(this);
        result.setOrientation(LinearLayout.VERTICAL);
        return result;
    }
    private TextView text(String value, int size) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setPadding(0, dp(6), 0, dp(6));
        card.addView(view);
        return view;
    }
    private Button button(String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(v -> action.run());
        card.addView(button, -2, -2);
        return button;
    }
}
