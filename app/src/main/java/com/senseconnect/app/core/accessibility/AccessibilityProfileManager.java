package com.senseconnect.app.core.accessibility;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.senseconnect.app.R;
import com.senseconnect.app.data.local.entity.AccessibilityProfileEntity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Central personalization engine that maps persisted user disability profiles
 * and individual preferences into a cohesive DashboardConfig and editable
 * onboarding defaults. Supports multiple disabilities simultaneously.
 */
public final class AccessibilityProfileManager {

    public static final String ID_VOICE_ASSISTANT = "voice_assistant";
    public static final String ID_VISION = "vision";
    public static final String ID_OBSTACLE = "obstacle";
    public static final String ID_COMMUNICATION = "communication";
    public static final String ID_HEARING = "hearing";
    public static final String ID_SOS = "sos";
    public static final String ID_QUICK_SPEAK = "quick_speak";
    public static final String ID_HAPTIC_TEST = "haptic_test";
    public static final String ID_VOICE_GUIDE = "voice_guide";
    public static final String ID_SYSTEM_ACCESSIBILITY = "system_accessibility";
    public static final String ID_ACCESSIBILITY_SETTINGS = "accessibility_settings";

    private AccessibilityProfileManager() {
    }

    @NonNull
    public static Set<DisabilityType> parseDisabilityTags(@Nullable String csv) {
        Set<DisabilityType> result = EnumSet.noneOf(DisabilityType.class);
        if (csv == null || csv.trim().isEmpty()) {
            return result;
        }
        String[] tokens = csv.split(",");
        for (String token : tokens) {
            DisabilityType type = DisabilityType.fromKey(token);
            if (type != null) {
                result.add(type);
            }
        }
        if (result.contains(DisabilityType.PREFER_NOT_TO_SPECIFY) && result.size() > 1) {
            result.remove(DisabilityType.PREFER_NOT_TO_SPECIFY);
        }
        return result;
    }

    @NonNull
    public static String toCsv(@NonNull Set<DisabilityType> types) {
        if (types.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (DisabilityType type : types) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(type.getKey());
        }
        return sb.toString();
    }

    @NonNull
    public static AccessibilityProfileEntity applySuggestedDefaults(
            @NonNull AccessibilityProfileEntity base,
            @NonNull Set<DisabilityType> selected
    ) {
        AccessibilityProfileEntity suggested = base.copy();
        suggested.disabilityTagsCsv = toCsv(selected);

        boolean blind = selected.contains(DisabilityType.BLIND_LOW_VISION);
        boolean deaf = selected.contains(DisabilityType.DEAF_HARD_OF_HEARING);
        boolean speech = selected.contains(DisabilityType.SPEECH_DISABILITY);
        boolean mobility = selected.contains(DisabilityType.MOBILITY_PHYSICAL);
        boolean deafblind = selected.contains(DisabilityType.DEAFBLINDNESS);
        boolean cognitive = selected.contains(DisabilityType.COGNITIVE_LEARNING);

        if (deafblind) {
            suggested.interactionMode = InteractionMode.HAPTIC_FIRST.getKey();
            suggested.hapticFeedbackEnabled = true;
            suggested.screenReaderCompatible = true;
            suggested.simplifiedUiEnabled = true;
            suggested.highContrastEnabled = true;
            suggested.fontScaleMultiplier = Math.max(suggested.fontScaleMultiplier, 1.3f);
            suggested.voiceAssistanceEnabled = false;
            suggested.autoReadOcr = false;
        } else if (blind) {
            suggested.interactionMode = InteractionMode.VOICE_FIRST.getKey();
            suggested.voiceAssistanceEnabled = true;
            suggested.autoReadOcr = true;
            suggested.screenReaderCompatible = true;
            suggested.highContrastEnabled = true;
            suggested.hapticFeedbackEnabled = true;
            suggested.fontScaleMultiplier = Math.max(suggested.fontScaleMultiplier, 1.15f);
        } else if (deaf) {
            suggested.interactionMode = InteractionMode.VISUAL_ALERTS.getKey();
            suggested.hapticFeedbackEnabled = true;
            suggested.voiceAssistanceEnabled = false;
            suggested.autoReadOcr = false;
        } else if (mobility) {
            suggested.interactionMode = InteractionMode.LARGE_TOUCH.getKey();
            suggested.voiceAssistanceEnabled = true;
            suggested.fontScaleMultiplier = Math.max(suggested.fontScaleMultiplier, 1.15f);
        } else if (cognitive) {
            suggested.interactionMode = InteractionMode.SIMPLIFIED.getKey();
            suggested.simplifiedUiEnabled = true;
            suggested.fontScaleMultiplier = Math.max(suggested.fontScaleMultiplier, 1.15f);
        } else if (speech) {
            suggested.interactionMode = InteractionMode.STANDARD.getKey();
            suggested.voiceAssistanceEnabled = false;
            suggested.autoReadOcr = false;
        } else {
            suggested.interactionMode = InteractionMode.STANDARD.getKey();
        }

        if (deaf && !blind && !deafblind) {
            suggested.hapticFeedbackEnabled = true;
        }
        if (cognitive) {
            suggested.simplifiedUiEnabled = true;
        }
        if (mobility) {
            suggested.hapticFeedbackEnabled = true;
        }
        if (blind && deaf) {
            suggested.hapticFeedbackEnabled = true;
            suggested.screenReaderCompatible = true;
            suggested.simplifiedUiEnabled = true;
        }

        return suggested;
    }

    @NonNull
    public static DashboardConfig buildDashboardConfig(@NonNull AccessibilityProfileEntity profile) {
        Set<DisabilityType> tags = parseDisabilityTags(profile.disabilityTagsCsv);
        InteractionMode mode = InteractionMode.fromKey(profile.interactionMode);
        PreferredLanguage language = PreferredLanguage.fromCode(profile.preferredLanguage);

        boolean blind = tags.contains(DisabilityType.BLIND_LOW_VISION);
        boolean deaf = tags.contains(DisabilityType.DEAF_HARD_OF_HEARING);
        boolean speech = tags.contains(DisabilityType.SPEECH_DISABILITY);
        boolean mobility = tags.contains(DisabilityType.MOBILITY_PHYSICAL);
        boolean deafblind = tags.contains(DisabilityType.DEAFBLINDNESS);
        boolean cognitive = tags.contains(DisabilityType.COGNITIVE_LEARNING);

        boolean visualAlertBanner = deaf || deafblind || mode == InteractionMode.VISUAL_ALERTS;
        boolean brailleSupportBanner = deafblind;
        boolean voiceGuidanceAction = profile.voiceAssistanceEnabled
                || blind
                || mode == InteractionMode.VOICE_FIRST;
        boolean simplifiedMode = profile.simplifiedUiEnabled || mode == InteractionMode.SIMPLIFIED || cognitive;
        boolean largeTouchTargets = mobility
                || blind
                || deafblind
                || mode == InteractionMode.LARGE_TOUCH
                || mode == InteractionMode.HAPTIC_FIRST;

        int guidanceTitleRes = R.string.guidance_general_title;
        int guidanceBodyRes = R.string.guidance_general_body;
        if (deafblind || (blind && deaf)) {
            guidanceTitleRes = R.string.guidance_deafblind_title;
            guidanceBodyRes = R.string.guidance_deafblind_body;
        } else if (blind) {
            guidanceTitleRes = R.string.guidance_blind_title;
            guidanceBodyRes = R.string.guidance_blind_body;
        } else if (deaf) {
            guidanceTitleRes = R.string.guidance_deaf_title;
            guidanceBodyRes = R.string.guidance_deaf_body;
        } else if (speech) {
            guidanceTitleRes = R.string.guidance_speech_title;
            guidanceBodyRes = R.string.guidance_speech_body;
        } else if (mobility) {
            guidanceTitleRes = R.string.guidance_mobility_title;
            guidanceBodyRes = R.string.guidance_mobility_body;
        } else if (cognitive) {
            guidanceTitleRes = R.string.guidance_cognitive_title;
            guidanceBodyRes = R.string.guidance_cognitive_body;
        }

        List<DashboardItem> items = new ArrayList<>();

        // 0. AI Live Voice Assistant (Pinned #1 prominently for Blind / Low Vision & Voice-First users)
        boolean voiceFirstUser = blind || mode == InteractionMode.VOICE_FIRST || profile.voiceAssistanceEnabled;
        if (voiceFirstUser || (!deaf && !deafblind && !simplifiedMode)) {
            int aiPriority = (blind || mode == InteractionMode.VOICE_FIRST) ? 4 : (mobility ? 8 : 28);
            items.add(new DashboardItem(
                    ID_VOICE_ASSISTANT,
                    R.string.ai_title,
                    R.string.ai_subtitle,
                    R.string.badge_ready,
                    R.string.action_open_ai_assistant,
                    R.drawable.ic_mic,
                    voiceFirstUser ? DashboardItem.CardKind.PROMINENT_ACTIVE : DashboardItem.CardKind.ACTIVE_ACTION,
                    DashboardItem.ActionType.OPEN_VOICE_ASSISTANT,
                    aiPriority
            ));
        }

        // 1. Vision Assist (OCR + TTS)
        int visionPriority = (blind || deafblind) ? 10 : (cognitive ? 30 : 25);
        items.add(new DashboardItem(
                ID_VISION,
                R.string.module_vision_title,
                (blind || deafblind) ? R.string.module_vision_desc_accessible : R.string.module_vision_desc,
                R.string.badge_ready,
                R.string.action_open_vision,
                R.drawable.ic_visibility,
                (blind || (!deaf && !speech)) ? DashboardItem.CardKind.PROMINENT_ACTIVE : DashboardItem.CardKind.ACTIVE_ACTION,
                DashboardItem.ActionType.OPEN_VISION,
                visionPriority
        ));

        // 2. R1 — Obstacle Detection & Navigation (Active)
        int obstaclePriority = (blind || deafblind) ? 12 : (mobility ? 16 : 32);
        items.add(new DashboardItem(
                ID_OBSTACLE,
                R.string.obstacle_title,
                R.string.obstacle_subtitle,
                R.string.badge_ready,
                R.string.action_open_obstacle,
                R.drawable.ic_navigation,
                (blind || deafblind) ? DashboardItem.CardKind.PROMINENT_ACTIVE : DashboardItem.CardKind.ACTIVE_ACTION,
                DashboardItem.ActionType.OPEN_OBSTACLE,
                obstaclePriority
        ));

        // 3. R2 — Communication Bridge (STT, TTS, Sign/Visual Cards) (Active)
        boolean promoteComm = deaf || speech || deafblind;
        int commPriority = speech ? 5 : (deaf ? 6 : (deafblind ? 15 : 34));
        items.add(new DashboardItem(
                ID_COMMUNICATION,
                R.string.comm_title,
                R.string.comm_subtitle,
                R.string.badge_ready,
                R.string.action_open_comm,
                deaf ? R.drawable.ic_hearing : R.drawable.ic_chat,
                promoteComm ? DashboardItem.CardKind.PROMINENT_ACTIVE : DashboardItem.CardKind.ACTIVE_ACTION,
                deaf ? DashboardItem.ActionType.OPEN_COMMUNICATION_STT : DashboardItem.ActionType.OPEN_COMMUNICATION_TTS,
                commPriority
        ));

        // 4. R3 — Emergency Help (SOS) (Always active!)
        int sosPriority = mobility ? 10 : (cognitive ? 18 : 22);
        items.add(new DashboardItem(
                ID_SOS,
                R.string.sos_title,
                R.string.sos_subtitle,
                R.string.badge_ready,
                R.string.action_open_sos,
                R.drawable.ic_shield,
                mobility ? DashboardItem.CardKind.PROMINENT_ACTIVE : DashboardItem.CardKind.ACTIVE_ACTION,
                DashboardItem.ActionType.OPEN_SOS,
                sosPriority
        ));

        // 5. Voice Navigation Guidance
        if (voiceGuidanceAction) {
            items.add(new DashboardItem(
                    ID_VOICE_GUIDE,
                    R.string.module_voice_guide_title,
                    R.string.module_voice_guide_desc,
                    R.string.badge_ready,
                    R.string.action_hear_guidance,
                    R.drawable.ic_volume_up,
                    (blind || mode == InteractionMode.VOICE_FIRST)
                            ? DashboardItem.CardKind.PROMINENT_ACTIVE
                            : DashboardItem.CardKind.ACTIVE_ACTION,
                    DashboardItem.ActionType.SPEAK_GUIDANCE,
                    (blind || mode == InteractionMode.VOICE_FIRST) ? 14 : 42
            ));
        }

        // 6. Haptic Pulse Check
        if (deaf || deafblind || mode == InteractionMode.HAPTIC_FIRST || (!simplifiedMode && profile.hapticFeedbackEnabled)) {
            boolean promoteHaptic = deaf || deafblind || mode == InteractionMode.HAPTIC_FIRST;
            items.add(new DashboardItem(
                    ID_HAPTIC_TEST,
                    R.string.module_haptic_title,
                    R.string.module_haptic_desc,
                    R.string.badge_ready,
                    R.string.action_test_vibration,
                    R.drawable.ic_vibration,
                    promoteHaptic ? DashboardItem.CardKind.PROMINENT_ACTIVE : DashboardItem.CardKind.ACTIVE_ACTION,
                    DashboardItem.ActionType.TEST_HAPTIC,
                    deafblind ? 8 : (deaf ? 14 : 60)
            ));
        }

        // 7. System Accessibility / TalkBack & Braille Settings Shortcut
        if ((blind || deafblind || mobility) && !simplifiedMode || deafblind) {
            items.add(new DashboardItem(
                    ID_SYSTEM_ACCESSIBILITY,
                    R.string.module_system_a11y_title,
                    deafblind ? R.string.module_system_a11y_desc_braille : R.string.module_system_a11y_desc,
                    R.string.badge_device,
                    R.string.action_open_system_a11y,
                    R.drawable.ic_accessibility,
                    deafblind ? DashboardItem.CardKind.PROMINENT_ACTIVE : DashboardItem.CardKind.ACTIVE_ACTION,
                    DashboardItem.ActionType.OPEN_SYSTEM_ACCESSIBILITY,
                    deafblind ? 11 : 48
            ));
        }

        // 8. Accessibility Settings (Always available)
        items.add(new DashboardItem(
                ID_ACCESSIBILITY_SETTINGS,
                R.string.module_a11y_settings_title,
                R.string.module_a11y_settings_desc,
                R.string.badge_personalize,
                R.string.action_open_settings,
                R.drawable.ic_tune,
                DashboardItem.CardKind.ACTIVE_ACTION,
                DashboardItem.ActionType.OPEN_ACCESSIBILITY_SETTINGS,
                cognitive ? 24 : 52
        ));

        Collections.sort(items, Comparator.comparingInt(item -> item.priority));

        return new DashboardConfig(
                tags,
                mode,
                language,
                guidanceTitleRes,
                guidanceBodyRes,
                visualAlertBanner,
                brailleSupportBanner,
                voiceGuidanceAction,
                simplifiedMode,
                largeTouchTargets,
                profile.highContrastEnabled,
                profile.hapticFeedbackEnabled,
                profile.voiceAssistanceEnabled,
                profile.screenReaderCompatible,
                profile.fontScaleMultiplier,
                items
        );
    }
}
