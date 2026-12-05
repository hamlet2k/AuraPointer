package dev.aurapointer;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.InputMethod;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.util.SparseArray;
import java.util.List;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;
import android.view.inputmethod.EditorInfo;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** User-enabled receiver for a single approved bonded phone. Only XR System UI is inspected for the user-invoked Tidy up button. */
public final class AuraPhoneControls extends AccessibilityService {
    static final String ADDRESS = "approved_phone";
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("phone_controls", MODE_PRIVATE); }
    private static volatile AuraPhoneControls instance;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile int generation;
    private BluetoothServerSocket listener;
    private BluetoothSocket current;
    private volatile DataOutputStream session;

    static boolean enabled() { return instance != null; }
    static boolean tracking() { return instance != null && instance.session != null; }
    static void refreshListener() { if (instance != null) instance.restart(); }
    static void stopTracking() {
        AuraPhoneControls service = instance;
        if (service == null) return;
        DataOutputStream active = service.session;
        if (active == null) return;
        new Thread(() -> {
            try { synchronized (active) { active.writeByte(PhoneControlLink.STOP); active.flush(); } }
            catch (IOException ignored) { }
        }, "Stop phone pointer").start();
    }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        restart();
    }

    private void changed() { sendBroadcast(new Intent(PointerService.CHANGED).setPackage(getPackageName())); }

    private synchronized void restart() {
        int token = ++generation;
        closeSockets();
        changed();
        String approved = prefs(this).getString(ADDRESS, "");
        if (approved.isEmpty() || instance != this) return;
        new Thread(() -> serve(token, approved), "Approved phone receiver").start();
    }

    private synchronized void closeSockets() {
        session = null;
        try { if (listener != null) listener.close(); } catch (IOException ignored) { }
        try { if (current != null) current.close(); } catch (IOException ignored) { }
        listener = null;
        current = null;
    }

    private void serve(int token, String approved) {
        BluetoothManager manager = getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null) return;
        while (token == generation) {
            try (BluetoothServerSocket server = adapter.listenUsingRfcommWithServiceRecord("Aura Pointer controls", PhoneControlLink.SERVICE)) {
                synchronized (this) {
                    if (token != generation) return;
                    listener = server;
                }
                while (token == generation) {
                    try (BluetoothSocket socket = server.accept()) {
                        if (!approved.equals(socket.getRemoteDevice().getAddress())
                                || socket.getRemoteDevice().getBondState() != android.bluetooth.BluetoothDevice.BOND_BONDED) continue;
                        synchronized (this) {
                            if (token != generation) return;
                            current = socket;
                        }
                        try { handle(socket, token); } catch (Exception disconnected) { /* Next connection starts fresh. */ }
                        finally {
                            synchronized (this) { if (current == socket) { session = null; current = null; } }
                            changed();
                        }
                    }
                }
            } catch (IOException | SecurityException unavailable) {
                if (token != generation) return;
                try { Thread.sleep(3000); } catch (InterruptedException stop) { return; }
            }
        }
    }

    private void handle(BluetoothSocket socket, int token) throws Exception {
        DataInputStream in = new DataInputStream(socket.getInputStream());
        DataOutputStream out = new DataOutputStream(socket.getOutputStream());
        if (in.readInt() != PhoneControlLink.HELLO) return;
        int mode = in.readUnsignedByte();
        if (mode != PhoneControlLink.SESSION && mode != PhoneControlLink.CONTROL_ONLY) return;
        if (!onMain(socket, token, () -> {
            if (PointerService.session.started()) stopService(new Intent(this, PointerService.class));
            if (mode == PhoneControlLink.SESSION) {
                session = out;
                prefs(this).edit().putBoolean("phone_selected", true).apply();
            }
            changed();
            return true;
        })) return;
        out.writeInt(PhoneControlLink.HELLO);
        out.flush();
        if (mode == PhoneControlLink.CONTROL_ONLY) return;
        while (token == generation) {
            int command = in.readUnsignedByte();
            boolean ok;
            if (command == PhoneControlLink.EDIT) {
                int remove = in.readUnsignedShort();
                String text = in.readUTF();
                boolean enter = in.readBoolean();
                if (remove > PhoneKeyboard.LIMIT || text.length() > PhoneKeyboard.LIMIT) return;
                ok = onMain(socket, token, () -> edit(remove, text, enter));
            } else if (command == PhoneControlLink.TIDY) {
                ok = onMain(socket, token, this::pressTidy);
                if (!ok && onMain(socket, token, () -> performGlobalAction(GLOBAL_ACTION_HOME))) {
                    for (int attempt = 0; attempt < 10 && !ok; attempt++) {
                        Thread.sleep(150);
                        ok = onMain(socket, token, this::pressTidy);
                    }
                }
            } else {
                if (command != PhoneControlLink.RECENTS && command != PhoneControlLink.QUICK) return;
                ok = onMain(socket, token, () -> navigate(command));
            }
            synchronized (out) { out.writeByte(ok ? PhoneControlLink.ACCEPT : PhoneControlLink.REJECT); out.flush(); }
        }
    }

    private boolean onMain(BluetoothSocket socket, int token, java.util.concurrent.Callable<Boolean> action) throws Exception {
        FutureTask<Boolean> task = new FutureTask<>(() -> token == generation && current == socket && action.call());
        main.post(task);
        try { return task.get(3, TimeUnit.SECONDS); }
        finally { task.cancel(false); }
    }

    private boolean edit(int remove, String text, boolean enter) {
        if (Build.VERSION.SDK_INT < 33) return false;
        InputMethod input = getInputMethod();
        if (input == null || !input.getCurrentInputStarted()) return false;
        InputMethod.AccessibilityInputConnection connection = input.getCurrentInputConnection();
        if (connection == null) return false;
        for (int i = 0; i < remove; i++) key(connection, KeyEvent.KEYCODE_DEL);
        if (!text.isEmpty()) connection.commitText(text, 1, null);
        if (enter) {
            EditorInfo info = input.getCurrentInputEditorInfo();
            int action = info == null ? EditorInfo.IME_ACTION_NONE : info.imeOptions & EditorInfo.IME_MASK_ACTION;
            if (action > EditorInfo.IME_ACTION_NONE && (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0)
                connection.performEditorAction(action);
            else key(connection, KeyEvent.KEYCODE_ENTER);
        }
        return true;
    }

    @android.annotation.TargetApi(33)
    private static void key(InputMethod.AccessibilityInputConnection connection, int code) {
        connection.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        connection.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }

    private boolean navigate(int command) {
        if (command == PhoneControlLink.RECENTS) return performGlobalAction(GLOBAL_ACTION_RECENTS);
        if (command == PhoneControlLink.QUICK) return performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
        return false;
    }

    private boolean pressTidy() {
        if (Build.VERSION.SDK_INT < 30) return false;
        for (AccessibilityAction action : getSystemActions()) {
            if ("Tidy up".equalsIgnoreCase(String.valueOf(action.getLabel())) && performGlobalAction(action.getId())) return true;
        }
        SparseArray<List<AccessibilityWindowInfo>> displays = getWindowsOnAllDisplays();
        for (int display = 0; display < displays.size(); display++) {
            for (AccessibilityWindowInfo window : displays.valueAt(display)) {
                AccessibilityNodeInfo root = window.getRoot();
                if (root == null || !"com.android.systemui".contentEquals(String.valueOf(root.getPackageName()))) continue;
                for (String id : new String[]{"com.android.systemui:id/tidy_up_button", "com.android.systemui:id/taskbar_tidy_up"}) {
                    for (AccessibilityNodeInfo button : root.findAccessibilityNodeInfosByViewId(id)) {
                        if (!button.isVisibleToUser() || !button.isEnabled()) continue;
                        AccessibilityNodeInfo control = button;
                        for (int depth = 0; control != null && depth < 3; depth++, control = control.getParent()) {
                            if (control.isClickable() && control.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }
    @Override public void onInterrupt() { }
    @Override public void onDestroy() {
        if (instance == this) instance = null;
        restart();
        super.onDestroy();
    }
}
