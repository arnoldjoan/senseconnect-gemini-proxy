package com.senseconnect.app.core.utils;

import android.util.Patterns;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.senseconnect.app.R;

/**
 * Shared input validation helpers for authentication and profile forms.
 * Returns string resource IDs for localized, accessible error messages.
 */
public final class ValidationUtils {

    public static final int MIN_PASSWORD_LENGTH = 8;

    private ValidationUtils() {
    }

    @Nullable
    @StringRes
    public static Integer validateFullName(String name) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) {
            return R.string.error_name_required;
        }
        if (trimmed.length() < 2) {
            return R.string.error_name_too_short;
        }
        return null;
    }

    @Nullable
    @StringRes
    public static Integer validateEmail(String email) {
        String trimmed = email == null ? "" : email.trim();
        if (trimmed.isEmpty()) {
            return R.string.error_email_required;
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(trimmed).matches()) {
            return R.string.error_email_invalid;
        }
        return null;
    }

    @Nullable
    @StringRes
    public static Integer validateLoginPassword(String password) {
        if (password == null || password.isEmpty()) {
            return R.string.error_password_required;
        }
        return null;
    }

    @Nullable
    @StringRes
    public static Integer validateNewPassword(String password) {
        if (password == null || password.isEmpty()) {
            return R.string.error_password_required;
        }
        if (password.length() < MIN_PASSWORD_LENGTH) {
            return R.string.error_password_too_short;
        }
        boolean hasLetter = false;
        boolean hasDigit = false;
        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            if (Character.isLetter(c)) {
                hasLetter = true;
            } else if (Character.isDigit(c)) {
                hasDigit = true;
            }
        }
        if (!hasLetter || !hasDigit) {
            return R.string.error_password_strength;
        }
        return null;
    }

    @Nullable
    @StringRes
    public static Integer validateConfirmPassword(String password, String confirmPassword) {
        if (confirmPassword == null || confirmPassword.isEmpty()) {
            return R.string.error_confirm_password_required;
        }
        if (!confirmPassword.equals(password)) {
            return R.string.error_password_mismatch;
        }
        return null;
    }
}
