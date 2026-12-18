package com.senseconnect.app.core.accessibility;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.senseconnect.app.R;

/**
 * Preferred interaction style chosen during onboarding or in Accessibility Settings.
 */
public enum InteractionMode {

    STANDARD("standard", R.string.interaction_standard, R.string.interaction_standard_desc),
    VOICE_FIRST("voice_first", R.string.interaction_voice_first, R.string.interaction_voice_first_desc),
    VISUAL_ALERTS("visual_alerts", R.string.interaction_visual_alerts, R.string.interaction_visual_alerts_desc),
    LARGE_TOUCH("large_touch", R.string.interaction_large_touch, R.string.interaction_large_touch_desc),
    HAPTIC_FIRST("haptic_first", R.string.interaction_haptic_first, R.string.interaction_haptic_first_desc),
    SIMPLIFIED("simplified", R.string.interaction_simplified, R.string.interaction_simplified_desc);

    private final String key;
    @StringRes
    private final int labelRes;
    @StringRes
    private final int descriptionRes;

    InteractionMode(@NonNull String key, @StringRes int labelRes, @StringRes int descriptionRes) {
        this.key = key;
        this.labelRes = labelRes;
        this.descriptionRes = descriptionRes;
    }

    @NonNull
    public String getKey() {
        return key;
    }

    @StringRes
    public int getLabelRes() {
        return labelRes;
    }

    @StringRes
    public int getDescriptionRes() {
        return descriptionRes;
    }

    @NonNull
    public static InteractionMode fromKey(@Nullable String key) {
        if (key == null) {
            return STANDARD;
        }
        String normalized = key.trim().toLowerCase();
        for (InteractionMode mode : values()) {
            if (mode.key.equals(normalized)) {
                return mode;
            }
        }
        return STANDARD;
    }
}
