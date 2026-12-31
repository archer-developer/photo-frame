package dev.photoframe.updater;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.SystemClock;

import dev.photoframe.common.FrameLog;

/** Wakes the updater every 5 minutes (watchdog + update schedule) via an inexact repeating alarm. */
final class Scheduler {
    static final long INTERVAL_MS = 5 * 60 * 1000L;

    private Scheduler() {}

    /**
     * Idempotent: does nothing when the alarm is already registered with the current interval.
     * Re-registers it when the interval changed (e.g. after an updater upgrade).
     */
    static void ensureScheduled(Context c) {
        Intent i = new Intent(c, AlarmReceiver.class);
        SharedPreferences sp = Installer.state(c);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);

        PendingIntent existing = PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_NO_CREATE);
        if (existing != null) {
            if (sp.getLong("alarmInterval", 0) == INTERVAL_MS) return;
            am.cancel(existing);
            FrameLog.i("alarm_rescheduled", "interval changed to " + INTERVAL_MS / 60000 + " min");
        }
        PendingIntent pi = PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT);
        am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + 60_000, INTERVAL_MS, pi);
        sp.edit().putLong("alarmInterval", INTERVAL_MS).apply();
        FrameLog.i("alarm_scheduled", "every " + INTERVAL_MS / 60000 + " min");
    }
}
