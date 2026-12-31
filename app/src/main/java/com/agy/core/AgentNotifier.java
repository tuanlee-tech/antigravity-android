package com.agy.core;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

import com.agy.ui.MainActivity;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Posts private 2-channel native Android notifications ("Needs you" and
 * "Finished runs") when an AI agent finishes a task or stops to request user
 * input while the app is backgrounded. Supports inline RemoteInput replies,
 * one-tap Approve/Deny actions, redacted lock-screen alerts, and deep links
 * into the exact conversation.
 */
public final class AgentNotifier {

    private static final String TAG = "AgentNotifier";
    public static final String CHANNEL_NEEDS_YOU = "agy_needs_you";
    public static final String CHANNEL_FINISHED = "agy_finished";
    /** Kept for backwards compatibility with existing references. */
    public static final String CHANNEL_AGENT_ALERTS = CHANNEL_NEEDS_YOU;

    private static final int FLAG_MUTABLE_COMPAT = 0x02000000; // PendingIntent.FLAG_MUTABLE (API 31+)
    private static final String NOTIF_TAG_PREFIX = "agy_agent_";
    private static final long DEDUP_WINDOW_MS = 15_000L;
    private static final int ID_BASE = 20_000;
    private static final int ID_RANGE = 800_000;

    private static final Pattern WEB_FINISHED_TAG =
            Pattern.compile("^agent-finished-(.+)-(\\d+)$");
    private static final Pattern WEB_ACTION_TAG =
            Pattern.compile("^(\\d+)([0-9a-fA-F]{8}-[0-9a-fA-F-]{27})$");

    private static final ConcurrentHashMap<String, Long> RECENT_EVENTS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Integer> ACTIVE_ALERTS = new ConcurrentHashMap<>();

    public static final class WaitingContext {
        public final String cascadeId;
        public final String trajectoryId;
        public final int stepIndex;
        public final String interactionType;

        public WaitingContext(String cascadeId, String trajectoryId, int stepIndex, String interactionType) {
            this.cascadeId = cascadeId == null ? "" : cascadeId;
            this.trajectoryId = trajectoryId == null ? "" : trajectoryId;
            this.stepIndex = stepIndex;
            this.interactionType = interactionType == null ? "" : interactionType;
        }
    }

    private AgentNotifier() {
    }

    public static void ensureChannel(Context context) {
        ensureChannels(context);
    }

    public static void ensureChannels(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager = (NotificationManager)
                context.getApplicationContext().getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        NotificationChannel needsYou = new NotificationChannel(
                CHANNEL_NEEDS_YOU,
                "Needs you",
                NotificationManager.IMPORTANCE_HIGH);
        needsYou.setDescription("Alerts when Antigravity needs your approval or reply");
        needsYou.enableVibration(true);
        needsYou.enableLights(true);
        needsYou.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        manager.createNotificationChannel(needsYou);

        NotificationChannel finished = new NotificationChannel(
                CHANNEL_FINISHED,
                "Finished runs",
                NotificationManager.IMPORTANCE_DEFAULT);
        finished.setDescription("Alerts when Antigravity finishes a task");
        finished.enableVibration(true);
        finished.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        manager.createNotificationChannel(finished);
    }

    public static void notifyFinished(Context context, String cascadeId,
                                      String conversationSummary, boolean silent) {
        if (context == null || CoreRuntimeState.appInForeground) {
            return;
        }
        String safeId = (cascadeId == null || cascadeId.isEmpty()) ? "default" : cascadeId;
        String dedupKey = "done:" + safeId;
        if (!claimEvent(dedupKey)) {
            return;
        }
        String summary = conversationSummary == null ? "" : conversationSummary.trim();
        String title = "Run finished";
        String body = summary.isEmpty()
                ? "Task completed. Tap to review or reply."
                : summary + " — Tap to review or reply.";
        postAlert(context, CHANNEL_FINISHED, dedupKey, title, body, "Run finished",
                silent, new WaitingContext(safeId, "", -1, ""), false);
    }

    public static void notifyActionRequired(Context context, String cascadeId, String stepKey,
                                            String title, String body, boolean silent) {
        notifyActionRequired(context, new WaitingContext(cascadeId, "", -1, ""),
                stepKey, title, body, silent);
    }

    public static void notifyActionRequired(Context context, WaitingContext waiting, String stepKey,
                                            String title, String body, boolean silent) {
        if (context == null || CoreRuntimeState.appInForeground) {
            return;
        }
        String cascadeId = waiting != null ? waiting.cascadeId : "";
        String keyPart = (stepKey != null && !stepKey.isEmpty())
                ? stepKey
                : (cascadeId.isEmpty() ? "default" : cascadeId);
        String dedupKey = "wait:" + keyPart;
        if (!claimEvent(dedupKey)) {
            return;
        }
        String safeTitle = (title == null || title.trim().isEmpty())
                ? "Needs your input"
                : title.trim();
        String safeBody = (body == null || body.trim().isEmpty())
                ? "Tap to review and respond."
                : body.trim();
        postAlert(context, CHANNEL_NEEDS_YOU, dedupKey, safeTitle, safeBody, "Needs your input",
                silent, waiting != null ? waiting : new WaitingContext(cascadeId, "", -1, ""), true);
    }

    public static void notifyFromWeb(Context context, String title, String body,
                                     String tag, boolean silent) {
        if (context == null || CoreRuntimeState.appInForeground) {
            return;
        }
        String dedupKey = normalizeWebTag(tag, title, body);
        if (!claimEvent(dedupKey)) {
            return;
        }
        boolean isFinished = dedupKey.startsWith("done:");
        String cascadeId = extractCascadeId(dedupKey);
        String channelId = isFinished ? CHANNEL_FINISHED : CHANNEL_NEEDS_YOU;
        String safeTitle = (title == null || title.trim().isEmpty())
                ? "Antigravity"
                : title.trim();
        String safeBody = (body == null || body.trim().isEmpty())
                ? "Tap to open Antigravity."
                : body.trim();
        String publicText = isFinished ? "Run finished" : "Needs your input";
        postAlert(context, channelId, dedupKey, safeTitle, safeBody, publicText,
                silent, new WaitingContext(cascadeId, "", -1, ""), !isFinished);
    }

    public static void cancelAlert(Context context, String notifTag, int notifId) {
        if (context == null || notifTag == null || notifTag.isEmpty()) {
            return;
        }
        try {
            NotificationManager manager = (NotificationManager)
                    context.getApplicationContext().getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.cancel(notifTag, notifId);
            }
        } catch (Exception ignored) {
        }
        ACTIVE_ALERTS.remove(notifTag);
    }

    public static void clearAgentAlerts(Context context) {
        if (context == null) {
            return;
        }
        NotificationManager manager = (NotificationManager)
                context.getApplicationContext().getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            ACTIVE_ALERTS.clear();
            return;
        }
        for (Map.Entry<String, Integer> entry : ACTIVE_ALERTS.entrySet()) {
            try {
                manager.cancel(entry.getKey(), entry.getValue());
            } catch (Exception ignored) {
            }
        }
        ACTIVE_ALERTS.clear();
    }

    private static String normalizeWebTag(String tag, String title, String body) {
        if (tag != null && !tag.trim().isEmpty()) {
            String trimmed = tag.trim();
            Matcher doneMatcher = WEB_FINISHED_TAG.matcher(trimmed);
            if (doneMatcher.matches()) {
                return "done:" + doneMatcher.group(1);
            }
            Matcher waitMatcher = WEB_ACTION_TAG.matcher(trimmed);
            if (waitMatcher.matches()) {
                return "wait:" + waitMatcher.group(2) + ":" + waitMatcher.group(1);
            }
            return "web:" + trimmed;
        }
        return "web:" + (title == null ? "" : title) + ":" + (body == null ? "" : body);
    }

    private static String extractCascadeId(String dedupKey) {
        if (dedupKey.startsWith("done:")) {
            return dedupKey.substring("done:".length());
        }
        if (dedupKey.startsWith("wait:")) {
            String rest = dedupKey.substring("wait:".length());
            int colon = rest.indexOf(':');
            return colon > 0 ? rest.substring(0, colon) : rest;
        }
        return "";
    }

    private static boolean claimEvent(String dedupKey) {
        long now = System.currentTimeMillis();
        pruneExpired(now);
        Long previous = RECENT_EVENTS.putIfAbsent(dedupKey, now);
        if (previous != null) {
            if (now - previous < DEDUP_WINDOW_MS) {
                return false;
            }
            RECENT_EVENTS.put(dedupKey, now);
        }
        return true;
    }

    private static void pruneExpired(long now) {
        if (RECENT_EVENTS.size() < 32) {
            return;
        }
        Iterator<Map.Entry<String, Long>> it = RECENT_EVENTS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Long> e = it.next();
            if (now - e.getValue() > DEDUP_WINDOW_MS * 4L) {
                it.remove();
            }
        }
    }

    private static void postAlert(Context context, String channelId, String dedupKey,
                                  String title, String body, String publicSummary,
                                  boolean silent, WaitingContext waiting, boolean isNeedsYou) {
        Context appContext = context.getApplicationContext();
        ensureChannels(appContext);
        NotificationManager manager = (NotificationManager)
                appContext.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }

        int id = ID_BASE + Math.abs(dedupKey.hashCode() % ID_RANGE);
        String tag = NOTIF_TAG_PREFIX + Integer.toHexString(dedupKey.hashCode());
        String cascadeId = waiting != null ? waiting.cascadeId : "";

        Intent launchIntent = new Intent(appContext, MainActivity.class);
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (cascadeId != null && !cascadeId.isEmpty() && !"default".equals(cascadeId)) {
            launchIntent.putExtra(MainActivity.EXTRA_CASCADE_ID, cascadeId);
        }
        PendingIntent contentIntent = PendingIntent.getActivity(
                appContext, id, launchIntent, immutablePiFlags());

        int icon = appContext.getResources().getIdentifier(
                "ic_notification", "drawable", appContext.getPackageName());
        if (icon == 0) {
            icon = android.R.drawable.ic_dialog_info;
        }

        Notification.Builder publicBuilder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(appContext, channelId)
                : new Notification.Builder(appContext);
        Notification publicNotification = publicBuilder
                .setContentTitle("Antigravity")
                .setContentText(publicSummary)
                .setSmallIcon(icon)
                .build();

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(appContext, channelId)
                : new Notification.Builder(appContext);

        builder.setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setSmallIcon(icon)
                .setAutoCancel(true)
                .setContentIntent(contentIntent)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setPriority(isNeedsYou ? Notification.PRIORITY_HIGH : Notification.PRIORITY_DEFAULT)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setPublicVersion(publicNotification)
                .setDefaults(silent ? 0 : Notification.DEFAULT_ALL);

        if (silent && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setOnlyAlertOnce(true);
        }

        attachActions(appContext, builder, waiting, tag, id, isNeedsYou);

        try {
            manager.notify(tag, id, builder.build());
            ACTIVE_ALERTS.put(tag, id);
        } catch (SecurityException se) {
            Log.w(TAG, "notification blocked by permission: " + se.getMessage());
        } catch (Exception e) {
            Log.w(TAG, "failed to post notification: " + e.getMessage());
        }
    }

    private static void attachActions(Context context, Notification.Builder builder,
                                      WaitingContext waiting, String notifTag, int notifId,
                                      boolean isNeedsYou) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || waiting == null) {
            return;
        }
        String cascadeId = waiting.cascadeId;
        if (cascadeId == null || cascadeId.isEmpty() || "default".equals(cascadeId)) {
            return;
        }

        boolean canApproveDeny = isNeedsYou
                && waiting.trajectoryId != null && !waiting.trajectoryId.isEmpty()
                && waiting.stepIndex >= 0
                && ("runCommand".equals(waiting.interactionType)
                    || "openBrowserUrl".equals(waiting.interactionType)
                    || "permission".equals(waiting.interactionType));

        if (canApproveDeny) {
            PendingIntent approvePi = buildActionPendingIntent(
                    context, NotificationActionReceiver.ACTION_APPROVE_STEP,
                    waiting, notifTag, notifId, notifId * 3 + 1, false);
            PendingIntent denyPi = buildActionPendingIntent(
                    context, NotificationActionReceiver.ACTION_DENY_STEP,
                    waiting, notifTag, notifId, notifId * 3 + 2, false);
            builder.addAction(new Notification.Action.Builder(null, "Approve", approvePi).build());
            builder.addAction(new Notification.Action.Builder(null, "Deny", denyPi).build());
        }

        RemoteInput remoteInput = new RemoteInput.Builder(NotificationActionReceiver.EXTRA_REPLY_TEXT)
                .setLabel("Reply to agent...")
                .build();
        PendingIntent replyPi = buildActionPendingIntent(
                context, NotificationActionReceiver.ACTION_INLINE_REPLY,
                waiting, notifTag, notifId, notifId * 3 + 3, true);
        Notification.Action replyAction = new Notification.Action.Builder(null, "Reply", replyPi)
                .addRemoteInput(remoteInput)
                .setAllowGeneratedReplies(true)
                .build();
        builder.addAction(replyAction);
    }

    private static PendingIntent buildActionPendingIntent(Context context, String action,
                                                          WaitingContext waiting,
                                                          String notifTag, int notifId,
                                                          int requestCode, boolean mutable) {
        Intent intent = new Intent(context, NotificationActionReceiver.class);
        intent.setAction(action);
        intent.putExtra(NotificationActionReceiver.EXTRA_CASCADE_ID, waiting.cascadeId);
        intent.putExtra(NotificationActionReceiver.EXTRA_TRAJECTORY_ID, waiting.trajectoryId);
        intent.putExtra(NotificationActionReceiver.EXTRA_STEP_INDEX, waiting.stepIndex);
        intent.putExtra(NotificationActionReceiver.EXTRA_INTERACTION_TYPE, waiting.interactionType);
        intent.putExtra(NotificationActionReceiver.EXTRA_NOTIF_TAG, notifTag);
        intent.putExtra(NotificationActionReceiver.EXTRA_NOTIF_ID, notifId);
        int flags = mutable ? mutablePiFlags() : immutablePiFlags();
        return PendingIntent.getBroadcast(context, requestCode, intent, flags);
    }

    private static int immutablePiFlags() {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        return flags;
    }

    private static int mutablePiFlags() {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 31) {
            flags |= FLAG_MUTABLE_COMPAT;
        }
        return flags;
    }
}
