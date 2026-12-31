package com.agy.ui;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.util.Log;

import com.agy.theme.ThemeManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Translucent trampoline activity receiving Quick Settings tile launches,
 * dynamic launcher shortcuts, Android Share Sheet items, and "Ask Antigravity"
 * ACTION_PROCESS_TEXT selections.
 */
public final class QuickActionActivity extends Activity {

    private static final String TAG = "QuickActionActivity";
    private static final int MAX_SHARED_FILES = 10;
    private static final long MAX_SHARED_BYTES = 25L * 1024L * 1024L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent incoming = getIntent();
        Intent target = new Intent(this, MainActivity.class);
        target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        if (incoming != null) {
            String action = incoming.getAction();
            String quickAction = incoming.getStringExtra(MainActivity.EXTRA_QUICK_ACTION);

            if (quickAction != null && !quickAction.trim().isEmpty()) {
                String qa = quickAction.trim();
                if ("remote_console".equals(qa)) {
                    boolean dark = isDarkTheme();
                    RemoteLauncher.open(this, null, dark);
                    finish();
                    return;
                }
                target.putExtra(MainActivity.EXTRA_QUICK_ACTION, qa);
            } else if (Intent.ACTION_VIEW.equals(action) && incoming.getData() != null) {
                if (handleViewDeepLink(incoming.getData(), target)) {
                    finish();
                    return;
                }
            } else if (Intent.ACTION_PROCESS_TEXT.equals(action)
                    && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                CharSequence selected = incoming.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
                if (selected != null && selected.toString().trim().length() > 0) {
                    target.putExtra(MainActivity.EXTRA_PREFILL_TEXT,
                            "Explain or help with:\n\n" + selected.toString().trim());
                }
            } else if (Intent.ACTION_SEND.equals(action)) {
                handleSend(incoming, target);
            } else if (Intent.ACTION_SEND_MULTIPLE.equals(action)) {
                handleSendMultiple(incoming, target);
            }
        }

        try {
            startActivity(target);
        } catch (Throwable t) {
            Log.e(TAG, "Failed to forward quick action to MainActivity: " + t.getMessage());
        }
        finish();
    }

    private boolean isDarkTheme() {
        try {
            return new ThemeManager(this).isDark();
        } catch (Throwable ignored) {
            return true;
        }
    }

    /**
     * Returns true if the deep link was handled directly (e.g. opened in a
     * Chrome Custom Tab) and QuickActionActivity should finish immediately.
     */
    private boolean handleViewDeepLink(Uri data, Intent target) {
        String scheme = data.getScheme();
        if (scheme == null) {
            return false;
        }
        String lowerScheme = scheme.toLowerCase(Locale.US);
        if ("antigravity".equals(lowerScheme)) {
            String host = data.getHost() == null ? "" : data.getHost().toLowerCase(Locale.US);
            if ("new".equals(host)) {
                target.putExtra(MainActivity.EXTRA_QUICK_ACTION, "new_run");
                return false;
            }
            if ("voice".equals(host)) {
                target.putExtra(MainActivity.EXTRA_QUICK_ACTION, "voice_run");
                return false;
            }
            if ("remote".equals(host) || "r".equals(host)) {
                String path = data.getPath() == null ? "" : data.getPath();
                String query = data.getEncodedQuery();
                String remotePath = "/" + host + path + (query != null && !query.isEmpty() ? "?" + query : "");
                RemoteLauncher.open(this, remotePath, isDarkTheme());
                return true;
            }
            target.putExtra(MainActivity.EXTRA_QUICK_ACTION, "new_run");
            return false;
        }
        if ("https".equals(lowerScheme)) {
            RemoteLauncher.open(this, data.toString(), isDarkTheme());
            return true;
        }
        return false;
    }

    private void handleSend(Intent incoming, Intent target) {
        String subject = incoming.getStringExtra(Intent.EXTRA_SUBJECT);
        String text = incoming.getStringExtra(Intent.EXTRA_TEXT);
        Uri stream = getStreamExtra(incoming);

        StringBuilder prompt = new StringBuilder();
        if (subject != null && !subject.trim().isEmpty()) {
            prompt.append(subject.trim()).append("\n\n");
        }
        if (text != null && !text.trim().isEmpty()) {
            prompt.append(text.trim());
        }
        if (stream != null) {
            File saved = copySharedUri(stream);
            if (saved != null) {
                if (prompt.length() > 0) {
                    prompt.append("\n\n");
                }
                prompt.append("Shared file: ").append(saved.getAbsolutePath());
            }
        }
        if (prompt.length() > 0) {
            target.putExtra(MainActivity.EXTRA_PREFILL_TEXT, prompt.toString());
        }
    }

    private void handleSendMultiple(Intent incoming, Intent target) {
        String text = incoming.getStringExtra(Intent.EXTRA_TEXT);
        List<Uri> streams = getMultipleStreamExtras(incoming);

        StringBuilder prompt = new StringBuilder();
        if (text != null && !text.trim().isEmpty()) {
            prompt.append(text.trim());
        }
        int count = 0;
        for (Uri uri : streams) {
            if (uri == null || count >= MAX_SHARED_FILES) {
                break;
            }
            File saved = copySharedUri(uri);
            if (saved != null) {
                if (prompt.length() > 0) {
                    prompt.append("\n");
                }
                prompt.append("Shared file: ").append(saved.getAbsolutePath());
                count++;
            }
        }
        if (prompt.length() > 0) {
            target.putExtra(MainActivity.EXTRA_PREFILL_TEXT, prompt.toString());
        }
    }

    @SuppressWarnings("deprecation")
    private static Uri getStreamExtra(Intent intent) {
        try {
            return intent.getParcelableExtra(Intent.EXTRA_STREAM);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private static List<Uri> getMultipleStreamExtras(Intent intent) {
        try {
            ArrayList<Uri> list = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            return list != null ? list : new ArrayList<Uri>();
        } catch (Throwable ignored) {
            return new ArrayList<Uri>();
        }
    }

    private File copySharedUri(Uri uri) {
        ContentResolver resolver = getContentResolver();
        File inbox = new File(getFilesDir(), "shared_inbox");
        if (!inbox.exists() && !inbox.mkdirs()) {
            Log.w(TAG, "Unable to create shared_inbox directory");
            return null;
        }
        String rawName = queryDisplayName(resolver, uri);
        String safeName = sanitizeFilename(rawName);
        File outFile = new File(inbox, System.currentTimeMillis() + "_" + safeName);

        InputStream in = null;
        OutputStream out = null;
        try {
            in = resolver.openInputStream(uri);
            if (in == null) {
                return null;
            }
            out = new FileOutputStream(outFile);
            byte[] buf = new byte[16384];
            long total = 0L;
            int n;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > MAX_SHARED_BYTES) {
                    Log.w(TAG, "Shared file exceeded 25MB limit: " + safeName);
                    out.close();
                    out = null;
                    //noinspection ResultOfMethodCallIgnored
                    outFile.delete();
                    return null;
                }
                out.write(buf, 0, n);
            }
            out.flush();
            return outFile;
        } catch (Throwable t) {
            Log.w(TAG, "Failed to copy shared URI: " + t.getMessage());
            //noinspection ResultOfMethodCallIgnored
            outFile.delete();
            return null;
        } finally {
            try {
                if (in != null) in.close();
            } catch (Throwable ignored) {
            }
            try {
                if (out != null) out.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static String queryDisplayName(ContentResolver resolver, Uri uri) {
        Cursor cursor = null;
        try {
            cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String name = cursor.getString(idx);
                    if (name != null && !name.trim().isEmpty()) {
                        return name.trim();
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        String last = uri.getLastPathSegment();
        return (last == null || last.trim().isEmpty()) ? "shared_item" : last.trim();
    }

    private static String sanitizeFilename(String name) {
        String base = name.replace('/', '_').replace('\\', '_');
        base = base.replaceAll("[^A-Za-z0-9._-]", "_");
        if (base.isEmpty() || ".".equals(base) || "..".equals(base)) {
            return "shared_item";
        }
        return base.length() > 80 ? base.substring(base.length() - 80) : base;
    }
}
