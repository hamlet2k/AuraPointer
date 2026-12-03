package dev.aurapointer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

final class GitHubRelease {
    private static final String API = "https://api.github.com/repos/hamlet2k/AuraPointer/releases/latest";
    private static final String RELEASES = "https://github.com/hamlet2k/AuraPointer/releases/download/";
    private static final Pattern VERSION = Pattern.compile("[0-9]{1,9}(\\.[0-9]{1,9}){0,3}");

    static String latestVersion() throws IOException, JSONException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(API).openConnection();
        connection.setConnectTimeout(7000);
        connection.setReadTimeout(7000);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "AuraPointer/" + BuildConfig.VERSION_NAME);
        try {
            if (connection.getResponseCode() != 200) throw new IOException("Release unavailable");
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream response = new ByteArrayOutputStream();
                byte[] bytes = new byte[4096];
                int count;
                while ((count = in.read(bytes)) != -1) {
                    if (response.size() + count > 512 * 1024) throw new IOException("Release metadata too large");
                    response.write(bytes, 0, count);
                }
                return parse(new JSONObject(response.toString(StandardCharsets.UTF_8.name())));
            }
        } finally {
            connection.disconnect();
        }
    }

    static String parse(JSONObject release) throws JSONException {
        String tag = release.getString("tag_name");
        if (release.getBoolean("draft") || release.getBoolean("prerelease") || !tag.startsWith("v")
                || !VERSION.matcher(tag.substring(1)).matches()) {
            throw new JSONException("Expected a published version tag");
        }
        String version = tag.substring(1);
        JSONArray assets = release.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            if ("AuraPointer.apk".equals(asset.optString("name")) && "uploaded".equals(asset.optString("state"))
                    && downloadUrl(version).equals(asset.optString("browser_download_url"))) return version;
        }
        throw new JSONException("Release APK is unavailable");
    }

    static String downloadUrl(String version) {
        return RELEASES + "v" + version + "/AuraPointer.apk";
    }

    static boolean isNewer(String candidate, String installed) {
        if (!VERSION.matcher(candidate).matches() || !VERSION.matcher(installed).matches()) return false;
        String[] next = candidate.split("\\.");
        String[] current = installed.split("\\.");
        for (int i = 0; i < Math.max(next.length, current.length); i++) {
            int a = i < next.length ? Integer.parseInt(next[i]) : 0;
            int b = i < current.length ? Integer.parseInt(current[i]) : 0;
            if (a != b) return a > b;
        }
        return false;
    }
}
