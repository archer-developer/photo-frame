package dev.photoframe.updater;

import android.app.IntentService;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.Settings;

import org.json.JSONObject;

import dev.photoframe.common.Device;
import dev.photoframe.common.FrameLog;
import dev.photoframe.common.LogUploader;

/** Every alarm tick: watchdog; once per UPDATE_MINUTES: update check + report to the NAS. */
public class CheckService extends IntentService {
    public CheckService() {
        super("CheckService");
    }

    @Override
    protected void onHandleIntent(Intent intent) {
        try {
            Watchdog.ensureRunning(this);

            boolean force = intent != null && intent.getBooleanExtra("force", false);
            SharedPreferences sp = Installer.state(this);
            long now = System.currentTimeMillis();
            long due = sp.getLong("lastCheck", 0) + BuildConfig.UPDATE_MINUTES * 60_000L - 60_000L;
            if (!force && now < due) return;

            sp.edit().putLong("lastCheck", now).putBoolean("busy", true).apply();
            String result;
            try {
                result = UpdateChecker.check(this);
                FrameLog.i("update_check", result);
            } catch (Exception e) {
                result = "error: " + e.getClass().getSimpleName() + ": " + e.getMessage();
                FrameLog.e("update_check_fail", result, e);
            }
            sp.edit().putString("lastResult", result).putString("lastCheckTime", FrameLog.now())
                    .putBoolean("busy", false).apply();

            try {
                LogUploader.flush(this, Cfg.nas(), "updater", status(result));
            } catch (Exception e) {
                FrameLog.w("report_fail", e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        } finally {
            AlarmReceiver.release();
        }
    }

    private String status(String lastResult) throws Exception {
        JSONObject o = Device.snapshot(this);
        o.put("app", "updater");
        o.put("version", BuildConfig.VERSION_NAME);
        o.put("frameInstalledVersionCode", Installer.installedVersion(this));
        o.put("frameRunning", Watchdog.frameRunning(this));
        o.put("accessibilityEnabled", accessibilityOn(this));
        o.put("lastCheckResult", lastResult);
        return o.toString(2);
    }

    static boolean accessibilityOn(android.content.Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return s != null && s.contains(c.getPackageName() + "/");
    }
}
