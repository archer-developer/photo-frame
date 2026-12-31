package dev.photoframe;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import dev.photoframe.common.FrameLog;

/** Starts the frame after boot and after it has been updated. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        FrameLog.i("start_requested", String.valueOf(intent.getAction()));
        Intent i = new Intent(context, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(i);
    }
}
