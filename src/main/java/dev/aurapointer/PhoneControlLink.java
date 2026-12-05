package dev.aurapointer;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.os.Handler;
import android.os.Looper;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Companion to HID. One encrypted connection and one outstanding edit per trackpad session. */
final class PhoneControlLink implements Closeable {
    static final UUID SERVICE = UUID.fromString("929db7d6-37b2-43f8-8bd2-cb66b79ef123");
    static final int HELLO = 0x41505201, EDIT = 1, RECENTS = 2, QUICK = 3, TIDY = 4, STOP = 5,
            ACCEPT = 6, REJECT = 7, CONTROL_ONLY = 8, SESSION = 9;
    private final BluetoothDevice receiver;
    private final Runnable stopped;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final boolean controlOnly;
    private volatile BluetoothSocket socket;
    private volatile DataOutputStream output;
    private volatile boolean closed, accepted;
    private volatile CountDownLatch response;
    private final Object requests = new Object();

    PhoneControlLink(BluetoothDevice receiver, boolean controlOnly, Runnable stopped) {
        this.receiver = receiver;
        this.controlOnly = controlOnly;
        this.stopped = stopped;
    }

    void start() { new Thread(this::connect, "Aura Bluetooth controls").start(); }

    private void connect() {
        while (!closed) {
            try (BluetoothSocket next = receiver.createRfcommSocketToServiceRecord(SERVICE)) {
                synchronized (this) {
                    if (closed) return;
                    socket = next;
                }
                next.connect();
                DataInputStream in = new DataInputStream(next.getInputStream());
                DataOutputStream out = new DataOutputStream(next.getOutputStream());
                out.writeInt(HELLO);
                out.writeByte(controlOnly ? CONTROL_ONLY : SESSION);
                out.flush();
                if (in.readInt() != HELLO) throw new IOException("Receiver unavailable");
                if (controlOnly) { main.post(stopped); return; }
                output = out;
                while (!closed) {
                    int code = in.readUnsignedByte();
                    if (code == STOP) {
                        main.post(() -> { if (!closed) stopped.run(); });
                        return;
                    }
                    if (code != ACCEPT && code != REJECT) throw new IOException("Unexpected reply");
                    accepted = code == ACCEPT;
                    CountDownLatch waiting = response;
                    if (waiting != null) waiting.countDown();
                }
            } catch (IOException | SecurityException unavailable) {
                if (closed || controlOnly) return;
            } finally {
                output = null;
                CountDownLatch waiting = response;
                if (waiting != null) waiting.countDown();
            }
            try { Thread.sleep(2500); } catch (InterruptedException stop) { return; }
        }
    }

    boolean ready() { return !closed && output != null; }

    boolean request(int action, int remove, String text, boolean enter) throws IOException {
        synchronized (requests) {
            DataOutputStream out = output;
            if (out == null || closed) throw new IOException("Phone controls disconnected");
            accepted = false;
            CountDownLatch waiting = new CountDownLatch(1);
            response = waiting;
            try {
                out.writeByte(action);
                if (action == EDIT) {
                    if (text.length() > PhoneKeyboard.LIMIT || remove < 0 || remove > PhoneKeyboard.LIMIT)
                        throw new IOException("Edit too long");
                    out.writeShort(remove);
                    out.writeUTF(text);
                    out.writeBoolean(enter);
                }
                out.flush();
                if (!waiting.await(action == TIDY ? 8 : 4, TimeUnit.SECONDS)) {
                    close();
                    throw new IOException("Receiver did not acknowledge");
                }
                return accepted;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException(interrupted);
            } finally { response = null; }
        }
    }

    @Override public synchronized void close() {
        closed = true;
        try { if (socket != null) socket.close(); } catch (IOException ignored) { }
        CountDownLatch waiting = response;
        if (waiting != null) waiting.countDown();
    }
}
