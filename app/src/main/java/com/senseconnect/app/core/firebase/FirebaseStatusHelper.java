package com.senseconnect.app.core.firebase;

import android.content.Context;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.FirebaseApp;
import com.senseconnect.app.R;

/**
 * Detects whether Firebase has been initialized from app/google-services.json
 * without crashing or falling back to fake authentication.
 */
public final class FirebaseStatusHelper {

    private FirebaseStatusHelper() {
    }

    public static boolean isConfigured(Context context) {
        try {
            return !FirebaseApp.getApps(context.getApplicationContext()).isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    public static void showSetupDialog(Context context) {
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.firebase_setup_dialog_title)
                .setMessage(R.string.firebase_setup_dialog_message)
                .setPositiveButton(R.string.action_close, null)
                .show();
    }
}
