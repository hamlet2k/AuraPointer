package dev.aurapointer;

import android.Manifest;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;

/** A paired phone waits here, through its authenticated ADB connection, for a selector tap. */
public final class ControllerProvider extends ContentProvider {
    static final String AUTHORITY = "dev.aurapointer.prototype.controllers";
    private static final long POLL_MS = 6_000, GRACE_MS = 3_000;
    private static final Object lock = new Object();
    private static String link, command;
    private static long lastPoll, commandUntil;
    private static int stoppingMouse = -1;
    private static long stopUntil;
    private static PointerTuning reported, wanted;
    private static String reportedPhase;
    private static int editMask;
    private static long revision;
    private static Integer reportedWheel, requestedWheel;
    private static long wheelRevision;
    private static Boolean reportedReverse, requestedReverse;
    private static long reverseRevision;

    static final class PhoneProfile {
        final String session;
        final PointerTuning values;
        final Integer wheel;
        final boolean savingWheel;
        final Boolean reverse;
        PhoneProfile(String session, PointerTuning values) {
            this.session = session;
            this.values = values;
            savingWheel = requestedWheel != null;
            wheel = savingWheel ? requestedWheel : reportedWheel;
            reverse = requestedReverse != null ? requestedReverse : reportedReverse;
        }
    }

    static PhoneProfile phoneProfile() {
        synchronized (lock) {
            if (!online() || reported == null) return null;
            return new PhoneProfile(link, editMask == 0 ? reported : reported.overlay(wanted, editMask));
        }
    }

    static boolean editPhone(Context context, PhoneProfile shown, int field, int value) {
        synchronized (lock) {
            PhoneProfile current = phoneProfile();
            if (shown == null || current == null || !current.session.equals(shown.session) ||
                    !PointerService.hasMouse(context, PointerService.PHONE_MOUSE)) return false;
            wanted = field < 0 ? PointerTuning.PHONE_DEFAULT : current.values.with(field, value);
            editMask |= field < 0 ? PointerTuning.ALL : 1 << field;
            revision = SystemClock.elapsedRealtimeNanos();
            if (field < 0 && reportedReverse != null) {
                requestedReverse = false;
                reverseRevision = revision;
            }
            lock.notifyAll();
        }
        changed(context);
        return true;
    }

    private static void clearProfile() {
        reportedPhase = null;
        reported = wanted = null;
        reportedWheel = requestedWheel = null;
        reportedReverse = requestedReverse = null;
        editMask = 0;
    }

    static boolean editReverse(Context context, String session, boolean reverse) {
        synchronized (lock) {
            if (!online() || !session.equals(link) || reportedReverse == null ||
                    !PointerService.hasMouse(context, PointerService.PHONE_MOUSE)) return false;
            requestedReverse = reverse;
            reverseRevision = SystemClock.elapsedRealtimeNanos();
            lock.notifyAll();
        }
        changed(context);
        return true;
    }

    static ControllerSelector.Status mouseStatus() {
        synchronized (lock) {
            if (online()) {
                if ("HANDS".equals(reportedPhase)) return ControllerSelector.Status.HANDS;
                if ("PAUSED".equals(reportedPhase)) return ControllerSelector.Status.PAUSED;
            }
            return ControllerSelector.Status.ACTIVE;
        }
    }

    static boolean editWheel(Context context, String session, int speed) {
        synchronized (lock) {
            if (!online() || !session.equals(link) || reported == null || reportedWheel == null ||
                    speed < -7 || speed > 7 || !PointerService.hasMouse(context, PointerService.PHONE_MOUSE)) return false;
            requestedWheel = speed;
            wheelRevision = SystemClock.elapsedRealtimeNanos();
            lock.notifyAll();
        }
        changed(context);
        return true;
    }

    @Override public boolean onCreate() { return true; }

    static boolean known(Context context) {
        return context.getSharedPreferences("controllers", 0).getBoolean("phone_seen", false);
    }

    static void remember(Context context) {
        if (!known(context)) context.getSharedPreferences("controllers", 0).edit().putBoolean("phone_seen", true).apply();
    }

    static void forget(Context context) {
        synchronized (lock) {
            ControllerConnections.set(context, ControllerSelector.Source.NETWORK, false);
            context.getSharedPreferences("controllers", 0).edit().remove("phone_seen").apply();
            link = command = null;
            clearProfile();
            lock.notifyAll();
        }
        changed(context);
    }

    static boolean online() {
        return remaining() > 0;
    }

    static long remaining() {
        synchronized (lock) {
            return link == null ? 0 : Math.max(0, lastPoll + POLL_MS + GRACE_MS - SystemClock.elapsedRealtime());
        }
    }

    static boolean request(String action) {
        synchronized (lock) {
            if (!online()) return false;
            if ("start".equals(action)) stoppingMouse = -1;
            command = action;
            commandUntil = SystemClock.elapsedRealtime() + POLL_MS + GRACE_MS;
            lock.notifyAll();
            return true;
        }
    }

    static void stopTracking(Context context) {
        synchronized (lock) {
            stoppingMouse = PointerService.mouseId(context, PointerService.PHONE_MOUSE);
            stopUntil = SystemClock.elapsedRealtime() + 20000;
            // Also cancel a pending start, or a controller that is still connecting.
            request("stop");
        }
    }

    private static boolean stopping(Context context) {
        if (stoppingMouse < 0) return false;
        if (SystemClock.elapsedRealtime() < stopUntil &&
                PointerService.mouseId(context, PointerService.PHONE_MOUSE) == stoppingMouse) return true;
        stoppingMouse = -1;
        return false;
    }

    @Override public Bundle call(String method, String id, Bundle extras) {
        Context context = getContext();
        context.enforceCallingPermission(Manifest.permission.DUMP, "An authorized debugging connection is required");
        if ("releasePuck".equals(method)) {
            boolean available = AuraHardware.isPuck() && !ControllerConnections.removed(context, ControllerSelector.Source.NETWORK)
                    && !PointerService.hasMouse(context, PointerService.PHONE_MOUSE)
                    && !PointerService.hasLegacyMouse(context);
            if (available && PointerService.session.started()) context.stopService(new Intent(context, PointerService.class));
            Bundle reply = new Bundle();
            // The service may already be stopping while its exclusive mouse lock is still held.
            reply.putBoolean("released", available);
            return reply;
        }
        if ("keyboardClip".equals(method)) {
            boolean activeMouse = PointerService.hasMouse(context, PointerService.PHONE_MOUSE)
                    || (PointerService.browserMode && PointerService.hasMouse(context, PointerService.WEB_MOUSE));
            if (!AuraHardware.isPuck() || !activeMouse
                    || id == null || id.length() > PhoneKeyboard.LIMIT * 6) throw new IllegalArgumentException();
            String text = new String(android.util.Base64.decode(id, android.util.Base64.NO_WRAP),
                    java.nio.charset.StandardCharsets.UTF_8);
            if (text.isEmpty() || text.length() > PhoneKeyboard.LIMIT) throw new IllegalArgumentException();
            android.content.ClipData clip = android.content.ClipData.newPlainText("Aura Pointer", text);
            android.os.PersistableBundle flags = new android.os.PersistableBundle();
            flags.putBoolean("android.content.extra.IS_SENSITIVE", true);
            clip.getDescription().setExtras(flags);
            context.getSystemService(android.content.ClipboardManager.class).setPrimaryClip(clip);
            Bundle copied = new Bundle();
            copied.putBoolean("copied", true);
            return copied;
        }
        if (!AuraHardware.isPuck() || id == null || !id.matches("[a-f0-9-]{36}_[a-f0-9-]{36}"))
            throw new IllegalArgumentException("Invalid controller");
        Bundle result = new Bundle();
        synchronized (lock) {
            if ("leave".equals(method)) {
                if (id.equals(link)) {
                    link = command = null;
                    clearProfile();
                    lock.notifyAll();
                    changed(context);
                }
            } else if ("poll".equals(method)) {
                if (ControllerConnections.removed(context, ControllerSelector.Source.NETWORK)) {
                    result.putString("action", extras != null && extras.containsKey("profile") ? "stop" : "busy");
                    return result;
                }
                // A phone may reopen its screen before its previous wait has finished.
                // Transfer availability immediately, and ignore a late leave from the old screen.
                boolean samePhone = link != null && link.regionMatches(0, id, 0, 36);
                if (online() && !samePhone) {
                    result.putString("action", "busy");
                    return result;
                }
                boolean joined = !online() || !id.equals(link);
                if (!samePhone || !online()) command = null;
                if (joined) clearProfile();
                link = id;
                lastPoll = SystemClock.elapsedRealtime();
                PointerTuning profile = extras == null ? null : PointerTuning.parse(extras.getString("profile"));
                boolean profileChanged = !java.util.Objects.equals(reported, profile);
                if (profile == null) clearProfile();
                else {
                    reported = profile;
                    String phase = extras.getString("phase");
                    profileChanged |= !java.util.Objects.equals(reportedPhase, phase);
                    reportedPhase = phase;
                    int wheel = extras.getInt("wheel", 8);
                    Integer nextWheel = wheel >= -7 && wheel <= 7 ? wheel : null;
                    profileChanged |= !java.util.Objects.equals(reportedWheel, nextWheel);
                    reportedWheel = nextWheel;
                    int reverse = extras.getInt("reverse", -1);
                    Boolean nextReverse = reverse == 0 || reverse == 1 ? Boolean.valueOf(reverse == 1) : null;
                    profileChanged |= !java.util.Objects.equals(reportedReverse, nextReverse);
                    reportedReverse = nextReverse;
                    if (requestedReverse != null && (reportedReverse == null || extras.getLong("reverseAck", 0) == reverseRevision)) {
                        requestedReverse = null;
                        profileChanged = true;
                    }
                    if (requestedWheel != null && extras.getLong("wheelAck", 0) == wheelRevision) {
                        requestedWheel = null;
                        profileChanged = true;
                    }
                    if (editMask != 0 && extras.getLong("ack", 0) == revision) {
                        editMask = 0;
                        profileChanged = true;
                    }
                }
                if (joined) {
                    lock.notifyAll();
                    remember(context);
                    changed(context);
                } else if (profileChanged) changed(context);
                long until = lastPoll + POLL_MS;
                try {
                    long left;
                    while (id.equals(link) && command == null && !stopping(context) && editMask == 0 && requestedWheel == null && requestedReverse == null &&
                            (left = until - SystemClock.elapsedRealtime()) > 0)
                        lock.wait(left);
                } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                String action = ControllerConnections.removed(context, ControllerSelector.Source.NETWORK) ? "stop" : "wait";
                if (id.equals(link)) {
                    if (stopping(context)) action = "stop";
                    else if (command != null && SystemClock.elapsedRealtime() < commandUntil) action = command;
                    else if (editMask != 0)
                        action = "tune-" + revision + "-" + editMask + "-" + wanted.encode();
                    else if (requestedWheel != null) action = "wheel-" + wheelRevision + "-" + (requestedWheel + 7);
                    else if (requestedReverse != null) action = "reverse-" + reverseRevision + "-" + (requestedReverse ? 1 : 0);
                    command = null;
                }
                result.putString("action", action);
            } else throw new IllegalArgumentException("Unknown operation");
        }
        return result;
    }

    private static void changed(Context context) {
        context.sendBroadcast(new Intent(PointerService.CHANGED).setPackage(context.getPackageName()));
    }

    @Override public String getType(Uri uri) { return null; }
    @Override public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) { throw new UnsupportedOperationException(); }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) { throw new UnsupportedOperationException(); }
}
