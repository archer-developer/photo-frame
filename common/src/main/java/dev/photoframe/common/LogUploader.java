package dev.photoframe.common;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;

/**
 * Mirrors local log files and status.json to the NAS under
 * &lt;logRoot&gt;/&lt;app&gt;/. A file is re-uploaded only when its size changed.
 */
public final class LogUploader {
    private LogUploader() {}

    public static void flush(Context c, NasConfig cfg, String app, String statusJson) throws Exception {
        File dir = FrameLog.dir();
        File[] files = dir == null ? null : dir.listFiles();
        SharedPreferences sp = c.getSharedPreferences("logup", Context.MODE_PRIVATE);

        boolean any = statusJson != null;
        if (files != null) {
            for (File f : files) {
                if (sp.getLong(f.getName(), -1) != f.length()) { any = true; break; }
            }
        }
        if (!any) return;

        NasClient nas = new NasClient(cfg.url, Tls.factory(c));
        nas.login(cfg.user, cfg.password);
        try {
            String dest = cfg.logRoot + "/" + app;
            if (files != null) {
                for (File f : files) {
                    long len = f.length();
                    if (sp.getLong(f.getName(), -1) == len) continue;
                    nas.upload(dest, f.getName(), f);
                    sp.edit().putLong(f.getName(), len).apply();
                }
            }
            if (statusJson != null) nas.upload(dest, "status.json", statusJson.getBytes("UTF-8"));
        } finally {
            nas.logout();
        }
    }
}
