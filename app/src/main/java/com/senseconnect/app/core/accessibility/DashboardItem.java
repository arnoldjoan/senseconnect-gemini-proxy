package com.senseconnect.app.core.accessibility;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

/**
 * Immutable model representing one card on the personalized MainActivity dashboard.
 */
public final class DashboardItem {

    public enum CardKind {
        PROMINENT_ACTIVE,
        ACTIVE_ACTION,
        PLANNED_INFO
    }

    public enum ActionType {
        OPEN_VOICE_ASSISTANT,
        OPEN_VISION,
        OPEN_OBSTACLE,
        OPEN_COMMUNICATION_STT,
        OPEN_COMMUNICATION_TTS,
        OPEN_SOS,
        OPEN_QUICK_SPEAK,
        TEST_HAPTIC,
        SPEAK_GUIDANCE,
        OPEN_SYSTEM_ACCESSIBILITY,
        OPEN_ACCESSIBILITY_SETTINGS,
        OPEN_ACCOUNT,
        NONE
    }

    @NonNull
    public final String id;
    @StringRes
    public final int titleRes;
    @StringRes
    public final int subtitleRes;
    @StringRes
    public final int badgeRes;
    @StringRes
    public final int actionLabelRes;
    @DrawableRes
    public final int iconRes;
    @NonNull
    public final CardKind kind;
    @NonNull
    public final ActionType actionType;
    public final int priority;

    public DashboardItem(
            @NonNull String id,
            @StringRes int titleRes,
            @StringRes int subtitleRes,
            @StringRes int badgeRes,
            @StringRes int actionLabelRes,
            @DrawableRes int iconRes,
            @NonNull CardKind kind,
            @NonNull ActionType actionType,
            int priority
    ) {
        this.id = id;
        this.titleRes = titleRes;
        this.subtitleRes = subtitleRes;
        this.badgeRes = badgeRes;
        this.actionLabelRes = actionLabelRes;
        this.iconRes = iconRes;
        this.kind = kind;
        this.actionType = actionType;
        this.priority = priority;
    }
}
