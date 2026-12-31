package dev.photoframe;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import dev.photoframe.common.FrameLog;
import dev.photoframe.common.NasClient;
import dev.photoframe.common.Tls;

/** One-way mirror: NAS folder -> local files dir. */
final class Sync {
    private static final String TAG = "Frame";

    static final class Result {
        int downloaded;
        int removed;
        int total;
        long bytes;

        boolean changed() {
            return downloaded + removed > 0;
        }
    }

    private Sync() {}

    static File photosDir(Context c) {
        File d = new File(c.getFilesDir(), "photos");
        d.mkdirs();
        return d;
    }

    static SharedPreferences state(Context c) {
        return c.getSharedPreferences("sync", Context.MODE_PRIVATE);
    }

    /** Throws on any failure, deleting nothing in that case. */
    static Result run(Context c) throws Exception {
        long t0 = System.currentTimeMillis();
        File dir = photosDir(c);
        NasClient nas = new NasClient(BuildConfig.NAS_URL, Tls.factory(c));
        nas.login(BuildConfig.NAS_USER, BuildConfig.NAS_PASSWORD);
        Result res = new Result();
        try {
            Map<String, NasClient.Remote> remote = new LinkedHashMap<>();
            nas.listAll(BuildConfig.NAS_FOLDER.replaceAll("/+$", ""), "", remote, 0);
            res.total = remote.size();

            String root = dir.getCanonicalPath() + File.separator;
            for (Map.Entry<String, NasClient.Remote> e : remote.entrySet()) {
                File f = new File(dir, e.getKey());
                if (!f.getCanonicalPath().startsWith(root)) continue; // never leave photos dir
                NasClient.Remote r = e.getValue();
                boolean same = f.isFile() && f.length() == r.size
                        && (r.mtime == 0 || f.lastModified() / 1000 == r.mtime);
                if (same) continue;
                f.getParentFile().mkdirs();
                File part = new File(f.getPath() + ".part");
                nas.download(r.path, part);
                if (r.size >= 0 && part.length() != r.size) {
                    part.delete();
                    throw new IOException("size mismatch " + e.getKey());
                }
                res.bytes += part.length();
                if (r.mtime > 0) part.setLastModified(r.mtime * 1000);
                f.delete();
                if (!part.renameTo(f)) throw new IOException("rename failed " + e.getKey());
                Log.i(TAG, "downloaded " + e.getKey());
                res.downloaded++;
            }
            res.removed = prune(dir, dir, remote);
        } finally {
            nas.logout();
        }
        long ms = System.currentTimeMillis() - t0;
        FrameLog.i("sync_ok", "total=" + res.total + " downloaded=" + res.downloaded
                + " removed=" + res.removed + " bytes=" + res.bytes + " ms=" + ms);
        state(c).edit().putString("lastTime", FrameLog.now()).putString("lastResult", "ok").apply();
        return res;
    }

    static void recordFailure(Context c, String error) {
        state(c).edit().putString("lastFailTime", FrameLog.now()).putString("lastResult", "fail: " + error).apply();
    }

    private static int prune(File root, File dir, Map<String, NasClient.Remote> remote) {
        int removed = 0;
        File[] list = dir.listFiles();
        if (list == null) return 0;
        for (File f : list) {
            if (f.isDirectory()) {
                removed += prune(root, f, remote);
                String[] left = f.list();
                if (left != null && left.length == 0 && !f.equals(root)) f.delete();
            } else {
                String rel = root.toURI().relativize(f.toURI()).getPath();
                if (f.getName().endsWith(".part") || !remote.containsKey(rel)) {
                    FrameLog.i("photo_removed", rel);
                    f.delete();
                    removed++;
                }
            }
        }
        return removed;
    }
}
