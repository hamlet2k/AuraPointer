package dev.aurapointer;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.SystemClock;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Inet4Address;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.Map;
import fi.iki.elonen.NanoHTTPD;
import static fi.iki.elonen.NanoHTTPD.Response.Status.*;

/** A single user-started trackpad on the Wi-Fi interface. Only relative mouse reports cross this boundary. */
final class BrowserPadServer extends NanoHTTPD {
    static final int PORT = 8765;
    private final String address, page, script;
    private final PhoneTrackpad.Output mouse;
    private final Runnable changed;
    private final SecureRandom random = new SecureRandom();
    private String pin, token;
    private long lastSeen, retryAfter, lastSequence;
    private int failures;
    private boolean closed;

    BrowserPadServer(String address, String page, String script, PhoneTrackpad.Output mouse, Runnable changed) {
        super(address, PORT);
        this.address = address;
        this.page = page;
        this.script = script;
        this.mouse = mouse;
        this.changed = changed;
        newCode();
        setAsyncRunner(new DefaultAsyncRunner() {
            @Override public void exec(ClientHandler client) {
                if (getRunning().size() >= 8) client.close();
                else super.exec(client);
            }
        });
    }

    static String wifiAddress(Context context) throws IOException {
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        for (Network network : manager.getAllNetworks()) {
            NetworkCapabilities caps = manager.getNetworkCapabilities(network);
            LinkProperties props = manager.getLinkProperties(network);
            if (caps == null || props == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) continue;
            for (LinkAddress link : props.getLinkAddresses()) {
                if (link.getAddress() instanceof Inet4Address && !link.getAddress().isLoopbackAddress())
                    return link.getAddress().getHostAddress();
            }
        }
        throw new IOException("Connect the puck to Wi-Fi and start the browser trackpad again.");
    }

    static String asset(Context context, String name) throws IOException {
        try (InputStream in = context.getAssets().open(name); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
            return out.toString("UTF-8");
        }
    }

    synchronized String details() {
        String url = "http://" + address + ":" + getListeningPort();
        return token == null ? "Open this address on a device on the same Wi-Fi\n" + url + "\nBrowser code  " + pin
                : "Browser connected\n" + url;
    }
    private void newCode() {
        pin = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
    }
    private void disconnect() {
        token = null;
        mouse.send(0, 0, 0, 0);
        newCode();
        changed.run();
    }
    synchronized void tick() {
        if (token != null && SystemClock.elapsedRealtime() - lastSeen > 6000) disconnect();
    }
    @Override public void start(int timeout, boolean daemon) throws IOException {
        try {
            super.start(timeout, daemon);
        } catch (IOException failed) {
            // NanoHTTPD creates a socket before binding and leaves it open on a bind error.
            stop();
            throw failed;
        }
    }
    @Override public void stop() {
        synchronized (this) { closed = true; token = null; }
        super.stop();
    }

    @Override public synchronized Response serve(IHTTPSession request) {
        String host = address + ":" + getListeningPort();
        Map<String,String> headers = request.getHeaders();
        if (closed || !host.equals(headers.get("host"))) return reply(FORBIDDEN, "Denied");
        String path = request.getUri();
        if (request.getMethod() == Method.GET && ("/".equals(path) || "/pad.js".equals(path)))
            return response(OK, "/".equals(path) ? "text/html; charset=utf-8" : "text/javascript", "/".equals(path) ? page : script);
        if (request.getMethod() != Method.POST || !("http://" + host).equals(headers.get("origin")))
            return reply(FORBIDDEN, "Denied");
        long now = SystemClock.elapsedRealtime();
        tick();
        if ("/pair".equals(path)) {
            if (token != null) return reply(CONFLICT, "Another browser is using this trackpad.");
            if (now < retryAfter) return reply(FORBIDDEN, "Wait a minute before trying again.");
            if (!pin.equals(headers.get("x-aura-code"))) {
                if (++failures >= 5) { failures = 0; retryAfter = now + 60000; newCode(); changed.run(); }
                return reply(FORBIDDEN, "Check the code on the puck.");
            }
            byte[] secret = new byte[24];
            random.nextBytes(secret);
            token = Base64.encodeToString(secret, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
            lastSequence = 0;
            lastSeen = now;
            failures = 0;
            changed.run();
            return reply(OK, token);
        }
        if (token == null || !("Bearer " + token).equals(headers.get("authorization"))) return reply(UNAUTHORIZED, "Pair again.");
        if ("/leave".equals(path)) { disconnect(); return reply(OK, ""); }
        if (!"/input".equals(path)) return reply(NOT_FOUND,"Unknown action");
        String reports = headers.get("x-aura-input");
        if (reports == null || reports.length() > 1024) return reply(BAD_REQUEST,"Invalid input");
        try {
            long sequence = Long.parseLong(headers.get("x-aura-sequence"));
            if (sequence <= lastSequence) return reply(CONFLICT, "Stale input");
            String[] lines = reports.isEmpty() ? new String[0] : reports.split(";", -1);
            if (lines.length > 32) return reply(BAD_REQUEST, "Too many reports");
            int[][] frames = new int[lines.length][4];
            for (int i = 0; i < lines.length; i++) {
                String[] values = lines[i].split(",", -1);
                if (values.length != 4) return reply(BAD_REQUEST, "Invalid report");
                for (int k = 0; k < 4; k++) {
                    int value = Integer.parseInt(values[k]);
                    if (k == 0 ? value < 0 || value > 3 : value < -127 || value > 127)
                        return reply(BAD_REQUEST, "Out of range");
                    frames[i][k] = value;
                }
            }
            lastSeen = now;
            lastSequence = sequence;
            for (int[] f : frames) mouse.send(f[0], f[1], f[2], f[3]);
            return reply(OK,"");
        } catch (NumberFormatException invalid) { return reply(BAD_REQUEST,"Invalid number"); }
    }

    private Response reply(Response.Status status, String message) { return response(status, "text/plain", message); }
    private Response response(Response.Status status, String type, String message) {
        Response res = newFixedLengthResponse(status, type, message);
        res.addHeader("Cache-Control","no-store");
        res.addHeader("Referrer-Policy","no-referrer");
        res.addHeader("X-Content-Type-Options","nosniff");
        res.addHeader("Content-Security-Policy","default-src 'none'; script-src 'self'; style-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'; form-action 'none'; base-uri 'none'");
        return res;
    }
}
