package com.senseconnect.app.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

@Entity(tableName = "accessibility_profiles")
public class AccessibilityProfileEntity {

    @PrimaryKey
    @NonNull
    public String uid;

    public boolean highContrastEnabled;
    public boolean autoReadOcr;
    public float speechRate;
    public float fontScaleMultiplier;
    public boolean hapticFeedbackEnabled;

    @NonNull
    public String disabilityTagsCsv;

    public boolean onboardingCompleted;
    public long updatedAt;

    // Added in schema version 2 (non-destructive migration)
    @NonNull
    @ColumnInfo(defaultValue = "'system'")
    public String preferredLanguage;

    @NonNull
    @ColumnInfo(defaultValue = "'standard'")
    public String interactionMode;

    @ColumnInfo(defaultValue = "0")
    public boolean voiceAssistanceEnabled;

    @ColumnInfo(defaultValue = "0")
    public boolean simplifiedUiEnabled;

    @ColumnInfo(defaultValue = "1")
    public boolean screenReaderCompatible;

    @ColumnInfo(defaultValue = "0")
    public boolean consentAccepted;

    @ColumnInfo(defaultValue = "0")
    public long consentTimestamp;

    public AccessibilityProfileEntity(
            @NonNull String uid,
            boolean highContrastEnabled,
            boolean autoReadOcr,
            float speechRate,
            float fontScaleMultiplier,
            boolean hapticFeedbackEnabled,
            @NonNull String disabilityTagsCsv,
            boolean onboardingCompleted,
            long updatedAt,
            @NonNull String preferredLanguage,
            @NonNull String interactionMode,
            boolean voiceAssistanceEnabled,
            boolean simplifiedUiEnabled,
            boolean screenReaderCompatible,
            boolean consentAccepted,
            long consentTimestamp
    ) {
        this.uid = uid;
        this.highContrastEnabled = highContrastEnabled;
        this.autoReadOcr = autoReadOcr;
        this.speechRate = speechRate;
        this.fontScaleMultiplier = fontScaleMultiplier;
        this.hapticFeedbackEnabled = hapticFeedbackEnabled;
        this.disabilityTagsCsv = disabilityTagsCsv;
        this.onboardingCompleted = onboardingCompleted;
        this.updatedAt = updatedAt;
        this.preferredLanguage = preferredLanguage;
        this.interactionMode = interactionMode;
        this.voiceAssistanceEnabled = voiceAssistanceEnabled;
        this.simplifiedUiEnabled = simplifiedUiEnabled;
        this.screenReaderCompatible = screenReaderCompatible;
        this.consentAccepted = consentAccepted;
        this.consentTimestamp = consentTimestamp;
    }

    @Ignore
    public static AccessibilityProfileEntity createDefault(@NonNull String uid) {
        return new AccessibilityProfileEntity(
                uid,
                false,
                true,
                1.0f,
                1.0f,
                true,
                "",
                false,
                System.currentTimeMillis(),
                "system",
                "standard",
                false,
                false,
                true,
                false,
                0L
        );
    }

    @Ignore
    public AccessibilityProfileEntity copy() {
        return new AccessibilityProfileEntity(
                uid,
                highContrastEnabled,
                autoReadOcr,
                speechRate,
                fontScaleMultiplier,
                hapticFeedbackEnabled,
                disabilityTagsCsv,
                onboardingCompleted,
                updatedAt,
                preferredLanguage,
                interactionMode,
                voiceAssistanceEnabled,
                simplifiedUiEnabled,
                screenReaderCompatible,
                consentAccepted,
                consentTimestamp
        );
    }
}
