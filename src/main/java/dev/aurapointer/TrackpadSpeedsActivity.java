package dev.aurapointer;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import io.github.muntashirakon.adb.AdbPairingRequiredException;

/** Edit the same receiver settings as the XR Settings app. Read first and save only edited values. */
public final class TrackpadSpeedsActivity extends Activity {
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private PuckConnection.Speed[] keys;
    private SeekBar[] sliders;
    private TextView[] labels;
    private int[] original;
    private TextView status;
    private Button save;
    private boolean busy;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        boolean puck = AuraHardware.isPuck();
        keys = puck ? new PuckConnection.Speed[]{PuckConnection.Speed.PUCK_THUMB, PuckConnection.Speed.PUCK_SCROLL}
                : new PuckConnection.Speed[]{PuckConnection.Speed.MOUSE_SCROLL};
        sliders = new SeekBar[keys.length];
        labels = new TextView[keys.length];
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int inset = Math.round(20 * getResources().getDisplayMetrics().density);
        page.setPadding(inset, inset, inset, inset);
        page.addView(new ScreenHeader(this, "Aura system speeds"));
        TextView hint = new TextView(this);
        hint.setText(puck ? "Adjust the built-in puck trackpad across apps."
                : "The phone sends mouse-wheel input. This changes scroll speed for mice on the paired Aura.");
        page.addView(hint);
        for (int i = 0; i < keys.length; i++) {
            String label = keys[i] == PuckConnection.Speed.PUCK_THUMB ? "Puck thumb speed"
                    : puck ? "Puck scrolling speed" : "Mouse scrolling speed";
            TextView value = labels[i] = new TextView(this);
            value.setPadding(0, inset, 0, 0);
            value.setText(label);
            page.addView(value);
            SeekBar bar = sliders[i] = new SeekBar(this);
            bar.setContentDescription(label);
            bar.setMin(-7);
            bar.setMax(7);
            bar.setMinimumHeight(Math.round(48 * getResources().getDisplayMetrics().density));
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar slider, int progress, boolean fromUser) {
                    value.setText(label + "  " + progress);
                    if (fromUser) save.setEnabled(changed());
                }
                @Override public void onStartTrackingTouch(SeekBar slider) {}
                @Override public void onStopTrackingTouch(SeekBar slider) {}
            });
            page.addView(bar);
        }
        status = new TextView(this);
        status.setAccessibilityLiveRegion(TextView.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.addView(status);
        save = new Button(this);
        save.setOnClickListener(v -> sync(original != null));
        page.addView(save);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(page);
        setContentView(scroll);
    }

    @Override protected void onStart() {
        super.onStart();
        if (!busy && !changed()) sync(false);
    }

    private boolean changed() {
        if (original != null) for (int i = 0; i < keys.length; i++)
            if (original[i] != sliders[i].getProgress()) return true;
        return false;
    }

    private void sync(boolean write) {
        busy = true;
        int[] before = original;
        int[] requested = new int[keys.length];
        for (int i = 0; i < keys.length; i++) {
            requested[i] = sliders[i].getProgress();
            sliders[i].setEnabled(false);
        }
        save.setText("Save on Aura");
        save.setEnabled(false);
        status.setText(write ? "Saving on Aura…" : "Reading from Aura…");
        RemoteTarget target = RemoteTarget.active(this);
        io.execute(() -> {
            try {
                if (!AuraHardware.isPuck() && target == null) throw new IllegalStateException();
                try (PuckConnection peer = target == null ? new PuckConnection() : new PuckConnection(target.address)) {
                    int port = target == null ? PuckConnection.connectionPort(this) : target.port;
                    try { peer.connect(port); }
                    catch (java.io.IOException | AdbPairingRequiredException stale) {
                        if (target == null) throw stale;
                        peer.close();
                        int current = AuraPortDiscovery.find(this, target.address);
                        if (current == 0 || current == port) throw stale;
                        peer.connect(current);
                        target.rememberPort(this, current);
                    }
                    int[] actual = new int[keys.length];
                    for (int i = 0; i < keys.length; i++) {
                        if (write && before[i] != requested[i]) peer.setSpeed(keys[i], requested[i]);
                        actual[i] = peer.speed(keys[i]);
                    }
                    runOnUiThread(() -> display(actual, write ? "Saved on Aura" : ""));
                }
            } catch (Exception unavailable) {
                runOnUiThread(() -> display(null, "Couldn’t read the Aura settings. Check pairing and Wireless debugging, then reload."));
            }
        });
    }

    private void display(int[] actual, String message) {
        if (isDestroyed() || isFinishing()) return;
        busy = false;
        original = actual;
        for (int i = 0; i < keys.length; i++) {
            if (actual != null) {
                sliders[i].setProgress(actual[i]);
                labels[i].setText(sliders[i].getContentDescription() + "  " + actual[i]);
            }
            sliders[i].setEnabled(actual != null);
        }
        status.setText(message);
        save.setText(actual == null ? "Reload" : "Save on Aura");
        save.setEnabled(actual == null);
    }

    @Override protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }
}
