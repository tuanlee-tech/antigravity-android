package com.agy.security;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.util.Log;

import java.util.concurrent.Executor;

/**
 * Biometric / device screen-lock gate compatible with Android 7.0 through 14+.
 * Uses BiometricPrompt on API 29+ (respecting Android 10's setDeviceCredentialAllowed
 * vs API 30+'s setAllowedAuthenticators rules) with KeyguardManager fallback.
 */
public final class BiometricGate {

    private static final String TAG = "BiometricGate";

    public interface Callback {
        void onSuccess();
        void onFailed(String reason);
        void onCancelled();
    }

    private BiometricGate() {
    }

    public static boolean isDeviceSecure(Context context) {
        if (context == null) {
            return false;
        }
        try {
            KeyguardManager km = (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
            return km != null && km.isDeviceSecure();
        } catch (Throwable t) {
            Log.w(TAG, "isDeviceSecure check failed: " + t.getMessage());
            return false;
        }
    }

    public static CancellationSignal authenticate(final Activity activity,
                                                  final int fallbackRequestCode,
                                                  final Callback callback) {
        if (activity == null || activity.isFinishing()) {
            if (callback != null) {
                callback.onCancelled();
            }
            return null;
        }
        if (!isDeviceSecure(activity)) {
            if (callback != null) {
                callback.onSuccess();
            }
            return null;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                BiometricPrompt.Builder builder = new BiometricPrompt.Builder(activity)
                        .setTitle("Unlock Antigravity")
                        .setSubtitle("Verify your identity to continue");

                if (Build.VERSION.SDK_INT >= 30) {
                    builder.setAllowedAuthenticators(
                            BiometricManager.Authenticators.BIOMETRIC_WEAK
                                    | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
                } else {
                    // Android 10 (API 29): MUST NOT call setNegativeButton alongside this.
                    builder.setDeviceCredentialAllowed(true);
                }

                BiometricPrompt prompt = builder.build();
                CancellationSignal signal = new CancellationSignal();
                Executor executor = activity.getMainExecutor();
                prompt.authenticate(signal, executor, new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        if (callback != null) {
                            callback.onSuccess();
                        }
                    }

                    @Override
                    public void onAuthenticationError(int errorCode, CharSequence errString) {
                        if (callback == null) {
                            return;
                        }
                        if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                                || errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED) {
                            callback.onCancelled();
                        } else if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS
                                || errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT
                                || errorCode == BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE) {
                            if (!launchKeyguardFallback(activity, fallbackRequestCode)) {
                                callback.onFailed(errString != null ? errString.toString() : "Authentication unavailable");
                            }
                        } else {
                            callback.onFailed(errString != null ? errString.toString() : "Authentication error");
                        }
                    }

                    @Override
                    public void onAuthenticationFailed() {
                        // System prompt stays visible for retry.
                    }
                });
                return signal;
            } catch (Throwable t) {
                Log.w(TAG, "BiometricPrompt failed, falling back to Keyguard: " + t.getMessage());
            }
        }

        if (!launchKeyguardFallback(activity, fallbackRequestCode)) {
            if (callback != null) {
                callback.onFailed("Device credential unlock unavailable");
            }
        }
        return null;
    }

    private static boolean launchKeyguardFallback(Activity activity, int requestCode) {
        try {
            KeyguardManager km = (KeyguardManager) activity.getSystemService(Context.KEYGUARD_SERVICE);
            if (km == null) {
                return false;
            }
            @SuppressWarnings("deprecation")
            Intent intent = km.createConfirmDeviceCredentialIntent(
                    "Unlock Antigravity", "Confirm your screen lock to continue");
            if (intent == null) {
                return false;
            }
            activity.startActivityForResult(intent, requestCode);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "Keyguard fallback failed: " + t.getMessage());
            return false;
        }
    }
}
