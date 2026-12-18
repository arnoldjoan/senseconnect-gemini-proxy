package com.senseconnect.app.core.accessibility;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Computed UI adaptation configuration derived solely from the user's persisted
 * AccessibilityProfileEntity. Keeps Activities free of scattered disability checks.
 */
public final class DashboardConfig {

    @NonNull
    public final Set<DisabilityType> disabilityTypes;
    @NonNull
    public final InteractionMode interactionMode;
    @NonNull
    public final PreferredLanguage preferredLanguage;

    @StringRes
    public final int guidanceTitleRes;
    @StringRes
    public final int guidanceBodyRes;

    public final boolean showVisualAlertBanner;
    public final boolean showBrailleSupportBanner;
    public final boolean showVoiceGuidanceAction;
    public final boolean simplifiedMode;
    public final boolean largeTouchTargets;
    public final boolean highContrast;
    public final boolean hapticsEnabled;
    public final boolean voiceAssistanceEnabled;
    public final boolean screenReaderCompatible;
    public final float fontScale;

    @NonNull
    public final List<DashboardItem> items;

    public DashboardConfig(
            @NonNull Set<DisabilityType> disabilityTypes,
            @NonNull InteractionMode interactionMode,
            @NonNull PreferredLanguage preferredLanguage,
            @StringRes int guidanceTitleRes,
            @StringRes int guidanceBodyRes,
            boolean showVisualAlertBanner,
            boolean showBrailleSupportBanner,
            boolean showVoiceGuidanceAction,
            boolean simplifiedMode,
            boolean largeTouchTargets,
            boolean highContrast,
            boolean hapticsEnabled,
            boolean voiceAssistanceEnabled,
            boolean screenReaderCompatible,
            float fontScale,
            @NonNull List<DashboardItem> items
    ) {
        this.disabilityTypes = Collections.unmodifiableSet(disabilityTypes);
        this.interactionMode = interactionMode;
        this.preferredLanguage = preferredLanguage;
        this.guidanceTitleRes = guidanceTitleRes;
        this.guidanceBodyRes = guidanceBodyRes;
        this.showVisualAlertBanner = showVisualAlertBanner;
        this.showBrailleSupportBanner = showBrailleSupportBanner;
        this.showVoiceGuidanceAction = showVoiceGuidanceAction;
        this.simplifiedMode = simplifiedMode;
        this.largeTouchTargets = largeTouchTargets;
        this.highContrast = highContrast;
        this.hapticsEnabled = hapticsEnabled;
        this.voiceAssistanceEnabled = voiceAssistanceEnabled;
        this.screenReaderCompatible = screenReaderCompatible;
        this.fontScale = fontScale;
        this.items = Collections.unmodifiableList(items);
    }
}
