package com.agy.ui;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import com.agy.oauth.CustomTabLauncher;
import com.agy.theme.ThemeColors;
import com.agy.util.SensitiveDataRedactor;

import java.util.List;
import java.util.Locale;

/**
 * Opens official Antigravity Remote Agents / Remote Control PC dashboard
 * (https://antigravity.google.com) in a themed Chrome Custom Tab so full Google
 * Sign-In and WebRTC work seamlessly without exposing AndroidBridge to external
 * origins or triggering an app deep-link loop.
 */
public final class RemoteLauncher {

    private static final String TAG = "RemoteLauncher";
    public static final String DEFAULT_REMOTE_URL = "https://antigravity.google.com";

    private static final String EXTRA_SESSION = "android.support.customtabs.extra.SESSION";
    private static final String EXTRA_TOOLBAR_COLOR = "android.support.customtabs.extra.TOOLBAR_COLOR";
    private static final String EXTRA_SECONDARY_TOOLBAR_COLOR = "android.support.customtabs.extra.SECONDARY_TOOLBAR_COLOR";
    private static final String EXTRA_ENABLE_URLBAR_HIDING = "android.support.customtabs.extra.ENABLE_URLBAR_HIDING";
    private static final String EXTRA_TITLE_VISIBILITY = "android.support.customtabs.extra.TITLE_VISIBILITY";
    private static final String EXTRA_COLOR_SCHEME = "androidx.browser.customtabs.extra.COLOR_SCHEME";

    private RemoteLauncher() {
    }

    public static Uri sanitizeRemoteUri(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            return Uri.parse(DEFAULT_REMOTE_URL);
        }
        String trimmed = rawUrl.trim();
        if (trimmed.startsWith("/")) {
            return Uri.parse(DEFAULT_REMOTE_URL + trimmed);
        }
        Uri parsed;
        try {
            parsed = Uri.parse(trimmed);
        } catch (Exception e) {
            return Uri.parse(DEFAULT_REMOTE_URL);
        }
        String scheme = parsed.getScheme();
        String host = parsed.getHost();
        if (scheme == null || host == null || !"https".equalsIgnoreCase(scheme)) {
            return null;
        }
        String lowerHost = host.toLowerCase(Locale.US);
        if (!"antigravity.google.com".equals(lowerHost) && !"antigravity.google".equals(lowerHost)) {
            return null;
        }
        if (parsed.getUserInfo() != null) {
            return null;
        }
        return parsed;
    }

    public static boolean open(Context context, String rawUrl, boolean dark) {
        if (context == null) {
            return false;
        }
        Uri uri = sanitizeRemoteUri(rawUrl);
        if (uri == null) {
            Log.w(TAG, "Rejected non-official remote URL: " + SensitiveDataRedactor.safeUrl(rawUrl));
            return false;
        }

        int toolbarColor = dark ? ThemeColors.COLOR_DARK : ThemeColors.COLOR_LIGHT;
        Intent intent = new Intent(Intent.ACTION_VIEW, uri);
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        Bundle sessionBundle = new Bundle();
        sessionBundle.putBinder(EXTRA_SESSION, null);
        intent.putExtras(sessionBundle);
        intent.putExtra(EXTRA_TOOLBAR_COLOR, toolbarColor);
        intent.putExtra(EXTRA_SECONDARY_TOOLBAR_COLOR, toolbarColor);
        intent.putExtra(EXTRA_ENABLE_URLBAR_HIDING, true);
        intent.putExtra(EXTRA_TITLE_VISIBILITY, 1);
        intent.putExtra(EXTRA_COLOR_SCHEME, dark ? 2 : 1);

        String ownPkg = context.getPackageName();
        String browserPkg = CustomTabLauncher.resolveDefaultBrowserPackage(context);
        if (browserPkg == null || browserPkg.equals(ownPkg)) {
            browserPkg = findFallbackBrowserPackage(context, ownPkg);
        }

        if (browserPkg != null && !browserPkg.equals(ownPkg)) {
            intent.setPackage(browserPkg);
            try {
                context.startActivity(intent);
                Log.i(TAG, "Opened remote console in browser pkg=" + browserPkg
                        + " url=" + SensitiveDataRedactor.safeUrl(uri.toString()));
                return true;
            } catch (Exception e) {
                Log.w(TAG, "Failed opening custom tab in pkg=" + browserPkg + ": " + e.getMessage());
            }
        }

        // Last resort: plain chooser without explicit package.
        try {
            Intent fallback = new Intent(Intent.ACTION_VIEW, uri);
            fallback.addCategory(Intent.CATEGORY_BROWSABLE);
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            Intent chooser = Intent.createChooser(fallback, "Open Antigravity Remote");
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(chooser);
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Failed opening remote console: " + e.getMessage());
            return false;
        }
    }

    private static String findFallbackBrowserPackage(Context context, String ownPkg) {
        PackageManager pm = context.getPackageManager();
        if (pm == null) {
            return null;
        }
        Intent probe = new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"));
        probe.addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            List<ResolveInfo> list = pm.queryIntentActivities(probe, 0);
            if (list == null) {
                return null;
            }
            for (ResolveInfo ri : list) {
                if (ri == null || ri.activityInfo == null) {
                    continue;
                }
                String pkg = ri.activityInfo.packageName;
                if (pkg == null || pkg.isEmpty() || pkg.equals(ownPkg)) {
                    continue;
                }
                if ("android".equals(pkg)
                        || "com.android.internal.app.ResolverActivity".equals(pkg)
                        || "com.android.internal.app.ChooserActivity".equals(pkg)
                        || "com.google.android.gms".equals(pkg)
                        || "com.google.android.googlequicksearchbox".equals(pkg)) {
                    continue;
                }
                return pkg;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
