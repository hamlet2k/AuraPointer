package dev.aurapointer;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import android.os.Handler;
import android.os.Looper;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Read-only status from a phone's live HID session to its bonded receiver. */
final class BluetoothTracking {
    private static final UUID SERVICE = UUID.fromString("adc56e21-4d2d-4662-b7e3-20a7fcfac801");
    private static final int HELLO = 0x41505301;
    static final int ACTIVE = 1, PAUSED = 2, HANDS = 3;
    private static final int HEARTBEAT = 3000;

    static final class Reporter implements AutoCloseable {
        private final BluetoothDevice receiver;
        private volatile boolean closed;
        private BluetoothSocket socket;
        private int state;
        private Thread thread;

        Reporter(BluetoothDevice receiver) { this.receiver = receiver; }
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
                    while (!closed) {
                        int value;
                        synchronized (this) { value = state; }
                        out.writeByte(value);
                        out.flush();
                        synchronized (this) { if (!closed && state == value) wait(HEARTBEAT); }
                    }
                } catch (IOException | SecurityException unavailable) {
                    // HID keeps working when the receiver is closed or uses an older build.
                } catch (InterruptedException stopped) { return; }
                finally { synchronized (this) { socket = null; } }
                if (!closed) try { Thread.sleep(5000); } catch (InterruptedException stopped) { return; }
            }
        }
        @Override public synchronized void close() {
            closed = true;
            if (thread != null) thread.interrupt();
            quietClose(socket);
        }
    }

    static final class Monitor implements AutoCloseable {
        private final Handler main = new Handler(Looper.getMainLooper());
        private final Map<BluetoothSocket, Integer> peers = new HashMap<>();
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
                while (!closed) {
                    int value = in.readUnsignedByte();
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
                    if (!closed && last != null && last != 0) main.post(changed);
                }
            }
        }
        @Override public synchronized void close() {
            closed = true;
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
