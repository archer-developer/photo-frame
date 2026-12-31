package dev.photoframe;

import dev.photoframe.common.NasConfig;

final class Cfg {
    private Cfg() {}

    static NasConfig nas() {
        return new NasConfig(BuildConfig.NAS_URL, BuildConfig.NAS_USER,
                BuildConfig.NAS_PASSWORD, BuildConfig.LOG_FOLDER);
    }
}
