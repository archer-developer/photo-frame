package dev.photoframe;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.File;

import dev.photoframe.common.Device;

/** Builds status.json: the "is the frame alive and healthy" snapshot. */
final class Status {
    private Status() {}

    static String json(Context c, boolean slideshowRunning) throws Exception {
        JSONObject o = Device.snapshot(c);
        o.put("app", "frame");
        o.put("version", BuildConfig.VERSION_NAME);
        o.put("versionCode", BuildConfig.VERSION_CODE);
        o.put("photos", count(Sync.photosDir(c)));
        o.put("slideshowRunning", slideshowRunning);
        SharedPreferences s = Sync.state(c);
        o.put("lastSyncOk", s.getString("lastTime", null));
        o.put("lastSyncFail", s.getString("lastFailTime", null));
        o.put("lastSyncResult", s.getString("lastResult", null));
        return o.toString(2);
    }

    private static int count(File dir) {
        int n = 0;
        File[] fs = dir.listFiles();
        if (fs == null) return 0;
        for (File f : fs) n += f.isDirectory() ? count(f) : (f.getName().endsWith(".part") ? 0 : 1);
        return n;
    }
}
