package com.senseconnect.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.senseconnect.app.core.accessibility.AccessibilityProfileManager;
import com.senseconnect.app.core.accessibility.DashboardConfig;
import com.senseconnect.app.core.accessibility.DashboardItem;
import com.senseconnect.app.core.accessibility.DisabilityType;
import com.senseconnect.app.core.accessibility.InteractionMode;
import com.senseconnect.app.data.local.entity.AccessibilityProfileEntity;

import org.junit.Test;

import java.util.EnumSet;
import java.util.Set;

public class AccessibilityProfileManagerTest {

    @Test
    public void parseAndSerializeMultipleDisabilityTags() {
        Set<DisabilityType> input = EnumSet.of(
                DisabilityType.BLIND_LOW_VISION,
                DisabilityType.MOBILITY_PHYSICAL
        );
        String csv = AccessibilityProfileManager.toCsv(input);
        Set<DisabilityType> parsed = AccessibilityProfileManager.parseDisabilityTags(csv);
        assertEquals(input, parsed);
    }

    @Test
    public void preferNotToSpecifyIsClearedWhenMixedWithOtherTags() {
        Set<DisabilityType> parsed = AccessibilityProfileManager.parseDisabilityTags(
                "prefer_not_to_specify,deaf_hard_of_hearing"
        );
        assertFalse(parsed.contains(DisabilityType.PREFER_NOT_TO_SPECIFY));
        assertTrue(parsed.contains(DisabilityType.DEAF_HARD_OF_HEARING));
    }

    @Test
    public void blindProfilePrioritizesVisionAndObstacleAndVoiceGuidance() {
        AccessibilityProfileEntity base = AccessibilityProfileEntity.createDefault("u1");
        AccessibilityProfileEntity profile = AccessibilityProfileManager.applySuggestedDefaults(
                base, EnumSet.of(DisabilityType.BLIND_LOW_VISION)
        );

        assertEquals(InteractionMode.VOICE_FIRST.getKey(), profile.interactionMode);
        assertTrue(profile.voiceAssistanceEnabled);
        assertTrue(profile.autoReadOcr);
        assertTrue(profile.highContrastEnabled);

        DashboardConfig config = AccessibilityProfileManager.buildDashboardConfig(profile);
        assertTrue(config.showVoiceGuidanceAction);
        assertTrue(config.largeTouchTargets);
        assertEquals(AccessibilityProfileManager.ID_VOICE_ASSISTANT, config.items.get(0).id);
        assertEquals(AccessibilityProfileManager.ID_VISION, config.items.get(1).id);
        assertEquals(AccessibilityProfileManager.ID_OBSTACLE, config.items.get(2).id);
        assertEquals(DashboardItem.CardKind.PROMINENT_ACTIVE, config.items.get(0).kind);
    }

    @Test
    public void deafProfileShowsVisualAlertsAndPromotesCommunicationStt() {
        AccessibilityProfileEntity base = AccessibilityProfileEntity.createDefault("u2");
        AccessibilityProfileEntity profile = AccessibilityProfileManager.applySuggestedDefaults(
                base, EnumSet.of(DisabilityType.DEAF_HARD_OF_HEARING)
        );

        assertEquals(InteractionMode.VISUAL_ALERTS.getKey(), profile.interactionMode);
        assertTrue(profile.hapticFeedbackEnabled);
        assertFalse(profile.voiceAssistanceEnabled);

        DashboardConfig config = AccessibilityProfileManager.buildDashboardConfig(profile);
        assertTrue(config.showVisualAlertBanner);
        assertFalse(config.showBrailleSupportBanner);
        assertEquals(AccessibilityProfileManager.ID_COMMUNICATION, config.items.get(0).id);
        assertEquals(DashboardItem.ActionType.OPEN_COMMUNICATION_STT, config.items.get(0).actionType);
    }

    @Test
    public void speechProfilePromotesCommunicationTtsToTop() {
        AccessibilityProfileEntity base = AccessibilityProfileEntity.createDefault("u3");
        AccessibilityProfileEntity profile = AccessibilityProfileManager.applySuggestedDefaults(
                base, EnumSet.of(DisabilityType.SPEECH_DISABILITY)
        );

        DashboardConfig config = AccessibilityProfileManager.buildDashboardConfig(profile);
        assertEquals(AccessibilityProfileManager.ID_COMMUNICATION, config.items.get(0).id);
        assertEquals(DashboardItem.ActionType.OPEN_COMMUNICATION_TTS, config.items.get(0).actionType);
        assertEquals(DashboardItem.CardKind.PROMINENT_ACTIVE, config.items.get(0).kind);
    }

    @Test
    public void mobilityProfilePromotesSosAndLargeTouchTargets() {
        AccessibilityProfileEntity base = AccessibilityProfileEntity.createDefault("u3m");
        AccessibilityProfileEntity profile = AccessibilityProfileManager.applySuggestedDefaults(
                base, EnumSet.of(DisabilityType.MOBILITY_PHYSICAL)
        );

        DashboardConfig config = AccessibilityProfileManager.buildDashboardConfig(profile);
        assertTrue(config.largeTouchTargets);
        assertEquals(AccessibilityProfileManager.ID_VOICE_ASSISTANT, config.items.get(0).id);
        assertEquals(AccessibilityProfileManager.ID_SOS, config.items.get(1).id);
        assertEquals(DashboardItem.CardKind.PROMINENT_ACTIVE, config.items.get(1).kind);
    }

    @Test
    public void deafblindProfileEnablesBrailleBannerAndHapticsAndSimplifiedUi() {
        AccessibilityProfileEntity base = AccessibilityProfileEntity.createDefault("u4");
        AccessibilityProfileEntity profile = AccessibilityProfileManager.applySuggestedDefaults(
                base, EnumSet.of(DisabilityType.DEAFBLINDNESS)
        );

        DashboardConfig config = AccessibilityProfileManager.buildDashboardConfig(profile);
        assertTrue(config.showBrailleSupportBanner);
        assertTrue(config.showVisualAlertBanner);
        assertTrue(config.simplifiedMode);
        assertTrue(config.largeTouchTargets);
        assertTrue(config.hapticsEnabled);
    }

    @Test
    public void cognitiveProfileEnablesSimplifiedModeAndReducesClutter() {
        AccessibilityProfileEntity base = AccessibilityProfileEntity.createDefault("u5");
        AccessibilityProfileEntity cognitive = AccessibilityProfileManager.applySuggestedDefaults(
                base, EnumSet.of(DisabilityType.COGNITIVE_LEARNING)
        );
        AccessibilityProfileEntity neutral = AccessibilityProfileEntity.createDefault("u6");

        DashboardConfig cogConfig = AccessibilityProfileManager.buildDashboardConfig(cognitive);
        DashboardConfig neutralConfig = AccessibilityProfileManager.buildDashboardConfig(neutral);

        assertTrue(cogConfig.simplifiedMode);
        assertTrue(cogConfig.items.size() < neutralConfig.items.size());
    }

    @Test
    public void multipleDisabilitiesCombineAdditivePreferences() {
        AccessibilityProfileEntity base = AccessibilityProfileEntity.createDefault("u7");
        AccessibilityProfileEntity profile = AccessibilityProfileManager.applySuggestedDefaults(
                base, EnumSet.of(DisabilityType.BLIND_LOW_VISION, DisabilityType.COGNITIVE_LEARNING)
        );

        DashboardConfig config = AccessibilityProfileManager.buildDashboardConfig(profile);
        assertTrue(config.simplifiedMode);
        assertTrue(config.showVoiceGuidanceAction);
        assertTrue(config.largeTouchTargets);
        assertEquals(AccessibilityProfileManager.ID_VOICE_ASSISTANT, config.items.get(0).id);
        assertEquals(AccessibilityProfileManager.ID_VISION, config.items.get(1).id);
    }

    @Test
    public void individualUserOverridesAreRespected() {
        AccessibilityProfileEntity profile = AccessibilityProfileEntity.createDefault("u8");
        profile.disabilityTagsCsv = "blind_low_vision";
        profile.highContrastEnabled = false;
        profile.voiceAssistanceEnabled = false;
        profile.interactionMode = "standard";

        DashboardConfig config = AccessibilityProfileManager.buildDashboardConfig(profile);
        assertFalse(config.highContrast);
    }
}
