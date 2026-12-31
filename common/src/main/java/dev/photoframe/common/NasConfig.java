package dev.photoframe.common;

/** Connection settings for the NAS (File Station API). */
public final class NasConfig {
    public final String url;
    public final String user;
    public final String password;
    /** Remote folder where this device writes its logs, e.g. /home/frame-logs */
    public final String logRoot;

    public NasConfig(String url, String user, String password, String logRoot) {
        this.url = url;
        this.user = user;
        this.password = password;
        this.logRoot = logRoot;
    }
}
