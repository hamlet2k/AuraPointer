package dev.aurapointer;

import android.app.Activity;
import android.app.StatusBarManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.hardware.input.InputManager;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public final class SettingsActivity extends Activity implements InputManager.InputDeviceListener {
    static final String OPEN_TRACKPAD = "dev.aurapointer.OPEN_TRACKPAD";
    private static final int WIFI = 21, BT = 22, LOCAL = 23, NEARBY = 24, BROWSER_ACCESS = 25, CURSOR_ACCESS = 26, BROWSER_MANAGE = 27;
    private static final ControllerSelector.Source PUCK = ControllerSelector.Source.PUCK,
            NETWORK = ControllerSelector.Source.NETWORK, BT_PHONE = ControllerSelector.Source.BLUETOOTH,
            BROWSER = ControllerSelector.Source.BROWSER;
    private ControllerSelector.Source source, afterStop;
    private final boolean puck = AuraHardware.isPuck();
    private boolean connections, resumed, openPadWhenReady;
    private boolean startBrowserAfterSetup;
    private InputManager input;
    private LinearLayout columns, list, pane, management, tabs, sessionCard, extras;
    private TextView session, detail, pickerTitle;
    private Button run, resume, openPad, stopPuck, pointerTab, connectionsTab, receiverPicker;
    private ControllerSelector selector;
    private TuningControls adjustments;
    private Switch flipControl;
    private UpdatePanel updates;
    private String managementState = "";
    private final Runnable expiry = this::showSession;
    private boolean observingWireless;
    private final ContentObserver wirelessChanges = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) {
            if (source == BROWSER) showSession();
        }
    };
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { showSession(); }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String saved = getSharedPreferences("pointer_ui", 0).getString("source", puck ? "PUCK" : "BLUETOOTH");
        source = ControllerSelector.Source.valueOf(saved);
        connections = state != null && state.getBoolean("connections");
        startBrowserAfterSetup = state != null && state.getBoolean("start_browser");
        openPadWhenReady = state != null ? state.getBoolean("open_pad") : OPEN_TRACKPAD.equals(getIntent().getAction());
        if (!puck && (openPadWhenReady || PointerService.session.started())) source = NETWORK;
        if (state != null && state.getString("after_stop") != null)
            afterStop = ControllerSelector.Source.valueOf(state.getString("after_stop"));
        input = getSystemService(InputManager.class);
        ScrollView scroll = new ScrollView(this);
        LinearLayout page = column();
        page.setPadding(dp(18), dp(12), dp(18), dp(16));
        scroll.addView(page);
        setContentView(scroll);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(bar);
        TextView brand = label(bar, "Aura Pointer", 23);
        brand.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        Drawable logo = getDrawable(R.drawable.aura_mark);
        logo.setBounds(0, 0, dp(30), dp(30));
        brand.setCompoundDrawablesRelative(logo, null, null, null);
        brand.setCompoundDrawablePadding(dp(9));
        brand.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        Button help = button(bar, "Help", this::help);
        help.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        tabs = new LinearLayout(this);
        page.addView(tabs);
        pointerTab = tab("Pointer", false);
        connectionsTab = tab("Connections", true);
        columns = new LinearLayout(this);
        addSpaced(page, columns, 12);
        list = column();
        columns.addView(list);
        pickerTitle = label(list, puck ? "Track with" : "Connection", 19);
        selector = new ControllerSelector(this, this::select);
        list.addView(selector);
        receiverPicker = button(list, "", () -> {
            if (!hasNetwork() || !knownBt()) return;
            new android.app.AlertDialog.Builder(this).setTitle("Connection")
                    .setSingleChoiceItems(new String[]{"Aura puck · Bluetooth","Aura puck · Wi-Fi"},source==NETWORK ? 1 : 0,
                            (dialog,which) -> { dialog.dismiss(); select(which==1 ? NETWORK : BT_PHONE); }).show();
        });
        selector.setVisibility(puck ? View.VISIBLE : View.GONE);
        receiverPicker.setVisibility(puck ? View.GONE : View.VISIBLE);
        pane = column();
        columns.addView(pane);
        scroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if (r-l == or-ol) return;
            boolean wide = r-l >= dp(680);
            columns.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            list.setLayoutParams(new LinearLayout.LayoutParams(wide ? dp(215) : -1, -2));
            LinearLayout.LayoutParams bounds = new LinearLayout.LayoutParams(wide ? 0 : -1, -2, wide ? 1 : 0);
            if (wide) bounds.setMarginStart(dp(18)); else bounds.topMargin = dp(8);
            pane.setLayoutParams(bounds);
        });
        sessionCard = card(pane);
        session = label(sessionCard, "", 23);
        session.setAccessibilityHeading(true);
        detail = label(sessionCard, "", 15);
        detail.setTextIsSelectable(true);
        run = button(sessionCard, "", this::runSelected);
        run.setBackgroundResource(R.drawable.control_primary);
        run.setTextColor(getColor(R.color.deep));

        resume = button(sessionCard, "Resume pointer", () -> startService(new Intent(this, PointerService.class).setAction(PointerService.RESUME)));
        openPad = button(sessionCard, "Open trackpad", () -> startActivity(new Intent(this, PhonePadActivity.class)));
        stopPuck = button(sessionCard, "Stop pointer on Aura", () -> BluetoothController.stopPuck(this));
        adjustments = new TuningControls(this, false);
        adjustments.setPadding(dp(16), dp(12), dp(16), dp(10));
        adjustments.setBackgroundResource(R.drawable.pointer_panel);
        addSpaced(pane, adjustments, 12);
        extras = card(pane);
        flipControl = new Switch(this);
        flipControl.setText(R.string.flip_control);
        flipControl.setMinHeight(dp(48));
        flipControl.setChecked(new PointerSettings(this).flipEnabled());
        flipControl.setOnCheckedChangeListener((v,on) -> new PointerSettings(this).setFlipEnabled(on));
        extras.addView(flipControl);
        if (puck) button(extras, getString(R.string.test_pointer_settings), () -> startActivity(new Intent(this, PointerActivity.class)));
        management = column();
        addSpaced(page, management, 10);
        updates = new UpdatePanel(this);
        addSpaced(page, updates, 12);
    }

    private Button tab(String name, boolean manage) {
        Button tab = button(tabs, name, () -> { connections = manage; showSession(); });
        tab.setLayoutParams(new LinearLayout.LayoutParams(0, dp(48), 1));
        return tab;
    }
    private void select(ControllerSelector.Source next) {
        source = next;
        getSharedPreferences("pointer_ui", 0).edit().putString("source", next.name()).apply();
        showSession();
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }
    private LinearLayout card(LinearLayout parent) {
        LinearLayout box = column();
        box.setPadding(dp(16), dp(13), dp(16), dp(12));
        box.setBackgroundResource(R.drawable.pointer_panel);
        addSpaced(parent, box, 9);
        return box;
    }
    private void addSpaced(LinearLayout parent, View view, int margin) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(margin);
        parent.addView(view, p);
    }
    private TextView label(LinearLayout parent, String name, int size) {
        TextView view = new TextView(this);
        view.setText(name);
        view.setTextSize(size);
        view.setTextColor(getColor(R.color.ink));
        parent.addView(view);
        return view;
    }
    private Button button(LinearLayout parent, String name, Runnable action) {
        Button button = new Button(this);
        button.setText(name);
        button.setAllCaps(false);
        button.setOnClickListener(v -> action.run());
        parent.addView(button);
        return button;
    }
    private void help() {
        if (source == BROWSER) {
            new android.app.AlertDialog.Builder(this).setTitle("Browser trackpad")
                    .setMessage("Start the trackpad, then open the address on another device on the same Wi-Fi. Enter the browser code shown on the puck. Tap Stop trackpad on the puck to end the session.")
                    .setPositiveButton("Close", null).show();
            return;
        }
        new android.app.AlertDialog.Builder(this).setTitle("Aura Pointer help")
                .setMessage("Use Pointer to start and tune a controller. Use Connections to pair or manage devices.\n\nShake the puck to recenter. Aim with your wrist and slide your thumb to fine-tune. Flip face down and back to pause or resume.")
                .setNeutralButton("Support", (d,w) -> link(R.string.support_url))
                .setPositiveButton("Setup guide", (d,w) -> link(puck ? R.string.setup_guide_url : R.string.phone_guide_url))
                .setNegativeButton("Close", null).show();
    }
    private void link(int url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(getString(url)))); }
        catch (android.content.ActivityNotFoundException e) { Toast.makeText(this, getString(url), Toast.LENGTH_LONG).show(); }
    }
    private boolean knownBt() {
        return ControllerConnections.has(this, BT_PHONE);
    }
    private boolean hasNetwork() { return ControllerConnections.has(this, NETWORK); }

    private void openNetwork() {
        if (!puck) startActivityForResult(new Intent(this, AdvancedActivity.class), WIFI);
        else {
            TextView hint = new TextView(this);
            hint.setPadding(dp(22),dp(12),dp(22),dp(12));
            hint.setText("On the other Android device, open Connections and choose Wi-Fi. Enter this Aura’s address and connection port. Then choose Pair device with pairing code on the Aura for the pairing port and code.");
            new android.app.AlertDialog.Builder(this).setTitle("Network device · Wi-Fi").setView(hint)
                    .setPositiveButton("Wireless debugging",(d,w)->PairActivity.openWirelessDebugging(this, hint))
                    .setNegativeButton("Close",null).show();
        }
    }
    private void bluetoothSetup() {
        if (!puck) startActivityForResult(new Intent(this,PhonePadActivity.class).setAction(PhonePadActivity.SETUP), BT);
        else if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_CONNECT}, NEARBY);
        else PhoneControlSetup.open(this);
    }
    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request,permissions,results);
        if (request == NEARBY && knownBt() && results.length > 0
                && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) PhoneControlSetup.open(this);
    }
    private void localSetup(int request) {
        Intent setup = new Intent(this, PairActivity.class);
        if (request == BROWSER_ACCESS || request == BROWSER_MANAGE) {
            setup.setAction(PairActivity.BROWSER_SETUP);
            setup.putExtra(PairActivity.CHECK_CONNECTION, PointerService.browserNeedsConnection && !PairActivity.wirelessOff(this));
        }
        setup.putExtra(PairActivity.OFFER_WRIST_TILE, request == LOCAL);
        startActivityForResult(setup, request);
    }
    private void addConnection() {
        java.util.List<ControllerSelector.Source> missing = new java.util.ArrayList<>();
        for (ControllerSelector.Source kind : ControllerSelector.Source.values()) {
            if (!puck && (kind == PUCK || kind == BROWSER)) continue;
            if (!ControllerConnections.has(this, kind)) missing.add(kind);
        }
        String[] names = new String[missing.size()];
        for (int i = 0; i < names.length; i++) names[i] = connectionName(missing.get(i));
        new android.app.AlertDialog.Builder(this).setTitle("Add connection").setItems(names, (dialog, index) -> {
            ControllerSelector.Source kind = missing.get(index);
            if (kind == NETWORK && !puck) {
                openNetwork(); // Save the destination after successful pairing.
                return;
            }
            ControllerConnections.set(this, kind, true);
            connections = false;
            select(kind);
            if (kind == BT_PHONE) bluetoothSetup();
            if (kind == NETWORK) openNetwork();
        }).show();
    }

    private String connectionName(ControllerSelector.Source kind) {
        switch (kind) {
            case PUCK: return "Aura puck";
            case BLUETOOTH: return puck ? "Bluetooth phone" : "Aura puck · Bluetooth";
            case NETWORK: return puck ? "Network device · Wi-Fi" : "Aura puck · Wi-Fi";
            case BROWSER: return "Browser trackpad";
            default: throw new AssertionError(kind);
        }
    }

    private void confirmRemove(ControllerSelector.Source kind) {
        String detail = kind == BT_PHONE ? "Android will keep the Bluetooth pairing."
                : kind == BROWSER || kind == PUCK ? "Shared cursor access stays available to other connections."
                : "You can add this connection again from Connections.";
        if (kind == BT_PHONE && puck && !AuraPhoneControls.tracking())
            detail += " If the phone is sending mouse input, close its trackpad to disconnect it.";
        new android.app.AlertDialog.Builder(this).setTitle("Remove " + connectionName(kind) + "?")
                .setMessage(detail).setNegativeButton("Cancel", null)
                .setPositiveButton("Remove", (d,w) -> removeConnection(kind)).show();
    }

    private void removeConnection(ControllerSelector.Source kind) {
        if (afterStop == kind) afterStop = null;
        if (kind == NETWORK && !puck) {
            RemoteTarget saved = RemoteTarget.saved(this);
            if (saved == null) return;
            new Thread(() -> {
                try { PairingAccess.forget(this, saved); }
                catch (Exception error) {
                    runOnUiThread(() -> Toast.makeText(this, "Couldn’t remove the saved connection.", Toast.LENGTH_LONG).show());
                    return;
                }
                runOnUiThread(() -> {
                    stopService(new Intent(this, PointerService.class));
                    openPadWhenReady = false;
                    PhoneStandby.update(this);
                    if (!isDestroyed()) showSession();
                });
            }, "Remove Wi-Fi connection").start();
            return;
        }
        ControllerConnections.set(this, kind, false);
        if (kind == NETWORK) ControllerProvider.forget(this);
        if (kind == BT_PHONE) {
            getSharedPreferences("bluetooth_pointer", 0).edit().remove("receiver").remove("used").apply();
            AuraPhoneControls.forget(this);
        }
        if (kind == BROWSER) {
            startBrowserAfterSetup = false;
            BrowserHttps.forget(this);
        }
        if ((kind == PUCK || kind == BROWSER) && PointerService.session.started()
                && PointerService.browserMode == (kind == BROWSER)) stopService(new Intent(this, PointerService.class));
        sendBroadcast(new Intent(PointerService.CHANGED).setPackage(getPackageName()));
        showSession();
    }

    @Override protected void onActivityResult(int request, int result, Intent intent) {
        super.onActivityResult(request,result,intent);
        if (request == BROWSER_ACCESS) {
            startBrowserAfterSetup = result == RESULT_OK;
            return;
        }
        if (result==RESULT_OK && (request==WIFI || request==BT || request==LOCAL)) {
            connections=false; select(request==WIFI ? NETWORK : request==BT ? BT_PHONE : PUCK);
        }
    }
    private void manage(boolean network, boolean bluetooth, boolean paired, boolean online) {
        boolean builtIn = puck && ControllerConnections.has(this, PUCK);
        boolean browser = puck && ControllerConnections.has(this, BROWSER);
        boolean https = browser && BrowserHttps.hasIdentity(this);
        String key = network+"|"+bluetooth+"|"+paired+"|"+online+"|"+builtIn+"|"+browser+"|"+https+"|"+WristPointerTile.isAdded(this);
        if (key.equals(managementState)) return;
        managementState=key;
        management.removeAllViews();
        label(management,"Connections",24);
        if (!bluetooth || !network || (puck && (!builtIn || !browser))) button(management,"Add connection",this::addConnection);
        if (!bluetooth && !network && !builtIn && !browser) label(management, "No saved connections", 16);
        if (builtIn) {
            LinearLayout row = connectionCard(PUCK);
            button(row, paired ? "Manage cursor access" : "Enable cursor control", () -> localSetup(CURSOR_ACCESS));
        }
        if (bluetooth) {
            LinearLayout row = connectionCard(BT_PHONE);
            button(row, "Bluetooth settings", this::bluetoothSetup);
            if (!puck) button(row, "Choose paired Aura", () -> startActivityForResult(new Intent(this,PhonePadActivity.class)
                    .setAction(PhonePadActivity.SETUP).putExtra("choose_receiver",true), BT));
        }
        if (network) button(connectionCard(NETWORK), puck ? "Pair network device" : "Connection details", this::openNetwork);
        if (browser) {
            LinearLayout row = connectionCard(BROWSER);
            label(row, https ? "HTTPS" : "HTTP", 15);
            button(row, "Browser HTTPS", () -> BrowserHttps.settings(this));
            button(row, paired ? "Manage cursor access" : "Enable cursor control", () -> localSetup(BROWSER_MANAGE));
        }
        if (builtIn && Build.VERSION.SDK_INT>=33 && paired && !WristPointerTile.isAdded(this))
            button(management,getString(R.string.add_wrist_tile),this::requestPointerTile);
    }

    private LinearLayout connectionCard(ControllerSelector.Source kind) {
        LinearLayout card = card(management);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(header);
        label(header, connectionName(kind), 18).setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        Button remove = button(header, "Remove", () -> confirmRemove(kind));
        remove.setContentDescription("Remove " + connectionName(kind));
        return card;
    }

    private void showSession() {
        if (selector==null) return;
        boolean network=hasNetwork(), bluetooth=knownBt(), paired=RemoteTarget.ready(this);
        boolean peer=puck && PointerService.hasMouse(this,PointerService.PHONE_MOUSE);
        boolean online=puck && ControllerProvider.online();
        boolean web=puck && PointerService.browserMode;
        boolean active=PointerService.session.started();
        boolean local=puck && active && !web;
        boolean builtIn = puck && ControllerConnections.has(this, PUCK);
        boolean browser = puck && ControllerConnections.has(this, BROWSER);
        if (source == null || !ControllerConnections.has(this, source)) {
            source = builtIn ? PUCK : bluetooth ? BT_PHONE : network ? NETWORK : browser ? BROWSER : null;
            if (source != null) getSharedPreferences("pointer_ui",0).edit().putString("source",source.name()).apply();
        }
        selector.row(PUCK,"Aura puck"+(local ? " · Tracking" : ""),builtIn);
        selector.row(BT_PHONE,connectionName(BT_PHONE)+(AuraPhoneControls.tracking() ? " · Tracking" : ""),bluetooth);
        selector.row(NETWORK,connectionName(NETWORK)+(puck && !online && !peer ? " · Offline" : peer || (!puck && active) ? " · Active" : ""),network);
        selector.row(BROWSER,"Browser trackpad"+(web ? " · Active" : ""),browser);
        selector.select(source);
        if (!puck && source != null) {
            receiverPicker.setEnabled(bluetooth && network);
            receiverPicker.setText(connectionName(source)+(bluetooth && network ? "   ▾" : ""));
        }
        boolean fresh=source == null;
        list.setVisibility(!fresh && (puck || (bluetooth && network)) ? View.VISIBLE : View.GONE);
        columns.setVisibility(connections ? View.GONE : View.VISIBLE);
        management.setVisibility(connections ? View.VISIBLE : View.GONE);
        for (Button b : new Button[]{pointerTab,connectionsTab}) {
            boolean selected = b==(connections ? connectionsTab : pointerTab);
            b.setSelected(selected);
            b.setBackgroundResource(selected ? R.drawable.control_primary : R.drawable.control);
            b.setTextColor(getColor(selected ? R.color.deep : R.color.ink));
        }
        if (connections) manage(network,bluetooth,puck && paired,online);
        boolean mySession = puck ? source==PUCK && local || source==BROWSER && web || source==NETWORK && peer
                || source==BT_PHONE && AuraPhoneControls.tracking() : source==NETWORK && active;
        boolean other = !mySession && (active || peer || AuraPhoneControls.tracking());
        String title=source==PUCK ? "Aura puck" : source==NETWORK ? (puck ? "Network device" : "Aura puck · Wi-Fi")
                : source==BROWSER ? "Browser trackpad" : puck ? "Bluetooth phone" : "Aura puck · Bluetooth";
        session.setText(fresh ? "No saved connections" : title);
        boolean needsLocal=puck && (source==PUCK || source==BROWSER) && !paired;
        boolean needsWireless = source == BROWSER && paired && !web && PairActivity.wirelessOff(this);
        String info="Ready to start";
        if (fresh) info="Add a connection to start tracking.";
        else if (web && source==BROWSER) info=PointerService.browserDetails();
        else if (mySession) info=active ? PointerService.session.message : "Tracking";
        else if (source == BROWSER && needsLocal) info="Allow Aura Pointer to move the cursor on this puck. Then you’ll get a web address and browser code.";
        else if (needsWireless) info="Turn Wireless debugging back on to use your saved cursor access.";
        else if (needsLocal) info="Enable cursor control to aim with this puck.";
        else if (source==BT_PHONE && puck) info="Start the Bluetooth pointer on your phone.";
        else if (source==NETWORK && puck && !online) info="Offline. Open Aura Pointer on the network device.";
        else if (source==BROWSER) info=PointerService.browserError.isEmpty()
                ? "Use a phone, tablet, or laptop on the same trusted Wi-Fi." : PointerService.browserError;
        else if (!active && !PointerService.session.message.isEmpty() && (source==NETWORK || source==PUCK)) info=PointerService.session.message;
        detail.setText(info);
        String action;
        if (source == BROWSER) {
            if (web) action = "Stop trackpad";
            else if (needsLocal) action = "Enable cursor control";
            else if (needsWireless) action = "Turn on Wireless debugging";
            else if (PointerService.browserNeedsConnection) action = "Check connection";
            else action = other ? "Switch to browser trackpad" : "Start trackpad";
        } else if (mySession) action = "Stop pointer";
        else if (needsLocal) action = "Set up built-in wrist pointer";
        else if (source == BT_PHONE && !bluetooth) action = "Set up Bluetooth";
        else action = other ? "Switch to " + title : "Start pointer";
        run.setText(fresh ? "Add connection" : action);
        run.setVisibility(source==BT_PHONE && puck && !mySession ? View.GONE : View.VISIBLE);
        run.setEnabled(!(source==NETWORK && puck && !online) && afterStop==null);

        boolean hasTuning=!fresh && (source==PUCK || source==NETWORK || !puck);
        adjustments.setVisibility(hasTuning ? View.VISIBLE : View.GONE);
        if (hasTuning) adjustments.networkSelection(source==NETWORK);
        extras.setVisibility(hasTuning && (!puck || source==PUCK) ? View.VISIBLE : View.GONE);
        resume.setVisibility(mySession && active && PointerService.session.canResume() ? View.VISIBLE : View.GONE);
        boolean padReady=!puck && (PointerService.session.running() || PointerService.session.canResume());
        openPad.setVisibility(source==NETWORK && padReady ? View.VISIBLE : View.GONE);
        stopPuck.setVisibility(!puck && source == BT_PHONE && bluetooth
                && getSharedPreferences("bluetooth_pointer", MODE_PRIVATE).contains("receiver")
                ? View.VISIBLE : View.GONE);
        if (resumed && openPadWhenReady && padReady) {
            openPadWhenReady=false;
            startActivity(new Intent(this,PhonePadActivity.class));
        } else if (!active && !PointerService.session.message.isEmpty()) openPadWhenReady=false;
        if (!active && afterStop!=null && resumed) {
            ControllerSelector.Source next=afterStop; afterStop=null;
            if (!ControllerConnections.has(this,next)) return;
            if (puck) startLocal(next);
            else if (knownBt()) startActivity(new Intent(this,PhonePadActivity.class).setAction(PhonePadActivity.BLUETOOTH));
            else bluetoothSetup();
        }
        selector.removeCallbacks(expiry);
        if (puck && resumed && online) selector.postDelayed(expiry,Math.max(250,ControllerProvider.remaining()+150));
    }

    private void startLocal(ControllerSelector.Source which) {
        Intent service=new Intent(this,PointerService.class);
        startForegroundService(service.setAction(which==BROWSER ? PointerService.BROWSER : PointerService.HANDOFF));
    }
    private void runSelected() {
        if (source == null || !ControllerConnections.has(this, source)) { addConnection(); return; }
        boolean active=PointerService.session.started();
        Intent service=new Intent(this,PointerService.class);
        if (!puck) {
            if (source==NETWORK) { if (active) stopService(service); else startNetwork(PointerService.START_FROM_PHONE); }
            else if (active) { afterStop=BT_PHONE; stopService(service); }
            else if (!knownBt()) bluetoothSetup();
            else startActivity(new Intent(this,PhonePadActivity.class).setAction(PhonePadActivity.BLUETOOTH));
            return;
        }
        if (source==BT_PHONE) { if (AuraPhoneControls.tracking()) AuraPhoneControls.stopTracking(); return; }
        boolean peer=PointerService.hasMouse(this,PointerService.PHONE_MOUSE);
        if (source==NETWORK) {
            if (ControllerProvider.request(peer ? "stop" : "start") && !peer && active) stopService(service);
            return;
        }
        if (source == BROWSER && !PointerService.browserMode
                && (!RemoteTarget.ready(this) || PairActivity.wirelessOff(this) || PointerService.browserNeedsConnection)) {
            localSetup(BROWSER_ACCESS);
            return;
        }
        if (source == PUCK && !RemoteTarget.ready(this)) { localSetup(LOCAL); return; }
        if (active) {
            if ((source==BROWSER)!=PointerService.browserMode) afterStop=source;
            stopService(service);
        } else {
            if (peer && !ControllerProvider.request("stop")) return;
            startLocal(source);
        }
    }

    void startPhonePointer() { startNetwork(PointerService.START_FROM_PHONE); }
    private void startNetwork(String action) {
        if (!hasNetwork() || PointerService.session.started()) return;
        PointerService.clearStoppedMessage();
        openPadWhenReady=true; connections=false; select(NETWORK);
        startForegroundService(new Intent(this,PointerService.class).setAction(action));
    }
    @Override protected void onStart() {
        super.onStart();
        input.registerInputDeviceListener(this,null);
        IntentFilter filter=new IntentFilter(PointerService.CHANGED);
        if (Build.VERSION.SDK_INT>=33) registerReceiver(changes,filter,Context.RECEIVER_NOT_EXPORTED); else registerReceiver(changes,filter);
        if (puck) {
            try {
                getContentResolver().registerContentObserver(Settings.Global.getUriFor("adb_wifi_enabled"), false, wirelessChanges);
                observingWireless = true;
            } catch (SecurityException unavailable) { /* onResume also refreshes cursor access. */ }
        }
        updates.onOpen();
    }
    @Override protected void onResume() {
        super.onResume(); resumed=true;
        flipControl.setChecked(new PointerSettings(this).flipEnabled());
        if (!puck) PhoneStandby.screen(this,true);
        showSession(); offerTileAfterPairing();
    }
    @Override protected void onPostResume() {
        super.onPostResume();
        if (startBrowserAfterSetup) {
            startBrowserAfterSetup = false;
            PointerService.browserNeedsConnection = false;
            if (source == BROWSER && !PointerService.browserMode && RemoteTarget.ready(this)) runSelected();
        }
    }
    @Override protected void onPause() {
        resumed=false;
        if (!puck) PhoneStandby.screen(this,false);
        selector.removeCallbacks(expiry);
        super.onPause();
    }
    @Override protected void onStop() {
        if (observingWireless) {
            getContentResolver().unregisterContentObserver(wirelessChanges);
            observingWireless = false;
        }
        input.unregisterInputDeviceListener(this); unregisterReceiver(changes); super.onStop();
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (OPEN_TRACKPAD.equals(intent.getAction()) && hasNetwork()) { openPadWhenReady=true; connections=false; select(NETWORK); }
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("open_pad",openPadWhenReady);
        state.putBoolean("connections",connections);
        state.putBoolean("start_browser",startBrowserAfterSetup);
        if (afterStop!=null) state.putString("after_stop",afterStop.name());
    }
    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused); if (focused) offerTileAfterPairing();
    }

    private void offerTileAfterPairing() {
        if (!puck || source != PUCK || !ControllerConnections.has(this, PUCK) || connections || Build.VERSION.SDK_INT < 33 || !hasWindowFocus()) return;
        SharedPreferences prefs = getSharedPreferences("local_pairing", MODE_PRIVATE);
        if (!prefs.getBoolean(WristPointerTile.OFFER_AFTER_PAIRING, false)) return;
        prefs.edit().remove(WristPointerTile.OFFER_AFTER_PAIRING).apply();
        if (!WristPointerTile.isAdded(this)) requestPointerTile();
    }

    @android.annotation.TargetApi(33)
    private void requestPointerTile() {
        getSystemService(StatusBarManager.class).requestAddTileService(
                WristPointerTile.component(this), getString(R.string.app_name),
                Icon.createWithResource(this, R.drawable.ic_wrist_tile), getMainExecutor(), result -> {
                    if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
                            || result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) {
                        WristPointerTile.setAdded(this, true);
                    } else if (result != StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED) {
                        Toast.makeText(this, getString(R.string.add_wrist_tile_manually, getString(R.string.app_name)),
                                Toast.LENGTH_LONG).show();
                    }
                });
    }

    @Override public void onInputDeviceAdded(int id) { showSession(); }
    @Override public void onInputDeviceRemoved(int id) { showSession(); }
    @Override public void onInputDeviceChanged(int id) { showSession(); }
}
