package dev.photoframe;

import android.app.Application;
import android.os.Process;

import dev.photoframe.common.CrashHandler;
import dev.photoframe.common.FrameLog;

public class FrameApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        FrameLog.init(this, "frame", BuildConfig.VERSION_NAME);
        CrashHandler.install(this, MainActivity.class);
        FrameLog.i("process_start", "pid=" + Process.myPid() + " versionCode=" + BuildConfig.VERSION_CODE);
    }
}
