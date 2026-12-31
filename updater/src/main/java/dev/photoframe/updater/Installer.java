package dev.photoframe.updater;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;

import java.io.File;

import dev.photoframe.common.FrameLog;

/** Asks the system installer to install the APK; the accessibility service confirms. */
final class Installer {
    private Installer() {}

    static SharedPreferences state(Context c) {
        return c.getSharedPreferences("update", Context.MODE_PRIVATE);
    }

    static int installedVersion(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(Cfg.FRAME_PACKAGE, 0).versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            return -1;
        }
    }

    static void request(Context c, File apk, int versionCode) {
        SharedPreferences sp = state(c);
        int attempts = sp.getInt("attempts_" + versionCode, 0) + 1;
        sp.edit().putInt("pendingVc", versionCode)
                .putLong("pendingTime", System.currentTimeMillis())
                .putInt("attempts_" + versionCode, attempts).apply();

        Arm.arm(c, 3 * 60 * 1000L);
        Intent i = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(Uri.fromFile(apk), "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        FrameLog.i("install_requested", "versionCode=" + versionCode + " attempt=" + attempts);
        c.startActivity(i);
    }
}
