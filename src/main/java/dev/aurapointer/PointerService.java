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
    static final String WEB_MOUSE = "Aura Pointer Browser Mouse";
    static final String BROWSER = "dev.aurapointer.BROWSER";
    static volatile boolean browserMode;
    static volatile String browserError = "";
    static volatile boolean browserNeedsConnection;
    static volatile boolean puckNeedsConnection;
    private static volatile BrowserPadServer browser;
    private static volatile Thread closingBrowser;
    static String browserOrigin() {
        BrowserPadServer server = browser;
        return server == null ? null : server.origin();
    }
    static String browserDetails() {
        BrowserPadServer server = browser;
        return server == null ? "Starting browser trackpad…" : server.details();
    }
    static ControllerSelector.Status browserStatus() {
        BrowserPadServer server = browser;
        return server == null ? ControllerSelector.Status.STARTING : server.status();
    }
    static final String CHANGED = "dev.aurapointer.STATE_CHANGED";
    static final String RESUME = "dev.aurapointer.RESUME";
    static final String USE_HANDS = "dev.aurapointer.USE_HANDS";
    static final String RECENTER = "dev.aurapointer.RECENTER";
    static final String HANDOFF = "dev.aurapointer.HANDOFF";
    static final String START_FROM_PHONE = "dev.aurapointer.START_FROM_PHONE";
    static final String NAVIGATE = "dev.aurapointer.NAVIGATE";
    private final java.util.concurrent.ExecutorService navigation = java.util.concurrent.Executors.newSingleThreadExecutor();
    static volatile PhoneTrackpad.Output padOutput;
    static volatile TwoFingerGesture.Pinch padPinch;
    private static volatile PuckConnection phoneKeyboard;
    static PuckConnection keyboardConnection() {
        Phase phase = session.phase;
        return phase == Phase.RUNNING || phase == Phase.PAUSED ? phoneKeyboard : null;
    }
    static boolean ownsPhoneMouse() {
        Session state = session;
        return phoneKeyboard != null && (state.running() || state.canResume());
    }
    enum Phase { STOPPED, CONNECTING, RUNNING, PAUSED, HANDS }
    static final class Session {
        final Phase phase;
        final String message;

        Session(Phase phase, String message) {
            this.phase = phase;
            this.message = message;
        }

        boolean started() { return phase != Phase.STOPPED; }
        boolean running() { return phase == Phase.RUNNING; }
        boolean canResume() { return phase == Phase.PAUSED || phase == Phase.HANDS; }
    }
    static volatile Session session = new Session(Phase.STOPPED, "");
    private static final String CHANNEL = "wrist_pointer";
    private static final int NOTIFICATION = 17;
    static String registerMouse(boolean phone) {
        return registerMouse(phone ? PHONE_MOUSE : MOUSE, phone);
    }

    private static String registerMouse(String name, boolean wheel) {
        // External trackpads add Generic Desktop Wheel and Consumer AC Pan.
        return "{\"id\":1,\"command\":\"register\",\"name\":\"" + name
                + "\",\"vid\":4617,\"pid\":2,\"bus\":\"usb\",\"descriptor\":[5,1,9,2,161,1,9,1,161,0,5,9,"
                + "25,1,41,3,21,0,37,1,149,3,117,1,129,2,149,1,117,5,129,3,5,1,9,48,9,49,"
                + (wheel ? "9,56," : "") + "21,129,37,127,117,8,149," + (wheel ? 3 : 2) + ",129,6,"
                + (wheel ? "5,12,10,56,2,149,1,129,6," : "") + "192,192]}\n";
    }
    private HandlerThread thread;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Handler worker;
    private volatile boolean stopping;
    private volatile PuckConnection connection;
    private volatile Thread receiverMonitor;
    private volatile AdbStream mouse;
    private NetworkPinch pinch;
    private long handoffUntil;
    private boolean requestPuckRelease;
    private WristMotion motion;
    private PhoneMouse phoneMouse;
    private volatile RemoteTarget target;
    private PowerManager.WakeLock phoneWake;
    private boolean recoverPhone, paused, hands;
    private int retrySeconds = 1;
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
        if (intent != null && RECENTER.equals(intent.getAction())) {
            if (thread == null) stopSelf();
            else worker.post(() -> {
                if (!stopping && phoneMouse != null && !hands) phoneMouse.recenter();
            });
            return target == null ? START_NOT_STICKY : START_STICKY;
        }
        if (intent != null && NAVIGATE.equals(intent.getAction())) {
            if (thread == null) { stopSelf(); return START_NOT_STICKY; }
            AuraNavigation action = (AuraNavigation) intent.getSerializableExtra(NAVIGATE);
            PuckConnection peer = connection;
            if (action != null && target != null && padOutput != null && session.phase != Phase.HANDS)
                navigation.execute(() -> {
                    if (stopping || connection != peer || padOutput == null || session.phase == Phase.HANDS) return;
                    try { peer.navigate(action); }
                    catch (Exception unavailable) {
                        main.post(() -> {
                            if (!stopping && connection == peer) android.widget.Toast.makeText(this,
                                    "The Aura couldn’t open that control.", android.widget.Toast.LENGTH_SHORT).show();
                        });
                    }
                });
            return START_STICKY;
        }
        if (intent != null && (RESUME.equals(intent.getAction()) || USE_HANDS.equals(intent.getAction()))) {
            boolean useHands = USE_HANDS.equals(intent.getAction());
            if (thread == null) stopSelf();
            else worker.post(() -> {
                if (stopping || motion == null) return;
                if (phoneMouse != null && hands != useHands) {
                    if (useHands) sendPinch(0, phoneMouse);
                    hands = useHands;
                    getSharedPreferences("phone_pointer", 0).edit().putBoolean("use_hands", hands).apply();
                    phoneMouse.setMuted(hands);
                    if (motion == null || stopping) return;
                    motion.setSuspended(hands);
                    if (!hands && paused) motion.setPaused(false);
                    else trackingChanged(paused);
                } else if (!useHands && paused) motion.setPaused(false);
            });
            return target == null ? START_NOT_STICKY : START_STICKY;
        }
        if (thread != null) return target == null ? START_NOT_STICKY : START_STICKY;
        target = RemoteTarget.active(this);
        if (target == null && (intent == null || !AuraHardware.isPuck() || !RemoteTarget.ready(this))) {
            stopSelf();
            return START_NOT_STICKY;
        }
        boolean browserRequested = target == null && intent != null && BROWSER.equals(intent.getAction());
        if (target == null && !ControllerConnections.has(this, browserRequested ? ControllerSelector.Source.BROWSER : ControllerSelector.Source.PUCK)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (target == null && AuraPhoneControls.tracking()) AuraPhoneControls.stopTracking();
        browserMode = browserRequested;
        if (browserMode) {
            browserError = "";
            browserNeedsConnection = false;
        }
        recoverPhone = intent == null;
        requestPuckRelease = target != null && intent != null && START_FROM_PHONE.equals(intent.getAction());
        if (browserMode || (intent != null && HANDOFF.equals(intent.getAction())))
            handoffUntil = SystemClock.elapsedRealtime() + 24_000;
        if (target != null) {
            hands = recoverPhone && getSharedPreferences("phone_pointer", 0).getBoolean("use_hands", false);
            getSharedPreferences("phone_pointer", 0).edit().putBoolean("session_requested", true).apply();
            phoneWake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AuraPointer:phoneSession");
            phoneWake.acquire();
        }
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Pointer sessions", NotificationManager.IMPORTANCE_LOW));
        startForeground(NOTIFICATION, notification(browserMode ? "Starting browser trackpad" : "Starting wrist control"));
        announce(Phase.CONNECTING, target == null ? "Connecting to this puck…" : "Connecting to " + target.address + "…");
        if (target != null) PhoneStandby.service(this, true);
        thread = new HandlerThread("Aura wrist pointer");
        thread.start();
        worker = new Handler(thread.getLooper());
        worker.post(this::startPointer);
        return target == null ? START_NOT_STICKY : START_STICKY;
    }

    private void startPointer() {
        boolean authenticated = false;
        try {
            int port = target == null ? PuckConnection.connectionPort(this) : target.port;
            if (!stopping && target == null && port == 0)
                port = AuraPortDiscovery.find(this, BrowserPadServer.wifiAddress(this));
            if (stopping) return;
            if (port == 0) {
                browserNeedsConnection = browserMode;
                if (target == null && !browserMode) puckNeedsConnection = true;
                fail(browserMode ? "Enter the connection port shown on this puck’s Wireless debugging screen."
                        : "Open Connections and enter the port from the main Wireless debugging page.");
                return;
            }
            connection = target == null ? new PuckConnection() : new PuckConnection(target);
            if (stopping) { connection.close(); return; }
            try {
                connection.connect(port);
            } catch (IOException | AdbPairingRequiredException oldPort) {
                if (stopping) return;
                connection.close();
                int current = PuckConnection.replacementPort(this, target, port);
                if (stopping) return;
                if (current == 0) throw oldPort;
                connection = target == null ? new PuckConnection() : new PuckConnection(target);
                if (stopping) { connection.close(); return; }
                connection.connect(current);
                port = current;
            }
            authenticated = true;
            if (target == null) {
                puckNeedsConnection = false;
                getSharedPreferences("local_pairing",MODE_PRIVATE).edit().putInt("port",port).apply();
            }
            while (!stopping) {
                try {
                    mouse = connection.openMouse();
                    break;
                } catch (PuckConnection.ControllerBusy busy) {
                    if (requestPuckRelease) {
                        requestPuckRelease = false;
                        if (!busy.sameController && connection.releasePuck()) {
                            handoffUntil = SystemClock.elapsedRealtime() + 24_000;
                            main.post(() -> { if (!stopping) announce(Phase.CONNECTING, "Switching from Aura puck to phone…"); });
                        }
                    }
                    // InputManager can drop a device before the receiver releases its exclusive lock.
                    if (SystemClock.elapsedRealtime() >= handoffUntil) throw busy;
                    SystemClock.sleep(250);
                }
            }
            if (stopping) return;
            requestPuckRelease = false;
            handoffUntil = 0;
            String localMouse = browserMode ? WEB_MOUSE : MOUSE;
            write(browserMode ? registerMouse(WEB_MOUSE, true) : registerMouse(target != null));
            if (browserMode || target != null) {
                pinch = new NetworkPinch();
                write(NetworkPinch.register());
            }
            long deadline = SystemClock.elapsedRealtime() + 4000;
            boolean registered = false;
            while (!stopping && !mouse.isClosed() && SystemClock.elapsedRealtime() < deadline) {
                registered = target == null ? hasMouse(this, localMouse) : connection.remoteMouseRegistered();
                if (registered) break;
                SystemClock.sleep(target == null ? 100 : 250);
            }
            if (stopping) return;
            if (!registered) { disconnected(browserMode ? "Android XR couldn’t start the browser cursor." : "Android XR did not register the wrist mouse."); return; }
            if (browserMode) {
                startBrowser();
                return;
            }
            SensorManager sensors = getSystemService(SensorManager.class);
            Sensor orientation = sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
            if (orientation == null && target != null) orientation = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
            if (target != null) {
                AdbStream connected = mouse;
                phoneMouse = new PhoneMouse(worker, (buttons, x, y, wheel, pan) -> {
                    if (mouse == connected) report(buttons, x, y, wheel, pan);
                });
                phoneMouse.setMuted(hands);
            }
            WristMotion.Sink aim = phoneMouse == null ? (x, y) -> report(0, x, y, 0, 0) : phoneMouse::aim;
            motion = new WristMotion(new PointerSettings(this), aim, this::trackingChanged);
            motion.setSuspended(hands);
            if (orientation == null || !sensors.registerListener(motion, orientation, SensorManager.SENSOR_DELAY_GAME, worker)) {
                fail(target == null ? "The puck rotation sensor is unavailable." : "This phone has no available rotation sensor.");
                return;
            }
            if (target != null) {
                if (target.port != port) target = target.rememberPort(this, port);
                recoverPhone = true;
                retrySeconds = 1;
                AdbStream connected = mouse;
                padOutput = (pressed, x, y, wheel, pan) -> worker.post(() -> {
                    if (stopping || mouse != connected) return;
                    phoneMouse.send(pressed, x, y, wheel, pan);
                });
                padPinch = span -> worker.post(() -> {
                    if (!stopping && mouse == connected && !hands) sendPinch(span, phoneMouse);
                });
                phoneKeyboard = connection;
            }
            if (paused) motion.setPaused(true);
            else trackingChanged(false);
            if (target == null) worker.postDelayed(this::checkConnection, 1500);
            else monitorReceiver(connection);
        } catch (PuckConnection.ControllerBusy busy) {
            if (target != null && busy.sameController && handoffUntil == 0) {
                recoverPhone = true;
                disconnected("Waiting for the previous phone connection to close.");
            } else {
                fail("Another controller is using this Aura. Stop it there, then start this controller.");
            }
        } catch (Exception e) {
            browserNeedsConnection = browserMode;
            if (target == null && !browserMode && !authenticated && !stopping) puckNeedsConnection = true;
            disconnected(browserMode ? "Couldn’t reach cursor control. Check the connection port on this puck’s Wireless debugging screen."
                    : target == null ? "Connection failed. Check Wireless debugging, the connection port, and this app’s pairing."
                    : "Turn on Wireless debugging on the receiving Aura and try again. If discovery is unavailable, enter its current connection port in Connections.");
        }
    }

    private void trackingChanged(boolean paused) {
        this.paused = paused;
        Phase phase = hands ? Phase.HANDS : paused ? Phase.PAUSED : Phase.RUNNING;
        String message = hands ? "Using hands" : getString(paused ? R.string.wrist_control_paused : R.string.wrist_control_on);
        main.post(() -> {
            if (stopping) return;
            announce(phase, message);
            getSystemService(NotificationManager.class).notify(NOTIFICATION, notification(message));
        });
    }

    private void report(int buttons, int x, int y, int wheel, int pan) {
        if (stopping || mouse == null) return;
        try {
            int largest = Math.max(Math.max(Math.abs(wheel), Math.abs(pan)), Math.max(Math.abs(x), Math.abs(y)));
            StringBuilder batch = new StringBuilder();
            for (int left = Math.max(1, (largest + 126) / 127); left > 0; left--) {
                int dx = x / left, dy = y / left, scroll = wheel / left, horizontal = pan / left;
                batch.append("{\"id\":1,\"command\":\"report\",\"report\":[").append(buttons)
                        .append(',').append(dx & 255).append(',').append(dy & 255);
                if (target != null || browserMode) batch.append(',').append(scroll & 255).append(',').append(horizontal & 255);
                batch.append("]}\n");
                x -= dx;
                y -= dy;
                wheel -= scroll;
                pan -= horizontal;
            }
            write(batch.toString());
        } catch (IOException e) {
            disconnected("The mouse connection closed. Start the pointer again.");
        }
    }

    private void sendPinch(float span, PhoneMouse pointer) {
        if (stopping || mouse == null || pinch == null) return;
        try {
            pointer.setMuted(span > 0 || hands);
            pinch.send(span, this::write);
        } catch (IOException lost) { disconnected("The trackpad disconnected."); }
    }

    private void write(String command) throws IOException {
        byte[] bytes = command.getBytes(StandardCharsets.US_ASCII);
        mouse.write(bytes, 0, bytes.length);
    }

    private void startBrowser() {
        try {
            // A previous service instance may still be releasing the fixed port.
            Thread previous = closingBrowser;
            if (previous != null) previous.join();
            if (stopping) return;
            String address = BrowserPadServer.wifiAddress(this);
            BrowserHttps https;
            try { https = BrowserHttps.configured(this); }
            catch (Exception invalid) {
                fail("Couldn’t use the HTTPS certificate. Check Browser HTTPS in Connections.");
                return;
            }
            PuckConnection peer = connection;
            PhoneMouse browserMouse = new PhoneMouse(worker, this::report);
            BrowserPadServer server = new BrowserPadServer(address, https, BrowserPadServer.asset(this,"browser-pad.html"),
                    BrowserPadServer.asset(this,"browser-pad.js"),
                    (buttons,x,y,wheel,pan) -> worker.post(() -> { if (!stopping) browserMouse.send(buttons,x,y,wheel,pan); }),
                    span -> worker.post(() -> { if (!stopping && connection == peer) sendPinch(span, browserMouse); }),
                    action -> {
                        if (stopping || connection != peer) throw new IOException("Browser trackpad stopped");
                        peer.navigate(action);
                    },
                    (remove, text, paste, enter) -> {
                        java.util.concurrent.FutureTask<Void> edit = new java.util.concurrent.FutureTask<>(() -> {
                            if (stopping || connection != peer) throw new IOException("Browser trackpad stopped");
                            peer.type(remove, text, paste, enter);
                            return null;
                        });
                        if (!worker.post(edit)) throw new IOException("Browser trackpad stopped");
                        try { edit.get(10, java.util.concurrent.TimeUnit.SECONDS); }
                        finally { edit.cancel(false); }
                    },
                    () -> worker.post(() -> { if (!stopping) browserMouse.recenter(); }),
                    () -> sendBroadcast(new Intent(CHANGED).setPackage(getPackageName())));
            server.start(3000, true);
            synchronized (this) {
                if (stopping) { server.stop(); return; }
                browser = server;
            }
            main.post(() -> {
                if (stopping) return;
                BrowserAnnouncement.refresh(this);
                announce(Phase.RUNNING, "Browser trackpad running");
                getSystemService(NotificationManager.class).notify(NOTIFICATION, notification(session.message));
            });
            worker.postDelayed(this::checkConnection,1500);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            if (!stopping) fail("Browser trackpad startup was interrupted. Try again.");
        } catch (java.net.BindException unavailable) {
            fail("Couldn’t open browser port " + BrowserPadServer.PORT + ". Check Wi-Fi and close any other app using that port, then try again.");
        } catch (IOException unavailable) {
            fail("Couldn’t host the trackpad. Connect the puck to Wi-Fi and start again.");
        }
    }

    private void checkConnection() {
        if (stopping || mouse == null) return;
        BrowserPadServer server = browser;
        if (server != null) {
            server.tick();
            try {
                if (!server.getHostname().equals(BrowserPadServer.wifiAddress(this))) throw new IOException();
            } catch (IOException unavailable) { fail("Wi-Fi changed. Start the browser trackpad again."); return; }
        }
        if (mouse.isClosed() || (target == null && !hasMouse(this, browserMode ? WEB_MOUSE : MOUSE))) disconnected("The pointer disconnected.");
        else {
            try { write("\n"); }
            catch (IOException lost) { disconnected(browserMode ? "The browser trackpad disconnected." : "The wrist mouse disconnected."); return; }
            worker.postDelayed(this::checkConnection, 1500);
        }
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
        padPinch = null;
        phoneKeyboard = null;
        phoneMouse = null;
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
        return mouseId(context, name) >= 0;
    }

    static int mouseId(Context context, String name) {
        InputManager input = context.getSystemService(InputManager.class);
        for (int id : input.getInputDeviceIds()) {
            InputDevice device = input.getInputDevice(id);
            if (device != null && name.equals(device.getName())) return id;
        }
        return -1;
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
        BrowserPadServer server;
        synchronized (this) {
            stopping = true;
            server = browser;
            browser = null;
            if (browserMode) browserError = finalStatus;
            browserMode = false;
        }
        if (server != null) {
            BrowserAnnouncement.refresh(this);
            closingBrowser = new Thread(server::stop, "Close browser trackpad");
            closingBrowser.start();
        }
        navigation.shutdownNow();
        if (target != null) PhoneStandby.service(this, false);
        stopMonitoring();
        padOutput = null;
        padPinch = null;
        phoneKeyboard = null;
        if (target != null) getSharedPreferences("phone_pointer", 0).edit().remove("session_requested").remove("use_hands").apply();
        if (phoneWake != null && phoneWake.isHeld()) phoneWake.release();
        if (worker != null) worker.post(() -> {
            if (motion != null) getSystemService(SensorManager.class).unregisterListener(motion);
        });
        PuckConnection local = connection;
        AdbStream activeMouse = mouse;
        if (local != null) new Thread(() -> {
            // ADB exec can keep stdin open on the receiver after the client disconnects.
            // Explicitly end the HID pipe. Also unplug a writer blocked by a lost Wi-Fi link.
            Runnable abort = () -> new Thread(() -> {
                try { local.close(); } catch (IOException ignored) { }
            }, "Disconnect old pointer").start();
            main.postDelayed(abort, 1200);
            try {
                if (activeMouse != null && !activeMouse.isClosed()) {
                    byte[] release = (PuckConnection.RELEASE + "\n").getBytes(StandardCharsets.US_ASCII);
                    activeMouse.write(release, 0, release.length);
                    byte[] drain = new byte[256];
                    while (activeMouse.read(drain, 0, drain.length) > 0) { /* wait for the receiver to exit */ }
                }
            } catch (IOException ignored) {
            } finally {
                try { local.close(); } catch (IOException ignored) { }
                main.removeCallbacks(abort);
            }
        }, "Close wrist mouse").start();
        if (thread != null) thread.quitSafely();
        announce(Phase.STOPPED, finalStatus);
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
