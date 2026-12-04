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

    @Override public boolean onCreate() { return true; }

    static boolean known(Context context) {
        return context.getSharedPreferences("controllers", 0).getBoolean("phone_seen", false);
    }

    static void remember(Context context) {
        if (!known(context)) context.getSharedPreferences("controllers", 0).edit().putBoolean("phone_seen", true).apply();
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
            command = action;
            commandUntil = SystemClock.elapsedRealtime() + POLL_MS + GRACE_MS;
            lock.notifyAll();
            return true;
        }
    }

    @Override public Bundle call(String method, String id, Bundle extras) {
        Context context = getContext();
        context.enforceCallingPermission(Manifest.permission.DUMP, "An authorized debugging connection is required");
        if (!AuraHardware.isPuck() || id == null || !id.matches("[a-f0-9-]{36}_[a-f0-9-]{36}"))
            throw new IllegalArgumentException("Invalid controller");
        Bundle result = new Bundle();
        synchronized (lock) {
            if ("leave".equals(method)) {
                if (id.equals(link)) {
                    link = command = null;
                    lock.notifyAll();
                    changed(context);
                }
            } else if ("poll".equals(method)) {
                // A phone may reopen its screen before its previous wait has finished.
                // Transfer availability immediately, and ignore a late leave from the old screen.
                boolean samePhone = link != null && link.regionMatches(0, id, 0, 36);
                if (online() && !samePhone) {
                    result.putString("action", "busy");
                    return result;
                }
                boolean joined = !online() || !id.equals(link);
                if (!samePhone || !online()) command = null;
                link = id;
                lastPoll = SystemClock.elapsedRealtime();
                if (joined) {
                    lock.notifyAll();
                    remember(context);
                    changed(context);
                }
                long until = lastPoll + POLL_MS;
                try {
                    long left;
                    while (id.equals(link) && command == null && (left = until - SystemClock.elapsedRealtime()) > 0)
                        lock.wait(left);
                } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                String action = "wait";
                if (id.equals(link)) {
                    if (command != null && SystemClock.elapsedRealtime() < commandUntil) action = command;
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
