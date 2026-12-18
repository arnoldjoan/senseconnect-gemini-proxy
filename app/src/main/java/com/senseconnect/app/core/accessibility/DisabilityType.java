package com.senseconnect.app.core.accessibility;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.senseconnect.app.R;

/**
 * Supported user-selected accessibility profiles.
 * Multiple profiles can be active simultaneously, except PREFER_NOT_TO_SPECIFY
 * which is mutually exclusive with specific selections.
 */
public enum DisabilityType {

    BLIND_LOW_VISION(
            "blind_low_vision",
            R.string.disability_blind_title,
            R.string.disability_blind_desc,
            R.drawable.ic_visibility
    ),
    DEAF_HARD_OF_HEARING(
            "deaf_hard_of_hearing",
            R.string.disability_deaf_title,
            R.string.disability_deaf_desc,
            R.drawable.ic_hearing
    ),
    SPEECH_DISABILITY(
            "speech_disability",
            R.string.disability_speech_title,
            R.string.disability_speech_desc,
            R.drawable.ic_chat
    ),
    MOBILITY_PHYSICAL(
            "mobility_physical",
            R.string.disability_mobility_title,
            R.string.disability_mobility_desc,
            R.drawable.ic_touch_app
    ),
    DEAFBLINDNESS(
            "deafblindness",
            R.string.disability_deafblind_title,
            R.string.disability_deafblind_desc,
            R.drawable.ic_vibration
    ),
    COGNITIVE_LEARNING(
            "cognitive_learning",
            R.string.disability_cognitive_title,
            R.string.disability_cognitive_desc,
            R.drawable.ic_psychology
    ),
    OTHER(
            "other",
            R.string.disability_other_title,
            R.string.disability_other_desc,
            R.drawable.ic_accessibility
    ),
    PREFER_NOT_TO_SPECIFY(
            "prefer_not_to_specify",
            R.string.disability_prefer_not_title,
            R.string.disability_prefer_not_desc,
            R.drawable.ic_shield
    );

    private final String key;
    @StringRes
    private final int titleRes;
    @StringRes
    private final int descriptionRes;
    @DrawableRes
    private final int iconRes;

    DisabilityType(
            @NonNull String key,
            @StringRes int titleRes,
            @StringRes int descriptionRes,
            @DrawableRes int iconRes
    ) {
        this.key = key;
        this.titleRes = titleRes;
        this.descriptionRes = descriptionRes;
        this.iconRes = iconRes;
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

    @DrawableRes
    public int getIconRes() {
        return iconRes;
    }

    @Nullable
    public static DisabilityType fromKey(@Nullable String key) {
        if (key == null) {
            return null;
        }
        String normalized = key.trim().toLowerCase();
        for (DisabilityType type : values()) {
            if (type.key.equals(normalized)) {
                return type;
            }
        }
        return null;
    }
}
