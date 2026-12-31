package dev.photoframe.updater;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import dev.photoframe.common.FrameLog;

/** Manual control: versions, "Update now", and the updater's own event log. */
public class StatusActivity extends Activity {
    private static final int LOG_LINES = 80;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView info;
    private TextView log;
    private Button update;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Scheduler.ensureScheduled(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 32, 32, 32);

        info = new TextView(this);
        info.setTextSize(17);
        root.addView(info);

        update = new Button(this);
        update.setText("Обновить");
        update.setTextSize(20);
        update.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FrameLog.i("manual_update", "button pressed");
                Installer.state(StatusActivity.this).edit().putBoolean("busy", true).apply();
                startService(new Intent(StatusActivity.this, CheckService.class).putExtra("force", true));
                refresh();
            }
        });
        root.addView(update);

        Button open = new Button(this);
        open.setText("Открыть рамку");
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Watchdog.launchFrame(StatusActivity.this);
            }
        });
        root.addView(open);

        TextView head = new TextView(this);
        head.setText("Журнал updater (новые сверху, время UTC)");
        head.setTextSize(15);
        head.setPadding(0, 24, 0, 8);
        root.addView(head);

        log = new TextView(this);
        log.setTypeface(Typeface.MONOSPACE);
        log.setTextSize(12);
        root.addView(log);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
        ui.postDelayed(tick, 2000);
    }

    @Override
    protected void onPause() {
        ui.removeCallbacks(tick);
        super.onPause();
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refresh();
            ui.postDelayed(this, 2000);
        }
    };

    private void refresh() {
        SharedPreferences sp = Installer.state(this);
        boolean busy = sp.getBoolean("busy", false);
        update.setEnabled(!busy);
        update.setText(busy ? "Идёт проверка…" : "Обновить");

        int installed = Installer.installedVersion(this);
        String installedName = "не установлена";
        try {
            installedName = getPackageManager().getPackageInfo(Cfg.FRAME_PACKAGE, 0).versionName;
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        int remote = sp.getInt("remoteVc", -1);
        String remoteText = remote < 0 ? "ещё не проверялось"
                : sp.getString("remoteName", "?") + " (код " + remote + ")"
                + (remote > installed ? "  ← есть обновление" : "  ← актуально");

        info.setText("Рамка (установлена): " + installedName + " (код " + installed + ")"
                + "\nНа сервере: " + remoteText
                + "\nUpdater: " + BuildConfig.VERSION_NAME
                + "\nСлужба доступности: " + (CheckService.accessibilityOn(this) ? "включена" : "ВЫКЛЮЧЕНА")
                + "\nПроверка: " + sp.getString("lastCheckTime", "—")
                + "\nРезультат: " + sp.getString("lastResult", "—"));
        log.setText(renderLog());
    }

    /** Last LOG_LINES events from the local log files, newest first, errors in red. */
    private CharSequence renderLog() {
        File dir = FrameLog.dir();
        File[] files = dir == null ? null : dir.listFiles();
        SpannableStringBuilder sb = new SpannableStringBuilder();
        if (files == null) return sb;
        List<File> mine = new ArrayList<>();
        for (File f : files) if (f.getName().startsWith("updater-")) mine.add(f);
        File[] sorted = mine.toArray(new File[0]);
        Arrays.sort(sorted);

        List<String> lines = new ArrayList<>();
        for (File f : sorted) {
            try (BufferedReader r = new BufferedReader(new FileReader(f))) {
                String l;
                while ((l = r.readLine()) != null) {
                    if (l.startsWith("{")) lines.add(l);
                }
            } catch (Exception ignored) {
            }
        }
        Collections.reverse(lines);
        int n = Math.min(lines.size(), LOG_LINES);
        for (int i = 0; i < n; i++) {
            try {
                JSONObject o = new JSONObject(lines.get(i));
                String t = o.optString("t");
                String time = t.length() >= 19 ? t.substring(5, 10) + " " + t.substring(11, 19) : t;
                String msg = o.optString("msg");
                int nl = msg.indexOf('\n');
                if (nl > 0) msg = msg.substring(0, nl);
                if (msg.length() > 140) msg = msg.substring(0, 140) + "…";
                String lvl = o.optString("lvl");
                int start = sb.length();
                sb.append(time).append(' ').append(lvl).append(' ').append(o.optString("ev"))
                        .append(msg.isEmpty() ? "" : "  " + msg).append('\n');
                int color = "E".equals(lvl) ? Color.rgb(200, 30, 30)
                        : "W".equals(lvl) ? Color.rgb(200, 120, 0) : Color.DKGRAY;
                sb.setSpan(new ForegroundColorSpan(color), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } catch (Exception ignored) {
            }
        }
        return sb;
    }
}
