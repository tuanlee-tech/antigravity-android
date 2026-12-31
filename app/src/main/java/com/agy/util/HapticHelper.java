package com.agy.util;

import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.View;

/**
 * Lightweight, rate-limited haptic feedback helper mapped to platform constants.
 */
public final class HapticHelper {

    private static final long MIN_INTERVAL_MS = 35L;
    private static volatile long lastTriggerMs = 0L;

    private HapticHelper() {
    }

    public static void perform(View anchor, Context context, String style) {
        if (anchor == null || context == null) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastTriggerMs < MIN_INTERVAL_MS) {
            return;
        }
        lastTriggerMs = now;

        final int feedbackConstant = resolveConstant(style);
        anchor.post(new Runnable() {
            @Override
            public void run() {
                try {
                    anchor.performHapticFeedback(
                            feedbackConstant,
                            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private static int resolveConstant(String style) {
        String s = style == null ? "light" : style.trim().toLowerCase(java.util.Locale.US);
        if ("confirm".equals(s)) {
            return Build.VERSION.SDK_INT >= 30
                    ? HapticFeedbackConstants.CONFIRM
                    : HapticFeedbackConstants.VIRTUAL_KEY;
        }
        if ("reject".equals(s)) {
            return Build.VERSION.SDK_INT >= 30
                    ? HapticFeedbackConstants.REJECT
                    : HapticFeedbackConstants.LONG_PRESS;
        }
        if ("medium".equals(s)) {
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                    ? HapticFeedbackConstants.CONTEXT_CLICK
                    : HapticFeedbackConstants.VIRTUAL_KEY;
        }
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP
                ? HapticFeedbackConstants.CLOCK_TICK
                : HapticFeedbackConstants.KEYBOARD_TAP;
    }
}
