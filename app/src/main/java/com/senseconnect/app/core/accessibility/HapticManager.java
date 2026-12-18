package com.senseconnect.app.core.accessibility;

import android.content.Context;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

import com.senseconnect.app.data.local.SecurePreferences;

/**
 * Hardware haptic feedback helper compatible with API 26–36.
 * Respects the user's persisted haptic feedback preference.
 */
public final class HapticManager {

    private HapticManager() {
    }

    public static void performConfirmation(Context context) {
        if (!isEnabled(context)) {
            return;
        }
        vibrateOneShot(context, 45, VibrationEffect.DEFAULT_AMPLITUDE);
    }

    public static void performAlertPattern(Context context) {
        if (!isEnabled(context)) {
            return;
        }
        Vibrator vibrator = getVibrator(context);
        if (vibrator == null || !vibrator.hasVibrator()) {
            return;
        }
        long[] timings = new long[]{0, 120, 90, 120, 90, 220};
        int[] amplitudes = new int[]{0, 200, 0, 200, 0, 255};
        vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1));
    }

    public static boolean isHardwareAvailable(Context context) {
        Vibrator vibrator = getVibrator(context);
        return vibrator != null && vibrator.hasVibrator();
    }

    private static boolean isEnabled(Context context) {
        return new SecurePreferences(context).isHapticFeedbackEnabled();
    }

    private static void vibrateOneShot(Context context, long durationMs, int amplitude) {
        Vibrator vibrator = getVibrator(context);
        if (vibrator == null || !vibrator.hasVibrator()) {
            return;
        }
        vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude));
    }

    private static Vibrator getVibrator(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager manager = (VibratorManager)
                    context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            return manager != null ? manager.getDefaultVibrator() : null;
        } else {
            //noinspection deprecation
            return (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        }
    }
}
