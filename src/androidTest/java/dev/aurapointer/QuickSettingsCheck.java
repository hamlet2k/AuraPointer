package dev.aurapointer;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Intent;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;

import java.io.IOException;
import java.util.List;

/** Device regression. Requires a paired puck, its pinned tile, and wrist control initially off. */
final class QuickSettingsCheck {
    static void run(Instrumentation test) {
        Bundle result = new Bundle();
        Activity activity = test.startActivitySync(new Intent(test.getTargetContext(), SettingsActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        UiAutomation ui = test.getUiAutomation();
        boolean startedOff = !PointerService.hasMouse(activity, PointerService.MOUSE);
        try {
            check(WristPointerTile.isAdded(activity), "Pin the Aura Pointer tile before running this check");
            check(startedOff, "Start with wrist control off");
            openTile(ui, false);
            tapTile(ui, false);
            awaitMouse(activity, true);
            openTile(ui, true);
            // XR can keep a settings surface listening while the app changes the session.
            appButton(test, activity, "Stop pointer");
            awaitMouse(activity, false);
            findTile(ui, false);
            shade(ui, "collapse");
            appButton(test, activity, "Start pointer");
            awaitMouse(activity, true);
            openTile(ui, true);
            tapTile(ui, true);
            awaitMouse(activity, false);
            // The stop action leaves Quick Settings visible. Its subtitle must change in place.
            findTile(ui, false);
            shade(ui, "collapse");
            openTile(ui, false);
            result.putString("quick-settings", "App and visible tile agreed with the registered wrist mouse in both directions");
        } catch (Exception error) {
            result.putString("error", error.toString());
        } finally {
            shade(ui, "collapse");
            if (startedOff) activity.stopService(new Intent(activity, PointerService.class));
            test.runOnMainSync(activity::finish);
        }
        test.finish(result.containsKey("error") ? Activity.RESULT_CANCELED : Activity.RESULT_OK, result);
    }

    private static void appButton(Instrumentation test, Activity activity, String label) {
        boolean[] clicked = {false};
        test.runOnMainSync(() -> clicked[0] = SettingsCheck.clickVisible(activity, label));
        check(clicked[0], "Missing app button: " + label);
    }

    /** Run on a puck with its tile pinned and one or more external controllers already tracking. */
    static void stopAll(Instrumentation test) {
        android.content.Context puck = test.getTargetContext();
        UiAutomation ui = test.getUiAutomation();
        Bundle result = new Bundle();
        try {
            check(AuraHardware.isPuck(), "This check requires an Aura puck");
            shade(ui, "expand-settings");
            AccessibilityNodeInfo tile = findTile(ui, true, null);
            check(BluetoothTracking.state() != 0 || PointerService.hasMouse(puck, PointerService.PHONE_MOUSE) ||
                    PointerService.browserStatus() == ControllerSelector.Status.ACTIVE ||
                    PointerService.browserStatus() == ControllerSelector.Status.HANDS, "Start an external pointer first");
            check(tile.performAction(AccessibilityNodeInfo.ACTION_CLICK), "SystemUI rejected the tile tap");
            findTile(ui, false, null);
            long deadline = SystemClock.uptimeMillis() + 15000;
            while (PointerService.session.started() || PointerService.browserOrigin() != null ||
                    BluetoothTracking.state() != 0 || AuraPhoneControls.tracking() ||
                    PointerService.hasMouse(puck, PointerService.PHONE_MOUSE)) {
                check(SystemClock.uptimeMillis() < deadline, "A pointer session survived the tile tap");
                SystemClock.sleep(100);
            }
            result.putString("quick-settings-stop-all", "One tile tap stopped all observed sessions");
        } catch (Exception error) {
            result.putString("error", error.toString());
        } finally {
            shade(ui, "collapse");
        }
        test.finish(result.containsKey("error") ? Activity.RESULT_CANCELED : Activity.RESULT_OK, result);
    }

    private static void awaitMouse(Activity activity, boolean expected) {
        long deadline = SystemClock.uptimeMillis() + 15000;
        do {
            if (PointerService.hasMouse(activity, PointerService.MOUSE) == expected
                    && PointerService.session.running() == expected) return;
            SystemClock.sleep(100);
        } while (SystemClock.uptimeMillis() < deadline);
        throw new IllegalStateException("Expected mouse " + expected + ", service reports " + PointerService.session.message);
    }

    private static void shade(UiAutomation ui, String command) {
        // Drain the command output so the next action runs after the status bar command returns.
        try (ParcelFileDescriptor.AutoCloseInputStream output = new ParcelFileDescriptor.AutoCloseInputStream(
                ui.executeShellCommand("cmd statusbar " + command))) {
            while (output.read() != -1) { }
        } catch (IOException error) {
            throw new IllegalStateException("Status bar command failed", error);
        }
    }

    private static void openTile(UiAutomation ui, boolean on) {
        shade(ui, "expand-settings");
        findTile(ui, on);
    }

    private static void tapTile(UiAutomation ui, boolean on) {
        check(findTile(ui, on).performAction(AccessibilityNodeInfo.ACTION_CLICK), "SystemUI rejected the tile tap");
    }

    private static AccessibilityNodeInfo findTile(UiAutomation ui, boolean on) {
        return findTile(ui, on, on ? "Wrist control on" : "Wrist control off");
    }

    private static AccessibilityNodeInfo findTile(UiAutomation ui, boolean on, String expected) {
        long deadline = SystemClock.uptimeMillis() + 12000;
        do {
            AccessibilityNodeInfo root = ui.getRootInActiveWindow();
            if (root != null && "com.android.systemui".equals(root.getPackageName())) {
                List<AccessibilityNodeInfo> tiles = root.findAccessibilityNodeInfosByText("Aura Pointer");
                for (AccessibilityNodeInfo tile : tiles) {
                    if (tile.isClickable() && (expected == null ? tile.isCheckable() && tile.isChecked() == on :
                            !tile.findAccessibilityNodeInfosByText(expected).isEmpty())) {
                        check(!tile.isCheckable() || tile.isChecked() == on, "Tile switch disagrees with " + expected);
                        return tile;
                    }
                }
                if (tiles.isEmpty()) {
                    List<AccessibilityNodeInfo> pagers = root.findAccessibilityNodeInfosByViewId("com.android.systemui:id/qs_pager");
                    if (!pagers.isEmpty() && pagers.get(0).performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
                        SystemClock.sleep(400);
                    }
                }
            }
            SystemClock.sleep(100);
        } while (SystemClock.uptimeMillis() < deadline);
        throw new IllegalStateException("Quick Settings did not show " + (expected == null ? (on ? "active tile" : "inactive tile") : expected));
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
