package dev.aurapointer;

import android.content.Context;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Examples use the same Aura IP but different ports, as on a real puck. */
final class ConnectionExample extends LinearLayout {
    enum Screen { CONNECTION, PAIRING }

    ConnectionExample(Context context, Screen screen) {
        super(context);
        boolean pairing = screen == Screen.PAIRING;
        setOrientation(VERTICAL);
        label(pairing ? "Tap “Pair device with pairing code” and keep the dialog open."
                : "On the main Wireless debugging screen, find “IP address & Port”. The connection port is after the colon.", 16);
        TextView caption = label("Example · Use your puck’s values", 14);
        caption.setTextColor(context.getColor(R.color.muted));
        ImageView image = new ImageView(context);
        image.setBackgroundResource(R.drawable.pointer_panel);
        image.setClipToOutline(true);
        image.setImageResource(pairing ? R.drawable.pairing_dialog_example : R.drawable.wireless_connection_example);
        image.setContentDescription(pairing ? "Example pairing dialog. Six-digit code 123456. Pairing port 37123."
                : "Example Wireless debugging screen. Aura IP address 192.0.2.10. Connection port 41235.");
        image.setAdjustViewBounds(true);
        image.setMaxWidth(dp(pairing ? 288 : 440));
        image.setScaleType(ImageView.ScaleType.FIT_START);
        addView(image, -2, -2);
        setPadding(0, dp(8), 0, dp(8));
    }

    private TextView label(String value, int size) {
        TextView text = new TextView(getContext());
        text.setText(value);
        text.setTextSize(size);
        text.setPadding(0, 0, 0, dp(4));
        addView(text);
        return text;
    }

    private int dp(int size) { return Math.round(size * getResources().getDisplayMetrics().density); }
}
