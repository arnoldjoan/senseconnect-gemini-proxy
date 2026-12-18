package com.senseconnect.app.ui.assistant;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.senseconnect.app.MainActivity;
import com.senseconnect.app.R;
import com.senseconnect.app.VisionActivity;
import com.senseconnect.app.core.accessibility.HapticManager;
import com.senseconnect.app.core.accessibility.PreferredLanguage;
import com.senseconnect.app.core.accessibility.ThemeHelper;
import com.senseconnect.app.core.accessibility.TtsManager;
import com.senseconnect.app.core.accessibility.WindowInsetsHelper;
import com.senseconnect.app.core.ai.ActionRouteDecision;
import com.senseconnect.app.core.ai.AiAssistantResponse;
import com.senseconnect.app.core.ai.AiTurn;
import com.senseconnect.app.core.ai.AssistantAction;
import com.senseconnect.app.core.ai.AssistantActionRouter;
import com.senseconnect.app.core.ai.ConversationStateManager;
import com.senseconnect.app.core.ai.ConversationStateManager.AssistantState;
import com.senseconnect.app.core.ai.GeminiProxyClient;
import com.senseconnect.app.core.communication.CommunicationHelper;
import com.senseconnect.app.core.security.AccessControlManager;
import com.senseconnect.app.core.security.PermissionGuard;
import com.senseconnect.app.data.local.SecurePreferences;
import com.senseconnect.app.data.local.entity.AccessibilityProfileEntity;
import com.senseconnect.app.data.repository.AuthRepository;
import com.senseconnect.app.data.repository.ProfileRepository;
import com.senseconnect.app.databinding.ActivityVoiceAssistantBinding;
import com.senseconnect.app.ui.account.AccountActivity;
import com.senseconnect.app.ui.auth.LoginActivity;
import com.senseconnect.app.ui.communication.CommunicationActivity;
import com.senseconnect.app.ui.obstacle.ObstacleNavigationActivity;
import com.senseconnect.app.ui.settings.AccessibilitySettingsActivity;
import com.senseconnect.app.ui.sos.SosActivity;

import java.util.ArrayList;
import java.util.List;

/**
 * Voice-first conversational AI Assistant built for blind and visually impaired users.
 * - Uses real Android SpeechRecognizer on explicit tap (never background-records)
 * - Calls real Gemini AI via secure HTTPS backend proxy (zero API keys in APK)
 * - Validates every AI-proposed intent through AssistantActionRouter (allowlist + RBAC + confirmation)
 * - Speaks responses via TtsManager with mute, stop, and cancellation controls
 * - Supports English, Hindi, and Telugu configuration
 */
public class VoiceAssistantActivity extends AppCompatActivity {

    private ActivityVoiceAssistantBinding binding;
    private AuthRepository authRepository;
    private ProfileRepository profileRepository;
    private SecurePreferences securePreferences;
    private GeminiProxyClient proxyClient;
    private TtsManager ttsManager;
    private SpeechRecognizer speechRecognizer;

    private final ConversationStateManager stateManager = new ConversationStateManager();
    @Nullable
    private GeminiProxyClient.RequestHandle activeRequest;
    @Nullable
    private String lastFailedUserMessage;

    @Nullable
    private String activeUid;
    @Nullable
    private AccessibilityProfileEntity currentProfile;
    private PreferredLanguage activeLanguage = PreferredLanguage.ENGLISH;

    private ActivityResultLauncher<String> micPermissionLauncher;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ThemeHelper.wrapContextWithFontScale(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeHelper.applyUserTheme(this);
        WindowInsetsHelper.enableEdgeToEdge(this);
        super.onCreate(savedInstanceState);

        authRepository = new AuthRepository(this);
        if (!authRepository.hasActiveSession()) {
            ThemeHelper.applyUnauthenticatedEnglishLocale();
            Intent intent = new Intent(this, LoginActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }

        binding = ActivityVoiceAssistantBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowInsetsHelper.applySystemBarPadding(binding.rootScroll);

        profileRepository = new ProfileRepository(this);
        securePreferences = new SecurePreferences(this);
        proxyClient = new GeminiProxyClient(this);
        activeUid = authRepository.getActiveUid();

        initTts();
        initMicPermissionLauncher();
        observeUserProfile();
        setupListeners();
        refreshProxyBanner();
        updateUiForState();
    }

    private void initTts() {
        ttsManager = new TtsManager(this, new TtsManager.Listener() {
            @Override
            public void onStatusChanged(TtsManager.Status status) {
            }

            @Override
            public void onSpeakingChanged(boolean isSpeaking) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (isSpeaking) {
                    if (stateManager.getState() != AssistantState.AWAITING_CONFIRMATION) {
                        stateManager.setState(AssistantState.SPEAKING);
                        updateUiForState();
                    }
                } else if (stateManager.getState() == AssistantState.SPEAKING) {
                    stateManager.setState(AssistantState.IDLE);
                    updateUiForState();
                }
            }
        });
    }

    private void initMicPermissionLauncher() {
        micPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (Boolean.TRUE.equals(granted)) {
                        startVoiceListening();
                    } else {
                        String msg = getString(R.string.ai_mic_rationale_msg);
                        addSystemMessage(msg);
                        speakIfUnmuted(msg);
                    }
                }
        );
    }

    private void observeUserProfile() {
        if (activeUid == null) {
            return;
        }
        profileRepository.observeAccessibilityProfile(activeUid).observe(this, profile -> {
            if (profile == null) {
                return;
            }
            currentProfile = profile;
            activeLanguage = PreferredLanguage.fromCode(profile.preferredLanguage);
            if (ttsManager != null) {
                ttsManager.setSpeechRate(profile.speechRate);
                ttsManager.setPreferredLanguage(activeLanguage);
            }
        });
    }

    private void setupListeners() {
        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnConfigureProxy.setOnClickListener(v -> showProxyConfigDialog());

        binding.btnStartStopVoice.setOnClickListener(v -> {
            if (stateManager.getState() == AssistantState.LISTENING) {
                stopVoiceListening();
            } else {
                requestMicAndStartListening();
            }
        });

        binding.btnMuteToggle.setOnClickListener(v -> {
            boolean nextMuted = !stateManager.isMuted();
            stateManager.setMuted(nextMuted);
            if (nextMuted && ttsManager != null) {
                ttsManager.stop();
            }
            binding.btnMuteToggle.setText(nextMuted ? R.string.ai_btn_unmute : R.string.ai_btn_mute);
            binding.btnMuteToggle.setIconResource(nextMuted ? R.drawable.ic_volume_off : R.drawable.ic_volume_up);
            HapticManager.performConfirmation(this);
        });

        binding.btnCancelTurn.setOnClickListener(v -> cancelCurrentInteraction());
        binding.btnRetryLast.setOnClickListener(v -> {
            if (lastFailedUserMessage != null && !lastFailedUserMessage.isEmpty()) {
                String toRetry = lastFailedUserMessage;
                lastFailedUserMessage = null;
                binding.btnRetryLast.setVisibility(View.GONE);
                sendToProxy(toRetry);
            }
        });

        binding.btnConfirmAction.setOnClickListener(v -> confirmPendingAction());
        binding.btnCancelAction.setOnClickListener(v -> cancelPendingAction());

        binding.etTypedCommand.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submitTypedCommand();
                return true;
            }
            return false;
        });
        binding.btnSendText.setOnClickListener(v -> submitTypedCommand());
    }

    private void submitTypedCommand() {
        String text = binding.etTypedCommand.getText() == null
                ? "" : binding.etTypedCommand.getText().toString().trim();
        if (text.isEmpty()) {
            return;
        }
        binding.etTypedCommand.setText("");
        handleUserInput(text);
    }

    private void requestMicAndStartListening() {
        if (!authRepository.hasCapability(AccessControlManager.Capability.MICROPHONE_STT)) {
            String denied = getString(R.string.rbac_denied_microphone);
            addSystemMessage(denied);
            speakIfUnmuted(denied);
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            String unavail = getString(R.string.comm_stt_unavailable);
            addSystemMessage(unavail);
            speakIfUnmuted(unavail);
            return;
        }
        if (PermissionGuard.hasPermission(this, Manifest.permission.RECORD_AUDIO)) {
            startVoiceListening();
        } else {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.ai_mic_rationale_title)
                    .setMessage(R.string.ai_mic_rationale_msg)
                    .setNegativeButton(R.string.action_cancel, null)
                    .setPositiveButton(R.string.action_next,
                            (d, w) -> micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO))
                    .show();
        }
    }

    private void startVoiceListening() {
        if (ttsManager != null) {
            ttsManager.stop();
        }
        if (speechRecognizer == null) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            speechRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onReadyForSpeech(Bundle params) {
                    stateManager.setState(AssistantState.LISTENING);
                    updateUiForState();
                    HapticManager.performConfirmation(VoiceAssistantActivity.this);
                }

                @Override
                public void onBeginningOfSpeech() {
                }

                @Override
                public void onRmsChanged(float rmsdB) {
                }

                @Override
                public void onBufferReceived(byte[] buffer) {
                }

                @Override
                public void onEndOfSpeech() {
                }

                @Override
                public void onError(int error) {
                    if (stateManager.getState() == AssistantState.LISTENING) {
                        stateManager.setState(AssistantState.IDLE);
                        updateUiForState();
                    }
                    int errRes = CommunicationHelper.mapSpeechErrorRes(error);
                    String msg = errRes == R.string.comm_stt_error_generic
                            ? getString(errRes, error)
                            : getString(errRes);
                    binding.tvAssistantStatus.setText(msg);
                }

                @Override
                public void onResults(Bundle results) {
                    ArrayList<String> matches =
                            results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches != null && !matches.isEmpty() && !matches.get(0).trim().isEmpty()) {
                        handleUserInput(matches.get(0).trim());
                    } else {
                        stateManager.setState(AssistantState.IDLE);
                        updateUiForState();
                    }
                }

                @Override
                public void onPartialResults(Bundle partialResults) {
                    ArrayList<String> partial =
                            partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (partial != null && !partial.isEmpty()) {
                        binding.tvAssistantStatus.setText(partial.get(0));
                    }
                }

                @Override
                public void onEvent(int eventType, Bundle params) {
                }
            });
        }

        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, CommunicationHelper.toSpeechLocaleTag(activeLanguage));
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);

        stateManager.setState(AssistantState.LISTENING);
        updateUiForState();
        speechRecognizer.startListening(intent);
    }

    private void stopVoiceListening() {
        if (speechRecognizer != null) {
            speechRecognizer.stopListening();
        }
        if (stateManager.getState() == AssistantState.LISTENING) {
            stateManager.setState(
                    stateManager.getPendingConfirmation() != null
                            ? AssistantState.AWAITING_CONFIRMATION
                            : AssistantState.IDLE
            );
            updateUiForState();
        }
    }

    private void cancelCurrentInteraction() {
        if (activeRequest != null) {
            activeRequest.cancel();
            activeRequest = null;
        }
        stopVoiceListening();
        if (ttsManager != null) {
            ttsManager.stop();
        }
        stateManager.clearPendingConfirmation();
        stateManager.setState(AssistantState.IDLE);
        updateUiForState();
        binding.tvAssistantStatus.setText(R.string.ai_action_cancelled);
    }

    private void handleUserInput(@NonNull String userText) {
        lastFailedUserMessage = null;
        binding.btnRetryLast.setVisibility(View.GONE);
        stateManager.addTurn(AiTurn.Role.USER, userText, System.currentTimeMillis());
        renderTranscript();

        // Check if answering a pending sensitive confirmation via speech or text
        if (stateManager.getPendingConfirmation() != null) {
            Boolean reply = AssistantActionRouter.parseConfirmationReply(userText);
            if (Boolean.TRUE.equals(reply)) {
                confirmPendingAction();
                return;
            } else if (Boolean.FALSE.equals(reply)) {
                cancelPendingAction();
                return;
            }
        }

        sendToProxy(userText);
    }

    private void sendToProxy(@NonNull String userText) {
        if (!proxyClient.isProxyConfigured()) {
            lastFailedUserMessage = userText;
            String msg = getString(R.string.ai_error_not_configured);
            stateManager.setState(AssistantState.ERROR);
            addSystemMessage(msg);
            updateUiForState();
            binding.btnRetryLast.setVisibility(View.VISIBLE);
            speakIfUnmuted(msg);
            return;
        }

        stateManager.setState(AssistantState.THINKING);
        updateUiForState();

        String langCode = activeLanguage == PreferredLanguage.SYSTEM ? "en" : activeLanguage.getCode();
        activeRequest = proxyClient.sendTurn(
                userText,
                langCode,
                authRepository.getActiveUserRole(),
                stateManager.getHistory(),
                new GeminiProxyClient.Callback() {
                    @Override
                    public void onSuccess(@NonNull AiAssistantResponse response) {
                        activeRequest = null;
                        lastFailedUserMessage = null;
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        binding.btnRetryLast.setVisibility(View.GONE);
                        processAiResponse(response);
                    }

                    @Override
                    public void onError(@NonNull GeminiProxyClient.ErrorType errorType, @Nullable String detail) {
                        activeRequest = null;
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        lastFailedUserMessage = userText;
                        stateManager.setState(AssistantState.ERROR);
                        String errMsg = mapProxyError(errorType);
                        addSystemMessage(errMsg);
                        updateUiForState();
                        binding.btnRetryLast.setVisibility(View.VISIBLE);
                        speakIfUnmuted(errMsg);
                    }
                }
        );
    }

    private void processAiResponse(@NonNull AiAssistantResponse response) {
        ActionRouteDecision decision = AssistantActionRouter.evaluate(
                response, authRepository.getActiveUserRole());

        switch (decision.status) {
            case EXECUTE_NOW: {
                stateManager.setState(AssistantState.IDLE);
                updateUiForState();
                // Honest execution: perform the Android action first before claiming completion
                boolean executed = executeValidatedAction(decision);
                if (executed) {
                    stateManager.addTurn(AiTurn.Role.ASSISTANT, decision.spokenMessage, System.currentTimeMillis());
                    renderTranscript();
                    speakIfUnmuted(decision.spokenMessage);
                } else {
                    String err = getString(R.string.ai_error_action_launch_failed);
                    addSystemMessage(err);
                    speakIfUnmuted(err);
                }
                break;
            }

            case NEEDS_CONFIRMATION:
                stateManager.addTurn(AiTurn.Role.ASSISTANT, decision.spokenMessage, System.currentTimeMillis());
                renderTranscript();
                stateManager.setPendingConfirmation(decision);
                binding.tvConfirmPrompt.setText(decision.spokenMessage);
                updateUiForState();
                HapticManager.performAlertPattern(this);
                speakIfUnmuted(decision.spokenMessage);
                break;

            case NEEDS_CLARIFICATION:
            case CONVERSATION_ONLY:
                stateManager.addTurn(AiTurn.Role.ASSISTANT, decision.spokenMessage, System.currentTimeMillis());
                renderTranscript();
                stateManager.setState(AssistantState.IDLE);
                updateUiForState();
                speakIfUnmuted(decision.spokenMessage);
                break;

            case DENIED_BY_RBAC:
            case REJECTED_UNKNOWN_ACTION:
            case REJECTED_INVALID_PARAMETERS:
                stateManager.addTurn(AiTurn.Role.ASSISTANT, decision.spokenMessage, System.currentTimeMillis());
                renderTranscript();
                stateManager.setState(AssistantState.IDLE);
                updateUiForState();
                HapticManager.performAlertPattern(this);
                speakIfUnmuted(decision.spokenMessage);
                break;
        }
    }

    private void confirmPendingAction() {
        ActionRouteDecision pending = stateManager.getPendingConfirmation();
        if (pending == null) {
            return;
        }
        stateManager.clearPendingConfirmation();
        updateUiForState();
        HapticManager.performConfirmation(this);
        boolean executed = executeValidatedAction(pending);
        if (!executed) {
            String err = getString(R.string.ai_error_action_launch_failed);
            addSystemMessage(err);
            speakIfUnmuted(err);
        }
    }

    private void cancelPendingAction() {
        stateManager.clearPendingConfirmation();
        updateUiForState();
        String cancelled = getString(R.string.ai_action_cancelled);
        addSystemMessage(cancelled);
        speakIfUnmuted(cancelled);
    }

    private boolean executeValidatedAction(@NonNull ActionRouteDecision decision) {
        AssistantAction action = decision.action;
        if (action == null || action == AssistantAction.NONE) {
            return true;
        }
        try {
            switch (action) {
                case OPEN_VISION:
                    startActivity(new Intent(this, VisionActivity.class));
                    return true;
                case VISION_READ_DOCUMENT: {
                    Intent intent = new Intent(this, VisionActivity.class);
                    intent.putExtra(VisionActivity.EXTRA_AUTO_TRIGGER_CAPTURE, true);
                    startActivity(intent);
                    return true;
                }
                case OPEN_OBSTACLE:
                    startActivity(new Intent(this, ObstacleNavigationActivity.class));
                    return true;
                case OPEN_COMMUNICATION_STT: {
                    Intent intent = new Intent(this, CommunicationActivity.class);
                    intent.putExtra(CommunicationActivity.EXTRA_INITIAL_TAB, CommunicationActivity.TAB_STT);
                    startActivity(intent);
                    return true;
                }
                case OPEN_COMMUNICATION_TTS: {
                    Intent intent = new Intent(this, CommunicationActivity.class);
                    intent.putExtra(CommunicationActivity.EXTRA_INITIAL_TAB, CommunicationActivity.TAB_TTS);
                    startActivity(intent);
                    return true;
                }
                case OPEN_COMMUNICATION_SIGN: {
                    Intent intent = new Intent(this, CommunicationActivity.class);
                    intent.putExtra(CommunicationActivity.EXTRA_INITIAL_TAB, CommunicationActivity.TAB_SIGN);
                    startActivity(intent);
                    return true;
                }
                case SHOW_EMERGENCY_CONTACTS:
                case PREPARE_SOS:
                case SEND_EMERGENCY_MESSAGE:
                case MANAGE_EMERGENCY_CONTACTS:
                    startActivity(new Intent(this, SosActivity.class));
                    return true;
                case CHANGE_LANGUAGE:
                    return applyLanguageChange(decision.validatedParameters.get(AssistantActionRouter.PARAM_LANGUAGE));
                case TOGGLE_HIGH_CONTRAST:
                    return applyHighContrastChange(decision.validatedParameters.get(AssistantActionRouter.PARAM_ENABLED));
                case OPEN_DASHBOARD: {
                    Intent intent = new Intent(this, MainActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    startActivity(intent);
                    finish();
                    return true;
                }
                case OPEN_ACCESSIBILITY_SETTINGS:
                    startActivity(new Intent(this, AccessibilitySettingsActivity.class));
                    return true;
                case OPEN_ACCOUNT:
                case CHANGE_ACCOUNT_ROLE:
                    startActivity(new Intent(this, AccountActivity.class));
                    return true;
                case NONE:
                default:
                    return true;
            }
        } catch (Exception e) {
            return false;
        }
    }

    private boolean applyLanguageChange(@Nullable String langCode) {
        if (langCode == null || activeUid == null) {
            return false;
        }
        PreferredLanguage lang = PreferredLanguage.fromCode(langCode);
        AccessibilityProfileEntity updated = currentProfile != null
                ? currentProfile.copy()
                : AccessibilityProfileEntity.createDefault(activeUid);
        updated.preferredLanguage = lang.getCode();
        profileRepository.saveFullProfile(updated, () -> {
            activeLanguage = lang;
            ThemeHelper.applyLocaleForAuthenticatedUser(lang.getCode());
            if (ttsManager != null) {
                ttsManager.setPreferredLanguage(lang);
            }
            String msg = getString(R.string.ai_action_executed_language, getString(lang.getLabelRes()));
            addSystemMessage(msg);
            speakIfUnmuted(msg);
        });
        return true;
    }

    private boolean applyHighContrastChange(@Nullable String enabledVal) {
        if (enabledVal == null || activeUid == null) {
            return false;
        }
        boolean enable = "true".equalsIgnoreCase(enabledVal);
        AccessibilityProfileEntity updated = currentProfile != null
                ? currentProfile.copy()
                : AccessibilityProfileEntity.createDefault(activeUid);
        updated.highContrastEnabled = enable;
        profileRepository.saveFullProfile(updated, () -> {
            String msg = getString(enable
                    ? R.string.ai_action_executed_contrast_on
                    : R.string.ai_action_executed_contrast_off);
            speakIfUnmuted(msg);
            recreate();
        });
        return true;
    }

    private void showProxyConfigDialog() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint(R.string.ai_proxy_dialog_hint);
        String existing = proxyClient.getEffectiveProxyUrl();
        if (existing != null) {
            input.setText(existing);
            input.setSelection(existing.length());
        }

        FrameLayout container = new FrameLayout(this);
        int pad = getResources().getDimensionPixelSize(R.dimen.sc_screen_padding);
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(input);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.ai_proxy_dialog_title)
                .setMessage(R.string.ai_proxy_dialog_help)
                .setView(container)
                .setNegativeButton(R.string.action_cancel, null)
                .setNeutralButton(R.string.ai_proxy_test_btn, (d, w) -> {
                    String entered = input.getText().toString().trim();
                    if (!GeminiProxyClient.isAllowedEndpointUrl(entered)) {
                        Toast.makeText(this, R.string.ai_proxy_invalid_url, Toast.LENGTH_LONG).show();
                        return;
                    }
                    binding.tvAssistantStatus.setText(R.string.ai_proxy_testing);
                    proxyClient.checkHealth(entered, status -> {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        String msg;
                        if (status.reachable && status.apiKeyConfigured) {
                            msg = getString(R.string.ai_proxy_health_ok,
                                    status.model.isEmpty() ? "Gemini" : status.model);
                        } else if (status.reachable) {
                            msg = getString(R.string.ai_proxy_health_no_key);
                        } else {
                            msg = getString(R.string.ai_proxy_health_failed,
                                    status.errorMessage != null ? status.errorMessage : "unreachable");
                        }
                        addSystemMessage(msg);
                        binding.tvAssistantStatus.setText(msg);
                        speakIfUnmuted(msg);
                    });
                })
                .setPositiveButton(R.string.action_save, (d, w) -> {
                    String entered = input.getText().toString().trim();
                    if (entered.isEmpty()) {
                        securePreferences.setAiProxyUrlOverride(null);
                        refreshProxyBanner();
                        return;
                    }
                    if (!GeminiProxyClient.isAllowedEndpointUrl(entered)) {
                        Toast.makeText(this, R.string.ai_proxy_invalid_url, Toast.LENGTH_LONG).show();
                        return;
                    }
                    securePreferences.setAiProxyUrlOverride(entered);
                    refreshProxyBanner();
                    Toast.makeText(this, R.string.ai_proxy_saved, Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private void refreshProxyBanner() {
        binding.cardProxyWarning.setVisibility(
                proxyClient.isProxyConfigured() ? View.GONE : View.VISIBLE);
    }

    private void updateUiForState() {
        AssistantState state = stateManager.getState();
        boolean listening = state == AssistantState.LISTENING;
        boolean thinking = state == AssistantState.THINKING;
        boolean confirming = stateManager.getPendingConfirmation() != null;

        binding.progressThinking.setVisibility(thinking ? View.VISIBLE : View.GONE);
        binding.btnStartStopVoice.setText(
                listening ? R.string.ai_btn_stop_listening : R.string.ai_btn_start_speaking);
        binding.btnStartStopVoice.setEnabled(!thinking);
        binding.btnSendText.setEnabled(!thinking);
        binding.cardConfirmation.setVisibility(confirming ? View.VISIBLE : View.GONE);

        switch (state) {
            case LISTENING:
                binding.tvAssistantStatus.setText(R.string.ai_state_listening);
                break;
            case THINKING:
                binding.tvAssistantStatus.setText(R.string.ai_state_thinking);
                break;
            case SPEAKING:
                binding.tvAssistantStatus.setText(R.string.ai_state_speaking);
                break;
            case AWAITING_CONFIRMATION:
                binding.tvAssistantStatus.setText(R.string.ai_state_confirm);
                break;
            case IDLE:
            case ERROR:
            default:
                if (state == AssistantState.IDLE) {
                    binding.tvAssistantStatus.setText(R.string.ai_state_idle);
                }
                break;
        }
    }

    private void addSystemMessage(@NonNull String message) {
        stateManager.addTurn(AiTurn.Role.SYSTEM, message, System.currentTimeMillis());
        renderTranscript();
    }

    private void renderTranscript() {
        List<AiTurn> turns = stateManager.getHistory();
        if (turns.isEmpty()) {
            binding.tvConversationTranscript.setText(R.string.ai_transcript_empty);
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (AiTurn turn : turns) {
            if (sb.length() > 0) {
                sb.append("\n\n");
            }
            int prefixRes = turn.role == AiTurn.Role.USER
                    ? R.string.ai_role_user_prefix
                    : (turn.role == AiTurn.Role.ASSISTANT
                    ? R.string.ai_role_assistant_prefix
                    : R.string.ai_role_system_prefix);
            sb.append(getString(prefixRes)).append(" ").append(turn.text);
        }
        binding.tvConversationTranscript.setText(sb.toString());
    }

    private void speakIfUnmuted(@NonNull String text) {
        if (stateManager.isMuted() || ttsManager == null) {
            return;
        }
        if (ttsManager.getStatus() == TtsManager.Status.READY) {
            ttsManager.speak(text, "AI_ASSISTANT_REPLY");
        }
    }

    @NonNull
    private String mapProxyError(@NonNull GeminiProxyClient.ErrorType type) {
        switch (type) {
            case NOT_CONFIGURED:
                return getString(R.string.ai_error_not_configured);
            case INSECURE_URL:
                return getString(R.string.ai_proxy_invalid_url);
            case TIMEOUT:
                return getString(R.string.ai_error_timeout);
            case UNAUTHORIZED:
                return getString(R.string.ai_error_unauthorized);
            case RATE_LIMITED:
                return getString(R.string.ai_error_rate_limited);
            case SERVICE_UNAVAILABLE:
                return getString(R.string.ai_error_service_unavailable);
            case SERVER_ERROR:
                return getString(R.string.ai_error_server);
            case INVALID_RESPONSE:
                return getString(R.string.ai_error_invalid_response);
            case NETWORK_ERROR:
            default:
                return getString(R.string.ai_error_network);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (stateManager.getState() == AssistantState.LISTENING) {
            stopVoiceListening();
        }
    }

    @Override
    protected void onDestroy() {
        if (activeRequest != null) {
            activeRequest.cancel();
            activeRequest = null;
        }
        if (speechRecognizer != null) {
            speechRecognizer.destroy();
            speechRecognizer = null;
        }
        if (ttsManager != null) {
            ttsManager.shutdown();
            ttsManager = null;
        }
        super.onDestroy();
    }
}
