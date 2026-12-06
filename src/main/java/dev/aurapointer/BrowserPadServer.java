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

/** A single user-started trackpad bound to the puck's Wi-Fi interface. */
final class BrowserPadServer extends NanoHTTPD {
    static final int PORT = 8765;
    static final int RELEASE_AFTER_MS = 6000, SESSION_GRACE_MS = 45000;
    interface Navigation { void open(AuraNavigation action) throws Exception; }
    private final String host, origin, page, script;
    private final PhoneTrackpad.Output mouse;
    private final TwoFingerGesture.Pinch pinch;
    private final Navigation navigation;
    private final PhoneKeyboard.Output keyboard;
    private final Runnable recenter, changed;
    private final SecureRandom random = new SecureRandom();
    private String pin, token, navigating;
    private long lastSeen, retryAfter, lastSequence;
    private int failures, pressed;
    private boolean closed, pinching, hands;

    BrowserPadServer(String address, BrowserHttps https, String page, String script,
            PhoneTrackpad.Output mouse, TwoFingerGesture.Pinch pinch, Navigation navigation, PhoneKeyboard.Output keyboard, Runnable recenter, Runnable changed) {
        super(address, PORT);
        host = (https == null ? address : https.host) + ":" + PORT;
        origin = (https == null ? "http://" : "https://") + host;
        if (https != null) makeSecure(https.sockets, new String[]{"TLSv1.3","TLSv1.2"});
        this.page = page;
        this.script = script;
        this.mouse = mouse;
        this.pinch = pinch;
        this.navigation = navigation;
        this.keyboard = keyboard;
        this.recenter = recenter;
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

    synchronized ControllerSelector.Status status() {
        if (token == null) return ControllerSelector.Status.WAITING;
        return hands ? ControllerSelector.Status.HANDS : ControllerSelector.Status.ACTIVE;
    }

    synchronized String details() {
        return token == null ? "Open this address on a device on the same Wi-Fi\n" + origin + "\nBrowser code  " + pin
                : "Browser connected\n" + origin;
    }
    String origin() { return origin; }
    private void newCode() {
        pin = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
    }
    private void disconnect() {
        token = null;
        hands = false;
        releasePinch();
        pressed = 0;
        mouse.send(0, 0, 0, 0);
        newCode();
        changed.run();
    }
    synchronized void tick() {
        tick(SystemClock.elapsedRealtime());
    }
    synchronized void tick(long now) {
        if (token == null) return;
        long idle = now - lastSeen;
        if (idle > SESSION_GRACE_MS) disconnect();
        else if ((pressed != 0 || pinching) && idle > RELEASE_AFTER_MS) {
            releasePinch();
            pressed = 0;
            mouse.send(0, 0, 0, 0);
        }
    }
    private void releasePinch() {
        if (pinching) pinch.span(0);
        pinching = false;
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
        synchronized (this) { closed = true; token = null; releasePinch(); }
        super.stop();
    }

    @Override public Response serve(IHTTPSession request) {
        boolean typing = "/type".equals(request.getUri());
        if (!typing && !"/navigate".equals(request.getUri())) {
            synchronized (this) { return serveLocked(request); }
        }
        String controller;
        AuraNavigation action = null;
        synchronized (this) {
            Response denied = validateRequest(request);
            if (denied != null) return denied;
            if (token.equals(navigating)) return reply(CONFLICT, "Navigation in progress");
            try {
                String name = request.getHeaders().get("x-aura-action");
                if (!typing) action = AuraNavigation.valueOf(name == null ? "" : name);
                long sequence = Long.parseLong(request.getHeaders().get("x-aura-sequence"));
                if (sequence <= lastSequence) return reply(CONFLICT, "Stale input");
                lastSequence = sequence;
            } catch (IllegalArgumentException invalid) { return reply(BAD_REQUEST,"Unknown navigation action"); }
            controller = token;
            navigating = controller;
            lastSeen = SystemClock.elapsedRealtime();
        }
        try {
            if (typing) return type(request, controller);
            navigation.open(action);
        }
        catch (Exception unavailable) { return reply(SERVICE_UNAVAILABLE, typing
                ? "Typing interrupted. Check the text on the Aura." : "The Aura could not open that control."); }
        finally {
            synchronized (this) {
                if (controller.equals(navigating)) navigating = null;
                if (controller.equals(token)) lastSeen = SystemClock.elapsedRealtime();
            }
        }
        return reply(OK,"");
    }

    private Response type(IHTTPSession request, String controller) throws Exception {
        Map<String,String> headers = request.getHeaders();
        String key = headers.get("x-aura-key");
        boolean backspace = "backspace".equals(key), enter = "enter".equals(key), paste = "paste".equals(key);
        if (!backspace && !enter && !paste && !"text".equals(key)) return reply(BAD_REQUEST,"Unknown key");
        int size;
        try { size = Integer.parseInt(headers.getOrDefault("content-length","0")); }
        catch (NumberFormatException invalid) { return reply(BAD_REQUEST,"Invalid text length"); }
        if (size < 0 || size > 512 || (backspace || enter) != (size == 0))
            return reply(BAD_REQUEST,"Invalid text length");
        byte[] bytes = new byte[size];
        new java.io.DataInputStream(request.getInputStream()).readFully(bytes);
        String text;
        try { text = java.nio.charset.StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString(); }
        catch (java.nio.charset.CharacterCodingException invalid) { return reply(BAD_REQUEST,"Invalid text"); }
        if (text.length() > 128 || (PhoneKeyboard.needsPaste(text) != paste)) return reply(BAD_REQUEST,"Invalid text");
        synchronized (this) {
            if (closed || !controller.equals(token)) return reply(UNAUTHORIZED,"Pair again.");
        }
        keyboard.type(backspace ? 1 : 0, text, paste, enter);
        return reply(OK,"");
    }

    private Response validateRequest(IHTTPSession request) {
        Map<String,String> headers = request.getHeaders();
        if (closed || !host.equalsIgnoreCase(headers.get("host"))) return reply(FORBIDDEN, "Denied");
        String path = request.getUri();
        if (request.getMethod() == Method.GET && ("/".equals(path) || "/pad.js".equals(path)))
            return response(OK, "/".equals(path) ? "text/html; charset=utf-8" : "text/javascript", "/".equals(path) ? page : script);
        if (request.getMethod() != Method.POST || !origin.equals(headers.get("origin")))
            return reply(FORBIDDEN, "Denied");
        tick();
        if (!"/pair".equals(path) && (token == null || !("Bearer " + token).equals(headers.get("authorization"))))
            return reply(UNAUTHORIZED, "Pair again.");
        return null;
    }

    private Response serveLocked(IHTTPSession request) {
        Response denied = validateRequest(request);
        if (denied != null) return denied;
        String path = request.getUri();
        Map<String,String> headers = request.getHeaders();
        long now = SystemClock.elapsedRealtime();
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
        if ("/leave".equals(path)) { disconnect(); return reply(OK, ""); }
        if ("/ping".equals(path)) {
            lastSeen = now;
            return reply(OK,"");
        }
        if (!"/input".equals(path) && !"/recenter".equals(path)) return reply(NOT_FOUND,"Unknown action");
        try {
            long sequence = Long.parseLong(headers.get("x-aura-sequence"));
            if (sequence <= lastSequence) return reply(CONFLICT, "Stale input");
            if ("/recenter".equals(path)) {
                lastSeen = now;
                lastSequence = sequence;
                recenter.run();
                return reply(OK,"");
            }
            String reports = headers.get("x-aura-input");
            if (reports == null || reports.length() > 1024) return reply(BAD_REQUEST,"Invalid input");
            String[] lines = reports.isEmpty() ? new String[0] : reports.split(";", -1);
            if (lines.length > 32) return reply(BAD_REQUEST, "Too many reports");
            int[][] frames = new int[lines.length][5];
            for (int i = 0; i < lines.length; i++) {
                String[] values = lines[i].split(",", -1);
                if (values.length == 2 && ("p".equals(values[0]) || "h".equals(values[0]))) {
                    boolean contact = "p".equals(values[0]);
                    int value = Integer.parseInt(values[1]);
                    if (value < 0 || value > (contact ? 8192 : 1)) return reply(BAD_REQUEST, "Out of range");
                    frames[i] = new int[]{contact ? -1 : -2, value};
                    continue;
                }
                if (values.length != 4 && values.length != 5) return reply(BAD_REQUEST, "Invalid report");
                for (int k = 0; k < values.length; k++) {
                    int value = Integer.parseInt(values[k]);
                    if (k == 0 ? value < 0 || value > 3 : value < -127 || value > 127)
                        return reply(BAD_REQUEST, "Out of range");
                    frames[i][k] = value;
                }
            }
            lastSeen = now;
            lastSequence = sequence;
            for (int[] f : frames) {
                if (f[0] == -2) {
                    if (hands != (f[1] == 1)) {
                        hands = f[1] == 1;
                        releasePinch();
                        pressed = 0;
                        mouse.send(0,0,0,0);
                        changed.run();
                    }
                    continue;
                }
                if (hands) continue;
                if (f[0] == -1) {
                    if (f[1] == 0) releasePinch();
                    else { pinching = true; pinch.span(f[1]); }
                    continue;
                }
                pressed = f[0];
                mouse.send(f[0], f[1], f[2], f[3], f[4]);
            }
            return reply(OK,"");
        } catch (NumberFormatException invalid) { return reply(BAD_REQUEST,"Invalid number"); }
    }

    private Response reply(Response.Status status, String message) { return response(status, "text/plain", message); }
    private Response response(Response.Status status, String type, String message) {
        Response res = newFixedLengthResponse(status, type, message);
        if (status.getRequestStatus() >= 400) res.closeConnection(true);
        res.addHeader("Cache-Control","no-store");
        res.addHeader("Referrer-Policy","no-referrer");
        res.addHeader("X-Content-Type-Options","nosniff");
        res.addHeader("Content-Security-Policy","default-src 'none'; script-src 'self'; style-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'; form-action 'none'; base-uri 'none'");
        return res;
    }
}
