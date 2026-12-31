package com.agy.ui;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.util.Log;

import java.util.Arrays;

/**
 * Registers dynamic launcher app shortcuts (New run, Voice run) on API 25+.
 * Uses runtime package name resolution so both com.agy and com.agy.dev work.
 */
public final class ShortcutRegistrar {

    private static final String TAG = "ShortcutRegistrar";

    private ShortcutRegistrar() {
    }

    public static void register(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) {
            return;
        }
        try {
            ShortcutManager manager = context.getSystemService(ShortcutManager.class);
            if (manager == null) {
                return;
            }
            String pkg = context.getPackageName();

            Intent newRunIntent = new Intent(context, QuickActionActivity.class);
            newRunIntent.setAction(Intent.ACTION_VIEW);
            newRunIntent.putExtra(MainActivity.EXTRA_QUICK_ACTION, "new_run");
            newRunIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

            Intent voiceRunIntent = new Intent(context, QuickActionActivity.class);
            voiceRunIntent.setAction(Intent.ACTION_VIEW);
            voiceRunIntent.putExtra(MainActivity.EXTRA_QUICK_ACTION, "voice_run");
            voiceRunIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

            Intent remoteIntent = new Intent(context, QuickActionActivity.class);
            remoteIntent.setAction(Intent.ACTION_VIEW);
            remoteIntent.putExtra(MainActivity.EXTRA_QUICK_ACTION, "remote_console");
            remoteIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

            int newIconRes = resolveDrawable(context, pkg, "ic_tile_new_run");
            int voiceIconRes = resolveDrawable(context, pkg, "ic_tile_voice_run");
            int remoteIconRes = resolveDrawable(context, pkg, "ic_tile_remote");

            ShortcutInfo newRun = new ShortcutInfo.Builder(context, "new_run")
                    .setShortLabel("New run")
                    .setLongLabel("Start a new Antigravity run")
                    .setIcon(Icon.createWithResource(context, newIconRes))
                    .setIntent(newRunIntent)
                    .build();

            ShortcutInfo voiceRun = new ShortcutInfo.Builder(context, "voice_run")
                    .setShortLabel("Voice run")
                    .setLongLabel("Start a dictated Antigravity run")
                    .setIcon(Icon.createWithResource(context, voiceIconRes))
                    .setIntent(voiceRunIntent)
                    .build();

            ShortcutInfo remoteConsole = new ShortcutInfo.Builder(context, "remote_console")
                    .setShortLabel("Remote & PC")
                    .setLongLabel("Open Antigravity Cloud & Remote Control")
                    .setIcon(Icon.createWithResource(context, remoteIconRes))
                    .setIntent(remoteIntent)
                    .build();

            manager.setDynamicShortcuts(Arrays.asList(newRun, voiceRun, remoteConsole));
        } catch (Throwable t) {
            Log.w(TAG, "Failed to register dynamic shortcuts: " + t.getMessage());
        }
    }

    private static int resolveDrawable(Context context, String pkg, String name) {
        int id = context.getResources().getIdentifier(name, "drawable", pkg);
        if (id != 0) {
            return id;
        }
        int fallback = context.getResources().getIdentifier("ic_notification", "drawable", pkg);
        return fallback != 0 ? fallback : android.R.drawable.ic_menu_add;
    }
}
