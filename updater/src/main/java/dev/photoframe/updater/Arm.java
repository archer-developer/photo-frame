package dev.photoframe.updater;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * The accessibility service may press installer buttons only while "armed",
 * i.e. shortly after this app itself requested an install. Any other install
 * dialog (user's or another app's) is left alone.
 */
final class Arm {
    private static final String PREFS = "arm";
    private static final String KEY = "until";

    private Arm() {}

    static void arm(Context c, long millis) {
        sp(c).edit().putLong(KEY, System.currentTimeMillis() + millis).apply();
    }

    static void disarm(Context c) {
        sp(c).edit().putLong(KEY, 0).apply();
    }

    static boolean isArmed(Context c) {
        return System.currentTimeMillis() < sp(c).getLong(KEY, 0);
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
