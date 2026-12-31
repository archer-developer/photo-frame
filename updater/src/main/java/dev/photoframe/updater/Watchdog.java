package dev.photoframe.updater;

import android.content.Context;
import android.content.Intent;

import java.io.BufferedReader;
import java.io.InputStreamReader;

import dev.photoframe.common.FrameLog;

/** Starts the frame if its process is gone. */
final class Watchdog {
    private Watchdog() {}

    /**
     * Android 5.1.1+ hides other apps' processes from ActivityManager, so read
     * the process table with "ps" (every process is visible before Android 7).
     * When the table cannot be read, report "running" so we never interfere blindly.
     */
    static boolean frameRunning(Context c) {
        try {
            Process p = new ProcessBuilder("ps").redirectErrorStream(true).start();
            boolean sawAny = false;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = r.readLine()) != null) {
                    String t = line.trim();
                    if (t.isEmpty() || t.startsWith("USER")) continue;
                    sawAny = true;
                    if (t.endsWith(" " + Cfg.FRAME_PACKAGE)) return true;
                }
            } finally {
                p.destroy();
            }
            return !sawAny;
        } catch (Exception e) {
            return true;
        }
    }

    static void ensureRunning(Context c) {
        if (Installer.installedVersion(c) < 0) return; // frame not installed
        if (frameRunning(c)) return;
        FrameLog.w("watchdog_start_frame", "frame process not running");
        launchFrame(c);
    }

    static void launchFrame(Context c) {
        Intent i = c.getPackageManager().getLaunchIntentForPackage(Cfg.FRAME_PACKAGE);
        if (i == null) return;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }
}
