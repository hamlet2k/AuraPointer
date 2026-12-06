package dev.aurapointer;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import java.io.IOException;
import java.util.UUID;

/** Advertises the browser address while puck settings are visible or the host is running. */
final class BrowserAnnouncement implements NsdManager.RegistrationListener {
    static final String TYPE = "_aurapad._tcp";
    private static int screens;
    private static BrowserAnnouncement current;
    private final String url;
    private final boolean running;

    private BrowserAnnouncement(String url, boolean running) {
        this.url = url;
        this.running = running;
    }

    static synchronized void screen(Context context, boolean visible) {
        screens += visible ? 1 : -1;
        refresh(context);
    }

    static synchronized void refresh(Context context) {
        if (!AuraHardware.isPuck()) return;
        String url = PointerService.browserOrigin();
        boolean running = url != null;
        if (!ControllerConnections.has(context, ControllerSelector.Source.BROWSER)) url = null;
        else if (!running && screens > 0) {
            try {
                String ip = BrowserPadServer.wifiAddress(context), host = BrowserHttps.hostname(context);
                url = (host == null ? "http://" + ip : "https://" + host) + ":" + BrowserPadServer.PORT;
            } catch (IOException unavailable) { /* No Wi-Fi address to advertise. */ }
        }
        NsdManager nsd = context.getSystemService(NsdManager.class);
        if (nsd == null) return;
        if (current != null) {
            if (current.url.equals(url) && current.running == running) return;
            try { nsd.unregisterService(current); } catch (RuntimeException ignored) {}
            current = null;
        }
        if (url == null) return;
        SharedPreferences prefs = context.getSharedPreferences("browser_host", Context.MODE_PRIVATE);
        String id = prefs.getString("id", null);
        if (id == null) {
            id = UUID.randomUUID().toString();
            prefs.edit().putString("id", id).apply();
        }
        NsdServiceInfo info = new NsdServiceInfo();
        info.setServiceType(TYPE);
        // A basic DNS-SD browse reports instance arrivals and departures, not TXT-only changes.
        info.setServiceName("Aura Pointer " + id.substring(0, 8) + (running ? " live" : " idle"));
        info.setPort(BrowserPadServer.PORT);
        info.setAttribute("id", id);
        info.setAttribute("url", url);
        info.setAttribute("active", running ? "1" : "0");
        current = new BrowserAnnouncement(url, running);
        try { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, current); }
        catch (RuntimeException unavailable) { current = null; }
    }

    @Override public void onRegistrationFailed(NsdServiceInfo info, int error) {
        synchronized (BrowserAnnouncement.class) { if (current == this) current = null; }
    }
    @Override public void onServiceRegistered(NsdServiceInfo info) {}
    @Override public void onServiceUnregistered(NsdServiceInfo info) {}
    @Override public void onUnregistrationFailed(NsdServiceInfo info, int error) {}
}
