package dev.aurapointer;

import android.os.SystemClock;
import android.util.SparseArray;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.List;
import java.util.concurrent.Callable;

final class XrTidyUp {
    private static final String SYSTEM_UI = "com.android.systemui";
    private static final String TASKBAR_BUTTON = SYSTEM_UI + ":id/taskbar_tidy_up";
    private static final String HOME_BUTTON = SYSTEM_UI + ":id/tidy_up_button";

    private XrTidyUp() { }

    static boolean run(Callable<Boolean> pressButton, Callable<Boolean> openAppTray) throws Exception {
        if (pressButton.call()) return true;
        if (!openAppTray.call()) return false;
        // The tray opens asynchronously on its own XR display.
        long deadline = SystemClock.elapsedRealtime() + 2400;
        do {
            Thread.sleep(150);
            if (pressButton.call()) return true;
        } while (SystemClock.elapsedRealtime() < deadline);
        return false;
    }

    static boolean pressButton(SparseArray<List<AccessibilityWindowInfo>> displays) {
        for (int display = 0; display < displays.size(); display++) {
            for (AccessibilityWindowInfo window : displays.valueAt(display)) {
                AccessibilityNodeInfo root = window.getRoot();
                if (root == null || !SYSTEM_UI.equals(root.getPackageName())) continue;
                if (pressInTree(root)) return true;
            }
        }
        return false;
    }

    private static boolean pressInTree(AccessibilityNodeInfo node) {
        if (node == null || !SYSTEM_UI.equals(node.getPackageName())) return false;
        String id = node.getViewIdResourceName();
        if ((TASKBAR_BUTTON.equals(id) || HOME_BUTTON.equals(id)) && node.isVisibleToUser()
                && node.isEnabled() && node.isClickable()) {
            return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            if (pressInTree(node.getChild(i))) return true;
        }
        return false;
    }
}
