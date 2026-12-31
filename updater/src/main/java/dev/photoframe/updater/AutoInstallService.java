package dev.photoframe.updater;

import android.accessibilityservice.AccessibilityService;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.List;

/** Presses "Install" / "Done" in the system package installer while armed. */
public class AutoInstallService extends AccessibilityService {
    private static final String TAG = "Updater";
    private static final String INSTALLER = "com.android.packageinstaller";
    private int lastDump;

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!Arm.isArmed(this)) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || !INSTALLER.equals(String.valueOf(root.getPackageName()))) return;

        StringBuilder sb = new StringBuilder();
        dump(root, 0, sb);
        int h = sb.toString().hashCode();
        if (h != lastDump) { // log each distinct screen once, to learn this ROM's layout
            lastDump = h;
            Log.i(TAG, "installer window:\n" + sb);
        }

        // Button ids used by the AOSP 5.x installer; "ok_button" is Next/Install, "done_button" is Done.
        if (click(root, "ok_button")) return;
        if (click(root, "done_button")) {
            Arm.disarm(this);
            Log.i(TAG, "install finished, disarmed");
        }
    }

    private boolean click(AccessibilityNodeInfo root, String id) {
        List<AccessibilityNodeInfo> nodes =
                root.findAccessibilityNodeInfosByViewId(INSTALLER + ":id/" + id);
        if (nodes == null) return false;
        for (AccessibilityNodeInfo n : nodes) {
            if (n.isEnabled() && n.isClickable()) {
                boolean ok = n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                Log.i(TAG, "click " + id + " text=" + n.getText() + " -> " + ok);
                if (ok) return true;
            }
        }
        return false;
    }

    private void dump(AccessibilityNodeInfo n, int depth, StringBuilder sb) {
        if (n == null || depth > 12) return;
        sb.append("  ");
        for (int i = 0; i < depth; i++) sb.append(' ');
        sb.append(n.getClassName()).append(" id=").append(n.getViewIdResourceName())
                .append(" text=").append(n.getText())
                .append(n.isClickable() ? " [click]" : "")
                .append(n.isEnabled() ? "" : " [disabled]").append('\n');
        for (int i = 0; i < n.getChildCount(); i++) dump(n.getChild(i), depth + 1, sb);
    }

    @Override
    public void onInterrupt() {}

    @Override
    protected void onServiceConnected() {
        Log.i(TAG, "accessibility service connected");
        // The system restarts this service after boot, so it doubles as a boot hook.
        Scheduler.ensureScheduled(this);
    }
}
