package dev.aurapointer;

import android.Manifest;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.Context;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.os.SystemClock;
import android.widget.Toast;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Locale;
import java.util.List;
import java.util.Set;

/** A foreground phone trackpad acting as a Bluetooth Classic HID peripheral. */
final class BluetoothController {
    private static BluetoothController local;
    static int localTrackingState() { return local == null ? 0 : local.trackingState(); }
    enum State { PERMISSION, RADIO_OFF, STARTING, READY, CONNECTING, ACTIVE, ERROR, UNSUPPORTED }
    private enum Setup { PAIR, WAIT, CHOOSE, RETRY }
    private Setup setup = Setup.PAIR;
    private final List<BluetoothDevice> matches = new ArrayList<>();
    static final int PERMISSIONS = 71, ENABLE = 72, DISCOVER = 73;
    private final PhonePadActivity page;
    private final BluetoothAdapter adapter;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SensorManager sensors;
    private final SharedPreferences preferences;
    private final Set<String> bondedBeforePairing = new HashSet<>();
    private long pairingUntil;
    private boolean watchingBonds;
    private final BroadcastReceiver bonds = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!registered || state != State.READY) return;
            if (BluetoothDevice.ACTION_UUID.equals(intent.getAction())) {
                if (setup == Setup.PAIR || setup == Setup.CHOOSE) autoConnect();
                return;
            }
            int bond = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR);
            if (bond == BluetoothDevice.BOND_BONDED || (bond == BluetoothDevice.BOND_NONE
                    && intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, BluetoothDevice.ERROR) == BluetoothDevice.BOND_BONDED))
                autoConnect();
        }
    };
    private final Runnable timeout = this::timedOut;
    private final Runnable pairingExpired = this::autoConnect;
    private BluetoothHidDevice hid;
    private BluetoothDevice chosen;
    private String expectedAddress;
    private String resumeAddress;
    private boolean resumeHands, resumePaused;
    private volatile Link link;
    private int generation;
    private boolean visible, opening, registrationRequested, registered;
    private WristMotion motion;
    private PhoneMouse mouse;
    private float initialPinch;
    private boolean zoomKeys;
    boolean hands, paused;
    State state = State.STARTING;
    String message = "";

    BluetoothController(PhonePadActivity page, Bundle state) {
        this.page = page;
        preferences = page.getSharedPreferences("bluetooth_pointer", Context.MODE_PRIVATE);
        // Existing bonds may retain the mouse-only descriptor. Give them working
        // keyboard zoom on upgrade without requiring the user to forget the phone.
        if (!preferences.contains("zoom_keys")) {
            boolean alreadyPaired = !preferences.getString("receiver", "").isEmpty();
            preferences.edit().putBoolean("zoom_keys", alreadyPaired).apply();
        }
        zoomKeys = preferences.getBoolean("zoom_keys", false);
        if (state != null) {
            resumeAddress = state.getString("bluetooth_host");
            resumeHands = state.getBoolean("bluetooth_hands");
            resumePaused = state.getBoolean("bluetooth_paused");
            pairingUntil = state.getLong("bluetooth_pairing_until");
            ArrayList<String> previous = state.getStringArrayList("bluetooth_bonds_before");
            if (previous != null) bondedBeforePairing.addAll(previous);
        }
        BluetoothManager manager = page.getSystemService(BluetoothManager.class);
        adapter = manager == null ? null : manager.getAdapter();
        sensors = page.getSystemService(SensorManager.class);
    }

    private boolean permitted() {
        return Build.VERSION.SDK_INT < 31 ||
                (page.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
                && page.checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED);
    }

    void start() {
        visible = true;
        if (adapter == null) { show(State.UNSUPPORTED, "This phone has no Bluetooth adapter."); return; }
        if (!permitted()) { show(State.PERMISSION, "Allow Nearby devices to pair this phone with your Aura."); return; }
        if (!adapter.isEnabled()) { show(State.RADIO_OFF, "Turn on Bluetooth on this phone."); return; }
        if (opening || hid != null) return;
        if (!watchingBonds) {
            IntentFilter filter = new IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
            filter.addAction(BluetoothDevice.ACTION_UUID);
            if (Build.VERSION.SDK_INT >= 33) page.registerReceiver(bonds, filter, Context.RECEIVER_EXPORTED);
            else page.registerReceiver(bonds, filter);
            watchingBonds = true;
        }
        opening = true;
        int attempt = ++generation;
        show(State.STARTING, "Preparing Bluetooth mouse and keyboard…");
        main.removeCallbacks(timeout);
        main.postDelayed(timeout, 12000);
        boolean requested = adapter.getProfileProxy(page, new BluetoothProfile.ServiceListener() {
            @Override public void onServiceConnected(int profile, BluetoothProfile proxy) {
                if (generation != attempt || !visible) { adapter.closeProfileProxy(profile, proxy); return; }
                hid = (BluetoothHidDevice) proxy;
                BluetoothHidDeviceAppSdpSettings descriptor = new BluetoothHidDeviceAppSdpSettings(
                        "Aura Pointer", "Phone mouse and keyboard", "Aura Pointer",
                        BluetoothHidDevice.SUBCLASS1_COMBO, BluetoothReports.DESCRIPTOR);
                try {
                    registrationRequested = hid.registerApp(descriptor, null, null, page.getMainExecutor(), callbacks(attempt));
                } catch (SecurityException revoked) { accessLost(); return; }
                if (!registrationRequested) {
                    fail("The phone could not register as a Bluetooth mouse and keyboard. Close other Bluetooth controller apps and retry.");
                }
            }
            @Override public void onServiceDisconnected(int profile) {
                if (generation == attempt) fail("The Bluetooth service disconnected. Check Bluetooth and retry.");
            }
        }, BluetoothProfile.HID_DEVICE);
        if (!requested) fail("The Bluetooth mouse and keyboard profile is unavailable on this phone.");
    }

    private BluetoothHidDevice.Callback callbacks(int attempt) {
        return new BluetoothHidDevice.Callback() {
            @Override public void onAppStatusChanged(BluetoothDevice plugged, boolean ok) {
                if (attempt != generation) return;
                main.removeCallbacks(timeout);
                if (!ok) { fail("Bluetooth registration ended. Reopen the trackpad or tap Retry."); return; }
                registered = true;
                state = State.READY;
                if (page.getIntent().getBooleanExtra("choose_receiver", false)) {
                    page.getIntent().removeExtra("choose_receiver");
                    chooseHost();
                    return;
                }
                if (resumeAddress == null && plugged != null && preferences.getBoolean("used", false))
                    resumeAddress = plugged.getAddress();
                autoConnect();
            }
            @Override public void onConnectionStateChanged(BluetoothDevice device, int status) {
                if (attempt != generation || device == null) return;
                if (chosen == null && state == State.READY && status == BluetoothProfile.STATE_CONNECTED) {
                    if (device.getAddress().equals(expectedAddress)) connect(device);
                    else if (pairingOpen() || device.getAddress().equals(preferences.getString("receiver", ""))) autoConnect();
                }
                if (!device.equals(chosen)) {
                    if (chosen != null && status == BluetoothProfile.STATE_CONNECTED) {
                        try { hid.disconnect(device); }
                        catch (SecurityException revoked) { accessLost(); }
                    }
                    return;
                }
                if (status == BluetoothProfile.STATE_CONNECTED && link == null) connected(device);
                if (status == BluetoothProfile.STATE_DISCONNECTED) {
                    stopInput();
                    retry("Disconnected. Wake your Aura and tap Reconnect.");
                }
            }
            @Override public void onGetReport(BluetoothDevice device, byte type, byte id, int size) {
                if (attempt != generation || hid == null) return;
                Link active = link;
                byte[] current = type == BluetoothHidDevice.REPORT_TYPE_FEATURE && id == BluetoothReports.CONTACT_MAX
                        ? new byte[]{2} : active != null && active.host.equals(device) ? active.report(type, id)
                        : BluetoothReports.neutral(type == BluetoothHidDevice.REPORT_TYPE_INPUT,
                                type == BluetoothHidDevice.REPORT_TYPE_OUTPUT, id);
                try {
                    if (current == null) { hid.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID); return; }
                    if (size > 0 && size < current.length) current = Arrays.copyOf(current, size);
                    hid.replyReport(device, type, id, current);
                } catch (SecurityException revoked) { accessLost(); }
            }
            @Override public void onSetReport(BluetoothDevice device, byte type, byte id, byte[] data) {
                if (type == BluetoothHidDevice.REPORT_TYPE_OUTPUT) onInterruptData(device, id, data);
            }
            @Override public void onInterruptData(BluetoothDevice device, byte id, byte[] data) {
                Link active = link;
                if (attempt == generation && active != null && active.host.equals(device)
                        && id == BluetoothReports.KEYBOARD && data != null && data.length > 0) active.leds = data[0];
            }
        };
    }

    void primary() {
        switch (state) {
            case PERMISSION:
                if (Build.VERSION.SDK_INT >= 31) page.requestPermissions(new String[]{
                        Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE}, PERMISSIONS);
                break;
            case RADIO_OFF: requestSystem(BluetoothAdapter.ACTION_REQUEST_ENABLE, ENABLE); break;
            case READY:
                if (setup == Setup.PAIR) discover();
                else if (setup == Setup.CHOOSE) chooseHost(new ArrayList<>(matches));
                else if (setup == Setup.RETRY) autoConnect();
                break;
            case ERROR: start(); break;
            default: break;
        }
    }

    private boolean pairingOpen() { return SystemClock.elapsedRealtime() < pairingUntil; }

    String setupButton() {
        switch (setup) {
            case PAIR: return page.getString(R.string.bluetooth_discoverable);
            case CHOOSE: return "Choose Aura";
            case RETRY: return "Reconnect";
            default: return null;
        }
    }

    void discover() {
        if (!registered) return;
        Set<BluetoothDevice> bonded = bondedDevices();
        if (bonded == null) return;
        expectedAddress = null;
        bondedBeforePairing.clear();
        for (BluetoothDevice device : bonded) bondedBeforePairing.add(device.getAddress());
        pairingUntil = SystemClock.elapsedRealtime() + 120000;
        requestSystem(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE, DISCOVER);
    }

    private void requestSystem(String action, int request) {
        Intent intent = new Intent(action);
        if (request == DISCOVER) intent.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120);
        try { page.startActivityForResult(intent, request); }
        catch (ActivityNotFoundException | SecurityException unavailable) {
            fail("This phone could not open the Bluetooth prompt. Check Bluetooth and Nearby devices in Settings.");
        }
    }

    void permissionResult() {
        if (!visible) return;
        if (permitted()) start();
        else show(State.PERMISSION, "Nearby devices access is required. If the prompt no longer appears, allow it in Android Settings → Apps → Aura Pointer → Permissions.");
    }

    void systemResult(int request, int result) {
        if (request == DISCOVER) pairingUntil = result > 0 ? SystemClock.elapsedRealtime() + result * 1000L : 0;
        if (!visible) return;
        if (request == ENABLE && result == android.app.Activity.RESULT_OK && state == State.RADIO_OFF) start();
        if (request == DISCOVER && state == State.READY) autoConnect();
    }

    private Set<BluetoothDevice> bondedDevices() {
        try { return adapter.getBondedDevices(); }
        catch (SecurityException revoked) { accessLost(); return null; }
    }

    private void autoConnect() {
        if (ControllerConnections.removed(page, ControllerSelector.Source.BLUETOOTH)) return;
        if (!registered || state != State.READY) return;
        Set<BluetoothDevice> bonded = bondedDevices();
        if (bonded == null) return;
        main.removeCallbacks(pairingExpired);
        String preferred = expectedAddress != null ? expectedAddress :
                resumeAddress != null ? resumeAddress : preferences.getString("receiver", null);
        boolean pairing = pairingOpen();
        matches.clear();
        for (BluetoothDevice device : bonded) {
            if (!pairing && device.getAddress().equals(preferred)) {
                resumeAddress = null;
                connect(device);
                return;
            }
            if (pairing ? !bondedBeforePairing.contains(device.getAddress()) : pairedAura(device)) matches.add(device);
        }
        if (!pairing && preferred != null) {
            preferences.edit().remove("receiver").apply();
            expectedAddress = null;
            resumeAddress = null;
            resumeHands = resumePaused = false;
        }
        if (matches.size() == 1) {
            pairingUntil = 0;
            if (pairing) preferences.edit().putString("receiver", matches.get(0).getAddress()).apply();
            connect(matches.get(0));
        } else if (matches.size() > 1) {
            setup = Setup.CHOOSE;
            ready("More than one device matches. Choose the Aura you want to control.");
        } else if (pairing) {
            setup = Setup.WAIT;
            ready("On the Aura, open Settings → Connected devices → Pair new device. Select this phone and confirm the matching code.");
            main.postDelayed(pairingExpired, Math.max(1, pairingUntil - SystemClock.elapsedRealtime()));
        } else {
            setup = Setup.PAIR;
            ready("Pair this phone from the Aura’s Bluetooth settings and confirm the matching code."
                    + (bonded.isEmpty() ? "" : " Already paired a renamed Aura? Open Trackpad help."));
        }
    }

    static boolean knownAura(String name) {
        String model = name.trim().toLowerCase(Locale.ROOT);
        return model.equals("android xr puck") || model.equals("xreal aura") || model.equals("xreal aura puck");
    }

    static boolean pairedAura(BluetoothDevice device) {
        if (knownAura(name(device))) return true;
        try {
            ParcelUuid[] services = device.getUuids();
            if (services != null) for (ParcelUuid service : services)
                if (PhoneControlLink.SERVICE.equals(service.getUuid())) return true;
        } catch (SecurityException revoked) { /* The user can restore Nearby devices access in Settings. */ }
        return false;
    }

    void chooseHost() {
        if (!registered) return;
        Set<BluetoothDevice> bonded = bondedDevices();
        if (bonded == null) return;
        if (bonded.isEmpty()) { discover(); return; }
        chooseHost(new ArrayList<>(bonded));
    }

    private void chooseHost(List<BluetoothDevice> devices) {
        devices.sort(Comparator.comparing(this::label));
        String[] labels = new String[devices.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = label(devices.get(i));
        AlertDialog.Builder picker = new AlertDialog.Builder(page).setTitle("Choose your paired Aura").setItems(labels, (d, i) -> {
            if (!registered) return;
            if (devices.get(i).equals(chosen) && link != null) return;
            pairingUntil = 0;
            main.removeCallbacks(timeout);
            stopInput();
            resumeHands = resumePaused = false;
            preferences.edit().putString("receiver", devices.get(i).getAddress()).apply();
            connect(devices.get(i));
        }).setNegativeButton("Cancel", null);
        if (state == State.READY) picker.setNeutralButton("Pair new Aura", (d, i) -> discover());
        picker.show();
    }

    private void connect(BluetoothDevice device) {
        chosen = device;
        expectedAddress = device.getAddress();
        try {
            for (BluetoothDevice other : hid.getConnectedDevices()) {
                if (!other.equals(chosen)) hid.disconnect(other);
            }
            int existing = hid.getConnectionState(chosen);
            if (existing == BluetoothProfile.STATE_CONNECTED) { connected(chosen); return; }
            show(State.CONNECTING, "Connecting to " + label(chosen) + "…");
            main.postDelayed(timeout, 15000);
            if (existing != BluetoothProfile.STATE_CONNECTING && !hid.connect(chosen))
                retry("Could not connect. Wake your paired Aura and tap Reconnect.");
        } catch (SecurityException revoked) { accessLost(); }
    }

    private String label(BluetoothDevice device) {
        return name(device) + " · " + device.getAddress();
    }

    private static String name(BluetoothDevice device) {
        String name;
        try { name = device.getName(); }
        catch (SecurityException revoked) { name = null; }
        return name == null ? "Bluetooth device" : name;
    }

    private void connected(BluetoothDevice device) {
        if (ControllerConnections.removed(page, ControllerSelector.Source.BLUETOOTH)) { page.finish(); return; }
        main.removeCallbacks(timeout);
        if (link != null && link.host.equals(device)) return;
        if (link != null) stopInput();
        if (page.setupOnly()) {
            preferences.edit().putString("receiver", device.getAddress()).apply();
            page.setResult(android.app.Activity.RESULT_OK);
            page.finish();
            return;
        }
        Link active = new Link(hid, device);
        link = active;
        local = this;
        active.controls.start();
        mouse = new PhoneMouse(main, (buttons, x, y, wheel, pan) -> BluetoothReports.mouse(active::send, buttons, x, y, wheel, pan));
        motion = new WristMotion(new PointerSettings(page), mouse::aim, value -> {
            paused = value;
            publishTrackingState();
            page.refresh();
        });
        hands = resumeHands;
        mouse.setMuted(hands);
        motion.setSuspended(hands);
        if (resumePaused) motion.setPaused(true);
        active.status.start(trackingState());
        signalSessionChanged();
        resumeHands = resumePaused = false;
        Sensor orientation = sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
        if (orientation == null) orientation = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        boolean wrist = orientation != null && sensors.registerListener(motion, orientation, SensorManager.SENSOR_DELAY_GAME, main);
        pairingUntil = 0;
        preferences.edit().putString("receiver", device.getAddress()).remove("used").apply();
        show(State.ACTIVE, "Connected to " + label(device));
        if (!wrist) Toast.makeText(page, "Rotation sensor unavailable. Use the trackpad and keyboard.", Toast.LENGTH_LONG).show();
    }

    void pad(int buttons, int x, int y, int wheel, int pan) { if (mouse != null) mouse.send(buttons, x, y, wheel, pan); }
    boolean zoomKeys() { return zoomKeys; }
    void setZoomKeys(boolean enabled) {
        pinch(0);
        zoomKeys = enabled;
        preferences.edit().putBoolean("zoom_keys", enabled).apply();
    }
    void pinch(float span) {
        Link active = link;
        if (active == null || mouse == null) return;
        if (span == 0) {
            if (initialPinch == 0) return;
            if (!zoomKeys) active.pinch(0);
            initialPinch = 0;
            mouse.setMuted(hands);
        } else if (!hands) {
            if (initialPinch == 0) {
                initialPinch = span;
                mouse.setMuted(true);
            }
            float scale = span / initialPinch;
            if (!zoomKeys) active.pinch(scale);
            else if (scale >= 1.12f || scale <= 1 / 1.12f) {
                // Keep the fractional movement for the next step on older paired keyboards.
                initialPinch *= scale > 1 ? 1.12f : 1 / 1.12f;
                synchronized (active) { BluetoothReports.zoom(active::send, scale > 1); }
            }
        }
    }
    void recenter() { if (mouse != null) mouse.recenter(); }
    void useHands(boolean value) {
        if (motion == null || mouse == null) return;
        hands = value;
        mouse.setMuted(value);
        motion.setSuspended(value);
        if (!value && paused) motion.setPaused(false);
        publishTrackingState();
        page.refresh();
    }

    private int trackingState() {
        return hands ? BluetoothTracking.HANDS : paused ? BluetoothTracking.PAUSED : BluetoothTracking.ACTIVE;
    }

    private void publishTrackingState() {
        if (link != null) {
            link.status.update(trackingState());
            signalSessionChanged();
        }
    }

    private void signalSessionChanged() {
        page.sendBroadcast(new Intent(PointerService.CHANGED).setPackage(page.getPackageName()));
    }

    PhoneKeyboard.Output keyboard() { return hands ? null : link; }
    boolean nativeTyping() { return link != null && link.controls.ready(); }

    static void stopPuck(android.app.Activity page) {
        BluetoothManager manager = page.getSystemService(BluetoothManager.class);
        String address = page.getSharedPreferences("bluetooth_pointer", Context.MODE_PRIVATE).getString("receiver", "");
        if (manager == null || manager.getAdapter() == null || address.isEmpty()) return;
        try {
            boolean[] acknowledged = {false};
            PhoneControlLink request = new PhoneControlLink(manager.getAdapter().getRemoteDevice(address), true, () -> {
                acknowledged[0] = true;
                Toast.makeText(page, "Pointer stopped", Toast.LENGTH_SHORT).show();
            });
            request.start();
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                request.close();
                if (!acknowledged[0] && !page.isDestroyed()) Toast.makeText(page, "Couldn’t reach phone controls on the Aura.", Toast.LENGTH_SHORT).show();
            }, 8000);
        } catch (SecurityException revoked) {
            Toast.makeText(page, "Allow Nearby devices to contact the Aura.", Toast.LENGTH_SHORT).show();
        }
    }

    void navigate(AuraNavigation action) {
        Link active = link;
        if (active == null || hands) return;
        synchronized (active) {
            BluetoothReports.navigate(active::send, action);
        }
    }

    private void ready(String status) {
        main.removeCallbacks(timeout);
        chosen = null;
        show(State.READY, status);
    }

    private void retry(String status) {
        setup = Setup.RETRY;
        ready(status);
    }

    private void show(State next, String status) {
        state = next;
        message = status;
        page.refresh();
    }

    private void stopInput() {
        if (motion != null) sensors.unregisterListener(motion);
        if (mouse != null) mouse.setMuted(true);
        Link active = link;
        if (active != null) active.close();
        if (local == this) { local = null; signalSessionChanged(); }
        link = null;
        motion = null;
        mouse = null;
        initialPinch = 0;
        hands = paused = false;
    }

    private void release() {
        ++generation;
        main.removeCallbacks(pairingExpired);
        main.removeCallbacks(timeout);
        stopInput();
        if (hid != null) {
            try {
                if (chosen != null) hid.disconnect(chosen);
                if (registrationRequested) hid.unregisterApp();
            } catch (SecurityException revoked) { /* Android revoked Nearby devices. */ }
            adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid);
        }
        chosen = null;
        hid = null;
        opening = registrationRequested = registered = false;
    }

    void save(Bundle saved) {
        saved.putString("bluetooth_host", link == null ? resumeAddress : link.host.getAddress());
        saved.putBoolean("bluetooth_hands", link == null ? resumeHands : hands);
        saved.putBoolean("bluetooth_paused", link == null ? resumePaused : paused);
        saved.putLong("bluetooth_pairing_until", pairingUntil);
        saved.putStringArrayList("bluetooth_bonds_before", new ArrayList<>(bondedBeforePairing));
    }

    void stop() {
        visible = false;
        if (watchingBonds) {
            page.unregisterReceiver(bonds);
            watchingBonds = false;
        }
        if (link != null) {
            resumeAddress = link.host.getAddress();
            resumeHands = hands;
            resumePaused = paused;
        }
        release();
    }

    private void fail(String reason) {
        release();
        show(State.ERROR, reason);
    }

    private void timedOut() {
        if (state == State.CONNECTING && chosen != null && registered) {
            try { hid.disconnect(chosen); }
            catch (SecurityException revoked) { accessLost(); return; }
            retry("The Aura did not respond. Wake it and tap Reconnect.");
        } else fail("Bluetooth timed out. Check that Bluetooth is on, then try again.");
    }

    private void accessLost() {
        release();
        show(State.PERMISSION, "Allow Nearby devices to reconnect.");
    }

    /** Keyboard input is bound to this host and connection lifetime. */
    private final class Link implements PhoneKeyboard.Output {
        final BluetoothHidDevice profile;
        final BluetoothDevice host;
        final PhoneControlLink controls;
        final BluetoothTracking.Reporter status;
        volatile byte leds;
        private boolean closed;
        private byte buttons;
        private byte[] keys = new byte[8], nav = new byte[1], contact = new byte[7];
        private int halfSpan, pendingSpan;
        private final Runnable nextPinch = () -> {
            synchronized (this) {
                if (!closed && pendingSpan > 0 && halfSpan != pendingSpan) sendContacts(pendingSpan, true);
                pendingSpan = 0;
            }
        };
        private final Runnable confirmKeyUp = () -> {
            synchronized (this) {
                if (!closed) send(BluetoothReports.KEYBOARD, new byte[8]);
            }
        };

        Link(BluetoothHidDevice profile, BluetoothDevice host) {
            this.profile = profile;
            this.host = host;
            controls = new PhoneControlLink(host, false, () -> { if (link == this) page.finish(); });
            status = new BluetoothTracking.Reporter(host, () -> { if (link == this) page.finish(); });
        }

        synchronized boolean send(int id, byte[] data) {
            if (closed) return false;
            try {
                if (profile.sendReport(host, id, data)) {
                    if (id == BluetoothReports.MOUSE) buttons = data[0];
                    else if (id == BluetoothReports.KEYBOARD) keys = data;
                    else if (id == BluetoothReports.NAVIGATION) nav = data;
                    else if (id == BluetoothReports.TOUCHPAD) contact = data;
                    return true;
                }
            } catch (SecurityException revoked) { /* Handled as loss of this connection below. */ }
            closed = true;
            main.post(() -> { if (link == this) fail("Bluetooth input stopped. Check the Aura and reconnect."); });
            return false;
        }

        synchronized byte[] report(byte type, byte id) {
            if (type == BluetoothHidDevice.REPORT_TYPE_OUTPUT && id == BluetoothReports.KEYBOARD) return new byte[]{leds};
            if (type != BluetoothHidDevice.REPORT_TYPE_INPUT) return null;
            if (id == BluetoothReports.MOUSE) return new byte[]{buttons, 0, 0, 0, 0};
            if (id == BluetoothReports.KEYBOARD) return keys;
            if (id == BluetoothReports.TOUCHPAD) return contact;
            return id == BluetoothReports.NAVIGATION ? nav : null;
        }

        synchronized void pinch(float scale) {
            if (scale <= 0) {
                main.removeCallbacks(nextPinch);
                nextPinch.run();
                if (halfSpan != 0) sendContacts(halfSpan, false);
                return;
            }
            int next = Math.max(1, Math.min(2047, Math.round(700 * scale)));
            if (halfSpan == 0) sendContacts(next, true);
            else {
                if (pendingSpan == 0) main.postDelayed(nextPinch, 16);
                pendingSpan = next;
            }
        }

        private void sendContacts(int span, boolean down) {
            halfSpan = down ? span : 0;
            if (send(BluetoothReports.TOUCHPAD, BluetoothReports.contact(1, span, down)))
                send(BluetoothReports.TOUCHPAD, BluetoothReports.contact(2, span, down));
        }

        synchronized void close() {
            main.removeCallbacks(nextPinch);
            status.close();
            controls.close();
            closed = true;
            main.removeCallbacks(confirmKeyUp);
            // A failed send can leave the last successful key/button down at the host.
            try {
                profile.sendReport(host, BluetoothReports.KEYBOARD, new byte[8]);
                profile.sendReport(host, BluetoothReports.NAVIGATION, new byte[1]);
                profile.sendReport(host, BluetoothReports.MOUSE, new byte[5]);
                if (contact[0] != 0) {
                    for (int id = 1; id <= 2; id++)
                        profile.sendReport(host, BluetoothReports.TOUCHPAD, BluetoothReports.contact(id, halfSpan, false));
                }
            } catch (SecurityException revoked) { /* The profile will be disconnected by release(). */ }
        }

        private void stroke(byte[] data) throws IOException {
            synchronized (this) {
                if (Thread.currentThread().isInterrupted() || !send(BluetoothReports.KEYBOARD, data))
                    throw new IOException("Bluetooth keyboard disconnected");
                main.removeCallbacks(confirmKeyUp);
                // Space the down and up reports even if the editing session is interrupted.
                SystemClock.sleep(12);
                if (!send(BluetoothReports.KEYBOARD, new byte[8])) throw new IOException("Bluetooth key release failed");
                main.postDelayed(confirmKeyUp, 80);
            }
            SystemClock.sleep(12);
        }

        @Override public void type(int remove, String text, boolean clipboard, boolean enter) throws IOException {
            if (controls.ready()) {
                if (!controls.request(PhoneControlLink.EDIT, remove, text, enter)) throw new IOException("No focused editor");
                return;
            }
            if (clipboard || !BluetoothKeyboardLayout.supports(text)) throw new IOException("Unsupported Bluetooth text");
            for (int i = 0; i < remove; i++) stroke(BluetoothReports.key(42, false));
            for (int i = 0; i < text.length(); i++) {
                for (int key : BluetoothKeyboardLayout.strokes(text.charAt(i), (leds & 2) != 0)) {
                    stroke(new byte[]{(byte)(key >> 8), 0, (byte)key, 0, 0, 0, 0, 0});
                }
            }
            if (enter) stroke(BluetoothReports.key(40, false));
        }
    }
}
