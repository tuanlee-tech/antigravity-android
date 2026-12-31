package com.agy.security;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persists user preference and background timestamp for the optional App Lock.
 */
public final class BiometricLockPrefs {

    private static final String PREFS_NAME = "agy_security_prefs";
    private static final String KEY_ENABLED = "biometric_lock_enabled";
    private static final String KEY_LAST_BG_MS = "last_background_ms";

    /** Re-lock after 30 seconds in the background (or on every cold launch). */
    public static final long LOCK_GRACE_MS = 30_000L;

    private BiometricLockPrefs() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isEnabled(Context context) {
        if (context == null) {
            return false;
        }
        return prefs(context).getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context context, boolean enabled) {
        if (context == null) {
            return;
        }
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public static void recordBackgrounded(Context context) {
        if (context == null) {
            return;
        }
        prefs(context).edit().putLong(KEY_LAST_BG_MS, System.currentTimeMillis()).apply();
    }

    public static boolean shouldRelockAfterBackground(Context context) {
        if (!isEnabled(context)) {
            return false;
        }
        long lastBg = prefs(context).getLong(KEY_LAST_BG_MS, 0L);
        if (lastBg <= 0L) {
            return true;
        }
        return (System.currentTimeMillis() - lastBg) > LOCK_GRACE_MS;
    }

    public static void clearBackgroundTimestamp(Context context) {
        if (context == null) {
            return;
        }
        prefs(context).edit().remove(KEY_LAST_BG_MS).apply();
    }
}
