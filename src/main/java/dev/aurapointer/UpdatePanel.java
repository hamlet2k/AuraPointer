package dev.aurapointer;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

final class UpdatePanel extends LinearLayout {
    private final Activity owner;
    private final SharedPreferences cache;
    private final TextView status;
    private final Button check;
    private final Button download;
    private boolean checking;
    private boolean failed;

    UpdatePanel(Activity owner) {
        super(owner);
        this.owner = owner;
        cache = owner.getSharedPreferences("release_updates", Context.MODE_PRIVATE);
        setOrientation(VERTICAL);
        ControllerUi.line(this);
        LinearLayout row = new LinearLayout(owner);
        row.setPadding(0, ControllerUi.dp(owner,6),0,0);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        addView(row);
        status = new TextView(owner);
        status.setTextColor(owner.getColor(R.color.muted));
        status.setTextSize(13);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        row.addView(status, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        download = new Button(owner);
        download.setBackgroundResource(R.drawable.control_primary);
        download.setTextColor(owner.getColor(R.color.deep));
        download.setOnClickListener(v -> {
            String version = cache.getString("version", "");
            if (!GitHubRelease.isNewer(version, BuildConfig.VERSION_NAME)) return;
            try {
                owner.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(GitHubRelease.downloadUrl(version))));
            } catch (ActivityNotFoundException missing) {
                Toast.makeText(owner, "Open aura-pointer.vercel.app in a browser to download the update.", Toast.LENGTH_LONG).show();
            }
        });
        addView(download);
        check = new Button(owner, null, android.R.attr.borderlessButtonStyle);
        check.setTextColor(owner.getColor(R.color.mint));
        check.setAllCaps(false);
        check.setTextSize(13);
        check.setText("Check for updates");
        check.setOnClickListener(v -> checkNow());
        row.addView(check, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        render();
    }

    void onOpen() {
        long age = System.currentTimeMillis() - cache.getLong("checked_at", 0);
        if (age < 0 || age >= TimeUnit.HOURS.toMillis(6)) checkNow();
        else render();
    }

    private void checkNow() {
        if (checking) return;
        checking = true;
        failed = false;
        render();
        new Thread(() -> {
            String version = null;
            try {
                version = GitHubRelease.latestVersion();
            } catch (IOException | JSONException unavailable) {
                // Preserve any previously verified download while the release service is unavailable.
            }
            final String result = version;
            owner.runOnUiThread(() -> {
                if (owner.isDestroyed() || owner.isFinishing()) return;
                checking = false;
                failed = result == null;
                if (!failed) cache.edit().putString("version", result)
                        .putLong("checked_at", System.currentTimeMillis()).apply();
                render();
            });
        }, "Check Aura Pointer release").start();
    }

    private void render() {
        String latest = cache.getString("version", "");
        boolean newer = GitHubRelease.isNewer(latest, BuildConfig.VERSION_NAME);
        String message = "Installed " + BuildConfig.VERSION_NAME;
        if (checking) message += " · Checking for updates…";
        else if (failed) message += " · Couldn’t check for updates";
        else if (newer) message += " · Update available";
        else if (!latest.isEmpty()) message += " · Up to date";
        status.setText(message);
        if (newer) download.setText("Download " + latest);
        download.setVisibility(newer ? View.VISIBLE : View.GONE);
        check.setEnabled(!checking);
    }
}
