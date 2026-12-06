package dev.aurapointer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.security.KeyChain;
import android.widget.EditText;
import android.widget.Toast;
import java.net.Socket;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocketFactory;
import javax.net.ssl.X509ExtendedKeyManager;

/** Optional server identity. Android's credential store retains the private key. */
final class BrowserHttps {
    final String host;
    final SSLServerSocketFactory sockets;

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("browser_https", Context.MODE_PRIVATE);
    }

    static boolean hasIdentity(Context context) { return prefs(context).contains("alias"); }
    static String hostname(Context context) { return hasIdentity(context) ? prefs(context).getString("host", null) : null; }
    static void forget(Context context) { prefs(context).edit().clear().apply(); }

    private static void changed(Activity activity) {
        activity.sendBroadcast(new android.content.Intent(PointerService.CHANGED).setPackage(activity.getPackageName()));
    }

    static BrowserHttps configured(Context context) throws Exception {
        SharedPreferences prefs = prefs(context);
        String alias = prefs.getString("alias", null);
        return alias == null ? null : load(context, prefs.getString("host", ""), alias);
    }

    private static BrowserHttps load(Context context, String host, String alias) throws Exception {
        return new BrowserHttps(host, KeyChain.getPrivateKey(context, alias),
                KeyChain.getCertificateChain(context, alias));
    }

    BrowserHttps(String host, PrivateKey key, X509Certificate[] chain) throws Exception {
        if (key == null || chain == null || chain.length == 0)
            throw new CertificateException("The certificate and its private key must be available on this puck.");
        X509Certificate leaf = chain[0];
        leaf.checkValidity();
        if (!covers(host, leaf)) throw new CertificateException("The certificate does not cover this address.");
        List<String> usages = leaf.getExtendedKeyUsage();
        if (leaf.getBasicConstraints() >= 0 ||
                (usages != null && !usages.contains("1.3.6.1.5.5.7.3.1") && !usages.contains("2.5.29.37.0")))
            throw new CertificateException("Choose a TLS server certificate.");
        this.host = host;
        X509ExtendedKeyManager identity = new X509ExtendedKeyManager() {
            @Override public String chooseServerAlias(String type, Principal[] issuers, Socket socket) {
                return key.getAlgorithm().equalsIgnoreCase(type) ? "browser" : null;
            }
            @Override public String[] getServerAliases(String type, Principal[] issuers) {
                return chooseServerAlias(type, issuers, null) == null ? null : new String[]{"browser"};
            }
            @Override public PrivateKey getPrivateKey(String alias) { return key; }
            @Override public X509Certificate[] getCertificateChain(String alias) { return chain.clone(); }
            @Override public String[] getClientAliases(String type, Principal[] issuers) { return null; }
            @Override public String chooseClientAlias(String[] types, Principal[] issuers, Socket socket) { return null; }
        };
        SSLContext tls = SSLContext.getInstance("TLS");
        tls.init(new KeyManager[]{identity}, null, null);
        sockets = tls.getServerSocketFactory();
    }

    private static boolean covers(String host, X509Certificate certificate) throws CertificateException {
        Collection<List<?>> names = certificate.getSubjectAlternativeNames();
        if (names == null) return false;
        boolean ip = android.util.Patterns.IP_ADDRESS.matcher(host).matches();
        int dot = host.indexOf('.');
        for (List<?> entry : names) {
            if (!Integer.valueOf(ip ? 7 : 2).equals(entry.get(0))) continue;
            String name = String.valueOf(entry.get(1));
            if (name.equalsIgnoreCase(host) || (!ip && dot > 0 && name.equalsIgnoreCase("*" + host.substring(dot))))
                return true;
        }
        return false;
    }

    static void settings(Activity activity) {
        SharedPreferences prefs = prefs(activity);
        EditText input = new EditText(activity);
        input.setSingleLine();
        input.setHint("Puck hostname or Wi-Fi IP");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        input.setText(prefs.getString("host", ""));
        AlertDialog.Builder dialog = new AlertDialog.Builder(activity).setTitle("Browser HTTPS")
                .setMessage("For wrist aiming, use an address that reaches this puck on Wi-Fi. Install its server certificate and private key as a VPN and app credential on the puck. The browser must trust its issuer.")
                .setView(input).setNegativeButton("Cancel", null).setPositiveButton("Choose certificate", null);
        if (prefs.contains("alias")) dialog.setNeutralButton("Use HTTP", (d,w) -> {
            prefs.edit().clear().apply();
            changed(activity);
            Toast.makeText(activity,"HTTP will apply next time the trackpad starts.",Toast.LENGTH_LONG).show();
        });
        AlertDialog shown = dialog.show();
        shown.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String host = input.getText().toString().trim().toLowerCase(Locale.ROOT);
            if (host.length() > 253 || !host.matches("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)*")) {
                input.setError("Enter a hostname or IPv4 address without a port.");
                return;
            }
            try {
                KeyChain.choosePrivateKeyAlias(activity, alias -> {
                    if (alias == null) {
                        activity.runOnUiThread(() -> Toast.makeText(activity,
                                "No certificate selected. Install a VPN and app credential on the puck to use HTTPS.",
                                Toast.LENGTH_LONG).show());
                        return;
                    }
                    new Thread(() -> {
                        try {
                            load(activity, host, alias);
                        } catch (Exception invalid) {
                            String message = invalid instanceof CertificateException ? invalid.getMessage() : "Android couldn’t read the selected key.";
                            activity.runOnUiThread(() -> Toast.makeText(activity,message,Toast.LENGTH_LONG).show());
                            return;
                        }
                        activity.runOnUiThread(() -> {
                            if (!ControllerConnections.has(activity, ControllerSelector.Source.BROWSER)) return;
                            prefs.edit().putString("host",host).putString("alias",alias).apply();
                            changed(activity);
                            Toast.makeText(activity,"HTTPS will apply next time the trackpad starts.",Toast.LENGTH_LONG).show();
                        });
                    }, "Check browser certificate").start();
                }, new String[]{"RSA","EC"}, null, host, BrowserPadServer.PORT, prefs.getString("alias",null));
                shown.dismiss();
            } catch (android.content.ActivityNotFoundException unavailable) {
                input.setError("This device has no Android credential chooser.");
            }
        });
    }
}
