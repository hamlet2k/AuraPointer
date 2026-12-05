package dev.aurapointer;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;

/** Explicit hardware check. Invoking this test arranges open windows on the Aura. */
final class TidyShortcutCheck {
    static void run(Instrumentation test) {
        Bundle result = new Bundle();
        if (android.os.Build.VERSION.SDK_INT < 31 || !AuraHardware.isPuck()) {
            result.putString("error", "Run this check on an Aura puck.");
            test.finish(Activity.RESULT_CANCELED, result);
            return;
        }
        UiAutomation ui = test.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        try {
            AccessibilityServiceInfo info = ui.getServiceInfo();
            info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                    | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                    | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
            info.eventTypes = AccessibilityEvent.TYPE_WINDOWS_CHANGED | AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
            info.packageNames = new String[]{"com.android.systemui"};
            ui.setServiceInfo(info);
            SystemClock.sleep(300);
            boolean clicked = XrTidyUp.run(() -> XrTidyUp.pressButton(ui.getWindowsOnAllDisplays()), () -> {
                boolean opened = ui.performGlobalAction(AccessibilityService.GLOBAL_ACTION_ACCESSIBILITY_ALL_APPS);
                result.putBoolean("opened_app_tray", opened);
                return opened;
            });
            result.putBoolean("native_click_accepted", clicked);
            test.finish(clicked ? Activity.RESULT_OK : Activity.RESULT_CANCELED, result);
        } catch (Exception failure) {
            result.putString("error", failure.toString());
            test.finish(Activity.RESULT_CANCELED, result);
        }
    }
}
