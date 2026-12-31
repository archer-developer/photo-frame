package dev.photoframe.updater;

import android.app.Application;
import android.os.Process;

import dev.photoframe.common.CrashHandler;
import dev.photoframe.common.FrameLog;

public class UpdaterApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        FrameLog.init(this, "updater", BuildConfig.VERSION_NAME);
        CrashHandler.install(this, null);
        FrameLog.i("process_start", "pid=" + Process.myPid());
    }
}
