package dev.photoframe.updater;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import dev.photoframe.common.FrameLog;

/** After the frame has been replaced, bring it back to the screen. */
public class PackageReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (i.getData() == null || !Cfg.FRAME_PACKAGE.equals(i.getData().getSchemeSpecificPart())) return;
        FrameLog.i("frame_replaced", "launching frame");
        Watchdog.launchFrame(c);
    }
}
