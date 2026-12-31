package dev.photoframe.common;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Process;

/**
 * Writes every uncaught exception (with stack) to {@link FrameLog} and, if a
 * restart activity is given, brings the app back a few seconds later.
 */
public final class CrashHandler implements Thread.UncaughtExceptionHandler {
    private final Context ctx;
    private final Class<? extends Activity> restart;
    private final Thread.UncaughtExceptionHandler previous;

    private CrashHandler(Context c, Class<? extends Activity> restart) {
        this.ctx = c.getApplicationContext();
        this.restart = restart;
        this.previous = Thread.getDefaultUncaughtExceptionHandler();
    }

    public static void install(Context c, Class<? extends Activity> restartActivity) {
        Thread.setDefaultUncaughtExceptionHandler(new CrashHandler(c, restartActivity));
    }

    @Override
    public void uncaughtException(Thread t, Throwable e) {
        try {
            FrameLog.e("crash", "thread=" + t.getName(), e);
            if (restart != null) {
                SharedPreferences sp = ctx.getSharedPreferences("crash", Context.MODE_PRIVATE);
                long now = System.currentTimeMillis();
                long last = sp.getLong("last", 0);
                sp.edit().putLong("last", now).commit();
                // crash loop protection: restart quickly the first time, then back off
                long delay = now - last < 60_000 ? 60_000 : 3_000;
                Intent i = new Intent(ctx, restart).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                PendingIntent pi = PendingIntent.getActivity(ctx, 1, i, PendingIntent.FLAG_UPDATE_CURRENT);
                ((AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE))
                        .set(AlarmManager.RTC, now + delay, pi);
                FrameLog.i("crash_restart_scheduled", "in " + delay + " ms");
            }
        } catch (Throwable ignored) {
        }
        if (previous != null) previous.uncaughtException(t, e);
        else {
            Process.killProcess(Process.myPid());
            System.exit(10);
        }
    }
}
