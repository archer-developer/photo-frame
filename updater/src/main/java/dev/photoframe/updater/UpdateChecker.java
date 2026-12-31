package dev.photoframe.updater;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.security.MessageDigest;

import dev.photoframe.common.FrameLog;
import dev.photoframe.common.NasClient;
import dev.photoframe.common.Tls;

/**
 * Reads APP_FOLDER/version.json from the NAS:
 * {"versionCode":3,"versionName":"1.2","file":"frame-3.apk","sha256":"..."}
 * and installs that APK if it is newer than the installed frame.
 * Android itself refuses an APK with a different signing key, so a planted
 * file cannot replace the frame.
 */
final class UpdateChecker {
    private static final long RETRY_BLOCK_MS = 6L * 3600 * 1000;

    private UpdateChecker() {}

    static String check(Context c) throws Exception {
        SharedPreferences sp = Installer.state(c);
        int installed = Installer.installedVersion(c);

        // Outcome of the previous install request.
        int pending = sp.getInt("pendingVc", 0);
        if (pending > 0) {
            long age = System.currentTimeMillis() - sp.getLong("pendingTime", 0);
            if (installed >= pending) {
                FrameLog.i("update_ok", "frame now at versionCode=" + installed);
                sp.edit().remove("pendingVc").remove("attempts_" + pending).apply();
            } else if (age < 20 * 60 * 1000L) {
                return "install_in_progress vc=" + pending;
            } else {
                FrameLog.e("update_failed", "versionCode=" + pending + " not installed after "
                        + age / 60000 + " min", null);
                sp.edit().remove("pendingVc").putLong("blockedUntil_" + pending,
                        System.currentTimeMillis() + RETRY_BLOCK_MS).apply();
            }
        }

        NasClient nas = new NasClient(BuildConfig.NAS_URL, Tls.factory(c));
        nas.login(BuildConfig.NAS_USER, BuildConfig.NAS_PASSWORD);
        try {
            String folder = BuildConfig.APP_FOLDER.replaceAll("/+$", "");
            JSONObject v = new JSONObject(new String(nas.downloadBytes(folder + "/version.json", 16 * 1024), "UTF-8"));
            int vc = v.getInt("versionCode");
            String file = v.getString("file");
            String sha = v.getString("sha256").toLowerCase();
            if (!file.matches("[A-Za-z0-9._-]+\\.apk")) throw new IOException("bad file name in version.json");
            sp.edit().putInt("remoteVc", vc).putString("remoteName", v.optString("versionName", "?"))
                    .putString("remoteTime", FrameLog.now()).apply();

            if (vc <= installed) return "up_to_date installed=" + installed + " remote=" + vc;
            if (System.currentTimeMillis() < sp.getLong("blockedUntil_" + vc, 0)) {
                return "blocked_after_failures vc=" + vc;
            }
            if (sp.getInt("attempts_" + vc, 0) >= 3) {
                sp.edit().putLong("blockedUntil_" + vc, System.currentTimeMillis() + RETRY_BLOCK_MS)
                        .putInt("attempts_" + vc, 0).apply();
                FrameLog.e("update_giveup", "versionCode=" + vc + " failed 3 times, pausing 6h", null);
                return "giving_up vc=" + vc;
            }

            File apk = new File(c.getExternalFilesDir(null), file);
            if (!apk.isFile() || !sha256(apk).equals(sha)) {
                FrameLog.i("update_download", file);
                nas.download(folder + "/" + file, apk);
                if (!sha256(apk).equals(sha)) {
                    apk.delete();
                    throw new IOException("sha256 mismatch for " + file);
                }
            }
            PackageInfo pi = c.getPackageManager().getPackageArchiveInfo(apk.getPath(), 0);
            if (pi == null || !Cfg.FRAME_PACKAGE.equals(pi.packageName) || pi.versionCode != vc) {
                apk.delete();
                throw new IOException("APK does not match version.json (package/versionCode)");
            }
            Installer.request(c, apk, vc);
            return "install_requested vc=" + vc + " (installed " + installed + ")";
        } finally {
            nas.logout();
        }
    }

    private static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
