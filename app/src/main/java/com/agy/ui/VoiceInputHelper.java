package com.agy.ui;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.speech.RecognizerIntent;
import android.util.Log;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Launches Android's native speech recognizer intent and parses dictated text.
 */
public final class VoiceInputHelper {

    private static final String TAG = "VoiceInputHelper";

    private VoiceInputHelper() {
    }

    public static boolean launch(Activity activity, int requestCode, String prompt) {
        if (activity == null || activity.isFinishing()) {
            return false;
        }
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT,
                (prompt == null || prompt.trim().isEmpty()) ? "Speak your Antigravity prompt..." : prompt);
        try {
            activity.startActivityForResult(intent, requestCode);
            return true;
        } catch (ActivityNotFoundException e) {
            Log.w(TAG, "RecognizerIntent not available on device");
            Toast.makeText(activity,
                    "Voice input service not available on this device",
                    Toast.LENGTH_SHORT).show();
            return false;
        } catch (Throwable t) {
            Log.w(TAG, "Failed to launch voice input: " + t.getMessage());
            Toast.makeText(activity,
                    "Unable to start voice input",
                    Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    public static String extractText(int resultCode, Intent data) {
        if (resultCode != Activity.RESULT_OK || data == null) {
            return null;
        }
        ArrayList<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (results == null) {
            return null;
        }
        for (String item : results) {
            if (item != null && !item.trim().isEmpty()) {
                return item.trim();
            }
        }
        return null;
    }
}
