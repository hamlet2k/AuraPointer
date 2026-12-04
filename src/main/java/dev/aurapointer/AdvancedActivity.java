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
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

public final class AdvancedActivity extends Activity {
    private LinearLayout card, form, pairingFields;
    private EditText address, connectPort, pairPort, code;
    private Button submit, replace, sourceAction;
    private RadioGroup sources;
    private RadioButton phoneOption, puckOption;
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
        text("Pointer controller", 21).setAccessibilityHeading(true);
        sources = new RadioGroup(this);
        sources.setOrientation(LinearLayout.HORIZONTAL);
        card.addView(sources);
        puckOption = sourceOption("Aura puck");
        phoneOption = sourceOption("External phone");
        boolean choosePhone = state != null ? state.getBoolean("phone_view") : !RemoteTarget.isXr(this);
        sources.check(choosePhone ? phoneOption.getId() : puckOption.getId());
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
        sourceAction = button("", this::openSource);
        status = text("", 16);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        sources.setOnCheckedChangeListener((group, id) -> { status.setText(""); refresh(); });
        refresh();
    }

    private RadioButton sourceOption(String label) {
        RadioButton option = new RadioButton(this);
        option.setId(View.generateViewId());
        option.setText(label);
        sources.addView(option);
        return option;
    }

    private void openSource() {
        boolean xr = RemoteTarget.isXr(this);
        if (!phoneOption.isChecked() && xr) {
            if (!PointerService.session.started()) RemoteTarget.useLocal(this);
            if (!RemoteTarget.ready(this)) startActivity(new Intent(this, PairActivity.class));
            finishSelection();
        } else if (xr) {
            PairActivity.openWirelessDebugging(this, status);
        } else if (phoneOption.isChecked() && PointerService.session.started()) {
            startActivity(new Intent(this, PhonePadActivity.class));
        }
    }

    private void refresh() {
        boolean started = PointerService.session.started();
        boolean remote = RemoteTarget.active(this) != null;
        boolean xr = RemoteTarget.isXr(this);
        boolean phone = phoneOption.isChecked();
        boolean editPhone = phone && !xr && !started;
        phoneOption.setEnabled(!busy);
        puckOption.setEnabled(!busy);
        form.setVisibility(editPhone ? View.VISIBLE : View.GONE);
        address.setEnabled(pairing && !busy);
        connectPort.setEnabled(!busy);
        pairingFields.setVisibility(pairing ? View.VISIBLE : View.GONE);
        pairPort.setEnabled(!busy);
        code.setEnabled(!busy);
        if (!phone) {
            help.setText(xr ? "Aim with the puck and click with its touchpad. Start this controller from the puck’s main screen."
                    : "To use the puck, stop the phone pointer and tap Start pointer on the puck. Both devices remember their pairing.");
            sourceAction.setText(getSharedPreferences("local_pairing", 0).getBoolean("paired", false) ? "Go to puck controls" : "Pair this puck");
        } else if (xr) {
            help.setText("On your phone, open Aura Pointer and choose Pair with Aura. Find the ports and pairing code in this puck’s Wireless debugging settings. Start the phone pointer on the phone.");
            sourceAction.setText("Open Wireless debugging");
        } else if (started) {
            help.setText(remote ? "Use this phone’s trackpad to click, drag or scroll on the Aura." : "Stop wrist control before starting the phone pointer.");
            sourceAction.setText("Open trackpad");
        } else {
            help.setText(pairing ? "Connect both devices to the same Wi-Fi. On the Aura, copy the IP address and connection port from Wireless debugging. Open Pair device with pairing code for the separate pairing port and six-digit code."
                    : "Turn on Wireless debugging on the receiving Aura. The phone looks up a changed port on the same Wi-Fi. If your network blocks discovery, enter the port shown on the Aura here.");
        }
        submit.setText(pairing ? "Pair with Aura" : "Save connection");
        submit.setVisibility(editPhone ? View.VISIBLE : View.GONE);
        submit.setEnabled(!busy);
        replace.setVisibility(editPhone && !pairing ? View.VISIBLE : View.GONE);
        sourceAction.setVisibility(xr || (phone && started && remote) ? View.VISIBLE : View.GONE);
        sourceAction.setEnabled(!busy);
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
        state.putBoolean("phone_view", phoneOption.isChecked());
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
