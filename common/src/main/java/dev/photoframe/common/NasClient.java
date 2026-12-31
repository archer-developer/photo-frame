package dev.photoframe.common;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Map;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;

/** Minimal Synology File Station client: list, download, upload. */
public final class NasClient {

    public static final class Remote {
        public final String path;
        public final long size;
        public final long mtime; // seconds

        Remote(String path, long size, long mtime) {
            this.path = path;
            this.size = size;
            this.mtime = mtime;
        }
    }

    private final String base;
    private final SSLSocketFactory tls;
    private String sid;

    public NasClient(String baseUrl, SSLSocketFactory tls) {
        this.base = baseUrl.replaceAll("/+$", "");
        this.tls = tls;
    }

    public void login(String user, String password) throws Exception {
        JSONObject r = json(
                "api", "SYNO.API.Auth", "version", "3", "method", "login",
                "account", user, "passwd", password,
                "session", "FileStation", "format", "sid");
        sid = r.getJSONObject("data").getString("sid");
    }

    public void logout() {
        if (sid == null) return;
        try {
            json("api", "SYNO.API.Auth", "version", "3", "method", "logout", "session", "FileStation");
        } catch (Exception ignored) {
        }
        sid = null;
    }

    /**
     * Recursively lists images below {@code folder}; keys are paths relative to it.
     * Sub-folders whose name starts with "_" (e.g. _app) are skipped.
     */
    public void listAll(String folder, String rel, Map<String, Remote> out, int depth) throws Exception {
        if (depth > 5) return;
        String dir = rel.isEmpty() ? folder : folder + "/" + rel;
        int offset = 0;
        while (true) {
            JSONObject r = json(
                    "api", "SYNO.FileStation.List", "version", "2", "method", "list",
                    "folder_path", dir, "additional", "[\"size\",\"time\"]",
                    "offset", String.valueOf(offset), "limit", "1000");
            JSONObject data = r.getJSONObject("data");
            JSONArray files = data.getJSONArray("files");
            for (int i = 0; i < files.length(); i++) {
                JSONObject f = files.getJSONObject(i);
                String name = f.getString("name");
                String childRel = rel.isEmpty() ? name : rel + "/" + name;
                if (f.optBoolean("isdir")) {
                    if (!name.startsWith("_")) listAll(folder, childRel, out, depth + 1);
                } else if (isImage(name)) {
                    JSONObject add = f.optJSONObject("additional");
                    long size = add == null ? -1 : add.optLong("size", -1);
                    long mtime = 0;
                    if (add != null && add.optJSONObject("time") != null) {
                        mtime = add.getJSONObject("time").optLong("mtime", 0);
                    }
                    out.put(childRel, new Remote(f.getString("path"), size, mtime));
                }
            }
            offset += files.length();
            if (files.length() == 0 || offset >= data.optInt("total", 0)) break;
        }
    }

    public void download(String remotePath, File target) throws Exception {
        HttpsURLConnection c = open("/webapi/entry.cgi");
        c.setReadTimeout(120000);
        try {
            postBody(c, form(
                    "api", "SYNO.FileStation.Download", "version", "1", "method", "download",
                    "path", remotePath, "mode", "download", "_sid", sid));
            checkDownload(c, remotePath);
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(target)) {
                copy(in, out);
            }
        } finally {
            c.disconnect();
        }
    }

    public byte[] downloadBytes(String remotePath, int maxBytes) throws Exception {
        HttpsURLConnection c = open("/webapi/entry.cgi");
        try {
            postBody(c, form(
                    "api", "SYNO.FileStation.Download", "version", "1", "method", "download",
                    "path", remotePath, "mode", "download", "_sid", sid));
            checkDownload(c, remotePath);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bo.write(buf, 0, n);
                    if (bo.size() > maxBytes) throw new IOException("too large: " + remotePath);
                }
            }
            return bo.toByteArray();
        } finally {
            c.disconnect();
        }
    }

    public void upload(String destFolder, String name, byte[] data) throws Exception {
        uploadStream(destFolder, name, new java.io.ByteArrayInputStream(data), data.length);
    }

    public void upload(String destFolder, String name, File file) throws Exception {
        try (InputStream in = new FileInputStream(file)) {
            uploadStream(destFolder, name, in, file.length());
        }
    }

    private void uploadStream(String destFolder, String name, InputStream in, long length) throws Exception {
        String b = "----frame" + System.nanoTime();
        String head = field(b, "path", destFolder) + field(b, "create_parents", "true")
                + field(b, "overwrite", "true")
                + "--" + b + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + name
                + "\"\r\nContent-Type: application/octet-stream\r\n\r\n";
        String tail = "\r\n--" + b + "--\r\n";
        byte[] h = head.getBytes("UTF-8");
        byte[] t = tail.getBytes("UTF-8");

        HttpsURLConnection c = open("/webapi/entry.cgi?api=SYNO.FileStation.Upload&version=2&method=upload&_sid="
                + URLEncoder.encode(sid, "UTF-8"));
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + b);
        c.setFixedLengthStreamingMode(h.length + length + t.length);
        try {
            try (OutputStream o = c.getOutputStream()) {
                o.write(h);
                copy(in, o);
                o.write(t);
            }
            if (c.getResponseCode() != 200) throw new IOException("upload HTTP " + c.getResponseCode());
            JSONObject r = new JSONObject(read(c.getInputStream()));
            if (!r.optBoolean("success")) {
                JSONObject e = r.optJSONObject("error");
                throw new IOException("upload API error " + (e == null ? "?" : e.optInt("code")));
            }
        } finally {
            c.disconnect();
        }
    }

    public static boolean isImage(String name) {
        String n = name.toLowerCase();
        return n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png")
                || n.endsWith(".webp") || n.endsWith(".bmp") || n.endsWith(".gif");
    }

    // ---- http helpers ----

    private static void checkDownload(HttpURLConnection c, String path) throws IOException {
        int code = c.getResponseCode();
        if (code != 200) {
            // File Station answers 502 (or 404) when the file does not exist or is not readable.
            String hint = code == 502 || code == 404 ? " - file missing or no read permission" : "";
            throw new IOException("download HTTP " + code + hint + ": " + path);
        }
        String type = c.getContentType();
        if (type != null && type.startsWith("application/json")) {
            throw new IOException("download error " + path + ": " + read(c.getInputStream()));
        }
    }

    private HttpsURLConnection open(String pathAndQuery) throws IOException {
        HttpsURLConnection c = (HttpsURLConnection) new URL(base + pathAndQuery).openConnection();
        c.setSSLSocketFactory(tls);
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        return c;
    }

    private static void postBody(HttpURLConnection c, String body) throws IOException {
        try (OutputStream o = c.getOutputStream()) {
            o.write(body.getBytes("UTF-8"));
        }
    }

    private JSONObject json(String... kv) throws Exception {
        String[] all = kv;
        if (sid != null) {
            all = new String[kv.length + 2];
            System.arraycopy(kv, 0, all, 0, kv.length);
            all[kv.length] = "_sid";
            all[kv.length + 1] = sid;
        }
        HttpsURLConnection c = open("/webapi/entry.cgi");
        try {
            postBody(c, form(all));
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            JSONObject r = new JSONObject(read(c.getInputStream()));
            if (!r.optBoolean("success")) {
                JSONObject e = r.optJSONObject("error");
                throw new IOException("API error " + (e == null ? "?" : e.optInt("code")) + " (" + kv[1] + ")");
            }
            return r;
        } finally {
            c.disconnect();
        }
    }

    private static String field(String boundary, String name, String value) {
        return "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n";
    }

    private static String form(String... kv) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            if (sb.length() > 0) sb.append('&');
            sb.append(URLEncoder.encode(kv[i], "UTF-8")).append('=')
                    .append(URLEncoder.encode(kv[i + 1], "UTF-8"));
        }
        return sb.toString();
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        copy(in, bo);
        return bo.toString("UTF-8");
    }
}
