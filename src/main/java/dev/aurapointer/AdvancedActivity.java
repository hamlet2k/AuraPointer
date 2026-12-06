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
    private Button submit, replace, sourceAction, unpair, wifi;
    private RemoteTarget formTarget;
    private SystemSpeedControls systemSpeeds;
    private TextView help, status;
    private boolean pairing, busy, openingPad, resumed;
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            RemoteTarget target = RemoteTarget.saved(context);
            if (systemSpeeds != null && target != null && intent.hasExtra("mouse_scroll")
                    && target.address.equals(intent.getStringExtra("receiver")))
                systemSpeeds.phoneWheel(intent.getIntExtra("mouse_scroll", 0));
            refresh();
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        openingPad = state != null && state.getBoolean("opening_pad");
        if (AuraHardware.isPuck()) {
            startActivity(new Intent(this, PairActivity.class));
            finish();
            return;
        }
        LinearLayout page = column();
        page.setPadding(dp(18), dp(18), dp(18), dp(18));
        page.addView(new ScreenHeader(this, "Advanced connections"));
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
        text("Network device (Wi-Fi)", 20);
        help = text("", 16);
        wifi = button("", () -> {
            if (PointerService.session.started()) stopService(new Intent(this, PointerService.class));
            else startWifi(PointerService.START_FROM_PHONE);
        });
        buildPhoneForm(state);
        sourceAction = button("Open trackpad", () -> startActivity(new Intent(this, PhonePadActivity.class)));
        status = text("", 16);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        card.addView(new WebLinkButton(this, R.string.setup_guide_label, R.string.phone_guide_url));
        if (RemoteTarget.saved(this) != null) {
            systemSpeeds = new SystemSpeedControls(this, null);
            card.addView(systemSpeeds);
        }
        refresh();
    }

    void startPhonePointer() { startWifi(PointerService.HANDOFF); }

    private void startWifi(String action) {
        if (RemoteTarget.saved(this) == null || PointerService.session.started()) return;
        openingPad = true;
        PointerService.clearStoppedMessage();
        startForegroundService(new Intent(this, PointerService.class).setAction(action));
    }

    private void buildPhoneForm(Bundle state) {
        RemoteTarget saved = RemoteTarget.saved(this);
        formTarget = saved;
        if (state != null && saved != null && !saved.keyAlias.equals(state.getString("form_key"))) state = null;
        pairing = saved == null || (state != null && state.getBoolean("pairing"));
        form = column();
        card.addView(form);
        form.addView(new ConnectionExample(this, ConnectionExample.Screen.CONNECTION));
        address = ConnectionFields.add(form, "Aura IP address", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 64);
        connectPort = ConnectionFields.number(form, "Connection port", 5, false);
        pairingFields = column();
        form.addView(pairingFields);
        pairingFields.addView(new ConnectionExample(this, ConnectionExample.Screen.PAIRING));
        pairPort = ConnectionFields.number(pairingFields, "Pairing port", 5, false);
        code = ConnectionFields.number(pairingFields, "Six-digit pairing code", 6, true);
        code.setSaveEnabled(false);
        address.setText(state != null ? state.getString("address") : saved == null ? "" : saved.address);
        connectPort.setText(state != null ? state.getString("port") : saved == null ? "" : Integer.toString(saved.port));
        if (state != null) pairPort.setText(state.getString("pair_port"));
        submit = button("", this::submit);
        replace = button("Pair again or change Aura", () -> { pairing = true; refresh(); });
        if (saved != null) unpair = PairingAccess.addUnpair(this, card, saved);
    }

    private void refresh() {
        // Pairing can finish while Android is recreating the form (for example on a foldable).
        RemoteTarget saved = RemoteTarget.saved(this);
        if (saved != null && (formTarget == null || !saved.keyAlias.equals(formTarget.keyAlias))) {
            formTarget = saved;
            pairing = false;
            address.setText(saved.address);
            connectPort.setText(Integer.toString(saved.port));
            recreate();
            return;
        }
        boolean started = PointerService.session.started();
        wifi.setText(started ? "Stop Wi-Fi pointer" : "Start Wi-Fi pointer");
        wifi.setVisibility(started || (!pairing && saved != null) ? View.VISIBLE : View.GONE);
        wifi.setEnabled(!busy);
        address.setEnabled(pairing && !busy && !started);
        connectPort.setEnabled(!busy && !started);
        pairingFields.setVisibility(pairing && !started ? View.VISIBLE : View.GONE);
        pairPort.setEnabled(!busy);
        code.setEnabled(!busy);
        if (started) {
            help.setText(PointerService.session.phase == PointerService.Phase.CONNECTING
                    ? PointerService.session.message : "Use this phone’s trackpad to click, drag or scroll on the Aura.");
        } else {
            help.setText(pairing ? "Connect both devices to the same Wi-Fi. On the Aura’s Wireless debugging screen, copy the IP address and connection port. Then tap Pair device with pairing code for the pairing port and six-digit code."
                    : "The phone looks up a changed connection port on the same Wi-Fi. If discovery fails, copy the current port from the receiving Aura.");
        }
        submit.setText(pairing ? "Pair with Aura" : "Save connection");
        submit.setVisibility(started ? View.GONE : View.VISIBLE);
        submit.setEnabled(!busy);
        replace.setVisibility(!started && !pairing ? View.VISIBLE : View.GONE);
        if (unpair != null) unpair.setEnabled(!busy);
        sourceAction.setVisibility(PointerService.session.running() || PointerService.session.canResume() ? View.VISIBLE : View.GONE);
        if (openingPad && resumed && sourceAction.getVisibility() == View.VISIBLE) {
            openingPad = false;
            startActivity(new Intent(this, PhonePadActivity.class));
        } else if (!started && !busy && !pairing && !PointerService.session.message.isEmpty()) {
            openingPad = false;
            status.setText(PointerService.session.message);
        }
    }

    private void submit() {
        if (busy || PointerService.session.started()) return;
        String ip = RemoteTarget.parseAddress(address.getText().toString());
        if (ip == null) { address.setError("Enter the IP address shown on your Aura."); return; }
        int port = ConnectionFields.port(connectPort);
        if (port == 0) return;
        if (!pairing) {
            RemoteTarget saved = RemoteTarget.saved(this);
            if (saved == null || !ip.equals(saved.address)) { finishSelection(); return; }
            saved.rememberPort(this, port);
            finishSelection();
            return;
        }
        RemoteTarget target = RemoteTarget.forPairing(this, ip, port);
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
            try {
                paired = PairingAccess.pairPhone(getApplicationContext(), target, pairingPort, pin);
            } catch (Exception error) {
                android.util.Log.w("AuraPair", "Phone pairing failed (" + error.getClass().getSimpleName() + ")");
            }
            final boolean success = paired;
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) {
                    if (success) sendBroadcast(new Intent(PointerService.CHANGED).setPackage(getPackageName()));
                    return;
                }
                busy = false;
                if (success) {
                    formTarget = target;
                    pairing = false;
                    finishSelection();
                    return;
                }
                status.setText(PointerService.session.started() ? "Stop the current pointer session before changing devices."
                        : "Pairing failed. Check the Aura’s IP address and use a fresh pairing port and code.");
                refresh();
            });
        }, "Pair phone with Aura").start();
    }

    private void finishSelection() {
        PointerService.clearStoppedMessage();
        sendBroadcast(new Intent(PointerService.CHANGED).setPackage(getPackageName()));
        recreate();
    }

    @Override protected void onStart() {
        super.onStart();
        if (form == null) return;
        IntentFilter filter = new IntentFilter(PointerService.CHANGED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(changes, filter);
        refresh();
    }

    @Override protected void onStop() {
        if (form != null) unregisterReceiver(changes);
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (form != null) { PhoneStandby.screen(this, true); refresh(); }
    }

    @Override protected void onPause() {
        resumed = false;
        if (form != null) PhoneStandby.screen(this, false);
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (form == null) return;
        state.putBoolean("pairing", pairing);
        state.putString("form_key", formTarget == null ? null : formTarget.keyAlias);
        state.putBoolean("opening_pad", openingPad);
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
