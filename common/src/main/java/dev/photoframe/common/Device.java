package dev.photoframe.common;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.BatteryManager;
import android.os.Build;
import android.os.StatFs;
import android.os.SystemClock;

import org.json.JSONObject;

/** Common device facts for status.json. */
public final class Device {
    private Device() {}

    public static JSONObject snapshot(Context c) throws Exception {
        JSONObject o = new JSONObject();
        o.put("time", FrameLog.now());
        o.put("uptimeMin", SystemClock.elapsedRealtime() / 60000);
        o.put("model", Build.MODEL);
        o.put("sdk", Build.VERSION.SDK_INT);

        Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b != null) {
            int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            o.put("battery", level < 0 ? -1 : level * 100 / Math.max(scale, 1));
            o.put("charging", b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0);
        }
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
        o.put("net", ni == null || !ni.isConnected() ? "none" : ni.getTypeName());
        StatFs fs = new StatFs(c.getFilesDir().getPath());
        o.put("freeMb", fs.getAvailableBytes() / 1048576);
        return o;
    }
}
