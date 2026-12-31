package dev.photoframe.updater;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

/** Alarm tick: keep the CPU awake while CheckService works. */
public class AlarmReceiver extends BroadcastReceiver {
    static PowerManager.WakeLock lock;

    @Override
    public void onReceive(Context c, Intent i) {
        synchronized (AlarmReceiver.class) {
            if (lock == null) {
                lock = ((PowerManager) c.getSystemService(Context.POWER_SERVICE))
                        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "updater");
                lock.setReferenceCounted(false);
            }
            lock.acquire(5 * 60 * 1000L); // safety timeout
        }
        c.startService(new Intent(c, CheckService.class));
    }

    static void release() {
        synchronized (AlarmReceiver.class) {
            if (lock != null && lock.isHeld()) lock.release();
        }
    }
}
