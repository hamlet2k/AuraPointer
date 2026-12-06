package dev.aurapointer;

import android.app.Activity;
import android.content.Intent;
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
    private Button submit, replace, unpair;
    private RemoteTarget formTarget;
    private TextView help, status;
    private ScreenHeader heading;
    private boolean pairing, busy;
    private final android.content.BroadcastReceiver changes = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context context, Intent intent) { refresh(); }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (AuraHardware.isPuck()) {
            startActivity(new Intent(this, PairActivity.class));
            finish();
            return;
        }
        LinearLayout page=column();
        ScrollView scroll=new ScrollView(this);
        scroll.addView(page);
        setContentView(scroll);
        scroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int side=Math.max(dp(16),(r-l-dp(540))/2);
            page.setPadding(side,dp(8),side,dp(18));
        });
        AppNav nav=new AppNav(this,false,management->{
            setResult(RESULT_CANCELED,new Intent().putExtra("connections_tab",management));
            finish();
        },()->new android.app.AlertDialog.Builder(this).setTitle("Wi-Fi pairing")
                .setMessage("Use the address and connection port from the Aura’s Wireless debugging screen. The pairing port and six-digit code come from Pair device with pairing code.")
                .setPositiveButton("Close",null).show());
        nav.select(true); page.addView(nav);
        heading=new ScreenHeader(this,"Pair over Wi-Fi");
        page.addView(heading);
        card=column();
        page.addView(card);
        help=text("",15);
        buildPhoneForm(state);
        status = text("", 16);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        card.addView(new WebLinkButton(this, R.string.setup_guide_label, R.string.phone_guide_url));
        refresh();
    }

    private void buildPhoneForm(Bundle state) {
        RemoteTarget saved = RemoteTarget.saved(this);
        formTarget = saved;
        if (state != null && saved != null && !saved.keyAlias.equals(state.getString("form_key"))) state = null;
        pairing = saved == null || (state != null && state.getBoolean("pairing"));
        form = column();
        card.addView(form);
        LinearLayout connection=group(form,"Wireless debugging",
                "On the Aura, open Wireless debugging. Copy the address and port shown on that screen.");
        LinearLayout host=fieldPair(connection);
        address=ConnectionFields.add(fieldCell(host,1.25f),"Aura IP address",InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,64);
        connectPort=ConnectionFields.number(fieldCell(host,1),"Connection port",5,false);
        example(connection,ConnectionExample.Screen.CONNECTION);
        pairingFields=group(form,"Pairing code dialog",
                "On the Aura, tap Pair device with pairing code. Keep the dialog open while you enter both values.");
        LinearLayout keys=fieldPair(pairingFields);
        pairPort=ConnectionFields.number(fieldCell(keys,1),"Pairing port",5,false);
        code=ConnectionFields.number(fieldCell(keys,1),"Six-digit code",6,true);
        example(pairingFields,ConnectionExample.Screen.PAIRING);
        code.setSaveEnabled(false);
        address.setText(state != null ? state.getString("address") : saved == null ? "" : saved.address);
        connectPort.setText(state != null ? state.getString("port") : saved == null ? "" : Integer.toString(saved.port));
        if (state != null) pairPort.setText(state.getString("pair_port"));
        submit = button("", this::submit);
        submit.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));
        submit.setBackgroundResource(R.drawable.control_primary);
        submit.setTextColor(getColor(R.color.deep));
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
            setResult(RESULT_OK);
            finish();
            return;
        }
        boolean started = PointerService.session.started();
        heading.setTitle(pairing ? "Pair over Wi-Fi" : "Wi-Fi connection");
        address.setEnabled(pairing && !busy && !started);
        connectPort.setEnabled(!busy && !started);
        pairingFields.setVisibility(pairing && !started ? View.VISIBLE : View.GONE);
        pairPort.setEnabled(!busy);
        code.setEnabled(!busy);
        if (started) {
            help.setText(PointerService.session.phase == PointerService.Phase.CONNECTING
                    ? PointerService.session.message : "Stop the Wi-Fi pointer before editing its connection.");
        } else {
            help.setText(pairing ? "Connect both devices to the same Wi-Fi."
                    : "The phone looks up a changed connection port on the same Wi-Fi. If discovery fails, copy the current port from the receiving Aura.");
        }
        submit.setText(pairing ? "Pair with Aura" : "Save connection");
        submit.setVisibility(started ? View.GONE : View.VISIBLE);
        submit.setEnabled(!busy);
        replace.setVisibility(!started && !pairing ? View.VISIBLE : View.GONE);
        if (unpair != null) unpair.setEnabled(!busy);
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
        setResult(RESULT_OK);
        finish();
    }

    @Override protected void onResume() {
        super.onResume();
        if (form != null) refresh();
    }

    @Override protected void onStart() {
        super.onStart();
        if (form == null) return;
        android.content.IntentFilter filter = new android.content.IntentFilter(PointerService.CHANGED);
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(changes, filter, RECEIVER_NOT_EXPORTED);
        else registerReceiver(changes, filter);
    }

    @Override protected void onStop() {
        if (form != null) unregisterReceiver(changes);
        super.onStop();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (form == null) return;
        state.putBoolean("pairing", pairing);
        state.putString("form_key", formTarget == null ? null : formTarget.keyAlias);
        state.putString("address", address.getText().toString());
        state.putString("port", connectPort.getText().toString());
        state.putString("pair_port", pairPort.getText().toString());
    }

    private LinearLayout group(LinearLayout parent,String title,String instructions) {
        LinearLayout box=column();
        box.setPadding(dp(15),dp(15),dp(15),dp(6));
        box.setBackgroundResource(R.drawable.pointer_panel);
        LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(-1,-2);
        bounds.bottomMargin=dp(12); parent.addView(box,bounds);
        TextView heading=ControllerUi.text(this,title,18,true);
        heading.setAccessibilityHeading(true); box.addView(heading);
        TextView copy=ControllerUi.text(this,instructions,14,false);
        copy.setPadding(0,dp(5),0,dp(4)); box.addView(copy);
        return box;
    }
    private LinearLayout fieldPair(LinearLayout parent) {
        LinearLayout row=new LinearLayout(this); row.setBaselineAligned(false); parent.addView(row);
        return row;
    }
    private LinearLayout fieldCell(LinearLayout row,float weight) {
        LinearLayout cell=column();
        LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(0,-2,weight);
        if (row.getChildCount()>0) bounds.setMarginStart(dp(8));
        row.addView(cell,bounds); return cell;
    }
    private void example(LinearLayout box,ConnectionExample.Screen type) {
        Button toggle=new Button(this);
        ControllerUi.textAction(toggle);
        ControllerUi.buttonIcon(toggle,R.drawable.ic_pad_help,16,getColor(R.color.mint));
        toggle.setText("View example");
        box.addView(toggle,-2,-2);
        ConnectionExample sample=new ConnectionExample(this,type);
        sample.setVisibility(View.GONE); box.addView(sample);
        toggle.setOnClickListener(v->{
            boolean open=sample.getVisibility()!=View.VISIBLE;
            sample.setVisibility(open ? View.VISIBLE : View.GONE);
            toggle.setText(open ? "Hide example" : "View example");
        });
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
