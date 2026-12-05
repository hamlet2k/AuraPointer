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
import android.widget.ImageView;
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
    private LinearLayout pairingExample;
    private EditText pairPort, code, connectPort;
    private Button pair;
    private TextView status;
    private TextView setupHint;
    private Button enableDeveloperOptions, openWireless;
    private boolean paired;
    private RadioButton phoneConnection;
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
        phoneConnection = option(connections, "External phone");
        columns = new LinearLayout(this);
        panel.addView(columns);
        systemStep = card("Android settings");
        setupHint = text(systemStep, "", 17);
        setupHint.setPadding(0, 0, 0, dp(12));
        enableDeveloperOptions = button(systemStep, "Enable Developer options", this::openAboutDevice);
        openWireless = button(systemStep, "Open Wireless debugging", this::openWirelessDebugging);
        if (!paired) addPairingExample();
        systemStep.addView(new WebLinkButton(this, R.string.setup_guide_label, R.string.setup_guide_url), -2, -2);
        connectionFields = card(paired ? "Connection details" : "Pairing details");
        columns.addView(systemStep);
        columns.addView(connectionFields);
        panel.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol) arrangeCards(r - l);
        });
        LinearLayout pairingForm = new LinearLayout(this);
        pairingForm.setOrientation(LinearLayout.VERTICAL);
        if (paired) {
            Button again = new Button(this);
            again.setText("Pair again");
            again.setOnClickListener(v -> { pairingForm.setVisibility(View.VISIBLE); v.setVisibility(View.GONE); });
            connectionFields.addView(again, -2, -2);
            pairingForm.setVisibility(View.GONE);
        }
        connectionFields.addView(pairingForm);
        if (!paired) {
            TextView hint = text(pairingForm, "Use both values from the open dialog. The pairing port is the number after the colon.", 16);
            hint.setPadding(0, 0, 0, dp(8));
        }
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
        LinearLayout manualPort = new LinearLayout(this);
        manualPort.setOrientation(LinearLayout.VERTICAL);
        if (!paired) {
            Button manual = new Button(this, null, android.R.attr.borderlessButtonStyle);
            manual.setText("Set connection port manually");
            manual.setAllCaps(false);
            manual.setOnClickListener(v -> { manualPort.setVisibility(View.VISIBLE); v.setVisibility(View.GONE); });
            connectionFields.addView(manual, -2, -2);
            manualPort.setVisibility(View.GONE);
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
        LinearLayout external = card("Pair an external phone");
        panel.addView(external, new LinearLayout.LayoutParams(-1, -2));
        TextView phoneHelp = text(external, "On the phone, open Aura Pointer and choose Pair with Aura. "
                + "Open Wireless debugging on this puck for its IP address and connection port. "
                + "Choose Pair device with pairing code for the pairing port and six-digit code.", 17);
        button(external, "Open Wireless debugging", () -> openWirelessDebugging(this, phoneHelp));
        external.addView(new WebLinkButton(this, R.string.setup_guide_label, R.string.setup_guide_url), -2, -2);
        panel.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol) external.setLayoutParams(new LinearLayout.LayoutParams(Math.min(r - l, dp(560)), -2));
        });
        connections.setOnCheckedChangeListener((group, id) -> {
            boolean phone = id == phoneConnection.getId();
            columns.setVisibility(phone ? View.GONE : View.VISIBLE);
            external.setVisibility(phone ? View.VISIBLE : View.GONE);
            if (!phone) arrangeCards(panel.getWidth());
        });
        boolean phone = state == null ? PointerService.hasMouse(this, PointerService.PHONE_MOUSE) : state.getBoolean("phone_connection");
        connections.check(phone ? phoneConnection.getId() : puckConnection.getId());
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
        if (phoneConnection != null) state.putBoolean("phone_connection", phoneConnection.isChecked());
    }

    private int dp(int size) { return Math.round(size * getResources().getDisplayMetrics().density); }

    private void addPairingExample() {
        pairingExample = new LinearLayout(this);
        pairingExample.setOrientation(LinearLayout.VERTICAL);
        systemStep.addView(pairingExample);
        TextView step = text(pairingExample, "Tap “Pair device with pairing code” and keep the dialog open.", 17);
        step.setPadding(0, dp(8), 0, dp(8));
        TextView caption = text(pairingExample, "Example · Use your puck’s values", 14);
        caption.setTextColor(getColor(R.color.muted));
        caption.setPadding(0, 0, 0, dp(4));
        ImageView dialog = new ImageView(this);
        dialog.setImageResource(R.drawable.pairing_dialog_example);
        dialog.setContentDescription("Example Pair with device dialog. The six-digit code is 123456. The pairing port is 37123, after the colon in IP address & Port.");
        dialog.setAdjustViewBounds(true);
        dialog.setMaxWidth(dp(288));
        dialog.setScaleType(ImageView.ScaleType.FIT_START);
        pairingExample.addView(dialog, -2, -2);
    }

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
        if (pairingExample != null) pairingExample.setVisibility(knownOff ? View.GONE : View.VISIBLE);
        connectionFields.setVisibility(knownOff ? View.GONE : View.VISIBLE);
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
        status.setText("Pairing with this puck…");
        new Thread(() -> {
            boolean paired = false;
            try (PuckConnection connection = new PuckConnection()) {
                paired = connection.pair(port, pin);
            } catch (Exception e) {
                android.util.Log.w("AuraPair", "Pairing failed (" + e.getClass().getSimpleName() + ")");
            }
            if (paired) recordPairing(getSharedPreferences("local_pairing", MODE_PRIVATE));
            final boolean success = paired;
            runOnUiThread(() -> {
                if (success) sendBroadcast(new Intent(PointerService.CHANGED).setPackage(getPackageName()));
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
