package dev.aurapointer;

import android.content.Context;
import android.net.InetAddresses;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.os.SystemClock;

import java.net.InetAddress;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Looks up the TLS connection port advertised by the Aura at the saved IP address. */
final class AuraPortDiscovery implements NsdManager.DiscoveryListener {
    private final BlockingQueue<NsdServiceInfo> found = new LinkedBlockingQueue<>();
    private final NsdServiceInfo stopped = new NsdServiceInfo();

    static int find(Context context, String address) throws InterruptedException {
        return find(context,address,0);
    }

    static int find(Context context, String address, int failedPort) throws InterruptedException {
        NsdManager nsd = context.getSystemService(NsdManager.class);
        if (nsd == null) return 0;
        AuraPortDiscovery search = new AuraPortDiscovery();
        long deadline = SystemClock.elapsedRealtime() + (failedPort == 0 ? 3500 : 6500);
        InetAddress expected = InetAddresses.parseNumericAddress(address);
        boolean started = false;
        try {
            nsd.discoverServices("_adb-tls-connect._tcp", NsdManager.PROTOCOL_DNS_SD, search);
            started = true;
            while (SystemClock.elapsedRealtime() < deadline) {
                NsdServiceInfo service = search.found.poll(deadline - SystemClock.elapsedRealtime(), TimeUnit.MILLISECONDS);
                if (service == null || service == search.stopped) break;
                // Older Android versions allow only one outstanding resolve per app.
                Resolution result = new Resolution(expected);
                nsd.resolveService(service, result);
                try {
                    if (!result.done.await(deadline - SystemClock.elapsedRealtime(), TimeUnit.MILLISECONDS)) break;
                    if (result.port > 0 && result.port != failedPort) return result.port;
                    // A restarted TLS service can keep its DNS name while the cached port expires.
                    if (failedPort != 0 && result.port == failedPort) {
                        Thread.sleep(300);
                        search.found.offer(service);
                    }
                } finally {
                    if (Build.VERSION.SDK_INT >= 34 && result.done.getCount() != 0) {
                        try { nsd.stopServiceResolution(result); } catch (IllegalArgumentException ignored) {}
                    }
                }
            }
        } catch (IllegalArgumentException | IllegalStateException | SecurityException unavailable) {
            // Networks and device builds can restrict discovery. The saved port still works as a fallback.
        } finally {
            if (started) {
                try { nsd.stopServiceDiscovery(search); } catch (IllegalArgumentException | IllegalStateException ignored) {}
            }
        }
        return 0;
    }

    static int matchingPort(InetAddress expected, NsdServiceInfo service) {
        boolean matches = Build.VERSION.SDK_INT >= 34 ? service.getHostAddresses().contains(expected)
                : expected.equals(service.getHost());
        return matches && service.getPort() > 0 && service.getPort() <= 65535 ? service.getPort() : 0;
    }

    private static final class Resolution implements NsdManager.ResolveListener {
        final CountDownLatch done = new CountDownLatch(1);
        final InetAddress expected;
        int port;
        Resolution(InetAddress expected) { this.expected = expected; }
        @Override public void onServiceResolved(NsdServiceInfo service) {
            port = matchingPort(expected, service);
            done.countDown();
        }
        @Override public void onResolveFailed(NsdServiceInfo service, int error) { done.countDown(); }
    }

    @Override public void onServiceFound(NsdServiceInfo service) { found.offer(service); }
    @Override public void onServiceLost(NsdServiceInfo service) { found.removeIf(s -> service.getServiceName().equals(s.getServiceName())); }
    @Override public void onDiscoveryStarted(String type) {}
    @Override public void onStartDiscoveryFailed(String type, int error) { found.offer(stopped); }
    @Override public void onDiscoveryStopped(String type) { found.offer(stopped); }
    @Override public void onStopDiscoveryFailed(String type, int error) { found.offer(stopped); }
}
