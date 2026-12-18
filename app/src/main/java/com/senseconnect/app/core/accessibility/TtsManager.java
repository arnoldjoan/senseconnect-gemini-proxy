package com.senseconnect.app.core.accessibility;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Lifecycle-safe TextToSpeech wrapper that verifies initialization and language availability,
 * supports speech rate and preferred language adjustments, and dispatches speaking state
 * callbacks on the main thread.
 */
public class TtsManager {

    public enum Status {
        INITIALIZING,
        READY,
        LANGUAGE_MISSING,
        UNAVAILABLE
    }

    public interface Listener {
        void onStatusChanged(Status status);
        void onSpeakingChanged(boolean isSpeaking);
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private TextToSpeech textToSpeech;
    private Status status = Status.INITIALIZING;
    private float speechRate = 1.0f;
    private Locale preferredLocale = Locale.ENGLISH;
    private boolean isShutdown = false;

    @Nullable
    private Listener listener;

    public TtsManager(Context context, @Nullable Listener listener) {
        this.listener = listener;
        Context appContext = context.getApplicationContext();

        try {
            textToSpeech = new TextToSpeech(appContext, initStatus -> {
                if (isShutdown) {
                    return;
                }
                if (initStatus == TextToSpeech.SUCCESS && textToSpeech != null) {
                    int langResult = applyLocaleInternal(preferredLocale);
                    if (langResult == TextToSpeech.LANG_MISSING_DATA
                            || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                        // Fall back cleanly to English if requested locale data is missing on device
                        int fallbackResult = textToSpeech.setLanguage(Locale.ENGLISH);
                        if (fallbackResult == TextToSpeech.LANG_MISSING_DATA
                                || fallbackResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                            updateStatus(Status.LANGUAGE_MISSING);
                        } else {
                            textToSpeech.setSpeechRate(speechRate);
                            attachProgressListener();
                            updateStatus(Status.READY);
                        }
                    } else {
                        textToSpeech.setSpeechRate(speechRate);
                        attachProgressListener();
                        updateStatus(Status.READY);
                    }
                } else {
                    updateStatus(Status.UNAVAILABLE);
                }
            });
        } catch (Exception e) {
            updateStatus(Status.UNAVAILABLE);
        }
    }

    private int applyLocaleInternal(@NonNull Locale locale) {
        if (textToSpeech == null) {
            return TextToSpeech.LANG_NOT_SUPPORTED;
        }
        return textToSpeech.setLanguage(locale);
    }

    private void attachProgressListener() {
        if (textToSpeech == null) {
            return;
        }
        textToSpeech.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String utteranceId) {
                notifySpeaking(true);
            }

            @Override
            public void onDone(String utteranceId) {
                notifySpeaking(false);
            }

            @Override
            @Deprecated
            public void onError(String utteranceId) {
                notifySpeaking(false);
            }

            @Override
            public void onError(String utteranceId, int errorCode) {
                notifySpeaking(false);
            }

            @Override
            public void onStop(String utteranceId, boolean interrupted) {
                notifySpeaking(false);
            }
        });
    }

    public Status getStatus() {
        return status;
    }

    public void setSpeechRate(float rate) {
        this.speechRate = Math.max(0.5f, Math.min(2.0f, rate));
        if (textToSpeech != null && status == Status.READY) {
            textToSpeech.setSpeechRate(this.speechRate);
        }
    }

    public void setPreferredLanguage(@NonNull PreferredLanguage language) {
        this.preferredLocale = language.toLocale();
        if (textToSpeech != null && status == Status.READY) {
            int result = applyLocaleInternal(this.preferredLocale);
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                textToSpeech.setLanguage(Locale.ENGLISH);
            }
        }
    }

    public boolean speak(String text, String utteranceId) {
        if (isShutdown || textToSpeech == null || status != Status.READY) {
            return false;
        }
        if (text == null || text.trim().isEmpty()) {
            return false;
        }
        textToSpeech.setSpeechRate(speechRate);
        int result = textToSpeech.speak(text.trim(), TextToSpeech.QUEUE_FLUSH, null, utteranceId);
        return result == TextToSpeech.SUCCESS;
    }

    public void stop() {
        if (textToSpeech != null && !isShutdown) {
            textToSpeech.stop();
            notifySpeaking(false);
        }
    }

    public void shutdown() {
        isShutdown = true;
        listener = null;
        if (textToSpeech != null) {
            textToSpeech.stop();
            textToSpeech.shutdown();
            textToSpeech = null;
        }
    }

    private void updateStatus(Status newStatus) {
        this.status = newStatus;
        Listener current = this.listener;
        if (current != null) {
            mainHandler.post(() -> current.onStatusChanged(newStatus));
        }
    }

    private void notifySpeaking(boolean speaking) {
        Listener current = this.listener;
        if (current != null) {
            mainHandler.post(() -> current.onSpeakingChanged(speaking));
        }
    }
}
