package com.senseconnect.app.core.communication;

import android.speech.SpeechRecognizer;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.senseconnect.app.R;
import com.senseconnect.app.core.accessibility.PreferredLanguage;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Pure helper for R2 (Communication Conversion):
 * - Maps user PreferredLanguage to BCP-47 SpeechRecognizer locale tags (incl. te-IN, hi-IN)
 * - Maps SpeechRecognizer error codes to accessible localized error strings
 * - Provides practical Sign & Gesture Visual Communication cards
 */
public final class CommunicationHelper {

    private static final List<SignCard> SIGN_CARDS = Collections.unmodifiableList(Arrays.asList(
            new SignCard(
                    R.string.sign_help_title,
                    R.string.sign_help_gesture,
                    R.string.sign_help_spoken,
                    R.drawable.ic_accessibility
            ),
            new SignCard(
                    R.string.sign_deaf_title,
                    R.string.sign_deaf_gesture,
                    R.string.sign_deaf_spoken,
                    R.drawable.ic_hearing
            ),
            new SignCard(
                    R.string.sign_speech_title,
                    R.string.sign_speech_gesture,
                    R.string.sign_speech_spoken,
                    R.drawable.ic_chat
            ),
            new SignCard(
                    R.string.sign_emergency_title,
                    R.string.sign_emergency_gesture,
                    R.string.sign_emergency_spoken,
                    R.drawable.ic_shield
            ),
            new SignCard(
                    R.string.sign_directions_title,
                    R.string.sign_directions_gesture,
                    R.string.sign_directions_spoken,
                    R.drawable.ic_navigation
            ),
            new SignCard(
                    R.string.sign_stop_title,
                    R.string.sign_stop_gesture,
                    R.string.sign_stop_spoken,
                    R.drawable.ic_warning
            )
    ));

    private CommunicationHelper() {
    }

    @NonNull
    public static List<SignCard> getSignCards() {
        return SIGN_CARDS;
    }

    @NonNull
    public static String toSpeechLocaleTag(@NonNull PreferredLanguage language) {
        switch (language) {
            case HINDI:
                return "hi-IN";
            case TELUGU:
                return "te-IN";
            case SPANISH:
                return "es-ES";
            case FRENCH:
                return "fr-FR";
            case ENGLISH:
                return "en-US";
            case SYSTEM:
            default:
                return Locale.getDefault().toLanguageTag();
        }
    }

    @StringRes
    public static int mapSpeechErrorRes(int errorCode) {
        switch (errorCode) {
            case SpeechRecognizer.ERROR_NO_MATCH:
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return R.string.comm_stt_error_no_match;
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return R.string.comm_stt_error_network;
            case SpeechRecognizer.ERROR_AUDIO:
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return R.string.comm_stt_error_audio;
            default:
                return R.string.comm_stt_error_generic;
        }
    }
}
