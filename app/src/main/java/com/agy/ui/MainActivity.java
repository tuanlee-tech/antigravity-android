package com.agy.ui;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import com.agy.bridge.AndroidBridge;
import com.agy.core.CoreRuntimeState;
import com.agy.core.CoreServiceLauncher;
import com.agy.oauth.OAuthManager;
import com.agy.oauth.OAuthTokenStore;
import com.agy.runtime.RuntimeManager;
import com.agy.security.BiometricGate;
import com.agy.security.BiometricLockPrefs;
import com.agy.shell.ShizukuBridge;
import com.agy.theme.ThemeManager;
import com.agy.ui.lifecycle.AppLifecycle;
import com.agy.ui.lifecycle.BackNavigator;
import com.agy.ui.lifecycle.ThemeRefresher;
import com.agy.ui.splash.SplashController;
import com.agy.ui.webview.AgyWebChromeClient;
import com.agy.ui.webview.DesktopModePrefs;
import com.agy.ui.webview.WebViewHost;
import com.agy.util.HapticHelper;
import com.agy.util.SensitiveDataRedactor;
import com.agy.util.ViewParams;

/**
 * Activity host: builds the WebView, starts CoreServerService, shows the
 * three-dot splash until the core UI has rendered, and wires theming/OAuth.
 * All logic lives in the helper classes; this only wires them and polls.
 */
public class MainActivity extends Activity
        implements WebViewHost.Listener, AgyWebChromeClient.FileChooserCallback {

    public static final String EXTRA_QUICK_ACTION = "com.agy.extra.QUICK_ACTION";
    public static final String EXTRA_PREFILL_TEXT = "com.agy.extra.PREFILL_TEXT";
    public static final String EXTRA_CASCADE_ID = "com.agy.extra.CASCADE_ID";

    public static final int REQUEST_DIR_CHOOSER = 2002;
    public static final int REQUEST_VOICE_INPUT = 2003;
    public static final int REQUEST_BIOMETRIC_UNLOCK = 2004;

    private static final String TAG = "MainActivity";
    private static final int REQUEST_STORAGE = 100;
    private static final int REQUEST_NOTIFICATIONS = 101;
    private static final int REQUEST_FILE_CHOOSER = 1002;
    private static final long SPLASH_TIMEOUT_MS = 60000;
    private static final long POLL_STARTUP_INTERVAL_MS = 50;
    private static final long POLL_READY_INTERVAL_MS = 1000;

    public static volatile MainActivity activeActivity;

    private ValueCallback<Uri[]> filePathCallback;

    private ThemeManager themeManager;
    private OAuthManager oauthManager;
    private RuntimeManager runtimeManager;
    private ShizukuBridge shizukuBridge;
    private AndroidBridge androidBridge;
    private WebViewHost webViewHost;
    private SplashController splash;
    private FrameLayout rootLayout;
    private final NativeActionDispatcher actionDispatcher = new NativeActionDispatcher();
    private View lockOverlay;
    private boolean appLocked = false;
    private boolean authInFlight = false;
    private CancellationSignal authSignal;
    private boolean pendingVoiceLaunch = false;
    private boolean pendingVoiceAutoSubmit = false;
    private boolean nativeBridgeReady = false;

    private boolean appLoaded = false;
    private boolean activityResumed = false;
    private int loadedGeneration = -1;
    private long splashDeadline;

    private final Handler handler = new Handler(Looper.getMainLooper());

    /**
     * Runs for the whole activity life: it drives the splash, loads the app on
     * ready, and keeps watching for a post-ready core death.
     */
    private final Runnable pollServer = new Runnable() {
        @Override
        public void run() {
            watchCore();
            if (activityResumed) {
                handler.postDelayed(this, appLoaded
                        ? POLL_READY_INTERVAL_MS : POLL_STARTUP_INTERVAL_MS);
            }
        }
    };

    private void watchCore() {
        String error = CoreRuntimeState.lastError;
        if (error != null) {
            if (CoreRuntimeState.restarting) {
                splash.showTransient(error);
            } else {
                splash.showFatalError(error);
            }
            return;
        }
        if (CoreRuntimeState.serverUrl != null && webViewHost != null) {
            int generation = CoreRuntimeState.readyGeneration;
            if (!appLoaded || (loadedGeneration > 0 && generation != loadedGeneration)) {
                appLoaded = true;
                loadedGeneration = generation;
                splash.clearFatal();
                if (generation > 1) {
                    splash.showLoading();
                }
                webViewHost.loadApp();
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (appLoaded && !splash.isFatalShown()) {
                            Log.w(TAG, "watchdog: auto-dismissing splash after timeout");
                            dismissSplash();
                        }
                    }
                }, 10000);
            }
            return;
        }
        if (!appLoaded && CoreRuntimeState.serverUrl == null && !splash.isFatalShown()
                && System.currentTimeMillis() > splashDeadline) {
            splash.showFatalError("core did not start within " + (SPLASH_TIMEOUT_MS / 1000) + "s");
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        activeActivity = this;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);

        themeManager = new ThemeManager(this);
        themeManager.applyToActivity(this);


        oauthManager = new OAuthManager();
        runtimeManager = new RuntimeManager(this);
        shizukuBridge = new ShizukuBridge(this);
        androidBridge = new AndroidBridge(this, runtimeManager, shizukuBridge, themeManager);
        androidBridge.setActivity(this);
        webViewHost = new WebViewHost(this, themeManager, oauthManager, androidBridge, this);
        webViewHost.setListener(this);

        rootLayout = new FrameLayout(this);
        rootLayout.setBackgroundColor(themeManager.getBackgroundColor());
        setContentView(rootLayout);

        rootLayout.addView(webViewHost.getWebView(), ViewParams.full());
        actionDispatcher.attachWebView(webViewHost.getWebView());

        splash = new SplashController(this, themeManager, rootLayout);
        splash.setRetryListener(this::retryCore);
        rootLayout.addView(splash.view(), ViewParams.full());
        splash.loadInitial();

        splash.installExitAnimation(this);

        if (BiometricLockPrefs.isEnabled(this) && BiometricGate.isDeviceSecure(this)) {
            appLocked = true;
            showLockOverlay();
        }

        ShortcutRegistrar.register(this);
        handleIncomingIntent(getIntent());

        splashDeadline = System.currentTimeMillis() + SPLASH_TIMEOUT_MS;
        requestStoragePermissions();
        requestNotificationPermission();

        startCoreService();
    }

    private void startCoreService() {
        try {
            CoreServiceLauncher.start(this);
        } catch (Exception e) {
            showFatalError("cannot start core service: "
                    + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        }
    }

    /** Keep the splash visible and replace it with a readable failure message. */
    public void showFatalError(String message) {
        splash.showFatalError(message);
    }

    /** Retry re-runs install + start: stop the service, then start it again. */
    private void retryCore() {
        splash.clearFatal();
        appLoaded = false;
        loadedGeneration = -1;
        splashDeadline = System.currentTimeMillis() + SPLASH_TIMEOUT_MS;
        splash.showLoading();
        CoreServiceLauncher.stop(this);
        try {
            java.io.File marker = new java.io.File(runtimeManager.getRuntimeDir(), com.agy.runtime.RuntimePaths.RUNTIME_MARKER);
            if (marker.exists()) {
                marker.delete();
            }
        } catch (Exception ignored) {
        }
        handler.postDelayed(this::startCoreService, 400);
    }

    /**
     * Page load finished, but the Web UI has NOT necessarily painted yet (the
     * app bundle is large), so the splash is NOT dismissed here. Dismissal is
     * driven by web/patches/startup_ready.js -> AndroidBridge.onUiReady().
     */
    @Override
    public void onPageFinished(String url) {
        Log.i(TAG, "onPageFinished " + SensitiveDataRedactor.safeUrl(url));
    }

    /** Idempotent; called by AndroidBridge.onUiReady() on the main thread. */
    public void dismissSplash() {
        Log.i(TAG, "dismissSplash: fading out splashView (280ms)");
        splash.dismiss();
    }

    public boolean isDesktopMode() {
        return webViewHost != null ? webViewHost.isDesktopMode() : DesktopModePrefs.isDesktopMode(this);
    }

    public void setDesktopMode(boolean enabled) {
        if (webViewHost != null) {
            webViewHost.setDesktopMode(enabled);
        } else {
            DesktopModePrefs.setDesktopMode(this, enabled);
        }
    }

    @Override
    protected void onDestroy() {
        activityResumed = false;
        if (activeActivity == this) {
            activeActivity = null;
        }
        AppLifecycle.destroy(handler);
        if (androidBridge != null) {
            androidBridge.setActivity(null);
        }
        if (authSignal != null) {
            try {
                authSignal.cancel();
            } catch (Throwable ignored) {
            }
            authSignal = null;
        }
        actionDispatcher.detachWebView();
        if (rootLayout != null) {
            rootLayout.removeAllViews();
        }
        if (webViewHost != null) {
            WebView wv = webViewHost.getWebView();
            if (wv != null) {
                try {
                    wv.stopLoading();
                    wv.setWebChromeClient(null);
                    wv.setWebViewClient(null);
                    wv.setDownloadListener(null);
                    wv.destroy();
                } catch (Exception e) {
                    Log.w(TAG, "error destroying webView", e);
                }
            }
        }
        super.onDestroy();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        AppLifecycle.trimMemory(level, handler, webViewHost);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        refreshTheme();
    }

    @Override
    protected void onPause() {
        CoreRuntimeState.appInForeground = false;
        activityResumed = false;
        handler.removeCallbacks(pollServer);
        if (webViewHost != null) {
            AppLifecycle.pause(webViewHost.getWebView());
        }
        super.onPause();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (BiometricLockPrefs.isEnabled(this)) {
            BiometricLockPrefs.recordBackgrounded(this);
        }
        com.agy.theme.LauncherIconSwitcher.onAppBackgrounded(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        CoreRuntimeState.appInForeground = true;
        com.agy.core.AgentNotifier.clearAgentAlerts(this);
        activityResumed = true;
        activeActivity = this;
        if (webViewHost != null) {
            AppLifecycle.resume(webViewHost.getWebView());
        }
        refreshTheme();
        if (BiometricLockPrefs.shouldRelockAfterBackground(this) && BiometricGate.isDeviceSecure(this)) {
            appLocked = true;
            showLockOverlay();
        }
        if (appLocked) {
            triggerBiometricUnlock();
        } else {
            maybeFlushPendingVoiceLaunch();
        }
        handler.removeCallbacks(pollServer);
        handler.post(pollServer);
    }

    private void refreshTheme() {
        ThemeRefresher.refresh(this, themeManager, rootLayout, splash, webViewHost);
        if (themeManager != null) {
            com.agy.theme.LauncherIconSwitcher.scheduleSwitch(themeManager.isDark());
        }
        if (webViewHost != null && webViewHost.getWebView() != null) {
            String resolved = themeManager != null ? themeManager.getTheme() : "light";
            webViewHost.getWebView().evaluateJavascript(
                    "window.__AG_RESOLVED_THEME__='" + resolved + "'; window.__agOnSystemThemeChanged && window.__agOnSystemThemeChanged();", null);
        }
    }

    @Override
    public void onBackPressed() {
        if (!BackNavigator.handle(webViewHost != null ? webViewHost.getWebView() : null)) {
            super.onBackPressed();
        }
    }

    private void requestStoragePermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                if (!android.os.Environment.isExternalStorageManager()) {
                    Intent intent = new Intent(
                            android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                    intent.setData(Uri.parse("package:" + getPackageName()));
                    startActivity(intent);
                }
            } catch (Exception e) {
                try {
                    startActivity(new Intent(
                            android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                } catch (Exception ignored) {
                }
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED
                    || checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{
                        android.Manifest.permission.READ_EXTERNAL_STORAGE,
                        android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                }, REQUEST_STORAGE);
            }
        }
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                String perm = "android.permission.POST_NOTIFICATIONS";
                if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{perm}, REQUEST_NOTIFICATIONS);
                }
            } catch (Throwable t) {
                Log.w(TAG, "notification permission check failed: " + t.getMessage());
            }
        }
    }

    @Override
    public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> callback,
                                      WebChromeClient.FileChooserParams fileChooserParams) {
        if (filePathCallback != null) {
            filePathCallback.onReceiveValue(null);
            filePathCallback = null;
        }
        this.filePathCallback = callback;

        Intent chooserIntent = null;

        // 1. Try standard intent built by Chromium WebChromeClient
        if (fileChooserParams != null) {
            try {
                Intent defaultIntent = fileChooserParams.createIntent();
                if (defaultIntent != null) {
                    chooserIntent = Intent.createChooser(defaultIntent, "Select Media / Files");
                }
            } catch (Throwable t) {
                Log.w(TAG, "fileChooserParams.createIntent failed: " + t.getMessage());
            }
        }

        // 2. Fallback to universal ACTION_GET_CONTENT chooser (supports Gallery, Photos, Files)
        if (chooserIntent == null) {
            Intent contentIntent = new Intent(Intent.ACTION_GET_CONTENT);
            contentIntent.addCategory(Intent.CATEGORY_OPENABLE);
            contentIntent.setType("*/*");
            if (fileChooserParams != null) {
                String[] acceptTypes = fileChooserParams.getAcceptTypes();
                if (acceptTypes != null && acceptTypes.length > 0) {
                    List<String> validMimes = new ArrayList<>();
                    for (String type : acceptTypes) {
                        if (type != null && type.contains("/")) {
                            validMimes.add(type.trim());
                        }
                    }
                    if (!validMimes.isEmpty()) {
                        contentIntent.putExtra(Intent.EXTRA_MIME_TYPES, validMimes.toArray(new String[0]));
                    }
                }
                if (fileChooserParams.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
                    contentIntent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                }
            }
            chooserIntent = Intent.createChooser(contentIntent, "Select Media / Files");
        }

        try {
            startActivityForResult(chooserIntent, REQUEST_FILE_CHOOSER);
            return true;
        } catch (Throwable e) {
            Log.w(TAG, "Chooser failed, fallback to plain GET_CONTENT: " + e.getMessage());
            try {
                Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
                fallback.addCategory(Intent.CATEGORY_OPENABLE);
                fallback.setType("*/*");
                if (fileChooserParams != null
                        && fileChooserParams.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
                    fallback.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                }
                startActivityForResult(fallback, REQUEST_FILE_CHOOSER);
                return true;
            } catch (Throwable ex) {
                Log.e(TAG, "Cannot launch file chooser: " + ex.getMessage());
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                    filePathCallback = null;
                }
                return false;
            }
        }
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        try {
            String quickAction = intent.getStringExtra(EXTRA_QUICK_ACTION);
            if (quickAction != null && !quickAction.trim().isEmpty()) {
                intent.removeExtra(EXTRA_QUICK_ACTION);
                String qa = quickAction.trim();
                JSONObject action = new JSONObject().put("type", qa);
                actionDispatcher.enqueue(action);
                if ("voice_run".equals(qa)) {
                    pendingVoiceLaunch = true;
                    pendingVoiceAutoSubmit = false;
                    maybeFlushPendingVoiceLaunch();
                }
            }
            String prefill = intent.getStringExtra(EXTRA_PREFILL_TEXT);
            if (prefill != null && !prefill.trim().isEmpty()) {
                intent.removeExtra(EXTRA_PREFILL_TEXT);
                actionDispatcher.enqueue(new JSONObject()
                        .put("type", "prefill_prompt")
                        .put("text", prefill));
            }
            String cascadeId = intent.getStringExtra(EXTRA_CASCADE_ID);
            if (cascadeId != null && !cascadeId.trim().isEmpty()) {
                intent.removeExtra(EXTRA_CASCADE_ID);
                actionDispatcher.enqueue(new JSONObject()
                        .put("type", "open_conversation")
                        .put("cascadeId", cascadeId.trim()));
            }
        } catch (Throwable t) {
            Log.w(TAG, "Failed to parse incoming intent: " + t.getMessage());
        }
    }

    public void onNativeBridgeReady() {
        nativeBridgeReady = true;
        actionDispatcher.setWebReady(true);
        actionDispatcher.flush();
        maybeFlushPendingVoiceLaunch();
    }

    public void launchVoiceInput(boolean autoSubmit) {
        if (appLocked) {
            pendingVoiceLaunch = true;
            pendingVoiceAutoSubmit = autoSubmit;
            return;
        }
        pendingVoiceLaunch = false;
        pendingVoiceAutoSubmit = autoSubmit;
        VoiceInputHelper.launch(this, REQUEST_VOICE_INPUT, "Speak your Antigravity prompt...");
    }

    private void maybeFlushPendingVoiceLaunch() {
        if (pendingVoiceLaunch && !appLocked && activityResumed && nativeBridgeReady) {
            launchVoiceInput(pendingVoiceAutoSubmit);
        }
    }

    public void performHaptic(String style) {
        View anchor = rootLayout != null ? rootLayout : getWindow().getDecorView();
        HapticHelper.perform(anchor, this, style);
    }

    public void openRemoteConsole(String pathOrUrl) {
        boolean dark = themeManager != null && themeManager.isDark();
        RemoteLauncher.open(this, pathOrUrl, dark);
    }

    public boolean canUseBiometricLock() {
        return BiometricGate.isDeviceSecure(this);
    }

    public boolean isBiometricLockEnabled() {
        return BiometricLockPrefs.isEnabled(this);
    }

    public boolean setBiometricLockEnabled(boolean enabled) {
        if (enabled && !BiometricGate.isDeviceSecure(this)) {
            return false;
        }
        BiometricLockPrefs.setEnabled(this, enabled);
        if (!enabled) {
            BiometricLockPrefs.clearBackgroundTimestamp(this);
            appLocked = false;
            hideLockOverlay();
        }
        return true;
    }

    private void showLockOverlay() {
        if (rootLayout == null) {
            return;
        }
        if (lockOverlay == null) {
            boolean dark = themeManager != null && themeManager.isDark();
            LinearLayout panel = new LinearLayout(this);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setGravity(Gravity.CENTER);
            panel.setBackgroundColor(themeManager != null ? themeManager.getBackgroundColor()
                    : (dark ? 0xFF0E1014 : 0xFFFFFFFF));
            panel.setClickable(true);
            panel.setFocusable(true);

            TextView title = new TextView(this);
            title.setText("Antigravity is locked");
            title.setTextSize(20f);
            title.setTextColor(dark ? 0xFFE6E9F0 : 0xFF111318);
            title.setGravity(Gravity.CENTER);

            TextView subtitle = new TextView(this);
            subtitle.setText("Verify your identity to continue");
            subtitle.setTextSize(14f);
            subtitle.setTextColor(dark ? 0xFF8B95A7 : 0xFF64748B);
            subtitle.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = 12;
            subLp.bottomMargin = 32;

            Button unlockBtn = new Button(this);
            unlockBtn.setText("Unlock");
            unlockBtn.setAllCaps(false);
            unlockBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    triggerBiometricUnlock();
                }
            });

            panel.addView(title);
            panel.addView(subtitle, subLp);
            panel.addView(unlockBtn);
            lockOverlay = panel;
            rootLayout.addView(lockOverlay, ViewParams.full());
        } else {
            lockOverlay.setVisibility(View.VISIBLE);
            lockOverlay.bringToFront();
        }
    }

    private void hideLockOverlay() {
        if (lockOverlay != null) {
            lockOverlay.setVisibility(View.GONE);
        }
    }

    private void triggerBiometricUnlock() {
        if (authInFlight || !appLocked) {
            return;
        }
        authInFlight = true;
        authSignal = BiometricGate.authenticate(this, REQUEST_BIOMETRIC_UNLOCK,
                new BiometricGate.Callback() {
                    @Override
                    public void onSuccess() {
                        authInFlight = false;
                        authSignal = null;
                        appLocked = false;
                        BiometricLockPrefs.clearBackgroundTimestamp(MainActivity.this);
                        hideLockOverlay();
                        maybeFlushPendingVoiceLaunch();
                    }

                    @Override
                    public void onFailed(String reason) {
                        authInFlight = false;
                        authSignal = null;
                        showLockOverlay();
                    }

                    @Override
                    public void onCancelled() {
                        authInFlight = false;
                        authSignal = null;
                        showLockOverlay();
                    }
                });
    }

    public void launchDirectoryPicker() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                try {
                    Uri initialUri = android.provider.DocumentsContract.buildDocumentUri(
                            "com.android.externalstorage.documents", "primary:Documents");
                    intent.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, initialUri);
                } catch (Throwable ignored) {
                }
            }
            startActivityForResult(intent, REQUEST_DIR_CHOOSER);
        } catch (Throwable t) {
            Log.w(TAG, "Cannot launch directory picker: " + t.getMessage());
            if (webViewHost != null && webViewHost.getWebView() != null) {
                webViewHost.getWebView().evaluateJavascript("window.__onDirectoryPicked && window.__onDirectoryPicked(null);", null);
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_BIOMETRIC_UNLOCK) {
            authInFlight = false;
            authSignal = null;
            if (resultCode == RESULT_OK) {
                appLocked = false;
                BiometricLockPrefs.clearBackgroundTimestamp(this);
                hideLockOverlay();
                maybeFlushPendingVoiceLaunch();
            } else {
                showLockOverlay();
            }
            return;
        }
        if (requestCode == REQUEST_VOICE_INPUT) {
            String spoken = VoiceInputHelper.extractText(resultCode, data);
            if (spoken != null && webViewHost != null && webViewHost.getWebView() != null) {
                NativeActionDispatcher.dispatchVoiceResult(
                        webViewHost.getWebView(), spoken, pendingVoiceAutoSubmit);
            }
            pendingVoiceAutoSubmit = false;
            return;
        }
        if (requestCode == REQUEST_DIR_CHOOSER) {
            String realPath = null;
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                Uri treeUri = data.getData();
                try {
                    grantUriPermission(getPackageName(), treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Throwable ignored) {}
                try {
                    getContentResolver().takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Throwable ignored) {}
                realPath = com.agy.util.DocumentsContractHelper.resolveTreeUriToPath(this, treeUri);
            }
            if (webViewHost != null && webViewHost.getWebView() != null) {
                final String path = realPath;
                webViewHost.getWebView().post(new Runnable() {
                    @Override
                    public void run() {
                        String jsArg = path != null ? org.json.JSONObject.quote(path) : "null";
                        webViewHost.getWebView().evaluateJavascript(
                                "window.__onDirectoryPicked && window.__onDirectoryPicked(" + jsArg + ");", null);
                    }
                });
            }
            return;
        }
        if (requestCode == REQUEST_FILE_CHOOSER) {
            if (filePathCallback != null) {
                Uri[] results = null;
                try {
                    results = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
                } catch (Throwable t) {
                    Log.w(TAG, "parseResult error: " + t.getMessage());
                }
                if (results == null && resultCode == RESULT_OK && data != null) {
                    ClipData clipData = data.getClipData();
                    if (clipData != null && clipData.getItemCount() > 0) {
                        results = new Uri[clipData.getItemCount()];
                        for (int i = 0; i < clipData.getItemCount(); i++) {
                            results[i] = clipData.getItemAt(i).getUri();
                        }
                    } else if (data.getData() != null) {
                        results = new Uri[]{data.getData()};
                    } else if (data.getDataString() != null) {
                        results = new Uri[]{Uri.parse(data.getDataString())};
                    }
                }
                if (results != null) {
                    for (Uri uri : results) {
                        if (uri != null) {
                            try {
                                grantUriPermission(getPackageName(), uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            } catch (Throwable ignored) {}
                            try {
                                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            } catch (Throwable ignored) {}
                        }
                    }
                }
                filePathCallback.onReceiveValue(results);
                filePathCallback = null;
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == com.agy.ui.download.FileDownloader.REQUEST_STORAGE_DOWNLOAD) {
            WebView wv = (webViewHost != null) ? webViewHost.getWebView() : null;
            com.agy.ui.download.FileDownloader.onPermissionResult(this, wv, requestCode, grantResults);
        }
    }
}
