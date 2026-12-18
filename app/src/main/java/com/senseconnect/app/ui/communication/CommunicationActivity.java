package com.senseconnect.app.ui.communication;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.senseconnect.app.R;
import com.senseconnect.app.core.accessibility.HapticManager;
import com.senseconnect.app.core.accessibility.PreferredLanguage;
import com.senseconnect.app.core.accessibility.ThemeHelper;
import com.senseconnect.app.core.accessibility.TtsManager;
import com.senseconnect.app.core.accessibility.WindowInsetsHelper;
import com.senseconnect.app.core.communication.CommunicationHelper;
import com.senseconnect.app.core.communication.SignCard;
import com.senseconnect.app.core.security.AccessControlManager;
import com.senseconnect.app.core.security.PermissionGuard;
import com.senseconnect.app.data.repository.AuthRepository;
import com.senseconnect.app.data.repository.ProfileRepository;
import com.senseconnect.app.databinding.ActivityCommunicationBinding;

import java.util.ArrayList;

/**
 * R2 — Communication Conversion Bridge:
 * 1. Speech-to-Text live captions (real Android SpeechRecognizer, JIT mic permission + RBAC)
 * 2. Text-to-Speech voice synthesis + full-screen visual display card
 * 3. Sign & Gesture visual communication cards with one-tap full-screen view & speech output
 */
public class CommunicationActivity extends AppCompatActivity {

    public static final String EXTRA_INITIAL_TAB = "extra_initial_tab";
    public static final int TAB_STT = 0;
    public static final int TAB_TTS = 1;
    public static final int TAB_SIGN = 2;

    private ActivityCommunicationBinding binding;
    private AuthRepository authRepository;
    private TtsManager ttsManager;
    private SpeechRecognizer speechRecognizer;
    private PreferredLanguage activeLanguage = PreferredLanguage.SYSTEM;

    private boolean isListening = false;
    private final StringBuilder transcriptBuilder = new StringBuilder();
    private final StringBuilder conversationLogBuilder = new StringBuilder();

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

        binding = ActivityCommunicationBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowInsetsHelper.applySystemBarPadding(binding.rootScroll);

        authRepository = new AuthRepository(this);

        initTts();
        initMicPermissionLauncher();
        loadProfileSettings();
        buildSignCards();
        setupActions();

        int initialTab = getIntent().getIntExtra(EXTRA_INITIAL_TAB, TAB_STT);
        if (initialTab == TAB_TTS) {
            binding.chipGroupCommMode.check(R.id.chipTabTts);
        } else if (initialTab == TAB_SIGN) {
            binding.chipGroupCommMode.check(R.id.chipTabSign);
        }
    }

    private void initTts() {
        ttsManager = new TtsManager(this, new TtsManager.Listener() {
            @Override
            public void onStatusChanged(TtsManager.Status status) {
            }

            @Override
            public void onSpeakingChanged(boolean isSpeaking) {
                if (binding != null) {
                    binding.btnStopTts.setEnabled(isSpeaking);
                }
            }
        });
    }

    private void initMicPermissionLauncher() {
        micPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (Boolean.TRUE.equals(granted)) {
                        startListening();
                    } else {
                        binding.tvSttStatus.setText(R.string.comm_mic_permission_msg);
                    }
                }
        );
    }

    private void loadProfileSettings() {
        String uid = authRepository.getActiveUid();
        if (uid == null) {
            return;
        }
        new ProfileRepository(this).observeAccessibilityProfile(uid).observe(this, profile -> {
            if (profile == null) {
                return;
            }
            activeLanguage = PreferredLanguage.fromCode(profile.preferredLanguage);
            if (ttsManager != null) {
                ttsManager.setSpeechRate(profile.speechRate);
                ttsManager.setPreferredLanguage(activeLanguage);
            }
        });
    }

    private void buildSignCards() {
        LayoutInflater inflater = LayoutInflater.from(this);
        binding.containerSignCards.removeAllViews();

        for (SignCard card : CommunicationHelper.getSignCards()) {
            View item = inflater.inflate(R.layout.item_sign_card, binding.containerSignCards, false);
            ImageView ivIcon = item.findViewById(R.id.ivIcon);
            TextView tvTitle = item.findViewById(R.id.tvTitle);
            TextView tvCue = item.findViewById(R.id.tvGestureCue);

            ivIcon.setImageResource(card.iconRes);
            tvTitle.setText(card.titleRes);
            tvCue.setText(card.gestureCueRes);

            String contentDesc = getString(card.titleRes) + ". " + getString(card.gestureCueRes);
            item.setContentDescription(contentDesc);

            item.setOnClickListener(v -> {
                HapticManager.performConfirmation(this);
                String spoken = getString(card.spokenPhraseRes);
                showFullScreenCard(getString(card.titleRes), spoken, getString(card.gestureCueRes));
            });

            binding.containerSignCards.addView(item);
        }
    }

    private void setupActions() {
        binding.btnBack.setOnClickListener(v -> finish());

        binding.chipGroupCommMode.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) {
                return;
            }
            int id = checkedIds.get(0);
            binding.panelStt.setVisibility(id == R.id.chipTabStt ? View.VISIBLE : View.GONE);
            binding.panelTts.setVisibility(id == R.id.chipTabTts ? View.VISIBLE : View.GONE);
            binding.panelSign.setVisibility(id == R.id.chipTabSign ? View.VISIBLE : View.GONE);
            if (id != R.id.chipTabStt && isListening) {
                stopListening();
            }
        });

        binding.btnToggleListening.setOnClickListener(v -> {
            if (isListening) {
                stopListening();
            } else {
                requestMicAndListen();
            }
        });

        binding.btnCopyCaption.setOnClickListener(v -> {
            String text = transcriptBuilder.toString().trim();
            if (text.isEmpty()) {
                return;
            }
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText(getString(R.string.comm_title), text));
                Toast.makeText(this, R.string.vision_copied, Toast.LENGTH_SHORT).show();
            }
        });

        binding.btnClearCaption.setOnClickListener(v -> {
            transcriptBuilder.setLength(0);
            binding.tvLiveCaption.setText(R.string.comm_stt_idle);
        });

        binding.btnSpeakMessage.setOnClickListener(v -> {
            String msg = textOf(binding.etTtsMessage);
            if (msg.isEmpty()) {
                Toast.makeText(this, R.string.quick_speak_empty, Toast.LENGTH_SHORT).show();
                return;
            }
            speakAndLog(msg);
        });

        binding.btnStopTts.setOnClickListener(v -> {
            if (ttsManager != null) {
                ttsManager.stop();
            }
        });

        binding.btnShowLargeCard.setOnClickListener(v -> {
            String msg = textOf(binding.etTtsMessage);
            if (msg.isEmpty()) {
                Toast.makeText(this, R.string.quick_speak_empty, Toast.LENGTH_SHORT).show();
                return;
            }
            showFullScreenCard(getString(R.string.comm_fullscreen_title), msg, null);
        });

        binding.chipPhraseGreeting.setOnClickListener(v -> fillAndSpeak(R.string.comm_phrase_greeting));
        binding.chipPhraseWater.setOnClickListener(v -> fillAndSpeak(R.string.comm_phrase_water));
        binding.chipPhraseDoctor.setOnClickListener(v -> fillAndSpeak(R.string.comm_phrase_doctor));
        binding.chipPhraseThanks.setOnClickListener(v -> fillAndSpeak(R.string.comm_phrase_thanks));
    }

    private void fillAndSpeak(int phraseRes) {
        String text = getString(phraseRes);
        binding.etTtsMessage.setText(text);
        speakAndLog(text);
    }

    private void speakAndLog(String text) {
        HapticManager.performConfirmation(this);
        appendConversationLog("Me (TTS): " + text);
        if (ttsManager != null && ttsManager.getStatus() == TtsManager.Status.READY) {
            ttsManager.speak(text, "COMM_TTS");
        } else {
            Toast.makeText(this, R.string.vision_tts_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    private void showFullScreenCard(String title, String message, String gestureCue) {
        TextView bigText = new TextView(this);
        bigText.setText(gestureCue != null ? (message + "\n\n" + gestureCue) : message);
        bigText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f);
        int pad = Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 24, getResources().getDisplayMetrics()));
        bigText.setPadding(pad, pad, pad, pad);
        bigText.setTextIsSelectable(true);

        new MaterialAlertDialogBuilder(this)
                .setTitle(title)
                .setView(bigText)
                .setNegativeButton(R.string.action_close, null)
                .setPositiveButton(R.string.comm_tts_speak_btn, (dialog, which) -> speakAndLog(message))
                .show();
    }

    private void requestMicAndListen() {
        if (!authRepository.hasCapability(AccessControlManager.Capability.MICROPHONE_STT)) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.rbac_denied_title)
                    .setMessage(R.string.rbac_denied_microphone)
                    .setPositiveButton(R.string.action_close, null)
                    .show();
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            binding.tvSttStatus.setText(R.string.comm_stt_unavailable);
            return;
        }
        if (PermissionGuard.hasPermission(this, Manifest.permission.RECORD_AUDIO)) {
            startListening();
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO);
        }
    }

    private void startListening() {
        if (speechRecognizer == null) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            speechRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onReadyForSpeech(Bundle params) {
                    binding.tvSttStatus.setText(R.string.comm_stt_listening);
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
                    setListeningUi(false);
                }

                @Override
                public void onError(int error) {
                    setListeningUi(false);
                    int errRes = CommunicationHelper.mapSpeechErrorRes(error);
                    if (errRes == R.string.comm_stt_error_generic) {
                        binding.tvSttStatus.setText(getString(errRes, error));
                    } else {
                        binding.tvSttStatus.setText(errRes);
                    }
                }

                @Override
                public void onResults(Bundle results) {
                    setListeningUi(false);
                    ArrayList<String> matches =
                            results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches != null && !matches.isEmpty()) {
                        String recognized = matches.get(0).trim();
                        if (!recognized.isEmpty()) {
                            if (transcriptBuilder.length() > 0) {
                                transcriptBuilder.append("\n");
                            }
                            transcriptBuilder.append(recognized);
                            binding.tvLiveCaption.setText(transcriptBuilder.toString());
                            appendConversationLog("Heard (STT): " + recognized);
                            HapticManager.performConfirmation(CommunicationActivity.this);
                        }
                    }
                    binding.tvSttStatus.setText(R.string.comm_stt_idle);
                }

                @Override
                public void onPartialResults(Bundle partialResults) {
                    ArrayList<String> partial =
                            partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (partial != null && !partial.isEmpty()) {
                        String live = partial.get(0);
                        String display = transcriptBuilder.length() > 0
                                ? transcriptBuilder + "\n" + live
                                : live;
                        binding.tvLiveCaption.setText(display);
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

        setListeningUi(true);
        speechRecognizer.startListening(intent);
    }

    private void stopListening() {
        setListeningUi(false);
        if (speechRecognizer != null) {
            speechRecognizer.stopListening();
        }
        binding.tvSttStatus.setText(R.string.comm_stt_idle);
    }

    private void setListeningUi(boolean listening) {
        isListening = listening;
        binding.btnToggleListening.setText(
                listening ? R.string.comm_stt_stop : R.string.comm_stt_start);
    }

    private void appendConversationLog(String line) {
        if (conversationLogBuilder.length() > 0) {
            conversationLogBuilder.append("\n");
        }
        conversationLogBuilder.append(line);
        binding.tvConversationLog.setText(conversationLogBuilder.toString());
    }

    private static String textOf(android.widget.EditText editText) {
        return editText.getText() == null ? "" : editText.getText().toString().trim();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (isListening) {
            stopListening();
        }
    }

    @Override
    protected void onDestroy() {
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
