package dev.aurapointer;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.service.quicksettings.TileService;
import android.text.InputFilter;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.view.Gravity;
import android.view.View;

import io.github.muntashirakon.adb.android.AdbMdns;

public final class PairActivity extends Activity {
    private LinearLayout panel;
    private LinearLayout pairingForm;
    private EditText pairPort, code, connectPort;
    private Button pair;
    private TextView status;
    private AdbMdns pairingDiscovery, connectDiscovery;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        panel.setBackgroundResource(R.color.surface);
        int pad = Math.round(18 * getResources().getDisplayMetrics().density);
        panel.setPadding(pad, pad, pad, pad);
        scroll.addView(panel);
        setContentView(scroll);
        boolean paired = getSharedPreferences("local_pairing", 0).getBoolean("paired", false);
        text(paired ? "Connection options" : "Pair Aura Pointer", 26);
        button("Back to settings", this::finish);
        text(paired ? "If Wireless debugging is off after a restart, turn it back on. Aura Pointer will use your saved pairing."
                : "Enable Developer options first. Then open Wireless debugging and choose Pair device with pairing code. Keep the dialog open while you enter its port and code here.", 17);
        button("Open Wireless debugging", this::openWirelessDebugging);
        panel.addView(new WebLinkButton(this, R.string.setup_guide_label, R.string.setup_guide_url));
        pairingForm = new LinearLayout(this);
        pairingForm.setOrientation(LinearLayout.VERTICAL);
        if (paired) {
            Button again = new Button(this);
            again.setText("Pair again");
            again.setOnClickListener(v -> { pairingForm.setVisibility(View.VISIBLE); v.setVisibility(View.GONE); });
            panel.addView(again);
            pairingForm.setVisibility(View.GONE);
        }
        panel.addView(pairingForm);
        pairPort = number(pairingForm, "Pairing port", 5, false);
        code = number(pairingForm, "Six-digit pairing code", 6, true);
        code.setSaveEnabled(false);
        pair = new Button(this);
        pair.setText("Pair this puck");
        pair.setBackgroundResource(R.drawable.control_primary);
        pair.setTextColor(getColor(R.color.deep));
        pair.setOnClickListener(v -> pairNow());
        pairingForm.addView(pair);
        status = text("", 16);
        text("The connection port comes from the main Wireless debugging page. Enter it here if automatic discovery is unavailable.", 16);
        connectPort = number(panel, "Connection port", 5, false);
        int saved = getSharedPreferences("local_pairing", 0).getInt("port", 0);
        if (saved > 0) connectPort.setText(Integer.toString(saved));
        button("Save and return", () -> {
            if (connectPort.length() > 0) {
                int port = port(connectPort);
                if (port < 1) return;
                getSharedPreferences("local_pairing", 0).edit().putInt("port", port).apply();
            }
            finish();
        });
        pairingDiscovery = discover(AdbMdns.SERVICE_TYPE_TLS_PAIRING, pairPort);
        connectDiscovery = discover(AdbMdns.SERVICE_TYPE_TLS_CONNECT, connectPort);
    }

    private void openWirelessDebugging() {
        int flags = Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT;
        // Android Settings opens the Wireless debugging page for its tile preferences intent.
        ComponentName tile = new ComponentName("com.android.settings",
                "com.android.settings.development.qstile.DevelopmentTiles$WirelessDebugging");
        try {
            startActivity(new Intent(TileService.ACTION_QS_TILE_PREFERENCES)
                    .setPackage(tile.getPackageName()).putExtra(Intent.EXTRA_COMPONENT_NAME, tile)
                    .addFlags(flags));
            return;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            status.setText("In Developer options, select Wireless debugging under Debugging.");
        }
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(flags));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            status.setText("Open Settings → System → Developer options → Wireless debugging.");
        }
    }

    private AdbMdns discover(String type, EditText field) {
        return new AdbMdns(getApplicationContext(), type, (host, port) -> {
            if (port > 0) runOnUiThread(() -> {
                if (!isDestroyed() && !field.hasFocus()) field.setText(Integer.toString(port));
            });
        });
    }

    @Override protected void onStart() {
        super.onStart();
        pairingDiscovery.start();
        connectDiscovery.start();
    }

    @Override protected void onStop() {
        pairingDiscovery.stop();
        connectDiscovery.stop();
        super.onStop();
    }

    private void pairNow() {
        int port = port(pairPort);
        if (port < 1) return;
        String pin = code.getText().toString();
        if (!pin.matches("[0-9]{6}")) { code.setError("Enter all six digits."); return; }
        code.setText("");
        pair.setEnabled(false);
        status.setText("Pairing with this puck…");
        new Thread(() -> {
            boolean paired = false;
            try (PuckConnection connection = new PuckConnection()) {
                paired = connection.pair(port, pin);
            } catch (Exception e) {
                android.util.Log.w("AuraPair", "Pairing failed (" + e.getClass().getSimpleName() + ")");
            }
            if (paired) getSharedPreferences("local_pairing", 0).edit().putBoolean("paired", true).apply();
            final boolean success = paired;
            runOnUiThread(() -> {
                if (success) WristPointerTile.refresh(this);
                if (isFinishing() || isDestroyed()) return;
                pair.setEnabled(true);
                if (success) {
                    String portText = connectPort.getText().toString();
                    if (!portText.isEmpty()) {
                        int saved = port(connectPort);
                        if (saved > 0) getSharedPreferences("local_pairing", 0).edit().putInt("port", saved).apply();
                    }
                    finish();
                } else {
                    status.setText("Pairing failed. Open a fresh pairing dialog and use its port and six-digit code.");
                }
            });
        }, "Pair Aura Pointer").start();
    }

    private int port(EditText field) {
        String value = field.getText().toString().trim();
        int port = value.isEmpty() ? 0 : Integer.parseInt(value);
        if (port < 1 || port > 65535) { field.setError("Enter a port between 1 and 65535."); return 0; }
        return port;
    }

    private EditText number(LinearLayout parent, String label, int digits, boolean secret) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setHint(label);
        field.setContentDescription(label);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | (secret ? InputType.TYPE_NUMBER_VARIATION_PASSWORD : 0));
        field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(digits)});
        parent.addView(field);
        return field;
    }

    private TextView text(String value, int size) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        panel.addView(view);
        return view;
    }

    private Button button(String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(v -> action.run());
        panel.addView(button);
        return button;
    }
}
