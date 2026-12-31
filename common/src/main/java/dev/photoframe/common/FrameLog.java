package dev.photoframe.common;

import android.content.Context;
import android.util.Log;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Local JSON-lines event log, one file per UTC day: files/logs/&lt;app&gt;-YYYY-MM-DD.log.
 * Kept for 14 days. {@link LogUploader} mirrors the files to the NAS.
 */
public final class FrameLog {
    private static final String TAG = "FrameLog";
    private static final long KEEP_MS = 14L * 24 * 3600 * 1000;

    private static File dir;
    private static String app = "app";
    private static String version = "?";
    private static final SimpleDateFormat TS = fmt("yyyy-MM-dd'T'HH:mm:ss'Z'");
    private static final SimpleDateFormat DAY = fmt("yyyy-MM-dd");

    private FrameLog() {}

    private static SimpleDateFormat fmt(String p) {
        SimpleDateFormat f = new SimpleDateFormat(p, Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f;
    }

    public static synchronized void init(Context c, String appName, String versionName) {
        app = appName;
        version = versionName;
        dir = new File(c.getFilesDir(), "logs");
        dir.mkdirs();
        File[] fs = dir.listFiles();
        if (fs != null) {
            long cutoff = System.currentTimeMillis() - KEEP_MS;
            for (File f : fs) if (f.lastModified() < cutoff) f.delete();
        }
    }

    public static File dir() {
        return dir;
    }

    public static synchronized String now() {
        return TS.format(new Date());
    }

    public static void i(String event, String msg) {
        write("I", event, msg);
    }

    public static void w(String event, String msg) {
        write("W", event, msg);
    }

    public static void e(String event, String msg, Throwable t) {
        String m = msg == null ? "" : msg;
        if (t != null) {
            StringWriter sw = new StringWriter();
            t.printStackTrace(new PrintWriter(sw));
            m = m + "\n" + sw;
        }
        write("E", event, m);
    }

    private static synchronized void write(String level, String event, String msg) {
        Log.println("E".equals(level) ? Log.ERROR : "W".equals(level) ? Log.WARN : Log.INFO,
                TAG, event + " " + msg);
        if (dir == null) return;
        try {
            Date d = new Date();
            JSONObject o = new JSONObject();
            o.put("t", TS.format(d));
            o.put("lvl", level);
            o.put("app", app);
            o.put("v", version);
            o.put("ev", event);
            o.put("msg", msg == null ? "" : msg);
            File f = new File(dir, app + "-" + DAY.format(d) + ".log");
            try (FileOutputStream out = new FileOutputStream(f, true)) {
                out.write((o.toString() + "\n").getBytes("UTF-8"));
            }
        } catch (Exception ex) {
            Log.w(TAG, "log write failed", ex);
        }
    }
}
