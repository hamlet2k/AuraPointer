package dev.aurapointer;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.PatternMatcher;
import android.os.SystemClock;
import android.view.View;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;

final class UpdateCheck {
    static void run(Instrumentation test) {
        Bundle result = new Bundle();
        Activity screen = null;
        Context context = test.getTargetContext();
        SharedPreferences cache = context.getSharedPreferences("release_updates", Context.MODE_PRIVATE);
        String savedVersion = cache.getString("version", null);
        long savedTime = cache.getLong("checked_at", 0);
        Instrumentation.ActivityMonitor browser = null;
        try {
            String next = "999.0";
            JSONObject release = new JSONObject("{\"tag_name\":\"v999.0\",\"draft\":false,\"prerelease\":false,\"assets\":[]}");
            JSONObject apk = new JSONObject().put("name", "AuraPointer.apk").put("state", "uploaded")
                    .put("browser_download_url", GitHubRelease.downloadUrl(next));
            release.getJSONArray("assets").put(apk);
            require(next.equals(GitHubRelease.parse(release)), "Published asset");
            require(GitHubRelease.isNewer("0.10", "0.9") && !GitHubRelease.isNewer("0.5", "0.6")
                    && !GitHubRelease.isNewer("1.0.0", "1.0"), "Numeric version order");
            apk.put("state", "new");
            try {
                GitHubRelease.parse(release);
                throw new AssertionError("Incomplete upload accepted");
            } catch (JSONException expected) { }
            cache.edit().remove("version").remove("checked_at").commit();
            Intent settings = new Intent(context, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            screen = test.startActivitySync(settings);
            awaitRefresh(cache, "");
            result.putString("on_open_release", cache.getString("version", ""));
            Activity first = screen;
            test.runOnMainSync(() -> {
                require(visible(first, context.getString(R.string.recenter_tip)) != null, "Shake tip");
                require(visible(first, context.getString(R.string.touchpad_tip)) != null, "Touchpad tip");
                first.finish();
            });
            test.waitForIdleSync();
            cache.edit().putString("version", next).putLong("checked_at", System.currentTimeMillis()).commit();
            screen = test.startActivitySync(settings);
            Activity activity = screen;
            IntentFilter filter = new IntentFilter(Intent.ACTION_VIEW);
            filter.addDataScheme("https");
            filter.addDataAuthority("github.com", null);
            filter.addDataPath("/hamlet2k/AuraPointer/releases/download/v999.0/AuraPointer.apk", PatternMatcher.PATTERN_LITERAL);
            browser = test.addMonitor(filter, null, true);
            test.runOnMainSync(() -> {
                require(visible(activity, "Installed " + BuildConfig.VERSION_NAME + " · Update available") != null, "Update notice");
                require(visible(activity, "Download " + next).performClick(), "Download tap");
            });
            require(browser.getHits() == 1, "Browser receives the matching versioned APK URL");
            result.putBoolean("newer_release_download", true);

            long started = System.currentTimeMillis();
            test.runOnMainSync(() -> visible(activity, "Check for updates").performClick());
            awaitRefresh(cache, next);
            String live = cache.getString("version", "");
            require(!next.equals(live) && !live.isEmpty() && cache.getLong("checked_at", 0) >= started, "Live GitHub check");
            test.runOnMainSync(() -> {
                String state = GitHubRelease.isNewer(live, BuildConfig.VERSION_NAME) ? "Update available" : "Up to date";
                require(visible(activity, "Installed " + BuildConfig.VERSION_NAME + " · " + state) != null, "Live status");
            });
            result.putString("github_release", live);
        } catch (Exception | AssertionError e) {
            result.putString("error", e.toString());
        } finally {
            if (browser != null) test.removeMonitor(browser);
            if (screen != null) test.runOnMainSync(screen::finish);
            cache.edit().putString("version", savedVersion).putLong("checked_at", savedTime).commit();
        }
        test.finish(result.containsKey("error") ? Activity.RESULT_CANCELED : Activity.RESULT_OK, result);
    }

    private static void awaitRefresh(SharedPreferences cache, String previous) {
        long deadline = SystemClock.elapsedRealtime() + 25000;
        while (SystemClock.elapsedRealtime() < deadline && previous.equals(cache.getString("version", ""))) {
            SystemClock.sleep(100);
        }
        require(!previous.equals(cache.getString("version", "")), "Release check completed");
    }

    private static View visible(Activity screen, String label) {
        ArrayList<View> found = new ArrayList<>();
        screen.findViewById(android.R.id.content).findViewsWithText(found, label, View.FIND_VIEWS_WITH_TEXT);
        for (View v : found) if (v.isShown()) return v;
        return null;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
