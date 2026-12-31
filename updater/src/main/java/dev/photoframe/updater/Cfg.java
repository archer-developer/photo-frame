package dev.photoframe.updater;

import dev.photoframe.common.NasConfig;

final class Cfg {
    static final String FRAME_PACKAGE = "dev.photoframe";

    private Cfg() {}

    static NasConfig nas() {
        return new NasConfig(BuildConfig.NAS_URL, BuildConfig.NAS_USER,
                BuildConfig.NAS_PASSWORD, BuildConfig.LOG_FOLDER);
    }
}
