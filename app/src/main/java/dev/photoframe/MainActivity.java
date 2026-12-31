package dev.photoframe;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import dev.photoframe.common.FrameLog;
import dev.photoframe.common.LogUploader;
import dev.photoframe.common.NasClient;

/** Full-screen endless slideshow of the local photo cache + background sync. */
public class MainActivity extends Activity {
    private static final String TAG = "Frame";
    private static final long FADE_MS = 800;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService syncExec = Executors.newSingleThreadExecutor();
    private final ExecutorService decodeExec = Executors.newSingleThreadExecutor();

    private ImageView front, back;
    private TextView status;
    private List<File> playlist = new ArrayList<>();
    private int index = 0;
    private boolean running;
    private int screenW, screenH;
    private String syncError;
    private int syncFailures;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_FULLSCREEN
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);

        DisplayMetrics dm = getResources().getDisplayMetrics();
        screenW = dm.widthPixels;
        screenH = dm.heightPixels;

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        back = newImageView();
        front = newImageView();
        back.setAlpha(0f);
        front.setAlpha(0f);
        root.addView(back);
        root.addView(front);

        status = new TextView(this);
        status.setTextColor(Color.LTGRAY);
        status.setTextSize(18);
        status.setGravity(Gravity.CENTER);
        status.setPadding(40, 40, 40, 40);
        root.addView(status, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
    }

    private ImageView newImageView() {
        ImageView v = new ImageView(this);
        v.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return v;
    }

    @Override
    protected void onStart() {
        super.onStart();
        running = true;
        reloadPlaylist();
        FrameLog.i("activity_start", "photos=" + playlist.size());
        ui.removeCallbacksAndMessages(null);
        ui.post(syncLoop);
        ui.post(slideLoop);
        ui.postDelayed(reportLoop, 45_000); // first report right after the first sync
    }

    @Override
    protected void onStop() {
        running = false;
        ui.removeCallbacksAndMessages(null);
        FrameLog.i("activity_stop", "");
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        syncExec.shutdownNow();
        decodeExec.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    // ---- sync ----

    private final Runnable syncLoop = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            syncExec.execute(new Runnable() {
                @Override
                public void run() {
                    boolean changed = false;
                    String err = null;
                    try {
                        changed = Sync.run(MainActivity.this).changed();
                    } catch (Exception e) {
                        err = e.getClass().getSimpleName() + ": " + e.getMessage();
                        Log.w(TAG, "sync failed: " + err, e);
                        FrameLog.e("sync_fail", err, e);
                        Sync.recordFailure(MainActivity.this, err);
                    }
                    final boolean ch = changed;
                    final String er = err;
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            syncError = er;
                            if (ch) reloadPlaylist();
                            if (playlist.isEmpty()) showEmptyStatus();
                            // After a failure (typically: Wi-Fi not up yet right after boot)
                            // retry soon with growing delays: 1, 2, 4, 8, 16 min, then the normal interval.
                            long normal = BuildConfig.SYNC_MINUTES * 60_000L;
                            syncFailures = er == null ? 0 : syncFailures + 1;
                            long delay = er == null ? normal
                                    : Math.min(normal, (1L << Math.min(syncFailures, 5)) * 30_000L);
                            if (running) ui.postDelayed(syncLoop, delay);
                        }
                    });
                }
            });
        }
    };

    // ---- remote reporting: logs + status.json to the NAS ----

    private final Runnable reportLoop = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            final boolean alive = running;
            syncExec.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        LogUploader.flush(MainActivity.this, Cfg.nas(), "frame",
                                Status.json(MainActivity.this, alive));
                    } catch (Exception e) {
                        FrameLog.w("report_fail", e.getClass().getSimpleName() + ": " + e.getMessage());
                    }
                }
            });
            ui.postDelayed(this, BuildConfig.REPORT_MINUTES * 60_000L);
        }
    };

    // ---- slideshow ----

    private void reloadPlaylist() {
        List<File> all = new ArrayList<>();
        collect(Sync.photosDir(this), all);
        Collections.shuffle(all);
        playlist = all;
        index = 0;
    }

    private void collect(File dir, List<File> out) {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) collect(f, out);
            else if (NasClient.isImage(f.getName())) out.add(f);
        }
    }

    private void showEmptyStatus() {
        status.setVisibility(View.VISIBLE);
        status.setText("Нет фотографий\nЖду синхронизации с NAS…"
                + (syncError == null ? "" : "\n\n" + syncError));
    }

    private final Runnable slideLoop = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            if (playlist.isEmpty()) {
                showEmptyStatus();
                ui.postDelayed(this, 5000);
                return;
            }
            if (index >= playlist.size()) {
                Collections.shuffle(playlist);
                index = 0;
            }
            final File f = playlist.get(index++);
            decodeExec.execute(new Runnable() {
                @Override
                public void run() {
                    final Bitmap bm = decode(f);
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!running) return;
                            if (bm != null) crossfadeTo(bm);
                            long delay = bm != null ? BuildConfig.SLIDE_SECONDS * 1000L : 200;
                            ui.postDelayed(slideLoop, delay);
                        }
                    });
                }
            });
        }
    };

    private void crossfadeTo(Bitmap bm) {
        status.setVisibility(View.GONE);
        float ratio = (bm.getWidth() / (float) bm.getHeight()) / (screenW / (float) screenH);
        back.setScaleType(ratio > 0.75f && ratio < 1.33f
                ? ImageView.ScaleType.CENTER_CROP : ImageView.ScaleType.FIT_CENTER);
        back.setImageBitmap(bm);
        back.animate().alpha(1f).setDuration(FADE_MS).start();
        front.animate().alpha(0f).setDuration(FADE_MS).start();
        ImageView t = front;
        front = back;
        back = t;
    }

    private Bitmap decode(File f) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            if (o.outWidth <= 0) {
                Log.w(TAG, "undecodable " + f);
                FrameLog.w("decode_fail", f.getName());
                return null;
            }
            int sample = 1;
            while (o.outWidth / (sample * 2) >= screenW * 1.0 && o.outHeight / (sample * 2) >= screenH * 1.0) {
                sample *= 2;
            }
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            Bitmap bm = BitmapFactory.decodeFile(f.getPath(), o);
            if (bm == null) return null;

            int rot = 0;
            try {
                int ori = new ExifInterface(f.getPath())
                        .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                if (ori == ExifInterface.ORIENTATION_ROTATE_90) rot = 90;
                else if (ori == ExifInterface.ORIENTATION_ROTATE_180) rot = 180;
                else if (ori == ExifInterface.ORIENTATION_ROTATE_270) rot = 270;
            } catch (Exception ignored) {
            }
            if (rot != 0) {
                Matrix m = new Matrix();
                m.postRotate(rot);
                Bitmap r = Bitmap.createBitmap(bm, 0, 0, bm.getWidth(), bm.getHeight(), m, true);
                if (r != bm) bm.recycle();
                bm = r;
            }
            return bm;
        } catch (OutOfMemoryError e) {
            Log.w(TAG, "OOM decoding " + f);
            FrameLog.w("decode_oom", f.getName());
            return null;
        }
    }
}
