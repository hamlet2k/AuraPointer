package dev.aurapointer;

import android.content.Intent;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

/** The puck shows this picker once a paired phone has checked in. Only a registered mouse is selected. */
final class ControllerSelector extends LinearLayout {
    private enum Choice { PHONE, PUCK, STOP }
    private final SettingsActivity screen;
    private final RadioGroup choices;
    private final RadioButton puck, phone;
    private final Runnable refresh;
    private Choice pending;
    private long deadline;
    private boolean sent, ticking;
    private String failure;
    private boolean observing;
    private boolean probing, localReady;
    private long nextProbe;
    private int generation;
    private final ContentObserver wireless = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) {
            forgetProbe();
            refresh.run();
        }
    };

    ControllerSelector(SettingsActivity screen, Bundle state, Runnable refresh) {
        super(screen);
        this.screen = screen;
        this.refresh = refresh;
        setOrientation(VERTICAL);
        setVisibility(GONE);
        TextView heading = new TextView(screen);
        heading.setText("Track with");
        heading.setTextSize(16);
        heading.setAccessibilityHeading(true);
        addView(heading);
        choices = new RadioGroup(screen);
        choices.setOrientation(HORIZONTAL);
        addView(choices);
        puck = option("Aura puck", Choice.PUCK);
        phone = option("Phone", Choice.PHONE);
        if (state != null && state.containsKey("switch_to")) {
            pending = Choice.valueOf(state.getString("switch_to"));
            deadline = state.getLong("switch_deadline");
            sent = state.getBoolean("switch_sent");
        }
    }

    private RadioButton option(String label, Choice choice) {
        RadioButton button = new RadioButton(screen);
        button.setId(View.generateViewId());
        button.setText(label);
        button.setMinHeight(Math.round(48 * getResources().getDisplayMetrics().density));
        choices.addView(button, new RadioGroup.LayoutParams(0, -2, 1));
        button.setOnClickListener(v -> choose(choice));
        return button;
    }

    void choosePhoneStop() { choose(Choice.STOP); }
    boolean switching() { return pending != null; }

    private void choose(Choice choice) {
        if (pending != null) return;
        boolean phoneActive = PointerService.hasMouse(screen, PointerService.PHONE_MOUSE);
        boolean puckSession = PointerService.session.started();
        if ((choice == Choice.PHONE && phoneActive) || (choice == Choice.PUCK && puckSession)) return;
        if (choice == Choice.PHONE && !ControllerProvider.online()) { refresh.run(); return; }
        if (phoneActive && !ControllerProvider.request("stop")) { refresh.run(); return; }
        pending = choice;
        deadline = SystemClock.elapsedRealtime() + 35_000;
        failure = null;
        PointerService.clearStoppedMessage();
        sent = choice == Choice.STOP;
        if (choice == Choice.PHONE && puckSession)
            screen.stopService(new Intent(screen, PointerService.class));
        refresh.run();
    }

    private void advance(boolean phoneMouse, boolean puckMouse, boolean puckSession) {
        if (pending == null) return;
        long now = SystemClock.elapsedRealtime();
        if ((pending == Choice.PHONE && phoneMouse) || (pending == Choice.PUCK && puckMouse)
                || (pending == Choice.STOP && !phoneMouse)) {
            pending = null;
        } else if (now >= deadline) {
            failure = "Couldn’t switch controllers. Check the connection and choose again.";
            pending = null;
        } else if (sent && pending == Choice.PUCK && !puckSession && !PointerService.session.message.isEmpty()) {
            failure = PointerService.session.message;
            pending = null;
        } else if (!sent) {
            // Transfer the user's request immediately. The destination waits on the
            // receiver's exclusive lock even if this activity loses focus during teardown.
            if (pending == Choice.PHONE) sent = ControllerProvider.request("start");
            else {
                screen.startForegroundService(new Intent(screen, PointerService.class).setAction(PointerService.HANDOFF));
                sent = true;
            }
        }
    }

    void render(boolean paired, boolean peer, boolean legacy, TextView status, TextView detail, Button run) {
        if (peer) ControllerProvider.remember(screen); // Also recognize a phone running an earlier build.
        if (!ControllerProvider.known(screen)) { setVisibility(GONE); return; }
        setVisibility(VISIBLE);
        if (ticking && !observing) {
            try {
                screen.getContentResolver().registerContentObserver(Settings.Global.getUriFor("adb_wifi_enabled"), false, wireless);
                observing = true;
            } catch (SecurityException ignored) { }
        }
        boolean puckMouse = PointerService.hasMouse(screen, PointerService.MOUSE);
        boolean local = PointerService.session.started();
        boolean online = ControllerProvider.online();
        int wirelessState;
        try { wirelessState = Settings.Global.getInt(screen.getContentResolver(), "adb_wifi_enabled", -1); }
        catch (SecurityException unavailable) { wirelessState = -1; }
        boolean needsProbe = paired && wirelessState < 0 && !online && !peer && !local && !puckMouse;
        if (ticking && needsProbe) probeLocalPairing();
        boolean debugging = wirelessState == 1 || (wirelessState < 0 && (online || peer || local || localReady));
        advance(peer, puckMouse, local);
        if (peer) choices.check(phone.getId());
        else if (puckMouse) choices.check(puck.getId());
        else choices.clearCheck();
        phone.setText(online || peer ? "Phone" : "Phone · offline");
        phone.setEnabled(pending == null && !legacy && online);
        puck.setEnabled(pending == null && !legacy && paired && (debugging || puckMouse) && (!peer || online));
        if (pending != null) {
            status.setText(pending == Choice.STOP ? "Stopping phone pointer…" :
                    pending == Choice.PHONE ? "Switching to phone…" : "Switching to Aura puck…");
            detail.setText("");
            run.setVisibility(GONE);
        } else if (peer) {
            status.setText("Tracking with phone");
            detail.setText(online ? "Use the phone trackpad to click, drag or scroll."
                    : "Open the updated Aura Pointer on the phone to switch here.");
            run.setText("Stop phone pointer");
            run.setEnabled(online);
        } else if (!local && !legacy) {
            if (failure != null) detail.setText(failure);
            else if (needsProbe && probing && !localReady) detail.setText("Checking the puck connection…");
            else if (paired && !debugging) detail.setText("Check Wireless debugging and the saved pairing on the Aura.");
            else if (!online) detail.setText("Open Aura Pointer on your paired phone to bring it online.");
            else if (PointerService.session.message.isEmpty()) detail.setText("Choose the device you want to point with.");
            if (paired) {
                if (PointerService.session.message.isEmpty()) status.setText("Choose a controller");
                run.setVisibility(GONE);
            }
        }
        if (ticking) {
            removeCallbacks(refresh);
            if (pending != null) postDelayed(refresh, 250);
            else if (online) postDelayed(refresh, ControllerProvider.remaining() + 100);
            else if (needsProbe && !probing) postDelayed(refresh, Math.max(100, nextProbe - SystemClock.elapsedRealtime()));
        }
    }

    // Some Android versions hide the Wireless debugging switch from ordinary apps.
    // In that case check the saved local pairing without creating a mouse.
    private void probeLocalPairing() {
        if (probing || SystemClock.elapsedRealtime() < nextProbe) return;
        probing = true;
        int ticket = generation;
        new Thread(() -> {
            boolean ready = false;
            try (PuckConnection connection = new PuckConnection()) {
                int port = PuckConnection.connectionPort(screen.getApplicationContext());
                if (port > 0) { connection.connect(port); ready = true; }
            } catch (Exception unavailable) { }
            final boolean result = ready;
            screen.runOnUiThread(() -> {
                if (!ticking || ticket != generation) return;
                localReady = result;
                probing = false;
                nextProbe = SystemClock.elapsedRealtime() + 10_000;
                refresh.run();
            });
        }, "Check puck availability").start();
    }

    private void forgetProbe() {
        generation++;
        probing = localReady = false;
        nextProbe = 0;
    }

    void listen(boolean active) {
        ticking = active;
        if (!active) {
            removeCallbacks(refresh);
            if (observing) screen.getContentResolver().unregisterContentObserver(wireless);
            observing = false;
            forgetProbe();
        }
    }

    void save(Bundle state) {
        if (pending == null) return;
        state.putString("switch_to", pending.name());
        state.putLong("switch_deadline", deadline);
        state.putBoolean("switch_sent", sent);
    }
}
