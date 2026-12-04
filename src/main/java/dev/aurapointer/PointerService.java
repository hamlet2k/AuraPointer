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
import android.os.SystemClock;
import android.view.InputDevice;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import io.github.muntashirakon.adb.AdbStream;

public final class PointerService extends Service {
    static final String MOUSE = "Aura Pointer Wrist Mouse";
    static final String PHONE_MOUSE = "Aura Pointer Phone Mouse";
    static final String CHANGED = "dev.aurapointer.STATE_CHANGED";
    static final String RESUME = "dev.aurapointer.RESUME";
    static final String CLICK = "dev.aurapointer.CLICK";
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
    private static final String REGISTER = "{\"id\":1,\"command\":\"register\",\"name\":\"" + MOUSE
            + "\",\"vid\":4617,\"pid\":2,\"bus\":\"usb\",\"descriptor\":[5,1,9,2,161,1,9,1,161,0,5,9,"
            + "25,1,41,3,21,0,37,1,149,3,117,1,129,2,149,1,117,5,129,3,5,1,9,48,9,49,21,129,37,"
            + "127,117,8,149,2,129,6,192,192]}\n";
    private HandlerThread thread;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Handler worker;
    private volatile boolean stopping;
    private volatile PuckConnection connection;
    private AdbStream mouse;
    private WristMotion motion;
    private RemoteTarget target;
    private String finalStatus = "";

    @Override public IBinder onBind(Intent intent) { return null; }

    static void clearStoppedMessage() {
        if (!session.started()) session = new Session(Phase.STOPPED, "");
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || "stop".equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (CLICK.equals(intent.getAction())) {
            if (thread == null) stopSelf();
            else if (target != null && (session.running() || session.phase == Phase.PAUSED))
                worker.post(() -> {
                    if (!stopping) {
                        report(1, 0, 0);
                        report(0, 0, 0);
                    }
                });
            return START_NOT_STICKY;
        }
        if (RESUME.equals(intent.getAction())) {
            if (thread == null) stopSelf();
            else if (session.phase == Phase.PAUSED) worker.post(() -> {
                if (!stopping && motion != null) motion.setPaused(false);
            });
            return START_NOT_STICKY;
        }
        if (thread != null) return START_NOT_STICKY;
        target = RemoteTarget.active(this);
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Wrist pointer", NotificationManager.IMPORTANCE_LOW));
        startForeground(NOTIFICATION, notification("Starting wrist control"));
        announce(Phase.CONNECTING, target == null ? "Connecting to this puck…" : "Connecting to " + target.address + "…");
        thread = new HandlerThread("Aura wrist pointer");
        thread.start();
        worker = new Handler(thread.getLooper());
        worker.post(this::startPointer);
        return START_NOT_STICKY;
    }

    private void startPointer() {
        try {
            int port = target == null ? PuckConnection.connectionPort(this) : target.port;
            if (stopping) return;
            if (port == 0) { fail("Open Connection options and enter the port from the main Wireless debugging page."); return; }
            connection = target == null ? new PuckConnection() : new PuckConnection(target.address);
            if (stopping) { connection.close(); return; }
            mouse = connection.openMouse(port);
            write(target == null ? REGISTER : REGISTER.replace(MOUSE, PHONE_MOUSE));
            long deadline = SystemClock.elapsedRealtime() + 4000;
            boolean registered = false;
            while (!stopping && !mouse.isClosed() && SystemClock.elapsedRealtime() < deadline) {
                registered = target == null ? hasMouse(this, MOUSE) : connection.remoteMouseRegistered();
                if (registered) break;
                SystemClock.sleep(target == null ? 100 : 250);
            }
            if (stopping) return;
            if (!registered) { fail("Android XR did not register the wrist mouse."); return; }
            SensorManager sensors = getSystemService(SensorManager.class);
            Sensor orientation = sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
            if (orientation == null && target != null) orientation = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
            motion = new WristMotion(new PointerSettings(this), this::move, this::trackingChanged);
            if (orientation == null || !sensors.registerListener(motion, orientation, SensorManager.SENSOR_DELAY_GAME, worker)) {
                fail(target == null ? "The puck rotation sensor is unavailable." : "This phone has no available rotation sensor.");
                return;
            }
            trackingChanged(false);
            worker.postDelayed(this::checkConnection, 1500);
        } catch (Exception e) {
            fail(target == null ? "Connection failed. Check Wireless debugging, the connection port, and this app’s pairing."
                    : "Could not connect to the Aura. Check its IP address and connection port in Advanced settings.");
        }
    }

    private void trackingChanged(boolean paused) {
        main.post(() -> {
            if (stopping) return;
            String message = getString(paused ? R.string.wrist_control_paused : R.string.wrist_control_on);
            announce(paused ? Phase.PAUSED : Phase.RUNNING, message);
            getSystemService(NotificationManager.class).notify(NOTIFICATION, notification(message));
        });
    }

    private void move(int x, int y) {
        report(0, x, y);
    }

    private void report(int buttons, int x, int y) {
        if (stopping) return;
        try {
            write("{\"id\":1,\"command\":\"report\",\"report\":[" + buttons + "," + (x & 255) + "," + (y & 255) + "]}\n");
        } catch (IOException e) {
            fail("The mouse connection closed. Start the pointer again.");
        }
    }

    private void write(String command) throws IOException {
        byte[] bytes = command.getBytes(StandardCharsets.US_ASCII);
        mouse.write(bytes, 0, bytes.length);
    }

    private void checkConnection() {
        if (stopping) return;
        if (mouse.isClosed() || (target == null && !hasMouse(this, MOUSE))) fail("The wrist mouse disconnected.");
        else worker.postDelayed(this::checkConnection, 1500);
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
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, SettingsActivity.class), flags);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, PointerService.class).setAction("stop"), flags);
        return new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.aura_mark)
                .setContentTitle("Aura Pointer").setContentText(text).setContentIntent(open)
                .setOngoing(true).addAction(new Notification.Action.Builder(null, "Stop", stop).build()).build();
    }

    @Override public void onDestroy() {
        stopping = true;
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
