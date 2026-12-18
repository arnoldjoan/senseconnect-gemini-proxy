package com.senseconnect.app.core.security;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.senseconnect.app.R;

/**
 * Role-based access control roles for SenseConnect.
 * PRIMARY_USER: Full assistive control (camera OCR, obstacle sensing, mic STT, SOS, profile edits).
 * CAREGIVER: Companion/support view (view SOS status & contacts, view profile summary),
 *            restricted from silently invoking camera, microphone, or live location.
 */
public enum UserRole {

    PRIMARY_USER("primary_user", R.string.role_primary_title, R.string.role_primary_desc),
    CAREGIVER("caregiver", R.string.role_caregiver_title, R.string.role_caregiver_desc);

    private final String key;
    @StringRes
    private final int titleRes;
    @StringRes
    private final int descriptionRes;

    UserRole(@NonNull String key, @StringRes int titleRes, @StringRes int descriptionRes) {
        this.key = key;
        this.titleRes = titleRes;
        this.descriptionRes = descriptionRes;
    }

    @NonNull
    public String getKey() {
        return key;
    }

    @StringRes
    public int getTitleRes() {
        return titleRes;
    }

    @StringRes
    public int getDescriptionRes() {
        return descriptionRes;
    }

    @NonNull
    public static UserRole fromKey(@Nullable String key) {
        if (key == null) {
            return PRIMARY_USER;
        }
        String normalized = key.trim().toLowerCase();
        for (UserRole role : values()) {
            if (role.key.equals(normalized)) {
                return role;
            }
        }
        return PRIMARY_USER;
    }
}
