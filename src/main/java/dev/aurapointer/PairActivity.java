package dev.aurapointer;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.quicksettings.TileService;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.view.View;
import android.view.Gravity;

import io.github.muntashirakon.adb.android.AdbMdns;

import static dev.aurapointer.ConnectionFields.number;
import static dev.aurapointer.ConnectionFields.port;

public final class PairActivity extends Activity {
    private LinearLayout columns, systemStep, connectionFields;
    private ConnectionExample pairingExample, connectionExample;
    private LinearLayout pairingForm, manualPort;
    private EditText pairPort, code, connectPort;
    private Button pair, unpair;
    private TextView status;
    private TextView setupHint;
    private Button enableDeveloperOptions, openWireless;
    private boolean paired;
    private RadioButton phoneConnection, networkConnection;
    private boolean observingDeveloperOptions;
    private final ContentObserver developerOptionsObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) { refreshSetup(); }
    };
    private AdbMdns pairingDiscovery, connectDiscovery;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (!AuraHardware.isPuck()) {
            startActivity(new Intent(this, AdvancedActivity.class));
            finish();
            return;
        }
        paired = getSharedPreferences("local_pairing", 0).getBoolean("paired", false);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundResource(R.color.surface);
        int pad = Math.round(18 * getResources().getDisplayMetrics().density);
        page.setPadding(pad, pad, pad, pad);
        page.addView(new ScreenHeader(this, "Connection options"));
        ScrollView scroll = new ScrollView(this);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setPadding(0, pad, 0, 0);
        scroll.addView(panel);
        setContentView(page);
        RadioGroup connections = new RadioGroup(this);
        connections.setOrientation(LinearLayout.HORIZONTAL);
        panel.addView(connections);
        RadioButton puckConnection = option(connections, "Aura puck");
        phoneConnection = option(connections, "Phone");
        networkConnection = option(connections, "Network device");
        columns = new LinearLayout(this);
        panel.addView(columns);
        systemStep = card("Android settings");
        setupHint = text(systemStep, "", 17);
        setupHint.setPadding(0, 0, 0, dp(12));
        enableDeveloperOptions = button(systemStep, "Enable Developer options", this::openAboutDevice);
        openWireless = button(systemStep, "Open Wireless debugging", this::openWirelessDebugging);
        pairingExample = new ConnectionExample(this, ConnectionExample.Screen.PAIRING);
        connectionExample = new ConnectionExample(this, ConnectionExample.Screen.CONNECTION);
        systemStep.addView(pairingExample);
        systemStep.addView(connectionExample);
        systemStep.addView(new WebLinkButton(this, R.string.setup_guide_label, R.string.setup_guide_url), -2, -2);
        connectionFields = card(paired ? "Connection details" : "Pairing details");
        columns.addView(systemStep);
        columns.addView(connectionFields);
        panel.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol) arrangeCards(r - l);
        });
        pairingForm = new LinearLayout(this);
        pairingForm.setOrientation(LinearLayout.VERTICAL);
        if (paired) {
            Button again = new Button(this);
            again.setText("Pair again");
            boolean expanded = state != null && state.getBoolean("pair_again");
            again.setOnClickListener(v -> {
                pairingForm.setVisibility(View.VISIBLE);
                v.setVisibility(View.GONE);
                refreshSetup();
            });
            connectionFields.addView(again, -2, -2);
            again.setVisibility(expanded ? View.GONE : View.VISIBLE);
            pairingForm.setVisibility(expanded ? View.VISIBLE : View.GONE);
        }
        connectionFields.addView(pairingForm);
        TextView hint = text(pairingForm, "Use both values from the open dialog. The pairing port is the number after the colon.", 16);
        hint.setPadding(0, 0, 0, dp(8));
        pairPort = number(pairingForm, "Pairing port", 5, false);
        code = number(pairingForm, "Six-digit pairing code", 6, true);
        code.setSaveEnabled(false);
        pair = new Button(this);
        pair.setText("Pair this puck");
        pair.setBackgroundResource(R.drawable.control_primary);
        pair.setTextColor(getColor(R.color.deep));
        pair.setOnClickListener(v -> pairNow());
        pairingForm.addView(pair, -2, -2);
        status = text(pairingForm, "", 16);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        manualPort = new LinearLayout(this);
        manualPort.setOrientation(LinearLayout.VERTICAL);
        if (!paired) {
            Button manual = new Button(this, null, android.R.attr.borderlessButtonStyle);
            manual.setText("Set connection port manually");
            manual.setAllCaps(false);
            boolean expanded = state != null && state.getBoolean("manual_port");
            manual.setOnClickListener(v -> {
                manualPort.setVisibility(View.VISIBLE);
                v.setVisibility(View.GONE);
                refreshSetup();
            });
            connectionFields.addView(manual, -2, -2);
            manual.setVisibility(expanded ? View.GONE : View.VISIBLE);
            manualPort.setVisibility(expanded ? View.VISIBLE : View.GONE);
        }
        connectionFields.addView(manualPort);
        text(manualPort, "If automatic discovery fails, enter the port on the main Wireless debugging page.", 16);
        connectPort = number(manualPort, "Connection port", 5, false);
        int saved = getSharedPreferences("local_pairing", 0).getInt("port", 0);
        if (saved > 0) connectPort.setText(Integer.toString(saved));
        button(manualPort, "Save and return", () -> {
            if (connectPort.length() > 0) {
                int port = port(connectPort);
                if (port < 1) return;
                getSharedPreferences("local_pairing", 0).edit().putInt("port", port).apply();
            }
            finish();
        });
        if (paired) unpair = PairingAccess.addUnpair(this, connectionFields, null);
        LinearLayout external = card("Bluetooth phone");
        panel.addView(external, new LinearLayout.LayoutParams(-1, -2));
        button(external, "Set up Bluetooth phone", () -> PhoneControlSetup.open(this));
        LinearLayout network = card("Network device (Wi-Fi)");
        panel.addView(network);
        TextView networkHint = text(network, "Connect both devices to the same Wi-Fi. On the other device, open Aura Pointer → Connection options. Enter this puck’s IP address and connection port, then choose Pair device with pairing code here for the remaining two fields.", 17);
        button(network, "Open Wireless debugging", () -> openWirelessDebugging(this, networkHint));
        panel.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol) {
                int width = Math.min(r - l, dp(560));
                external.setLayoutParams(new LinearLayout.LayoutParams(width, -2));
                network.setLayoutParams(new LinearLayout.LayoutParams(width, -2));
            }
        });
        connections.setOnCheckedChangeListener((group, id) -> {
            boolean local = id == puckConnection.getId();
            columns.setVisibility(local ? View.VISIBLE : View.GONE);
            external.setVisibility(id == phoneConnection.getId() ? View.VISIBLE : View.GONE);
            network.setVisibility(id == networkConnection.getId() ? View.VISIBLE : View.GONE);
            if (local) arrangeCards(panel.getWidth());
        });
        boolean phone = state == null ? AuraPhoneControls.tracking() || AuraPhoneControls.prefs(this).getBoolean("phone_selected", false)
                : state.getBoolean("phone_connection");
        boolean showNetwork = state != null ? state.getBoolean("network_connection") : PointerService.hasMouse(this, PointerService.PHONE_MOUSE);
        connections.check(showNetwork ? networkConnection.getId() : phone ? phoneConnection.getId() : puckConnection.getId());
        pairingDiscovery = discover(AdbMdns.SERVICE_TYPE_TLS_PAIRING, pairPort);
        connectDiscovery = discover(AdbMdns.SERVICE_TYPE_TLS_CONNECT, connectPort);
    }

    private RadioButton option(RadioGroup group, String label) {
        RadioButton button = new RadioButton(this);
        button.setId(View.generateViewId());
        button.setText(label);
        button.setMinHeight(dp(48));
        group.addView(button);
        return button;
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (phoneConnection != null) {
            state.putBoolean("phone_connection", phoneConnection.isChecked());
            state.putBoolean("network_connection", networkConnection.isChecked());
            state.putBoolean("pair_again", paired && pairingForm.getVisibility() == View.VISIBLE);
            state.putBoolean("manual_port", !paired && manualPort.getVisibility() == View.VISIBLE);
        }
    }

    private int dp(int size) { return Math.round(size * getResources().getDisplayMetrics().density); }

    private LinearLayout card(String title) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(18), dp(20), dp(15));
        card.setBackgroundResource(R.drawable.pointer_panel);
        TextView heading = text(card, title, 21);
        heading.setAccessibilityHeading(true);
        heading.setPadding(0, 0, 0, dp(10));
        return card;
    }

    private void arrangeCards(int width) {
        if (width <= 0) return;
        boolean showDetails = connectionFields.getVisibility() == View.VISIBLE;
        boolean wide = showDetails && width >= dp(620);
        columns.setLayoutParams(new LinearLayout.LayoutParams(Math.min(width, dp(wide ? 940 : 560)), -2));
        columns.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        systemStep.setLayoutParams(wide ? new LinearLayout.LayoutParams(0, -2, 1) : new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams next = wide ? new LinearLayout.LayoutParams(0, -2, 1) : new LinearLayout.LayoutParams(-1, -2);
        if (wide) next.setMarginStart(dp(12)); else next.topMargin = dp(12);
        connectionFields.setLayoutParams(next);
    }

    private static int developerOptions(Activity activity) {
        try {
            return Settings.Global.getInt(activity.getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0);
        } catch (SecurityException unavailable) {
            return -1;
        }
    }

    private void refreshSetup() {
        int enabled = developerOptions(this);
        // The Android 14 Aura exposes this setting. Newer versions can return 0 to third-party apps.
        boolean knownOff = enabled == 0 && Build.VERSION.SDK_INT <= 34;
        boolean on = enabled > 0;
        enableDeveloperOptions.setVisibility(on ? View.GONE : View.VISIBLE);
        openWireless.setVisibility(knownOff ? View.GONE : View.VISIBLE);
        pairingExample.setVisibility(knownOff && !paired ? View.GONE : pairingForm.getVisibility());
        connectionExample.setVisibility(knownOff && !paired ? View.GONE : manualPort.getVisibility());
        connectionFields.setVisibility(knownOff && !paired ? View.GONE : View.VISIBLE);
        arrangeCards(((View) columns.getParent()).getWidth());
        if (on) {
            setupHint.setText(paired ? "Turn on Wireless debugging to use your saved pairing."
                    : "Turn on Wireless debugging on this puck.");
        } else {
            setupHint.setText(knownOff ? "In About this device, tap Build number seven times. Confirm your screen lock if asked, then return here."
                    : "If Developer options is hidden, tap Build number seven times in About this device. If it’s already enabled, open Wireless debugging.");
        }
    }

    private void openAboutDevice() {
        try {
            startActivity(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            setupHint.setText("Open Settings → About this device and tap Build number seven times.");
        }
    }

    private void openWirelessDebugging() {
        openWirelessDebugging(this, setupHint);
    }

    static void openWirelessDebugging(Activity activity, TextView setupHint) {
        int flags = Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT;
        if (Build.VERSION.SDK_INT <= 34 && developerOptions(activity) == 0) {
            try {
                activity.startActivity(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(flags));
            } catch (ActivityNotFoundException | SecurityException ignored) {}
            setupHint.setText("Tap Build number seven times in About this device, then return here.");
            return;
        }
        // Android Settings opens the Wireless debugging page for its tile preferences intent.
        ComponentName tile = new ComponentName("com.android.settings",
                "com.android.settings.development.qstile.DevelopmentTiles$WirelessDebugging");
        try {
            activity.startActivity(new Intent(TileService.ACTION_QS_TILE_PREFERENCES)
                    .setPackage(tile.getPackageName()).putExtra(Intent.EXTRA_COMPONENT_NAME, tile)
                    .addFlags(flags));
            return;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            setupHint.setText("In Developer options, select Wireless debugging under Debugging.");
        }
        try {
            activity.startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(flags));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            setupHint.setText("Open Settings → System → Developer options → Wireless debugging.");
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
        if (columns == null) return;
        try {
            getContentResolver().registerContentObserver(Settings.Global.getUriFor(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED),
                    false, developerOptionsObserver);
            observingDeveloperOptions = true;
        } catch (SecurityException unavailable) {
            // The page also checks the available state when the user returns from Settings.
        }
        pairingDiscovery.start();
        connectDiscovery.start();
    }

    @Override protected void onResume() {
        super.onResume();
        if (columns != null) refreshSetup();
    }

    @Override protected void onStop() {
        if (observingDeveloperOptions) {
            getContentResolver().unregisterContentObserver(developerOptionsObserver);
            observingDeveloperOptions = false;
        }
        if (pairingDiscovery != null) pairingDiscovery.stop();
        if (connectDiscovery != null) connectDiscovery.stop();
        super.onStop();
    }

    private void pairNow() {
        int port = port(pairPort);
        if (port < 1) return;
        String pin = code.getText().toString();
        if (!pin.matches("[0-9]{6}")) { code.setError("Enter all six digits."); return; }
        code.setText("");
        pair.setEnabled(false);
        if (unpair != null) unpair.setEnabled(false);
        String portText = connectPort.getText().toString();
        int connectionPort = portText.isEmpty() ? 0 : port(connectPort);
        status.setText("Pairing with this puck…");
        new Thread(() -> {
            boolean paired = false;
            try {
                paired = PairingAccess.pairPuck(getApplicationContext(), port, pin, connectionPort);
            } catch (Exception e) {
                android.util.Log.w("AuraPair", "Pairing failed (" + e.getClass().getSimpleName() + ")");
            }
            final boolean success = paired;
            runOnUiThread(() -> {
                if (success) sendBroadcast(new Intent(PointerService.CHANGED).setPackage(getPackageName()));
                if (isFinishing() || isDestroyed()) return;
                pair.setEnabled(true);
                if (unpair != null) unpair.setEnabled(true);
                if (success) {
                    finish();
                } else {
                    status.setText("Pairing failed. Open a fresh pairing dialog and use its port and six-digit code.");
                }
            });
        }, "Pair Aura Pointer").start();
    }

    static void recordPairing(SharedPreferences prefs) {
        SharedPreferences.Editor edit = prefs.edit().putBoolean("paired", true);
        if (!prefs.getBoolean("paired", false) && Build.VERSION.SDK_INT >= 33) {
            edit.putBoolean(WristPointerTile.OFFER_AFTER_PAIRING, true);
        }
        edit.apply();
    }

    private TextView text(LinearLayout panel, String value, int size) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        panel.addView(view);
        return view;
    }

    private Button button(LinearLayout panel, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(v -> action.run());
        panel.addView(button, -2, -2);
        return button;
    }
}
