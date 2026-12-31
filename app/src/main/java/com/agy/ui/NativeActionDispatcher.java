package com.agy.ui;

import android.util.Log;
import android.webkit.WebView;

import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Buffers native OS intents (Quick Settings tiles, shortcuts, Share Sheet,
 * Ask Antigravity, notification deep links) until the WebView bridge signals
 * ready, then flushes them in order to window.__agHandleNativeAction.
 */
public final class NativeActionDispatcher {

    private static final String TAG = "NativeActionDispatcher";

    private final Deque<JSONObject> pending = new ArrayDeque<>();
    private WebView webView;
    private boolean webReady = false;

    public synchronized void attachWebView(WebView view) {
        this.webView = view;
        if (webReady && view != null) {
            flushLocked();
        }
    }

    public synchronized void detachWebView() {
        this.webView = null;
        this.webReady = false;
    }

    public synchronized void setWebReady(boolean ready) {
        this.webReady = ready;
        if (ready && webView != null) {
            flushLocked();
        }
    }

    public synchronized void enqueue(JSONObject action) {
        if (action == null) {
            return;
        }
        pending.addLast(action);
        if (webReady && webView != null) {
            flushLocked();
        }
    }

    public synchronized void flush() {
        if (webReady && webView != null) {
            flushLocked();
        }
    }

    private void flushLocked() {
        final WebView target = this.webView;
        if (target == null || pending.isEmpty()) {
            return;
        }
        while (!pending.isEmpty()) {
            final JSONObject action = pending.removeFirst();
            final String json = action.toString();
            target.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        target.evaluateJavascript(
                                "window.__agHandleNativeAction && window.__agHandleNativeAction(" + json + ");",
                                null);
                    } catch (Throwable t) {
                        Log.w(TAG, "Failed to dispatch native action: " + t.getMessage());
                    }
                }
            });
        }
    }

    public static void dispatchVoiceResult(final WebView target, final String text, final boolean autoSubmit) {
        if (target == null || text == null || text.trim().isEmpty()) {
            return;
        }
        final String quotedText = JSONObject.quote(text);
        target.post(new Runnable() {
            @Override
            public void run() {
                try {
                    target.evaluateJavascript(
                            "window.__agOnNativeVoiceResult && window.__agOnNativeVoiceResult("
                                    + quotedText + "," + (autoSubmit ? "true" : "false") + ");",
                            null);
                } catch (Throwable t) {
                    Log.w(TAG, "Failed to dispatch voice result: " + t.getMessage());
                }
            }
        });
    }
}
