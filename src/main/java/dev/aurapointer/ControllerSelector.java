package dev.aurapointer;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

/** A controller selection describes the user's intended input source, even when stopped. */
final class ControllerSelector extends LinearLayout {
    private final SettingsActivity page;
    private final RadioGroup choices;
    private final RadioButton puck, phone;
    private final Runnable refresh;
    private final boolean downloadedServicesHidden;
    private boolean phoneSelected, lastPhoneActive;

    ControllerSelector(SettingsActivity page, Bundle state, Runnable refresh) {
        super(page);
        this.page = page;
        this.refresh = refresh;
        downloadedServicesHidden = PhoneControlSetup.downloadedServicesHidden(page);
        setOrientation(VERTICAL);
        TextView heading = new TextView(page);
        heading.setText("Track with");
        heading.setAccessibilityHeading(true);
        addView(heading);
        choices = new RadioGroup(page);
        choices.setOrientation(HORIZONTAL);
        addView(choices);
        puck = choice("Aura puck");
        phone = choice("Phone");
        phoneSelected = AuraPhoneControls.prefs(page).getBoolean("phone_selected", false);
        lastPhoneActive = false;
        puck.setOnClickListener(v -> {
            select(false);
            if (AuraPhoneControls.tracking()) AuraPhoneControls.stopTracking();
            if (PointerService.hasMouse(page, PointerService.PHONE_MOUSE)) choosePhoneStop();
            if (RemoteTarget.ready(page) && !PointerService.session.started())
                page.startForegroundService(new Intent(page, PointerService.class).setAction(PointerService.HANDOFF));
            refresh.run();
        });
        phone.setOnClickListener(v -> {
            select(true);
            if (PointerService.session.started()) page.stopService(new Intent(page, PointerService.class));
            if (PointerService.hasMouse(page, PointerService.PHONE_MOUSE)) choosePhoneStop();
            refresh.run();
        });
    }

    private RadioButton choice(String name) {
        RadioButton option = new RadioButton(page);
        option.setId(View.generateViewId());
        option.setText(name);
        option.setMinHeight(Math.round(48 * getResources().getDisplayMetrics().density));
        choices.addView(option, new RadioGroup.LayoutParams(0, -2, 1));
        return option;
    }

    private void select(boolean value) {
        phoneSelected = value;
        AuraPhoneControls.prefs(page).edit().putBoolean("phone_selected", value).apply();
    }

    boolean phoneSelected() { return phoneSelected; }
    void choosePhoneStop() { ControllerProvider.request("stop"); }

    void render(boolean peer, TextView status, TextView detail, Button run) {
        boolean active = AuraPhoneControls.tracking();
        if (active && !lastPhoneActive) select(true);
        lastPhoneActive = active;
        choices.check(phoneSelected ? phone.getId() : puck.getId());
        if (peer) {
            status.setText("Existing Wi-Fi pointer active");
            detail.setText("");
            run.setText("Stop pointer");
            run.setEnabled(ControllerProvider.online());
        } else if (phoneSelected) {
            boolean approved = !AuraPhoneControls.prefs(page).getString(AuraPhoneControls.ADDRESS, "").isEmpty();
            status.setText(active ? "Tracking with phone" : "Bluetooth phone");
            boolean startOnPhone = downloadedServicesHidden || (approved && AuraPhoneControls.enabled());
            detail.setText(active ? "" : startOnPhone ? "Start the trackpad on your phone." : "Choose the paired phone for keyboard and pointer controls.");
            run.setText(active ? "Stop pointer" : "Phone connection");
            run.setEnabled(true);
        }
    }
}
