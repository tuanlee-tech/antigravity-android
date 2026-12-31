package com.agy.core;

import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import com.agy.ui.MainActivity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import javax.net.ssl.HttpsURLConnection;

/**
 * Handles inline notification replies (RemoteInput) and one-tap Approve/Deny
 * actions directly against the local language_server loopback HTTPS endpoint.
 */
public final class NotificationActionReceiver extends BroadcastReceiver {

    private static final String TAG = "NotifActionReceiver";

    public static final String ACTION_APPROVE_STEP = "com.agy.action.APPROVE_STEP";
    public static final String ACTION_DENY_STEP = "com.agy.action.DENY_STEP";
    public static final String ACTION_INLINE_REPLY = "com.agy.action.INLINE_REPLY";

    public static final String EXTRA_REPLY_TEXT = "agy_inline_reply";
    public static final String EXTRA_CASCADE_ID = "cascade_id";
    public static final String EXTRA_TRAJECTORY_ID = "trajectory_id";
    public static final String EXTRA_STEP_INDEX = "step_index";
    public static final String EXTRA_INTERACTION_TYPE = "interaction_type";
    public static final String EXTRA_NOTIF_TAG = "notif_tag";
    public static final String EXTRA_NOTIF_ID = "notif_id";

    private static final String RPC_INTERACTION =
            "/exa.language_server_pb.LanguageServerService/HandleCascadeUserInteraction";
    private static final String RPC_SEND_MESSAGE =
            "/exa.language_server_pb.LanguageServerService/SendUserCascadeMessage";

    @Override
    public void onReceive(final Context context, final Intent intent) {
        if (context == null || intent == null) {
            return;
        }
        final String action = intent.getAction();
        if (action == null) {
            return;
        }
        final String cascadeId = safe(intent.getStringExtra(EXTRA_CASCADE_ID));
        final String trajectoryId = safe(intent.getStringExtra(EXTRA_TRAJECTORY_ID));
        final int stepIndex = intent.getIntExtra(EXTRA_STEP_INDEX, -1);
        final String interactionType = safe(intent.getStringExtra(EXTRA_INTERACTION_TYPE));
        final String notifTag = safe(intent.getStringExtra(EXTRA_NOTIF_TAG));
        final int notifId = intent.getIntExtra(EXTRA_NOTIF_ID, 0);

        String replyText = "";
        if (ACTION_INLINE_REPLY.equals(action)) {
            Bundle remote = RemoteInput.getResultsFromIntent(intent);
            if (remote != null) {
                CharSequence cs = remote.getCharSequence(EXTRA_REPLY_TEXT);
                if (cs != null) {
                    replyText = cs.toString().trim();
                }
            }
            if (replyText.isEmpty()) {
                return;
            }
        }
        final String finalReply = replyText;

        final PendingResult pendingResult = goAsync();
        final Context appContext = context.getApplicationContext();
        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    boolean ok = false;
                    String toastMsg = null;

                    if (ACTION_APPROVE_STEP.equals(action) || ACTION_DENY_STEP.equals(action)) {
                        boolean approve = ACTION_APPROVE_STEP.equals(action);
                        ok = sendApproveOrDeny(cascadeId, trajectoryId, stepIndex, interactionType, approve);
                        toastMsg = approve ? "Approved" : "Denied";
                    } else if (ACTION_INLINE_REPLY.equals(action)) {
                        ok = sendInlineReply(cascadeId, trajectoryId, stepIndex, interactionType, finalReply);
                        toastMsg = "Reply sent";
                    }

                    if (ok) {
                        AgentNotifier.cancelAlert(appContext, notifTag, notifId);
                        showToast(appContext, toastMsg);
                    } else {
                        openFallback(appContext, cascadeId, finalReply);
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "Notification action failed: " + t.getMessage());
                    openFallback(appContext, cascadeId, finalReply);
                } finally {
                    pendingResult.finish();
                }
            }
        }, "NotifActionWorker");
        worker.setDaemon(true);
        worker.start();
    }

    private static boolean sendApproveOrDeny(String cascadeId, String trajectoryId,
                                             int stepIndex, String interactionType,
                                             boolean approve) throws Exception {
        if (cascadeId.isEmpty() || trajectoryId.isEmpty() || stepIndex < 0) {
            return false;
        }
        JSONObject interaction = new JSONObject();
        interaction.put("trajectoryId", trajectoryId);
        interaction.put("stepIndex", stepIndex);

        if ("runCommand".equals(interactionType)) {
            interaction.put("runCommand", new JSONObject().put("confirm", approve));
        } else if ("openBrowserUrl".equals(interactionType)) {
            interaction.put("openBrowserUrl", new JSONObject().put("confirm", approve));
        } else if ("permission".equals(interactionType)) {
            interaction.put("permission", new JSONObject()
                    .put("allow", approve)
                    .put("scope", "PERMISSION_SCOPE_ONCE"));
        } else {
            return false;
        }

        JSONObject body = new JSONObject();
        body.put("cascadeId", cascadeId);
        body.put("interaction", interaction);
        return postRpc(RPC_INTERACTION, body);
    }

    private static boolean sendInlineReply(String cascadeId, String trajectoryId,
                                           int stepIndex, String interactionType,
                                           String reply) throws Exception {
        if (cascadeId.isEmpty() || reply.isEmpty()) {
            return false;
        }
        if ("askQuestion".equals(interactionType) && !trajectoryId.isEmpty() && stepIndex >= 0) {
            JSONObject resp = new JSONObject()
                    .put("selectedOptions", new JSONArray())
                    .put("writeInResponse", reply)
                    .put("skipped", false);
            JSONObject askAnswer = new JSONObject()
                    .put("responses", new JSONArray().put(resp))
                    .put("cancelled", false);
            JSONObject interaction = new JSONObject()
                    .put("trajectoryId", trajectoryId)
                    .put("stepIndex", stepIndex)
                    .put("askQuestion", askAnswer);
            JSONObject body = new JSONObject()
                    .put("cascadeId", cascadeId)
                    .put("interaction", interaction);
            return postRpc(RPC_INTERACTION, body);
        }

        JSONObject body = new JSONObject()
                .put("cascadeId", cascadeId)
                .put("items", new JSONArray().put(new JSONObject().put("text", reply)));
        return postRpc(RPC_SEND_MESSAGE, body);
    }

    private static boolean postRpc(String path, JSONObject payload) throws Exception {
        int port = CoreRuntimeState.httpsPort;
        String csrf = CoreRuntimeState.csrfToken;
        if (port <= 0 || csrf == null || csrf.isEmpty()) {
            return false;
        }
        HttpsURLConnection conn = null;
        try {
            URL url = new URL("https://127.0.0.1:" + port + path);
            conn = (HttpsURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(3_000);
            conn.setReadTimeout(6_000);
            conn.setUseCaches(false);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Connect-Protocol-Version", "1");
            conn.setRequestProperty("x-codeium-csrf-token", csrf);

            byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(bytes);
            }
            int code = conn.getResponseCode();
            if (code != 200) {
                Log.w(TAG, "RPC " + path + " returned HTTP " + code);
                return false;
            }
            return true;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static void openFallback(Context appContext, String cascadeId, String reply) {
        try {
            Intent open = new Intent(appContext, MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            if (!cascadeId.isEmpty() && !"default".equals(cascadeId)) {
                open.putExtra(MainActivity.EXTRA_CASCADE_ID, cascadeId);
            }
            if (!reply.isEmpty()) {
                open.putExtra(MainActivity.EXTRA_PREFILL_TEXT, reply);
            }
            appContext.startActivity(open);
        } catch (Throwable t) {
            Log.w(TAG, "Fallback launch failed: " + t.getMessage());
        }
    }

    private static void showToast(final Context appContext, final String message) {
        if (message == null || message.isEmpty()) {
            return;
        }
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
