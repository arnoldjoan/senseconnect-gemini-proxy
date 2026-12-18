package com.senseconnect.app;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.senseconnect.app.core.accessibility.AccessibilityProfileManager;
import com.senseconnect.app.core.accessibility.DashboardConfig;
import com.senseconnect.app.core.accessibility.DashboardItem;
import com.senseconnect.app.core.accessibility.HapticManager;
import com.senseconnect.app.core.accessibility.PreferredLanguage;
import com.senseconnect.app.core.accessibility.ThemeHelper;
import com.senseconnect.app.core.accessibility.TtsManager;
import com.senseconnect.app.core.accessibility.WindowInsetsHelper;
import com.senseconnect.app.data.local.SecurePreferences;
import com.senseconnect.app.data.local.entity.AccessibilityProfileEntity;
import com.senseconnect.app.data.repository.AuthRepository;
import com.senseconnect.app.data.repository.ProfileRepository;
import com.senseconnect.app.data.repository.ScanHistoryRepository;
import com.senseconnect.app.databinding.ActivityMainBinding;
import com.senseconnect.app.ui.account.AccountActivity;
import com.senseconnect.app.ui.assistant.VoiceAssistantActivity;
import com.senseconnect.app.ui.auth.LoginActivity;
import com.senseconnect.app.ui.communication.CommunicationActivity;
import com.senseconnect.app.ui.dashboard.PersonalizedDashboardAdapter;
import com.senseconnect.app.ui.obstacle.ObstacleNavigationActivity;
import com.senseconnect.app.ui.onboarding.DisabilityOnboardingActivity;
import com.senseconnect.app.ui.settings.AccessibilitySettingsActivity;
import com.senseconnect.app.ui.sos.SosActivity;

public class MainActivity extends AppCompatActivity {

    private ActivityMainBinding binding;
    private AuthRepository authRepository;
    private ProfileRepository profileRepository;
    private ScanHistoryRepository scanHistoryRepository;
    private PersonalizedDashboardAdapter dashboardAdapter;
    private TtsManager ttsManager;

    private String activeUid;
    private DashboardConfig currentConfig;
    private boolean appliedHighContrast;
    private float appliedFontScale;
    private int savedScanCount = 0;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ThemeHelper.wrapContextWithFontScale(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SecurePreferences prefs = new SecurePreferences(this);
        appliedHighContrast = prefs.isHighContrastEnabled();
        appliedFontScale = prefs.getFontScaleMultiplier();

        authRepository = new AuthRepository(this);
        boolean authenticated = authRepository.hasActiveSession();
        if (authenticated) {
            ThemeHelper.applyUserLocale(this);
        } else {
            prefs.resetUiPreferencesToUnauthenticatedDefaults();
            ThemeHelper.applyUnauthenticatedEnglishLocale();
        }
        ThemeHelper.applyUserTheme(this);
        WindowInsetsHelper.enableEdgeToEdge(this);
        super.onCreate(savedInstanceState);

        if (!authenticated) {
            redirectToLogin();
            return;
        }

        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowInsetsHelper.applySystemBarPadding(binding.rootScroll);

        profileRepository = new ProfileRepository(this);
        scanHistoryRepository = new ScanHistoryRepository(this);
        activeUid = authRepository.getActiveUid();
        ttsManager = new TtsManager(this, null);

        setupRecycler();
        setupHeaderAndActions();
        observeData();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (binding == null) {
            return;
        }
        if (!authRepository.hasActiveSession()) {
            redirectToLogin();
            return;
        }
        SecurePreferences prefs = new SecurePreferences(this);
        if (prefs.isHighContrastEnabled() != appliedHighContrast
                || Math.abs(prefs.getFontScaleMultiplier() - appliedFontScale) > 0.01f) {
            recreate();
            return;
        }
        updateGreeting();
    }

    private void setupRecycler() {
        dashboardAdapter = new PersonalizedDashboardAdapter(this::handleDashboardAction);
        binding.rvDashboardModules.setLayoutManager(new LinearLayoutManager(this));
        binding.rvDashboardModules.setAdapter(dashboardAdapter);
    }

    private void setupHeaderAndActions() {
        updateGreeting();

        binding.btnAccount.setOnClickListener(v ->
                startActivity(new Intent(this, AccountActivity.class)));

        binding.btnA11ySettingsTop.setOnClickListener(v ->
                startActivity(new Intent(this, AccessibilitySettingsActivity.class)));

        binding.btnSpokenGuideTop.setOnClickListener(v -> speakNavigationGuide());

        binding.btnPendantInfo.setOnClickListener(v ->
                new MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.pendant_dialog_title)
                        .setMessage(R.string.pendant_dialog_message)
                        .setPositiveButton(R.string.action_close, null)
                        .show());
    }

    private void updateGreeting() {
        String name = authRepository.getCachedDisplayName();
        if (name != null && !name.isEmpty()) {
            binding.tvGreeting.setText(getString(R.string.dashboard_greeting, name));
        } else {
            binding.tvGreeting.setText(R.string.dashboard_greeting_default);
        }
    }

    private void observeData() {
        if (activeUid == null) {
            return;
        }

        profileRepository.observeAccessibilityProfile(activeUid).observe(this, profile -> {
            if (profile == null) {
                profileRepository.ensureDefaultAccessibilityProfile(activeUid);
                return;
            }
            if (!profile.onboardingCompleted) {
                Intent onboardingIntent = new Intent(this, DisabilityOnboardingActivity.class);
                onboardingIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(onboardingIntent);
                finish();
                return;
            }
            applyPersonalizedDashboard(profile);
        });

        scanHistoryRepository.observeScanCount(activeUid).observe(this, count -> {
            savedScanCount = count != null ? count : 0;
            updateFooter();
        });
    }

    private void applyPersonalizedDashboard(AccessibilityProfileEntity profile) {
        currentConfig = AccessibilityProfileManager.buildDashboardConfig(profile);

        if (ttsManager != null) {
            ttsManager.setPreferredLanguage(currentConfig.preferredLanguage);
            ttsManager.setSpeechRate(profile.speechRate);
        }

        binding.tvGuidanceTitle.setText(currentConfig.guidanceTitleRes);
        binding.tvGuidanceBody.setText(currentConfig.guidanceBodyRes);

        binding.cardVisualAlertBanner.setVisibility(
                currentConfig.showVisualAlertBanner ? View.VISIBLE : View.GONE);
        binding.cardBrailleBanner.setVisibility(
                currentConfig.showBrailleSupportBanner ? View.VISIBLE : View.GONE);
        binding.btnSpokenGuideTop.setVisibility(
                currentConfig.showVoiceGuidanceAction ? View.VISIBLE : View.GONE);
        binding.cardPendantStatus.setVisibility(
                currentConfig.simplifiedMode ? View.GONE : View.VISIBLE);

        dashboardAdapter.submitItems(currentConfig.items, currentConfig.largeTouchTargets);
        updateFooter();
    }

    private void updateFooter() {
        if (currentConfig != null && currentConfig.simplifiedMode) {
            binding.tvFooterMeta.setText(R.string.app_tagline);
        } else {
            binding.tvFooterMeta.setText(
                    getString(R.string.pref_saved_scans_count, savedScanCount)
                            + "  •  " + getString(R.string.app_tagline)
            );
        }
    }

    private void handleDashboardAction(DashboardItem item) {
        HapticManager.performConfirmation(this);
        switch (item.actionType) {
            case OPEN_VOICE_ASSISTANT:
                startActivity(new Intent(this, VoiceAssistantActivity.class));
                break;
            case OPEN_VISION:
                startActivity(new Intent(this, VisionActivity.class));
                break;
            case OPEN_OBSTACLE:
                startActivity(new Intent(this, ObstacleNavigationActivity.class));
                break;
            case OPEN_COMMUNICATION_STT: {
                Intent commIntent = new Intent(this, CommunicationActivity.class);
                commIntent.putExtra(CommunicationActivity.EXTRA_INITIAL_TAB, CommunicationActivity.TAB_STT);
                startActivity(commIntent);
                break;
            }
            case OPEN_COMMUNICATION_TTS: {
                Intent commIntent = new Intent(this, CommunicationActivity.class);
                commIntent.putExtra(CommunicationActivity.EXTRA_INITIAL_TAB, CommunicationActivity.TAB_TTS);
                startActivity(commIntent);
                break;
            }
            case OPEN_SOS:
                startActivity(new Intent(this, SosActivity.class));
                break;
            case OPEN_QUICK_SPEAK:
                showQuickSpeakDialog();
                break;
            case TEST_HAPTIC:
                triggerHapticCheck();
                break;
            case SPEAK_GUIDANCE:
                speakNavigationGuide();
                break;
            case OPEN_SYSTEM_ACCESSIBILITY:
                openSystemAccessibilitySettings();
                break;
            case OPEN_ACCESSIBILITY_SETTINGS:
                startActivity(new Intent(this, AccessibilitySettingsActivity.class));
                break;
            case OPEN_ACCOUNT:
                startActivity(new Intent(this, AccountActivity.class));
                break;
            case NONE:
            default:
                break;
        }
    }

    private void showQuickSpeakDialog() {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_quick_speak, null);
        TextInputEditText etMessage = view.findViewById(R.id.etQuickMessage);
        Chip chipHelp = view.findViewById(R.id.chipPhraseHelp);
        Chip chipRepeat = view.findViewById(R.id.chipPhraseRepeat);
        Chip chipWrite = view.findViewById(R.id.chipPhraseWrite);

        chipHelp.setOnClickListener(v -> etMessage.setText(R.string.quick_phrase_help));
        chipRepeat.setOnClickListener(v -> etMessage.setText(R.string.quick_phrase_repeat));
        chipWrite.setOnClickListener(v -> etMessage.setText(R.string.quick_phrase_write));

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.quick_speak_dialog_title)
                .setView(view)
                .setNegativeButton(R.string.action_close, null)
                .setPositiveButton(R.string.quick_speak_action, (dialog, which) -> {
                    String msg = etMessage.getText() == null ? "" : etMessage.getText().toString().trim();
                    if (msg.isEmpty()) {
                        showVisualFeedback(getString(R.string.quick_speak_empty));
                        return;
                    }
                    speakMessage(msg, "QUICK_SPEAK");
                })
                .show();
    }

    private void triggerHapticCheck() {
        if (currentConfig != null && !currentConfig.hapticsEnabled) {
            showVisualFeedback(getString(R.string.haptic_test_disabled));
        } else if (!HapticManager.isHardwareAvailable(this)) {
            showVisualFeedback(getString(R.string.haptic_hardware_unavailable));
        } else {
            HapticManager.performAlertPattern(this);
            showVisualFeedback(getString(R.string.haptic_test_done));
        }
    }

    private void speakNavigationGuide() {
        if (currentConfig == null) {
            return;
        }
        String name = authRepository.getCachedDisplayName();
        String greetingName = (name != null && !name.isEmpty()) ? name : "";
        String topTool = currentConfig.items.isEmpty()
                ? getString(R.string.module_vision_title)
                : getString(currentConfig.items.get(0).titleRes);
        String summary = getString(
                R.string.spoken_guidance_template,
                greetingName,
                getString(currentConfig.guidanceTitleRes),
                topTool
        );
        speakMessage(summary, "NAV_GUIDE");
    }

    private void speakMessage(String message, String utteranceId) {
        if (ttsManager == null) {
            return;
        }
        if (currentConfig != null) {
            ttsManager.setPreferredLanguage(currentConfig.preferredLanguage);
        }
        TtsManager.Status status = ttsManager.getStatus();
        if (status == TtsManager.Status.READY) {
            ttsManager.speak(message, utteranceId);
            showVisualFeedback(message);
        } else if (status == TtsManager.Status.INITIALIZING) {
            Toast.makeText(this, R.string.vision_tts_initializing, Toast.LENGTH_SHORT).show();
        } else if (status == TtsManager.Status.LANGUAGE_MISSING) {
            Toast.makeText(this, R.string.vision_tts_language_missing, Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(this, R.string.vision_tts_unavailable, Toast.LENGTH_LONG).show();
        }
    }

    private void openSystemAccessibilitySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (ActivityNotFoundException e) {
            showVisualFeedback(getString(R.string.a11y_system_settings_unavailable));
        }
    }

    private void showVisualFeedback(String message) {
        binding.tvStatusFeedback.setText(message);
        binding.tvStatusFeedback.setVisibility(View.VISIBLE);
    }

    private void redirectToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onDestroy() {
        if (ttsManager != null) {
            ttsManager.shutdown();
            ttsManager = null;
        }
        super.onDestroy();
    }

}
