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
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import dev.aurapointer.ControllerSelector.Status;

public final class SettingsActivity extends Activity implements InputManager.InputDeviceListener {
    static final String OPEN_TRACKPAD = "dev.aurapointer.OPEN_TRACKPAD";
    private static final int WIFI = 21, BT = 22, LOCAL = 23, NEARBY = 24, BROWSER_ACCESS = 25, CURSOR_ACCESS = 26, BROWSER_MANAGE = 27, STATUS_ACCESS = 28;
    private static final ControllerSelector.Source PUCK = ControllerSelector.Source.PUCK,
            NETWORK = ControllerSelector.Source.NETWORK, BT_PHONE = ControllerSelector.Source.BLUETOOTH,
            BROWSER = ControllerSelector.Source.BROWSER;
    private ControllerSelector.Source source, afterStop;
    private final boolean puck = AuraHardware.isPuck();
    private boolean connections, resumed, openPadWhenReady;
    private boolean startBrowserAfterSetup;
    private InputManager input;
    private BluetoothPhoneInput bluetoothInput;
    private boolean screenStarted;
    private Button bluetoothAccess;
    private LinearLayout columns, list, pane, management, sessionCard, extras, hero, heroHeading, heroText;
    private boolean wide;
    private TextView session, detail, chooseIcon, connectionLabel;
    private ImageView heroIcon;
    private AppNav nav;
    private Button wirelessLink;
    private Button run, resume, openPad, stopPuck;
    private BrowserLinks browserLinks;
    private ControllerSelector selector;
    private TuningControls adjustments;
    private Switch flipControl;
    private UpdatePanel updates;
    private String managementState = "";
    private final Runnable expiry = this::showSession;
    private boolean observingWireless;
    private final ContentObserver wirelessChanges = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) {
            showSession();
        }
    };
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { showSession(); }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!puck) browserLinks = new BrowserLinks(this, this::showSession);
        String saved = getSharedPreferences("pointer_ui", 0).getString("source", puck ? "PUCK" : "BLUETOOTH");
        source = ControllerSelector.Source.valueOf(saved);
        connections = state != null && state.getBoolean("connections");
        startBrowserAfterSetup = state != null && state.getBoolean("start_browser");
        openPadWhenReady = state != null ? state.getBoolean("open_pad") : OPEN_TRACKPAD.equals(getIntent().getAction());
        if (!puck && (openPadWhenReady || PointerService.session.started())) source = NETWORK;
        if (state != null && state.getString("after_stop") != null)
            afterStop = ControllerSelector.Source.valueOf(state.getString("after_stop"));
        input = getSystemService(InputManager.class);
        if (puck) bluetoothInput = new BluetoothPhoneInput(this);
        ScrollView scroll = new ScrollView(this);
        LinearLayout page = column();
        page.setPadding(dp(16), dp(12), dp(16), dp(20));
        scroll.addView(page);
        setContentView(scroll);
        nav = new AppNav(this, puck, manage -> { connections = manage; showSession(); }, this::help);
        page.addView(nav);
        columns = new LinearLayout(this);
        addSpaced(page, columns, 16);
        list = column();
        columns.addView(list);
        heading(label(list, "Track with", 22));
        selector = new ControllerSelector(this, this::select);
        addSpaced(list, selector, 8);
        if (puck) bluetoothAccess = button(list, "Show Bluetooth status", this::requestStatusAccess);
        pane = column();
        columns.addView(pane);
        columns.setDividerDrawable(sectionGap());
        columns.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        connectionLabel = label(pane, "Connection", 15);
        connectionLabel.setPadding(0,0,0,dp(8));
        sessionCard = card(pane);
        sessionCard.setBackgroundResource(R.drawable.session_panel);
        hero = new LinearLayout(this); sessionCard.addView(hero);
        heroHeading = new LinearLayout(this); heroHeading.setGravity(Gravity.CENTER_VERTICAL);
        hero.addView(heroHeading);
        heroIcon = ControllerUi.badge(this,R.drawable.ic_nav_puck);
        heroHeading.addView(heroIcon,dp(42),dp(42));
        heroText = column(); heroText.setPaddingRelative(dp(10),0,dp(6),0);
        heroHeading.addView(heroText,new LinearLayout.LayoutParams(0,-2,1));
        session = label(heroText, "", 21); heading(session);
        detail = label(heroText, "", 15);
        detail.setTextColor(getColor(R.color.mint));
        chooseIcon = label(heroHeading,"",16);
        chooseIcon.setCompoundDrawablesRelative(null,null,ControllerUi.icon(this,R.drawable.ic_nav_down,18,getColor(R.color.muted)),null);
        heroHeading.setOnClickListener(v -> chooseController());
        run = button(hero,"",this::runSelected);
        run.setBackgroundResource(R.drawable.control_primary);
        run.setTextColor(getColor(R.color.deep));
        run.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        run.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{ if(r-l!=or-ol) alignStartAction(); });
        ActionRow sessionActions = actions(sessionCard, 0);
        wirelessLink = button(sessionActions,"Open Wireless debugging",()->PairActivity.openWirelessDebugging(this,detail));
        ControllerUi.textAction(wirelessLink);
        resume = button(sessionActions, "Resume pointer", () -> startService(new Intent(this, PointerService.class).setAction(PointerService.RESUME)));
        openPad = button(sessionActions, "Open trackpad", () -> startActivity(new Intent(this, PhonePadActivity.class)));
        stopPuck = button(sessionActions, "Stop pointer on Aura", () -> BluetoothController.stopPuck(this));
        adjustments = new TuningControls(this, false);

        addSpaced(pane, adjustments, 12);
        extras = card(pane);
        flipControl = new Switch(this);
        flipControl.setText(R.string.flip_control);
        flipControl.setMinHeight(dp(48));
        flipControl.setChecked(new PointerSettings(this).flipEnabled());
        flipControl.setOnCheckedChangeListener((v,on) -> new PointerSettings(this).setFlipEnabled(on));
        flipControl.setSwitchPadding(dp(12));
        extras.addView(flipControl,-1,-2);

        management = column();
        addSpaced(page, management, 16);
        updates = new UpdatePanel(this);
        addSpaced(page, updates, 12);
        scroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if (r-l == or-ol) return;
            wide = puck && r-l >= dp(790);
            int gutter = Math.max(dp(wide ? 28 : 16), (r-l-dp(puck ? 1170 : 540))/2);
            page.setPadding(gutter,dp(8),gutter,dp(18));
            columns.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            list.setLayoutParams(new LinearLayout.LayoutParams(wide ? dp(242) : -1,-2));
            pane.setLayoutParams(new LinearLayout.LayoutParams(wide ? 0 : -1,-2,wide ? 1 : 0));
            hero.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            hero.setGravity(Gravity.CENTER_VERTICAL);
            heroHeading.setLayoutParams(new LinearLayout.LayoutParams(wide ? 0 : -1,-2,wide ? 1 : 0));
            LinearLayout.LayoutParams primary=new LinearLayout.LayoutParams(wide ? -2 : -1,-2);
            if (!wide) primary.topMargin=dp(12);
            run.setLayoutParams(primary);
            session.setTextSize(wide ? 29 : 20);
            heroText.removeView(detail);
            heroText.addView(detail,wide ? 0 : 1);
            detail.setPadding(0,wide ? 0 : dp(2),0,wide ? dp(4) : 0);
            heroText.setPaddingRelative(wide ? 0 : dp(10),0,dp(6),0);
            showSession();
        });
    }

    private void chooseController() {
        ConnectionSheet sheet = new ConnectionSheet(this,"Choose a pointer");
        for (ControllerSelector.Source kind : ControllerSelector.Source.values()) {
            if (hasConnection(kind)) sheet.option(ControllerUi.symbol(kind),connectionName(kind),
                    selector.statusLabel(kind),()->select(kind));
        }
        sheet.show();
    }
    private void alignStartAction() {
        Drawable glyph=run.getCompoundDrawablesRelative()[0];
        int inset=dp(16);
        if (glyph!=null && !wide) {
            float textWidth=run.getPaint().measureText(run.getText().toString());
            inset=Math.max(inset,Math.round((run.getWidth()-textWidth-glyph.getBounds().width()-run.getCompoundDrawablePadding())/2));
        }
        run.setPaddingRelative(inset,dp(4),dp(16),dp(4));
        run.setGravity(glyph==null ? Gravity.CENTER : Gravity.CENTER_VERTICAL|Gravity.START);
    }
    private void select(ControllerSelector.Source next) {
        source = next;
        if (!puck && next == BROWSER) {
            BrowserLinks.Link chosen = browserLinks.selected();
            if (chosen != null) browserLinks.save(chosen);
        }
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
        styleCard(box);
        addSpaced(parent, box, parent.getChildCount() == 0 ? 0 : 12);
        return box;
    }
    private void styleCard(View box) {
        box.setPadding(dp(16), dp(14), dp(16), dp(16));
        box.setBackgroundResource(R.drawable.pointer_panel);
    }
    private void heading(TextView title) {
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setAccessibilityHeading(true);
    }
    private ActionRow actions(LinearLayout parent, int spacing) {
        ActionRow row = new ActionRow(this);
        row.setPadding(0, dp(spacing), 0, 0);
        parent.addView(row, -1, -2);
        return row;
    }
    private Drawable sectionGap() {
        android.graphics.drawable.GradientDrawable gap = new android.graphics.drawable.GradientDrawable();
        gap.setSize(dp(12), dp(12));
        gap.setColor(android.graphics.Color.TRANSPARENT);
        return gap;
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
    private Button button(ViewGroup parent, String name, Runnable action) {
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
                    .setMessage(puck ? "Start the trackpad, then open the address on another device on the same Wi-Fi. Enter the browser code shown on the puck. Tap Stop trackpad on the puck to end the session."
                            : "Start Browser trackpad on your Aura, then open it here on the same Wi-Fi. Enter the browser code shown on the puck.")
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
        if (ControllerConnections.has(this, BT_PHONE)) return true;
        if (!puck || ControllerConnections.removed(this, BT_PHONE)) return false;
        if (!bluetoothInput.connected && reportedBluetoothState() == 0 && !AuraPhoneControls.tracking()) return false;
        ControllerConnections.set(this, BT_PHONE, true);
        return true;
    }
    private int reportedBluetoothState() {
        return BluetoothTracking.state();
    }
    private Status bluetoothStatus() {
        int state = puck ? reportedBluetoothState() : BluetoothController.localTrackingState();
        switch (state) {
            case BluetoothTracking.ACTIVE: return Status.ACTIVE;
            case BluetoothTracking.PAUSED: return Status.PAUSED;
            case BluetoothTracking.HANDS: return Status.HANDS;
            default:
                if (!puck) return getSharedPreferences("bluetooth_pointer",0).contains("receiver") ? Status.PAIRED : Status.SAVED;
                if (bluetoothInput.connected || AuraPhoneControls.tracking()) return Status.CONNECTED;
                return bluetoothInput.permitted ? Status.OFFLINE : Status.UNKNOWN;
        }
    }
    private void refreshBluetoothInputs() {
        if (!puck || !screenStarted) return;
        bluetoothInput.refresh(this, input);
        BluetoothTracking.observe(this, true);
    }
    private void requestStatusAccess() {
        if (Build.VERSION.SDK_INT < 31) return;
        String permission = android.Manifest.permission.BLUETOOTH_CONNECT;
        SharedPreferences prefs = getSharedPreferences("pointer_ui", MODE_PRIVATE);
        if (prefs.getBoolean("asked_bt_status", false) && !shouldShowRequestPermissionRationale(permission)) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", getPackageName(), null)));
        } else {
            prefs.edit().putBoolean("asked_bt_status", true).apply();
            requestPermissions(new String[]{permission}, STATUS_ACCESS);
        }
    }
    private boolean hasNetwork() { return ControllerConnections.has(this, NETWORK); }
    private boolean hasConnection(ControllerSelector.Source kind) {
        if (kind == BT_PHONE) return knownBt();
        if (!puck && kind == BROWSER)
            return !ControllerConnections.removed(this, BROWSER) && browserLinks.available();
        return ControllerConnections.has(this, kind);
    }

    private void chooseBrowser(boolean open) {
        java.util.List<BrowserLinks.Link> nearby = browserLinks.nearby();
        if (nearby.isEmpty()) { enterBrowserAddress(open); return; }
        String[] choices = new String[nearby.size() + 1];
        for (int i = 0; i < nearby.size(); i++) choices[i] = nearby.get(i).url;
        choices[nearby.size()] = "Enter address";
        new android.app.AlertDialog.Builder(this).setTitle("Browser trackpad on Aura")
                .setItems(choices, (d,i) -> {
                    if (i == nearby.size()) enterBrowserAddress(open);
                    else useBrowser(nearby.get(i), open);
                }).setNegativeButton("Cancel", null).show();
    }

    private void enterBrowserAddress(boolean open) {
        android.widget.EditText field = new android.widget.EditText(this);
        field.setSingleLine();
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        field.setHint("Address shown on your Aura");
        BrowserLinks.Link saved = browserLinks.selected();
        if (saved != null) field.setText(saved.url);
        LinearLayout body = column();
        body.setPadding(dp(24), dp(8), dp(24), 0);
        body.addView(field);
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this).setTitle("Browser trackpad address")
                .setMessage("On the Aura, start Browser trackpad and copy its full address, including the port.")
                .setView(body).setNegativeButton("Cancel", null).setPositiveButton("Save", null).show();
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String url = BrowserLinks.origin(field.getText().toString());
            if (url == null) { field.setError("Use the full HTTP or HTTPS address and port shown on the Aura."); return; }
            dialog.dismiss();
            useBrowser(new BrowserLinks.Link("", url, false), open);
        });
    }

    private void useBrowser(BrowserLinks.Link link, boolean open) {
        browserLinks.save(link);
        ControllerConnections.set(this, BROWSER, true);
        connections = false;
        select(BROWSER);
        if (!open || link.stopped) return;
        try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(link.url)).addCategory(Intent.CATEGORY_BROWSABLE)); }
        catch (android.content.ActivityNotFoundException unavailable) {
            Toast.makeText(this, "No browser available to open this address.", Toast.LENGTH_LONG).show();
        }
    }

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
        if (request == STATUS_ACCESS || request == NEARBY) {
            refreshBluetoothInputs();
            showSession();
        }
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
            if (!puck && kind == PUCK) continue;
            if (!hasConnection(kind)) missing.add(kind);
        }
        ConnectionSheet sheet = new ConnectionSheet(this,"Add connection");
        for (ControllerSelector.Source kind : missing)
            sheet.option(ControllerUi.symbol(kind),connectionName(kind),methodHint(kind),()->addConnection(kind));
        sheet.show();
    }
    private String methodHint(ControllerSelector.Source kind) {
        switch (kind) {
            case PUCK: return "Use the puck’s built-in wrist pointer.";
            case BLUETOOTH: return "Pair in the Aura’s Bluetooth settings.";
            case NETWORK: return "Use the Aura’s Wireless debugging code.";
            case BROWSER: return "Open a trackpad in a browser on the same Wi-Fi.";
            default: throw new AssertionError(kind);
        }
    }
    private void addConnection(ControllerSelector.Source kind) {
            if (!puck && kind == BROWSER) { chooseBrowser(false); return; }
            if (kind == NETWORK && !puck) {
                openNetwork(); // Save the destination after successful pairing.
                return;
            }
            ControllerConnections.set(this, kind, true);
            if (kind == BT_PHONE) refreshBluetoothInputs();
            connections = false;
            select(kind);
            if (kind == BT_PHONE) bluetoothSetup();
            if (kind == NETWORK) openNetwork();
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
        String detail = kind == BROWSER && !puck ? "This removes the browser shortcut from this phone."
                : kind == BT_PHONE ? "Android will keep the Bluetooth pairing."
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
            refreshBluetoothInputs();
        }
        if (kind == BROWSER) {
            startBrowserAfterSetup = false;
            if (puck) BrowserHttps.forget(this); else browserLinks.forget();
        }
        if ((kind == PUCK || kind == BROWSER) && PointerService.session.started()
                && PointerService.browserMode == (kind == BROWSER)) stopService(new Intent(this, PointerService.class));
        sendBroadcast(new Intent(PointerService.CHANGED).setPackage(getPackageName()));
        showSession();
    }

    @Override protected void onActivityResult(int request, int result, Intent intent) {
        super.onActivityResult(request,result,intent);
        if (request == WIFI && intent != null && intent.hasExtra("connections_tab")) {
            connections=intent.getBooleanExtra("connections_tab",true);
            showSession(); return;
        }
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
        boolean browser = hasConnection(BROWSER);
        boolean https = puck && browser && BrowserHttps.hasIdentity(this);
        BrowserLinks.Link destination = puck ? null : browserLinks.selected();
        String key = network+"|"+bluetooth+"|"+paired+"|"+online+"|"+builtIn+"|"+browser+"|"+https+"|"+WristPointerTile.isAdded(this)+"|"+wide+"|"+(destination == null ? "" : destination.url);
        if (key.equals(managementState)) return;
        managementState=key;
        management.removeAllViews();
        LinearLayout headingRow = new LinearLayout(this);
        headingRow.setGravity(Gravity.CENTER_VERTICAL);
        management.addView(headingRow);
        TextView title = label(headingRow, "Connections", 25);
        heading(title);
        LinearLayout.LayoutParams titleBounds = new LinearLayout.LayoutParams(0, -2, 1);
        titleBounds.setMarginEnd(dp(12));
        title.setLayoutParams(titleBounds);
        if (!bluetooth || !network || !browser || (puck && !builtIn)) {
            Button add = button(headingRow, "Add connection", this::addConnection);
            ControllerUi.textAction(add);
            ControllerUi.buttonIcon(add,R.drawable.ic_nav_plus,16,getColor(R.color.mint));
        }
        if (!bluetooth && !network && !builtIn && !browser) {
            TextView empty = label(card(management), "No saved connections", 16);
            empty.setTextColor(getColor(R.color.muted));
            return;
        }
        TextView caption=label(management,"Saved connections",15);
        caption.setTextColor(getColor(R.color.muted));
        caption.setPadding(0,dp(12),0,dp(7));
        LinearLayout cards=column();
        cards.setBackgroundResource(R.drawable.pointer_panel);
        cards.setClipToOutline(true); management.addView(cards);
        for (ControllerSelector.Source kind : ControllerSelector.Source.values()) {
            if (!hasConnection(kind)) continue;
            String sub;
            switch (kind) {
                case PUCK: sub=paired ? "Built-in · Paired" : "Built-in · Setup needed"; break;
                case BLUETOOTH: sub="Bluetooth"; break;
                case NETWORK: sub=puck ? (online ? "Wi-Fi · Online" : "Wi-Fi · Offline") : "Wi-Fi · Paired"; break;
                default: sub=puck ? (https ? "HTTPS" : "HTTP") : destination==null ? "Browser" : destination.url;
            }
            if (cards.getChildCount()>0) ControllerUi.line(cards);
            String name=!puck && (kind==NETWORK || kind==BT_PHONE) ? "Aura puck" : connectionName(kind);
            cards.addView(ControllerUi.item(this,ControllerUi.symbol(kind),name,sub,"Manage",
                    ()->manageConnection(kind)), -1,-2);
        }
    }
    private void manageConnection(ControllerSelector.Source kind) {
        ConnectionSheet sheet=new ConnectionSheet(this,connectionName(kind));
        boolean paired=RemoteTarget.ready(this);
        if (kind==PUCK || (kind==BROWSER && puck)) {
            sheet.option(R.drawable.ic_nav_link,paired ? "Manage cursor access" : "Enable cursor control","",
                    ()->localSetup(kind==PUCK ? CURSOR_ACCESS : BROWSER_MANAGE));
        }
        if (kind==PUCK && Build.VERSION.SDK_INT>=33 && paired && !WristPointerTile.isAdded(this))
            sheet.option(R.drawable.ic_nav_plus,getString(R.string.add_wrist_tile),"",this::requestPointerTile);
        if (kind==BT_PHONE) {
            sheet.option(R.drawable.ic_nav_bluetooth,"Bluetooth settings","",this::bluetoothSetup);
            if (!puck) sheet.option(R.drawable.ic_nav_puck,"Choose paired Aura","",()->startActivityForResult(
                    new Intent(this,PhonePadActivity.class).setAction(PhonePadActivity.SETUP).putExtra("choose_receiver",true),BT));
        }
        if (kind==NETWORK) sheet.option(R.drawable.ic_nav_wifi,puck ? "Pair network device" : "Connection details","",this::openNetwork);
        if (kind==BROWSER) {
            if (puck) sheet.option(R.drawable.ic_nav_display,"Browser HTTPS","",()->BrowserHttps.settings(this));
            else sheet.option(R.drawable.ic_nav_display,"Choose address","",()->chooseBrowser(false));
        }
        sheet.option(R.drawable.ic_remove_connection,"Remove connection","",()->confirmRemove(kind));
        sheet.show();
    }

    private Status localStatus(Status idle) {
        switch (PointerService.session.phase) {
            case CONNECTING: return Status.STARTING;
            case RUNNING: return Status.ACTIVE;
            case PAUSED: return Status.PAUSED;
            case HANDS: return Status.HANDS;
            default: return idle;
        }
    }

    private Status browserStatus(boolean hosting, boolean paired) {
        if (!puck) {
            BrowserLinks.Link destination = browserLinks.selected();
            if (destination == null) return Status.SETUP;
            if (destination.stopped) return Status.OFFLINE;
            return browserLinks.nearby().contains(destination) ? Status.READY : Status.SAVED;
        }
        if (!hosting) return !paired ? Status.SETUP : PairActivity.wirelessOff(this) ? Status.WIRELESS_OFF : PointerService.browserNeedsConnection ? Status.CHECK : Status.PAIRED;
        return PointerService.browserStatus();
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
        boolean browser = hasConnection(BROWSER);
        if (puck && resumed) BrowserAnnouncement.refresh(this);
        if (source == null || !hasConnection(source)) {
            source = builtIn ? PUCK : bluetooth ? BT_PHONE : network ? NETWORK : browser ? BROWSER : null;
            if (source != null) getSharedPreferences("pointer_ui",0).edit().putString("source",source.name()).apply();
        }
        boolean wirelessOff=puck && paired && PairActivity.wirelessOff(this);
        Status puckIdle = !paired ? Status.SETUP : wirelessOff ? Status.WIRELESS_OFF
                : PointerService.puckNeedsConnection ? Status.CHECK : Status.PAIRED;
        Status btStatus = bluetoothStatus();
        Status networkStatus = puck ? (peer ? ControllerProvider.mouseStatus() : online ? Status.CONNECTED : Status.OFFLINE) : localStatus(Status.PAIRED);
        selector.row(PUCK,connectionName(PUCK),local ? localStatus(puckIdle) : puckIdle,builtIn);
        selector.row(BT_PHONE,connectionName(BT_PHONE),btStatus,bluetooth);
        selector.row(NETWORK,connectionName(NETWORK),networkStatus,network);
        selector.row(BROWSER,connectionName(BROWSER),browserStatus(web,paired),browser);
        selector.viewDetails(source);
        boolean fresh=source == null;
        boolean offerBluetooth = puck && bluetoothInput.adapter != null && !bluetoothInput.permitted && !ControllerConnections.removed(this,BT_PHONE);
        if (puck) bluetoothAccess.setVisibility(offerBluetooth ? View.VISIBLE : View.GONE);
        list.setVisibility(wide && !fresh || offerBluetooth ? View.VISIBLE : View.GONE);
        list.getChildAt(0).setVisibility(wide ? View.VISIBLE : View.GONE);
        selector.setVisibility(wide ? View.VISIBLE : View.GONE);
        connectionLabel.setVisibility(!wide && !fresh ? View.VISIBLE : View.GONE);
        boolean choose=!wide && !fresh;
        chooseIcon.setVisibility(choose ? View.VISIBLE : View.GONE);
        heroHeading.setClickable(choose); heroHeading.setFocusable(choose);
        if (choose) ControllerUi.interactive(heroHeading); else heroHeading.setBackground(null);
        heroIcon.setVisibility(!wide && !fresh ? View.VISIBLE : View.GONE);
        if (source!=null) heroIcon.setImageDrawable(ControllerUi.icon(this,ControllerUi.symbol(source),22,getColor(R.color.mint)));
        columns.setVisibility(connections ? View.GONE : View.VISIBLE);
        management.setVisibility(connections ? View.VISIBLE : View.GONE);
        nav.select(connections);
        if (connections) manage(network,bluetooth,puck && paired,online);
        boolean mySession = puck ? source==PUCK && local || source==BROWSER && web || source==NETWORK && peer
                || source==BT_PHONE && AuraPhoneControls.tracking() : source==NETWORK && active;
        boolean other = !mySession && (active || peer || AuraPhoneControls.tracking());
        String title=source==PUCK ? "Aura puck" : source==NETWORK ? (puck ? "Network device" : "Aura puck · Wi-Fi")
                : source==BROWSER ? "Browser trackpad" : puck ? "Bluetooth phone" : "Aura puck · Bluetooth";
        session.setText(fresh ? "No saved connections" : title);
        boolean needsLocal=puck && (source==PUCK || source==BROWSER) && !paired;
        boolean needsWireless = wirelessOff && (source == BROWSER || source == PUCK) && !mySession;
        boolean checkPuck = source==PUCK && !mySession && paired && PointerService.puckNeedsConnection;
        boolean browserClient = !puck && source == BROWSER;
        BrowserLinks.Link destination = browserClient ? browserLinks.selected() : null;
        String info=(source==PUCK || source==NETWORK && !puck) ? "Paired" : "Ready to start";
        if (fresh) info="Add a connection to start tracking.";
        else if (browserClient) info = destination == null ? "Choose the Aura you want to open."
                : destination.stopped ? "Start Browser trackpad on the Aura.\n" + destination.url : destination.url;
        else if (web && source==BROWSER) info=PointerService.browserDetails();
        else if (source==BT_PHONE && !puck) info=btStatus.label;
        else if (source==BT_PHONE && puck) {
            switch (btStatus) {
                case ACTIVE: info="Phone pointer active"; break;
                case HANDS: info="Using hands"; break;
                case PAUSED: info="Wrist tracking paused"; break;
                case CONNECTED: info="Bluetooth input connected"; break;
                case UNKNOWN: info="Allow Nearby devices to see the phone’s status."; break;
                default: info="Start the Bluetooth pointer on your phone.";
            }
        }
        else if (mySession) info=source==NETWORK && puck ? networkStatus.label : PointerService.session.message;
        else if (source == BROWSER && needsLocal) info="Allow Aura Pointer to move the cursor on this puck. Then you’ll get a web address and browser code.";
        else if (needsWireless) info="Turn Wireless debugging back on to use your saved cursor access.";
        else if (checkPuck) info="Connection failed. Check Wireless debugging and retry.";
        else if (needsLocal) info="Enable cursor control to aim with this puck.";
        else if (source==NETWORK && puck && !online) info="Offline. Open Aura Pointer on the network device.";
        else if (source==BROWSER) info=PointerService.browserError.isEmpty()
                ? "Use a phone, tablet, or laptop on the same trusted Wi-Fi." : PointerService.browserError;
        else if (!active && !PointerService.session.message.isEmpty() && (source==NETWORK || source==PUCK)) info=PointerService.session.message;
        detail.setText(info);
        detail.setTextIsSelectable(source==BROWSER && (web || browserClient));
        detail.setTextColor(getColor(needsWireless || checkPuck || (!mySession && !fresh) ? R.color.muted : R.color.mint));
        heroHeading.setContentDescription(choose ? "Choose pointer, " + title + ", " + info : null);
        wirelessLink.setVisibility(checkPuck && !needsWireless ? View.VISIBLE : View.GONE);
        String action;
        if (browserClient) action = destination == null ? "Choose Aura" : "Open browser trackpad";
        else if (source == BROWSER) {
            if (web) action = "Stop trackpad";
            else if (needsLocal) action = "Enable cursor control";
            else if (needsWireless) action = "Turn on Wireless debugging";
            else if (PointerService.browserNeedsConnection) action = "Check connection";
            else action = other ? "Switch to browser trackpad" : "Start trackpad";
        } else if (mySession) action = "Stop pointer";
        else if (needsLocal) action = "Set up built-in wrist pointer";
        else if (needsWireless) action = "Open Wireless debugging";
        else if (checkPuck) action = "Retry connection";
        else if (source == BT_PHONE && !bluetooth) action = "Set up Bluetooth";
        else action = other ? "Switch to " + title : "Start pointer";
        run.setText(fresh ? "Add connection" : action);
        if (action.equals("Start pointer") || action.equals("Start trackpad"))
            ControllerUi.buttonIcon(run,R.drawable.ic_nav_play,15,getColor(R.color.deep));
        else run.setCompoundDrawablesRelative(null,null,null,null);
        alignStartAction();
        run.setVisibility(source==BT_PHONE && puck && !mySession ? View.GONE : View.VISIBLE);
        run.setEnabled(!(source==NETWORK && puck && !online) && afterStop==null && !(browserClient && destination != null && destination.stopped));

        boolean hasTuning=!fresh && !browserClient && (source==PUCK || source==NETWORK || !puck);
        adjustments.setVisibility(hasTuning ? View.VISIBLE : View.GONE);
        if (hasTuning) adjustments.networkSelection(source==NETWORK);
        extras.setVisibility(hasTuning && (!puck || source==PUCK) ? View.VISIBLE : View.GONE);
        resume.setVisibility(mySession && ((puck && source==PUCK) || (!puck && source==NETWORK)) && PointerService.session.canResume() ? View.VISIBLE : View.GONE);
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
        if (source == null || !hasConnection(source)) { addConnection(); return; }
        if (!puck && source == BROWSER) {
            BrowserLinks.Link link = browserLinks.selected();
            if (link == null) chooseBrowser(true); else useBrowser(link, true);
            return;
        }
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
        if (source==PUCK && !(active && !PointerService.browserMode)
                && RemoteTarget.ready(this) && PairActivity.wirelessOff(this)) {
            PairActivity.openWirelessDebugging(this,detail);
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
        screenStarted=true;
        if (puck) BrowserAnnouncement.screen(this, true);
        else { browserLinks = new BrowserLinks(this, this::showSession); browserLinks.start(); }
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
        refreshBluetoothInputs();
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
        screenStarted=false;
        if (puck) BluetoothTracking.observe(this, false);
        if (puck) BrowserAnnouncement.screen(this, false); else browserLinks.close();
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

    private void inputsChanged() { refreshBluetoothInputs(); showSession(); }
    @Override public void onInputDeviceAdded(int id) { inputsChanged(); }
    @Override public void onInputDeviceRemoved(int id) { inputsChanged(); }
    @Override public void onInputDeviceChanged(int id) { inputsChanged(); }
}
