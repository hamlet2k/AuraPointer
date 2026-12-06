package dev.aurapointer;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Phone-side browser destinations. Only an address and a puck identifier are saved. */
final class BrowserLinks implements NsdManager.DiscoveryListener {
    static final class Link {
        final String id, url;
        final boolean stopped;
        Link(String id, String url, boolean stopped) { this.id = id; this.url = url; this.stopped = stopped; }
    }
    private final NsdManager nsd;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable changed;
    private final Map<String, NsdServiceInfo> found = new LinkedHashMap<>();
    private final Map<String, Link> links = new LinkedHashMap<>();
    private final ArrayDeque<NsdServiceInfo> pending = new ArrayDeque<>();
    private boolean listening, resolving;

    BrowserLinks(Context context, Runnable changed) {
        nsd = context.getSystemService(NsdManager.class);
        prefs = context.getSharedPreferences("browser_link", Context.MODE_PRIVATE);
        this.changed = changed;
    }

    List<Link> nearby() {
        Map<String, Link> pucks = new LinkedHashMap<>();
        for (Link link : links.values()) {
            if (!link.stopped || !pucks.containsKey(link.id)) pucks.put(link.id, link);
        }
        return new ArrayList<>(pucks.values());
    }
    Link selected() {
        String saved = prefs.getString("url", null);
        List<Link> nearby = nearby();
        if (saved == null) return nearby.size() == 1 ? nearby.get(0) : null;
        String id = prefs.getString("id", "");
        for (Link link : nearby)
            if (link.url.equals(saved) || (!id.isEmpty() && id.equals(link.id) && saved.startsWith("http://"))) return link;
        return new Link(id, saved, false);
    }
    void save(Link link) { prefs.edit().putString("url", link.url).putString("id", link.id).apply(); }
    void forget() { prefs.edit().clear().apply(); }
    boolean available() { return prefs.contains("url") || !links.isEmpty(); }

    static String origin(String value) {
        try {
            URI uri = new URI(value.trim());
            if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null || uri.getUserInfo() != null || uri.getPort() < 1 || uri.getPort() > 65535
                    || !(uri.getPath().isEmpty() || "/".equals(uri.getRawPath()))
                    || uri.getRawQuery() != null || uri.getRawFragment() != null) return null;
            return new URI(uri.getScheme().toLowerCase(java.util.Locale.ROOT), null, uri.getHost(),
                    uri.getPort(), null, null, null).toASCIIString();
        } catch (URISyntaxException invalid) { return null; }
    }

    static Link read(NsdServiceInfo info) {
        Map<String, byte[]> data = info.getAttributes();
        if (data.get("url") == null || data.get("id") == null || data.get("active") == null) return null;
        String url = origin(new String(data.get("url"), StandardCharsets.UTF_8));
        String id = new String(data.get("id"), StandardCharsets.US_ASCII);
        String active = new String(data.get("active"), StandardCharsets.US_ASCII);
        if (url == null || URI.create(url).getPort() != info.getPort() || !("0".equals(active) || "1".equals(active))) return null;
        if (url.startsWith("http://")) {
            String host = URI.create(url).getHost();
            List<java.net.InetAddress> addresses = Build.VERSION.SDK_INT >= 34
                    ? info.getHostAddresses() : java.util.Collections.singletonList(info.getHost());
            if (addresses.stream().noneMatch(a -> a != null && host.equals(a.getHostAddress()))) return null;
        }
        try { if (!UUID.fromString(id).toString().equals(id)) return null; }
        catch (IllegalArgumentException invalid) { return null; }
        return new Link(id, url, "0".equals(active));
    }

    void start() {
        if (nsd == null || listening) return;
        listening = true;
        try { nsd.discoverServices(BrowserAnnouncement.TYPE, NsdManager.PROTOCOL_DNS_SD, this); }
        catch (RuntimeException unavailable) { listening = false; }
    }
    void close() {
        if (listening) {
            listening = false;
            try { nsd.stopServiceDiscovery(this); } catch (RuntimeException ignored) {}
        }
        found.clear();
        links.clear();
        pending.clear();
    }

    @Override public void onServiceFound(NsdServiceInfo info) { main.post(() -> {
        if (!listening) return;
        found.put(info.getServiceName(), info);
        pending.add(info);
        resolveNext();
    }); }
    @Override public void onServiceLost(NsdServiceInfo info) { main.post(() -> {
        String name = info.getServiceName();
        found.remove(name);
        // A puck replaces its announcement when it starts or stops hosting.
        // Keep the previous state during that short gap in discovery.
        main.postDelayed(() -> {
            if (listening && !found.containsKey(name) && links.remove(name) != null) changed.run();
        }, 2500);
    }); }

    // Older Android releases allow just one outstanding resolve at a time.
    private void resolveNext() {
        if (resolving || !listening) return;
        NsdServiceInfo next;
        do { next = pending.poll(); }
        while (next != null && found.get(next.getServiceName()) != next);
        if (next == null) return;
        NsdServiceInfo request = next;
        resolving = true;
        try { nsd.resolveService(request, new NsdManager.ResolveListener() {
            @Override public void onServiceResolved(NsdServiceInfo info) { main.post(() -> {
                if (listening && found.get(request.getServiceName()) == request) {
                    Link link = read(info);
                    if (link != null) { links.put(request.getServiceName(), link); changed.run(); }
                }
                resolving = false;
                resolveNext();
            }); }
            @Override public void onResolveFailed(NsdServiceInfo info, int error) { main.post(() -> {
                resolving = false;
                resolveNext();
            }); }
        }); } catch (RuntimeException unavailable) { resolving = false; main.post(this::resolveNext); }
    }
    @Override public void onStartDiscoveryFailed(String type, int error) { main.post(this::close); }
    @Override public void onDiscoveryStarted(String type) {}
    @Override public void onDiscoveryStopped(String type) {}
    @Override public void onStopDiscoveryFailed(String type, int error) {}
}
