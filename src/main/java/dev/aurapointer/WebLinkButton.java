package dev.aurapointer;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.widget.Button;
import android.widget.Toast;

final class WebLinkButton extends Button {
    WebLinkButton(Activity owner, int label, int address) {
        super(owner, null, android.R.attr.borderlessButtonStyle);
        setAllCaps(false);
        setText(label);
        setTextColor(owner.getColor(R.color.mint));
        String url = owner.getString(address);
        setOnClickListener(v -> {
            try {
                owner.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(owner, url, Toast.LENGTH_LONG).show();
            }
        });
    }
}
