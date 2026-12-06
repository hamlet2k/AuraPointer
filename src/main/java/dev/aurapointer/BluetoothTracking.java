package dev.aurapointer;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Session status and stop commands between a phone and its current bonded HID receiver. */
final class BluetoothTracking {
    private static final UUID SERVICE = UUID.fromString("adc56e21-4d2d-4662-b7e3-20a7fcfac801");
    private static final int HELLO = 0x41505301;
    static final int ACTIVE = 1, PAUSED = 2, HANDS = 3;
    private static final int SESSION_AGE = 4, QUERY_SESSION = 81, STOP_SESSION = 83;
    private static final int HEARTBEAT = 3000;
    private static final int RECONNECT_GRACE = 15000;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Set<Object> viewers = new HashSet<>();
    private static Monitor monitor;
    private static final Runnable retire = () -> {
        if (viewers.isEmpty() && monitor != null) { monitor.close(); monitor = null; }
    };

    // Both Android surfaces share one RFCOMM listener, including when Quick Settings covers the app.
    static void observe(Context owner, boolean visible) {
        main.removeCallbacks(retire);
        if (visible) viewers.add(owner); else viewers.remove(owner);
        if (viewers.isEmpty()) { main.postDelayed(retire, RECONNECT_GRACE); return; }
        Context app = owner.getApplicationContext();
        boolean allowed = Build.VERSION.SDK_INT < 31 || app.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED;
        if (!allowed) {
            if (monitor != null) { monitor.close(); monitor = null; }
            return;
        }
        if (monitor == null) {
            BluetoothManager manager = app.getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
            if (adapter != null) monitor = new Monitor(adapter,
                    () -> app.sendBroadcast(new Intent(PointerService.CHANGED).setPackage(app.getPackageName())));
        }
    }
    static int state() { return monitor == null ? 0 : monitor.state(); }
    static int sessions() { return monitor == null ? 0 : monitor.sessions(); }
    static void stopSessions() { if (monitor != null) monitor.stopSessions(); }
    static boolean olderPhoneStillRunning() { return monitor != null && monitor.olderPhoneStillRunning(); }

    static final class Reporter implements AutoCloseable {
        private final BluetoothDevice receiver;
        private final Runnable stop;
        private final long started = SystemClock.elapsedRealtime();
        private volatile boolean closed;
        private BluetoothSocket socket;
        private int state;
        private Thread thread;

        Reporter(BluetoothDevice receiver, Runnable stop) { this.receiver = receiver; this.stop = stop; }
        synchronized void start(int initial) {
            state = initial;
            thread = new Thread(this::report, "Report Bluetooth pointer state");
            thread.start();
        }
        synchronized void update(int value) {
            if (state != value) { state = value; notifyAll(); }
        }
        private void report() {
            while (!closed) {
                try (BluetoothSocket next = receiver.createRfcommSocketToServiceRecord(SERVICE)) {
                    synchronized (this) { if (closed) return; socket = next; }
                    next.connect();
                    DataOutputStream out = new DataOutputStream(next.getOutputStream());
                    out.writeInt(HELLO);
                    new Thread(() -> receive(next, out), "Bluetooth pointer commands").start();
                    while (!closed) {
                        int value;
                        synchronized (this) { value = state; }
                        synchronized (out) { out.writeByte(value); out.flush(); }
                        synchronized (this) { if (!closed && state == value) wait(HEARTBEAT); }
                    }
                } catch (IOException | SecurityException unavailable) {
                    // HID keeps working when the receiver is closed or uses an older build.
                } catch (InterruptedException stopped) { return; }
                finally { synchronized (this) { socket = null; } }
                if (!closed) try { Thread.sleep(5000); } catch (InterruptedException stopped) { return; }
            }
        }
        private void receive(BluetoothSocket peer, DataOutputStream out) {
            try {
                DataInputStream input = new DataInputStream(peer.getInputStream());
                while (!closed) {
                    int command = input.readUnsignedByte();
                    if (command == QUERY_SESSION) {
                        synchronized (out) {
                            out.writeByte(SESSION_AGE);
                            out.writeLong(SystemClock.elapsedRealtime() - started);
                            out.flush();
                        }
                    } else if (command == STOP_SESSION) {
                        // Keep reporting until the trackpad actually closes and releases HID.
                        main.post(() -> { if (!closed) stop.run(); });
                    } else return;
                }
            } catch (IOException disconnected) { /* The HID session can outlive the status listener. */ }
            finally { quietClose(peer); }
        }
        @Override public synchronized void close() {
            closed = true;
            if (thread != null) thread.interrupt();
            quietClose(socket);
        }
    }

    static final class Monitor implements AutoCloseable {
        private final Map<BluetoothSocket, Integer> peers = new HashMap<>();
        private final Set<BluetoothSocket> supportsStop = new HashSet<>();
        private long stoppedAt = -1;
        private final Runnable changed;
        private BluetoothServerSocket listener;
        private volatile boolean closed;
        private final Thread thread;

        Monitor(BluetoothAdapter adapter, Runnable changed) {
            this.changed = changed;
            thread = new Thread(() -> listen(adapter), "Receive Bluetooth pointer state");
            thread.start();
        }
        synchronized int state() {
            // Several bonded controllers may be present. Any active sender wins.
            int result = 0;
            for (int state : peers.values())
                if (state != 0 && (result == 0 || state < result)) result = state;
            return result;
        }
        synchronized int sessions() {
            Set<BluetoothDevice> devices = new HashSet<>();
            for (Map.Entry<BluetoothSocket, Integer> entry : peers.entrySet())
                if (entry.getValue() != 0) devices.add(entry.getKey().getRemoteDevice());
            return devices.size();
        }
        synchronized void stopSessions() {
            stoppedAt = SystemClock.elapsedRealtime();
            main.removeCallbacks(changed);
            main.postDelayed(changed, HEARTBEAT);
            main.postDelayed(changed, RECONNECT_GRACE);
            BluetoothSocket[] active = supportsStop.toArray(new BluetoothSocket[0]);
            new Thread(() -> {
                for (BluetoothSocket peer : active) send(peer, STOP_SESSION);
            }, "Stop Bluetooth pointers").start();
        }
        synchronized boolean olderPhoneStillRunning() {
            long sinceStop = SystemClock.elapsedRealtime() - stoppedAt;
            if (stoppedAt < 0 || sinceStop < HEARTBEAT || sinceStop >= RECONNECT_GRACE) return false;
            for (Map.Entry<BluetoothSocket, Integer> peer : peers.entrySet())
                if (peer.getValue() != 0 && !supportsStop.contains(peer.getKey())) return true;
            return false;
        }
        private static void send(BluetoothSocket peer, int command) {
            try { peer.getOutputStream().write(command); }
            catch (IOException lost) { quietClose(peer); }
        }
        private void listen(BluetoothAdapter adapter) {
            while (!closed) {
                try (BluetoothServerSocket server = adapter.listenUsingRfcommWithServiceRecord("Aura Pointer status", SERVICE)) {
                    synchronized (this) { if (closed) return; listener = server; }
                    while (!closed) accept(server.accept());
                } catch (IOException | SecurityException unavailable) {
                    if (!closed) try { Thread.sleep(4000); } catch (InterruptedException stopped) { return; }
                }
            }
        }
        private void accept(BluetoothSocket socket) {
            boolean bonded;
            try { bonded = socket.getRemoteDevice().getBondState() == BluetoothDevice.BOND_BONDED; }
            catch (SecurityException revoked) { quietClose(socket); return; }
            synchronized (this) {
                if (closed || peers.size() >= 6 || !bonded) {
                    quietClose(socket);
                    return;
                }
                peers.put(socket, 0);
            }
            new Thread(() -> read(socket), "Bluetooth pointer status").start();
        }
        private void read(BluetoothSocket socket) {
            Runnable expire = () -> quietClose(socket);
            try (BluetoothSocket peer = socket) {
                main.postDelayed(expire, HEARTBEAT * 4);
                DataInputStream in = new DataInputStream(peer.getInputStream());
                if (in.readInt() != HELLO) return;
                send(socket, QUERY_SESSION);
                while (!closed) {
                    int value = in.readUnsignedByte();
                    if (value == SESSION_AGE) {
                        long age = in.readLong(), now = SystemClock.elapsedRealtime();
                        boolean stop;
                        synchronized (this) {
                            if (closed || age < 0 || !supportsStop.add(socket)) return;
                            // A phone can reconnect after the tile opens. Only stop a session already
                            // running at the tap; a user starting again creates a new Reporter.
                            stop = stoppedAt >= 0 && now - stoppedAt < RECONNECT_GRACE && age >= now - stoppedAt;
                        }
                        if (stop) send(socket, STOP_SESSION);
                        continue;
                    }
                    if (value < ACTIVE || value > HANDS) return;
                    synchronized (this) {
                        if (closed) return;
                        if (peers.put(socket, value) != value) main.post(changed);
                    }
                    main.removeCallbacks(expire);
                    main.postDelayed(expire, HEARTBEAT * 4);
                }
            } catch (IOException disconnected) { /* EOF also ends the reported session. */ }
            finally {
                main.removeCallbacks(expire);
                synchronized (this) {
                    Integer last = peers.remove(socket);
                    supportsStop.remove(socket);
                    if (!closed && last != null && last != 0) main.post(changed);
                }
            }
        }
        @Override public synchronized void close() {
            closed = true;
            main.removeCallbacks(changed);
            thread.interrupt();
            quietClose(listener);
            for (BluetoothSocket peer : peers.keySet()) quietClose(peer);
            peers.clear();
        }
    }

    private static void quietClose(Closeable socket) {
        if (socket != null) try { socket.close(); } catch (IOException ignored) {}
    }
}
