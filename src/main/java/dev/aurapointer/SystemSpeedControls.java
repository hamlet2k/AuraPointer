package dev.aurapointer;

import android.content.Context;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import io.github.muntashirakon.adb.AdbPairingRequiredException;
import java.util.Arrays;

/** Receiver-wide OS settings, scoped to the currently displayed controller. */
final class SystemSpeedControls extends LinearLayout {
    private final String phoneSession;
    private final boolean puck;
    private final PuckConnection.Speed[] keys;
    private final StepSlider[] sliders;
    private final TextView[] numbers;
    private final TextView status;
    private final Button save;
    private final android.widget.Switch reverseScroll;
    private Boolean originalReverse;
    private int[] original;
    private boolean busy, attached, observing;
    private Integer awaitingWheel;
    private int generation;
    private final ContentObserver observer = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) { reloadIfClean(); }
    };

    SystemSpeedControls(Context context, ControllerProvider.PhoneProfile phone) {
        super(context);
        puck = AuraHardware.isPuck();
        phoneSession = phone == null ? null : phone.session;
        boolean builtIn = puck && phone == null;
        keys = builtIn ? new PuckConnection.Speed[]{PuckConnection.Speed.PUCK_THUMB, PuckConnection.Speed.PUCK_SCROLL}
                : new PuckConnection.Speed[]{PuckConnection.Speed.MOUSE_SCROLL};
        sliders = new StepSlider[keys.length];
        numbers = new TextView[keys.length];
        setOrientation(VERTICAL);
        setPadding(0, dp(16), 0, 0);
        TextView heading = text("Aura system speeds", 19);
        heading.setCompoundDrawablesRelative(ControllerUi.icon(context,R.drawable.ic_nav_display,19,context.getColor(R.color.muted)),null,null,null);
        heading.setCompoundDrawablePadding(dp(8));
        heading.setAccessibilityHeading(true);
        heading.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        TextView description = text(builtIn ? "These speeds affect the puck’s built-in touchpad across Aura apps."
                : "Scrolling changes across Aura apps and is shared with other mice connected to the Aura.", 14);
        description.setTextColor(context.getColor(R.color.muted));
        description.setPadding(0, dp(4), 0, dp(6));
        LinearLayout speedRows=new LinearLayout(context);
        speedRows.setOrientation(VERTICAL);
        addView(speedRows);
        for (int i = 0; i < keys.length; i++) {
            LinearLayout cell=new LinearLayout(context);
            cell.setOrientation(VERTICAL);
            speedRows.addView(cell,-1,-2);
            String name = keys[i] == PuckConnection.Speed.PUCK_THUMB ? "Puck thumb speed"
                    : builtIn ? "Puck scrolling speed" : "Mouse scrolling speed";
            LinearLayout row = new LinearLayout(context);
            row.setPadding(0, dp(6), 0, 0);
            cell.addView(row);
            TextView title = new TextView(context);
            title.setText(name);
            title.setTextSize(17);
            row.addView(title, new LayoutParams(0, -2, 1));
            TextView number = numbers[i] = new TextView(context);
            number.setTextColor(context.getColor(R.color.mint));
            row.addView(number);
            StepSlider bar = sliders[i] = new StepSlider(context, name, -7, 7, 0,
                    value -> number.setText(Integer.toString(value)), value -> saveVisibility());
            bar.setEditable(false);
            number.setText("—");
            cell.addView(bar);
        }
        speedRows.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            boolean sideBySide=keys.length>1 && r-l>=dp(525);
            if (sideBySide==(speedRows.getOrientation()==HORIZONTAL)) return;
            speedRows.setOrientation(sideBySide ? HORIZONTAL : VERTICAL);
            for (int i=0;i<speedRows.getChildCount();i++) {
                LayoutParams bounds=new LayoutParams(sideBySide ? 0 : -1,-2,sideBySide ? 1 : 0);
                if (sideBySide && i>0) bounds.setMarginStart(dp(16));
                speedRows.getChildAt(i).setLayoutParams(bounds);
            }
        });
        reverseScroll = builtIn ? new android.widget.Switch(context) : null;
        if (builtIn) {
            reverseScroll.setText("Reverse scroll direction");
            reverseScroll.setMinimumHeight(dp(48));
            reverseScroll.setVisibility(GONE);
            reverseScroll.setOnCheckedChangeListener((button, checked) -> {
                if (button.isEnabled()) saveVisibility();
            });
            addView(reverseScroll);
        }
        status = text("", 14);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        save = new Button(context);
        save.setAllCaps(false);
        save.setOnClickListener(v -> {
            if (phoneSession == null) sync(original != null);
            else if (ControllerProvider.editWheel(context, phoneSession, sliders[0].getProgress())) {
                awaitingWheel = sliders[0].getProgress();
                remote(ControllerProvider.phoneProfile());
            } else message("The phone disconnected. Reconnect it to save.");
        });
        LayoutParams bounds = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        bounds.topMargin = dp(8);
        addView(save, bounds);
        save.setVisibility(GONE);
        if (phone != null) remote(phone);
    }

    private TextView text(String label, int size) {
        TextView view = new TextView(getContext());
        view.setText(label);
        view.setTextSize(size);
        addView(view);
        return view;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private int[] requested() {
        int[] values = new int[sliders.length];
        for (int i = 0; i < sliders.length; i++) values[i] = sliders[i].getProgress();
        return values;
    }

    private boolean changed() {
        return original != null && (!Arrays.equals(original, requested())
                || (originalReverse != null && reverseScroll.isChecked() != originalReverse));
    }

    private void saveVisibility() {
        message("");
        save.setVisibility(changed() ? VISIBLE : GONE);
    }

    private void message(String text) {
        status.setText(text);
        status.setVisibility(text.isEmpty() ? GONE : VISIBLE);
    }

    private void display(int[] actual, String text, boolean retry) {
        original = actual;
        for (int i = 0; i < sliders.length; i++) {
            sliders[i].setEditable(actual != null);
            if (actual != null) sliders[i].setProgress(actual[i]);
            else numbers[i].setText("—");
        }
        if (reverseScroll != null) {
            reverseScroll.setEnabled(false);
            reverseScroll.setVisibility(originalReverse != null ? VISIBLE : GONE);
            if (originalReverse != null) reverseScroll.setChecked(originalReverse);
            reverseScroll.setEnabled(actual != null && originalReverse != null);
        }
        message(text);
        save.setText(retry ? "Reload speeds" : "Save on Aura");
        save.setVisibility(retry ? VISIBLE : GONE);
    }

    void remote(ControllerProvider.PhoneProfile phone) {
        if (phoneSession == null || phone == null || !phoneSession.equals(phone.session)) return;
        if (phone.savingWheel) {
            sliders[0].setEditable(false);
            save.setVisibility(GONE);
            message("Saving on Aura…");
        } else if (phone.wheel == null) {
            display(null, "Waiting for the Aura’s mouse scrolling speed.", false);
        } else if (awaitingWheel != null || original == null || !changed() || original[0] != phone.wheel) {
            String result = awaitingWheel == null ? "" : awaitingWheel.equals(phone.wheel)
                    ? "Saved on Aura" : "Couldn’t save. The current Aura value is shown.";
            awaitingWheel = null;
            if (original == null || !Arrays.equals(original, new int[]{phone.wheel}) || !sliders[0].isEnabled() || !result.isEmpty())
                display(new int[]{phone.wheel}, result, false);
        }
    }

    void phoneWheel(int actual) {
        if (!puck && !busy && actual >= -7 && actual <= 7 && (original == null || (!changed() && original[0] != actual)))
            display(new int[]{actual}, "", false);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        if (puck && phoneSession == null) {
            try {
                for (PuckConnection.Speed key : keys) getContext().getContentResolver().registerContentObserver(
                        Settings.System.getUriFor(key.key), false, observer);
                getContext().getContentResolver().registerContentObserver(Settings.System.getUriFor(PuckConnection.PUCK_REVERSE), false, observer);
                getContext().getContentResolver().registerContentObserver(Settings.Global.getUriFor("adb_wifi_enabled"), false, observer);
                observing = true;
            } catch (SecurityException unavailable) { getContext().getContentResolver().unregisterContentObserver(observer); }
        }
        reloadIfClean();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE && attached) reloadIfClean();
    }

    @Override protected void onDetachedFromWindow() {
        attached = false;
        generation++;
        busy = false;
        if (observing) getContext().getContentResolver().unregisterContentObserver(observer);
        observing = false;
        super.onDetachedFromWindow();
    }

    private void reloadIfClean() {
        if (attached && getWindowVisibility() == VISIBLE && phoneSession == null && !busy && !changed()) sync(false);
    }

    private void sync(boolean write) {
        if (busy || !attached) return;
        Context context = getContext().getApplicationContext();
        RemoteTarget target = RemoteTarget.active(context);
        if (!RemoteTarget.ready(context)) {
            display(null, puck ? "Pair this puck to adjust its system speeds." : "Pair with an Aura to adjust system speeds.", false);
            return;
        }
        if (puck && PairActivity.wirelessOff(context)) {
            display(null,"Turn on Wireless debugging to read the puck’s system speeds.",false);
            return;
        }
        final int ticket = ++generation;
        int[] before = original, edits = requested();
        Boolean reversed = originalReverse;
        boolean desiredReverse = reverseScroll != null && reverseScroll.isChecked();
        if (reverseScroll != null) reverseScroll.setEnabled(false);
        busy = true;
        for (StepSlider slider : sliders) slider.setEditable(false);
        save.setVisibility(GONE);
        message(write ? "Saving on Aura…" : "Reading from Aura…");
        new Thread(() -> {
            try (PuckConnection peer = target == null ? new PuckConnection() : new PuckConnection(target)) {
                int port = target == null ? PuckConnection.connectionPort(context) : target.port;
                try { peer.connect(port); }
                catch (java.io.IOException | AdbPairingRequiredException stale) {
                    peer.close();
                    int current = PuckConnection.replacementPort(context,target,port);
                    if (current == 0) throw stale;
                    peer.connect(current);
                    if (target != null) target.rememberPort(context,current);
                    else context.getSharedPreferences("local_pairing",0).edit().putInt("port",current).apply();
                }
                int[] actual = new int[keys.length];
                for (int i = 0; i < keys.length; i++) {
                    if (write && before != null && before[i] != edits[i]) peer.setSpeed(keys[i], edits[i]);
                    actual[i] = peer.speed(keys[i]);
                }
                if (write && reversed != null && reversed != desiredReverse) peer.setPuckScrollReversed(desiredReverse);
                Boolean direction = reverseScroll == null ? null : peer.puckScrollReversed();
                context.getMainExecutor().execute(() -> finish(ticket, actual, direction, write ? "Saved on Aura" : ""));
            } catch (Exception unavailable) {
                context.getMainExecutor().execute(() -> finish(ticket, null, null, "Couldn’t read the system speeds. Check the Aura connection, then reload."));
            }
        }, "Aura system speeds").start();
    }

    private void finish(int ticket, int[] values, Boolean reversed, String message) {
        if (!attached || ticket != generation) return;
        busy = false;
        originalReverse = reversed;
        display(values, message, values == null);
    }
}
