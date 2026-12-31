package dev.photoframe.updater;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import dev.photoframe.common.FrameLog;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        FrameLog.i("boot", "updater " + BuildConfig.VERSION_NAME);
        Scheduler.ensureScheduled(c);
    }
}
