package dev.aurapointer;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import java.util.UUID;

/** Keeps a paired phone selectable while its controls are open or its pointer session is running. */
final class PhoneStandby extends Thread {
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static volatile PhoneStandby current;
    private static SettingsActivity screen;
    private static boolean serving;
    private final Context app;
    private final String address;
    private final UUID phoneId;
    private final UUID sessionId = UUID.randomUUID();

    private PhoneStandby(Context context, String address) {
        super("Phone controller standby");
        this.app = context.getApplicationContext();
        this.address = address;
        android.content.SharedPreferences prefs = app.getSharedPreferences("phone_pointer", 0);
        String saved = prefs.getString("controller_id", null);
        phoneId = saved == null ? UUID.randomUUID() : UUID.fromString(saved);
        if (saved == null) prefs.edit().putString("controller_id", phoneId.toString()).apply();
    }

    static void screen(SettingsActivity activity, boolean visible) {
        if (visible) screen = activity;
        else if (screen == activity) screen = null;
        update(activity);
    }

    static void service(Context context, boolean running) {
        serving = running;
        update(context);
    }

    static void update(Context context) {
        RemoteTarget target = RemoteTarget.active(context);
        String next = (screen != null || serving) && target != null ? target.address : null;
        PhoneStandby old = current;
        if (old != null && old.address.equals(next)) return;
        current = null;
        if (old != null) old.interrupt();
        if (next != null) {
            current = new PhoneStandby(context, next);
            current.start();
        }
    }

    @Override public void run() {
        Runnable timeout = this::interrupt;
        PointerSettings settings = new PointerSettings(app);
        long acknowledged = 0, wheelAck = 0, reverseAck = 0;
        Integer lastWheel = null;
        int discoveredPort = 0;
        while (current == this) {
            RemoteTarget target = RemoteTarget.active(app);
            if (target == null || !address.equals(target.address)) return;
            try (PuckConnection connection = new PuckConnection(target)) {
                int port = discoveredPort == 0 ? target.port : discoveredPort;
                discoveredPort = 0;
                try {
                    connection.connect(port);
                } catch (java.io.IOException | io.github.muntashirakon.adb.AdbPairingRequiredException stale) {
                    if (current == this) discoveredPort = AuraPortDiscovery.find(app, address);
                    throw stale;
                }
                if (port != target.port && current == this) target.rememberPort(app, port);
                try {
                    while (current == this) {
                        main.postDelayed(timeout, 14_000);
                        String action;
                        try {
                            PointerTuning profile = PointerService.ownsPhoneMouse() ? settings.profile() : null;
                            Integer wheel = null;
                            if (profile != null) {
                                try { wheel = connection.speed(PuckConnection.Speed.MOUSE_SCROLL); }
                                catch (Exception unavailable) { if (current != this) break; }
                            }
                            if (wheel != null && !wheel.equals(lastWheel) && current == this)
                                app.sendBroadcast(new Intent(PointerService.CHANGED).setPackage(app.getPackageName())
                                        .putExtra("mouse_scroll", wheel.intValue()).putExtra("receiver", address));
                            lastWheel = wheel;
                            action = connection.controllerAction(false, phoneId, sessionId, profile, acknowledged, wheel, wheelAck, settings.reverseScroll(), reverseAck);
                        }
                        finally { main.removeCallbacks(timeout); }
                        if (action.startsWith("tune-")) {
                            String[] parts = action.split("-");
                            long revision = Long.parseLong(parts[1]);
                            int mask = Integer.parseInt(parts[2]);
                            PointerTuning edit = PointerTuning.parse(parts[3]);
                            if (current == this && PointerService.ownsPhoneMouse() && acknowledged != revision &&
                                    edit != null && mask > 0 && mask <= PointerTuning.ALL) {
                                settings.applyTuning(edit, mask);
                                acknowledged = revision;
                            }
                        } else if (action.startsWith("wheel-")) {
                            String[] parts = action.split("-");
                            long revision = Long.parseLong(parts[1]);
                            int speed = Integer.parseInt(parts[2]) - 7;
                            if (current == this && PointerService.ownsPhoneMouse() && revision != wheelAck) {
                                try { connection.setSpeed(PuckConnection.Speed.MOUSE_SCROLL, speed); }
                                finally { wheelAck = revision; }
                            }
                        } else if (action.startsWith("reverse-")) {
                            String[] parts = action.split("-");
                            long revision = Long.parseLong(parts[1]);
                            if (current == this && PointerService.ownsPhoneMouse() && reverseAck != revision) {
                                settings.setReverseScroll("1".equals(parts[2]));
                                reverseAck = revision;
                            }
                        } else if ("busy".equals(action)) Thread.sleep(3_000);
                        else if (!"wait".equals(action)) main.post(() -> apply(action));
                    }
                } finally {
                    if (current != this) {
                        Thread.interrupted();
                        main.postDelayed(timeout, 1_500);
                        try { connection.controllerAction(true, phoneId, sessionId, null, 0, null, 0, false, 0); }
                        finally { main.removeCallbacks(timeout); }
                    }
                }
            } catch (Exception unavailable) {
                if (current != this) return;
                Thread.interrupted();
                try { Thread.sleep(3_000); } catch (InterruptedException ignored) {}
            }
        }
    }

    private void apply(String action) {
        if (current != this) return;
        if ("start".equals(action) && screen != null && !PointerService.session.started()) screen.startPhonePointer();
        if ("stop".equals(action) && PointerService.session.started())
            app.stopService(new Intent(app, PointerService.class));
    }
}
