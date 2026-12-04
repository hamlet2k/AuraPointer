package dev.aurapointer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.hardware.input.InputManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.InputDevice;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import io.github.muntashirakon.adb.AdbPairingRequiredException;
import io.github.muntashirakon.adb.AdbStream;

public final class PointerService extends Service {
    static final String MOUSE = "Aura Pointer Wrist Mouse";
    static final String PHONE_MOUSE = "Aura Pointer Phone Mouse";
    static final String CHANGED = "dev.aurapointer.STATE_CHANGED";
    static final String RESUME = "dev.aurapointer.RESUME";
    static volatile PhoneTrackpad.Output padOutput;
    enum Phase { STOPPED, CONNECTING, RUNNING, PAUSED }
    static final class Session {
        final Phase phase;
        final String message;

        Session(Phase phase, String message) {
            this.phase = phase;
            this.message = message;
        }

        boolean started() { return phase != Phase.STOPPED; }
        boolean running() { return phase == Phase.RUNNING; }
    }
    static volatile Session session = new Session(Phase.STOPPED, "");
    private static final String CHANNEL = "wrist_pointer";
    private static final int NOTIFICATION = 17;
    static String registerMouse(boolean phone) {
        // The phone adds Generic Desktop Wheel to the two relative axes in its mouse report.
        return "{\"id\":1,\"command\":\"register\",\"name\":\"" + (phone ? PHONE_MOUSE : MOUSE)
                + "\",\"vid\":4617,\"pid\":2,\"bus\":\"usb\",\"descriptor\":[5,1,9,2,161,1,9,1,161,0,5,9,"
                + "25,1,41,3,21,0,37,1,149,3,117,1,129,2,149,1,117,5,129,3,5,1,9,48,9,49,"
                + (phone ? "9,56," : "") + "21,129,37,127,117,8,149," + (phone ? 3 : 2) + ",129,6,192,192]}\n";
    }
    private HandlerThread thread;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Handler worker;
    private volatile boolean stopping;
    private volatile PuckConnection connection;
    private volatile Thread receiverMonitor;
    private AdbStream mouse;
    private WristMotion motion;
    private volatile RemoteTarget target;
    private PowerManager.WakeLock phoneWake;
    private boolean recoverPhone, paused;
    private int buttons, retrySeconds = 1;
    private String finalStatus = "";

    @Override public IBinder onBind(Intent intent) { return null; }

    static void clearStoppedMessage() {
        if (!session.started()) session = new Session(Phase.STOPPED, "");
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if ((intent == null && !getSharedPreferences("phone_pointer", 0).getBoolean("session_requested", false))
                || (intent != null && "stop".equals(intent.getAction()))) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && RESUME.equals(intent.getAction())) {
            if (thread == null) stopSelf();
            else if (session.phase == Phase.PAUSED) worker.post(() -> {
                if (!stopping && motion != null) motion.setPaused(false);
            });
            return target == null ? START_NOT_STICKY : START_STICKY;
        }
        if (thread != null) return target == null ? START_NOT_STICKY : START_STICKY;
        target = RemoteTarget.active(this);
        if (intent == null && target == null) { stopSelf(); return START_NOT_STICKY; }
        recoverPhone = intent == null;
        if (target != null) {
            getSharedPreferences("phone_pointer", 0).edit().putBoolean("session_requested", true).apply();
            phoneWake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AuraPointer:phoneSession");
            phoneWake.acquire();
        }
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Wrist pointer", NotificationManager.IMPORTANCE_LOW));
        startForeground(NOTIFICATION, notification("Starting wrist control"));
        announce(Phase.CONNECTING, target == null ? "Connecting to this puck…" : "Connecting to " + target.address + "…");
        thread = new HandlerThread("Aura wrist pointer");
        thread.start();
        worker = new Handler(thread.getLooper());
        worker.post(this::startPointer);
        return target == null ? START_NOT_STICKY : START_STICKY;
    }

    private void startPointer() {
        try {
            int port = target == null ? PuckConnection.connectionPort(this) : target.port;
            if (stopping) return;
            if (port == 0) { fail("Open Connection options and enter the port from the main Wireless debugging page."); return; }
            connection = target == null ? new PuckConnection() : new PuckConnection(target.address);
            if (stopping) { connection.close(); return; }
            try {
                connection.connect(port);
            } catch (IOException | AdbPairingRequiredException oldPort) {
                if (target == null || stopping) throw oldPort;
                connection.close();
                int current = AuraPortDiscovery.find(this, target.address);
                if (stopping) return;
                if (current == 0 || current == port) throw oldPort;
                connection = new PuckConnection(target.address);
                if (stopping) { connection.close(); return; }
                connection.connect(current);
                port = current;
            }
            mouse = connection.openMouse();
            write(registerMouse(target != null));
            long deadline = SystemClock.elapsedRealtime() + 4000;
            boolean registered = false;
            while (!stopping && !mouse.isClosed() && SystemClock.elapsedRealtime() < deadline) {
                registered = target == null ? hasMouse(this, MOUSE) : connection.remoteMouseRegistered();
                if (registered) break;
                SystemClock.sleep(target == null ? 100 : 250);
            }
            if (stopping) return;
            if (!registered) { disconnected("Android XR did not register the wrist mouse."); return; }
            SensorManager sensors = getSystemService(SensorManager.class);
            Sensor orientation = sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
            if (orientation == null && target != null) orientation = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
            motion = new WristMotion(new PointerSettings(this), this::move, this::trackingChanged);
            if (orientation == null || !sensors.registerListener(motion, orientation, SensorManager.SENSOR_DELAY_GAME, worker)) {
                fail(target == null ? "The puck rotation sensor is unavailable." : "This phone has no available rotation sensor.");
                return;
            }
            if (target != null) {
                if (target.port != port) target = target.rememberPort(this, port);
                recoverPhone = true;
                retrySeconds = 1;
                AdbStream connected = mouse;
                padOutput = (pressed, x, y, wheel) -> worker.post(() -> {
                    if (stopping || mouse != connected) return;
                    buttons = pressed;
                    report(x, y, wheel);
                });
            }
            if (paused) motion.setPaused(true);
            else trackingChanged(false);
            if (target == null) worker.postDelayed(this::checkConnection, 1500);
            else monitorReceiver(connection);
        } catch (PuckConnection.ControllerBusy busy) {
            if (target != null && busy.sameController) {
                recoverPhone = true;
                disconnected("Waiting for the previous phone connection to close.");
            } else {
                fail("Another controller is using this Aura. Stop it there, then start this controller.");
            }
        } catch (Exception e) {
            disconnected(target == null ? "Connection failed. Check Wireless debugging, the connection port, and this app’s pairing."
                    : "Turn on Wireless debugging on the receiving Aura and try again. If discovery is unavailable, enter its current connection port in Advanced settings.");
        }
    }

    private void trackingChanged(boolean paused) {
        this.paused = paused;
        main.post(() -> {
            if (stopping) return;
            String message = getString(paused ? R.string.wrist_control_paused : R.string.wrist_control_on);
            announce(paused ? Phase.PAUSED : Phase.RUNNING, message);
            getSystemService(NotificationManager.class).notify(NOTIFICATION, notification(message));
        });
    }

    private void move(int x, int y) {
        report(x, y, 0);
    }

    private void report(int x, int y, int wheel) {
        if (stopping || mouse == null) return;
        try {
            do {
                int dx = Math.max(-127, Math.min(127, x)), dy = Math.max(-127, Math.min(127, y));
                int scroll = Math.max(-127, Math.min(127, wheel));
                write("{\"id\":1,\"command\":\"report\",\"report\":[" + buttons + "," + (dx & 255) + ","
                        + (dy & 255) + (target == null ? "" : "," + (scroll & 255)) + "]}\n");
                x -= dx;
                y -= dy;
                wheel -= scroll;
            } while (x != 0 || y != 0 || wheel != 0);
        } catch (IOException e) {
            disconnected("The mouse connection closed. Start the pointer again.");
        }
    }

    private void write(String command) throws IOException {
        byte[] bytes = command.getBytes(StandardCharsets.US_ASCII);
        mouse.write(bytes, 0, bytes.length);
    }

    private void checkConnection() {
        if (stopping || mouse == null) return;
        if (mouse.isClosed() || (target == null && !hasMouse(this, MOUSE))) disconnected("The wrist mouse disconnected.");
        else worker.postDelayed(this::checkConnection, 1500);
    }

    // A quiet ADB exec stream can still look open after the receiver's mouse exits.
    // Probe off the motion thread so a slow network never stalls normal touch input.
    private void monitorReceiver(PuckConnection peer) {
        Thread monitor = new Thread(() -> {
            Thread current = Thread.currentThread();
            Runnable timeout = current::interrupt;
            try {
                while (!stopping && connection == peer) {
                    Thread.sleep(5000);
                    worker.post(() -> {
                        if (stopping || connection != peer) return;
                        try { write("\n"); } catch (IOException lost) { disconnected("The mouse connection closed."); }
                    });
                    main.postDelayed(timeout, 8500);
                    try {
                        if (!peer.remoteMouseRegistered()) break;
                    } finally {
                        main.removeCallbacks(timeout);
                    }
                }
            } catch (Exception unavailable) {
                // A timeout, lost Wi-Fi or a closed stream takes the same reconnect path.
            }
            if (stopping || connection != peer || receiverMonitor != current) return;
            // A writer waiting on a lost packet can also occupy the motion thread.
            try { peer.close(); } catch (IOException ignored) {}
            worker.post(() -> {
                if (!stopping && connection == peer) disconnected("The phone mouse disconnected.");
            });
        }, "Check Aura phone mouse");
        receiverMonitor = monitor;
        monitor.start();
    }

    private void stopMonitoring() {
        Thread monitor = receiverMonitor;
        receiverMonitor = null;
        if (monitor != null) monitor.interrupt();
    }

    private void disconnected(String message) {
        if (stopping) return;
        if (!recoverPhone) { fail(message); return; }
        stopMonitoring();
        padOutput = null;
        buttons = 0;
        worker.removeCallbacksAndMessages(null);
        if (motion != null) getSystemService(SensorManager.class).unregisterListener(motion);
        motion = null;
        mouse = null;
        PuckConnection lost = connection;
        if (lost != null) try { lost.close(); } catch (IOException ignored) {}
        connection = null;
        main.post(() -> {
            if (stopping) return;
            announce(Phase.CONNECTING, "Reconnecting to " + target.address + "… Turn on Wireless debugging on the Aura.");
            getSystemService(NotificationManager.class).notify(NOTIFICATION, notification(session.message));
        });
        worker.postDelayed(this::startPointer, retrySeconds * 1000L);
        retrySeconds = Math.min(8, retrySeconds * 2);
    }

    static boolean hasMouse(Context context, String name) {
        InputManager input = context.getSystemService(InputManager.class);
        for (int id : input.getInputDeviceIds()) {
            InputDevice device = input.getInputDevice(id);
            if (device != null && name.equals(device.getName())) return true;
        }
        return false;
    }

    static boolean hasLegacyMouse(Context context) {
        return hasMouse(context, "Aura Puck Motion Mouse") || hasMouse(context, "Aura Pointer Development Mouse");
    }

    private void fail(String message) {
        if (stopping) return;
        finalStatus = message;
        stopping = true;
        stopSelf();
    }

    private void announce(Phase phase, String message) {
        session = new Session(phase, message);
        sendBroadcast(new Intent(CHANGED).setPackage(getPackageName()));
    }

    private Notification notification(String text) {
        int flags = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        Intent screen = new Intent(this, target == null ? SettingsActivity.class : PhonePadActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent open = PendingIntent.getActivity(this, 0, screen, flags);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, PointerService.class).setAction("stop"), flags);
        return new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.aura_mark)
                .setContentTitle("Aura Pointer").setContentText(text).setContentIntent(open)
                .setOngoing(true).addAction(new Notification.Action.Builder(null, "Stop", stop).build()).build();
    }

    @Override public void onDestroy() {
        stopping = true;
        stopMonitoring();
        padOutput = null;
        if (target != null) getSharedPreferences("phone_pointer", 0).edit().remove("session_requested").apply();
        if (phoneWake != null && phoneWake.isHeld()) phoneWake.release();
        if (worker != null) worker.post(() -> {
            if (motion != null) getSystemService(SensorManager.class).unregisterListener(motion);
        });
        PuckConnection local = connection;
        if (local != null) new Thread(() -> {
            try { local.close(); } catch (IOException ignored) { }
        }, "Close wrist mouse").start();
        if (thread != null) thread.quitSafely();
        announce(Phase.STOPPED, finalStatus);
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
