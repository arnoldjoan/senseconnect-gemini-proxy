package com.senseconnect.app.ui.onboarding;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.color.MaterialColors;
import com.senseconnect.app.MainActivity;
import com.senseconnect.app.R;
import com.senseconnect.app.core.accessibility.AccessibilityProfileManager;
import com.senseconnect.app.core.accessibility.DisabilityType;
import com.senseconnect.app.core.accessibility.HapticManager;
import com.senseconnect.app.core.accessibility.InteractionMode;
import com.senseconnect.app.core.accessibility.PreferredLanguage;
import com.senseconnect.app.core.accessibility.ThemeHelper;
import com.senseconnect.app.core.accessibility.TtsManager;
import com.senseconnect.app.core.accessibility.WindowInsetsHelper;
import com.senseconnect.app.data.local.entity.AccessibilityProfileEntity;
import com.senseconnect.app.data.repository.AuthRepository;
import com.senseconnect.app.data.repository.ProfileRepository;
import com.senseconnect.app.databinding.ActivityDisabilityOnboardingBinding;
import com.senseconnect.app.ui.auth.LoginActivity;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Multi-step accessible disability onboarding wizard:
 * Step 1: Consent & multi-select accessibility needs
 * Step 2: Customizable language, interaction mode, text size, contrast, voice, haptics & layout
 * Step 3: Review summary & save to Room + SecurePreferences
 *
 * Also supports edit mode when launched from AccessibilitySettingsActivity.
 */
public class DisabilityOnboardingActivity extends AppCompatActivity {

    public static final String EXTRA_EDIT_MODE = "extra_edit_mode";
    private static final int TOTAL_STEPS = 3;

    private static final String STATE_STEP = "state_step";
    private static final String STATE_TAGS = "state_tags";
    private static final String STATE_CONSENT = "state_consent";
    private static final String STATE_LANG = "state_lang";
    private static final String STATE_MODE = "state_mode";
    private static final String STATE_FONT_SCALE = "state_font_scale";
    private static final String STATE_HIGH_CONTRAST = "state_high_contrast";
    private static final String STATE_VOICE = "state_voice";
    private static final String STATE_AUTO_READ = "state_auto_read";
    private static final String STATE_HAPTICS = "state_haptics";
    private static final String STATE_SIMPLIFIED = "state_simplified";
    private static final String STATE_SCREEN_READER = "state_screen_reader";

    private ActivityDisabilityOnboardingBinding binding;
    private AuthRepository authRepository;
    private ProfileRepository profileRepository;
    private TtsManager ttsManager;
    private String activeUid;
    private boolean isEditMode;

    private int currentStep = 0; // 0, 1, 2
    private final Set<DisabilityType> selectedTypes = EnumSet.noneOf(DisabilityType.class);
    private final Map<DisabilityType, View> optionCards = new EnumMap<>(DisabilityType.class);
    private AccessibilityProfileEntity workingProfile;
    private boolean hasAppliedSuggestionsForCurrentSelection = false;
    private boolean isSaving = false;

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
            redirectToLogin();
            return;
        }

        binding = ActivityDisabilityOnboardingBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowInsetsHelper.applySystemBarPadding(binding.rootContainer);

        profileRepository = new ProfileRepository(this);
        activeUid = authRepository.getActiveUid();
        isEditMode = getIntent().getBooleanExtra(EXTRA_EDIT_MODE, false);
        workingProfile = AccessibilityProfileEntity.createDefault(activeUid != null ? activeUid : "");

        ttsManager = new TtsManager(this, null);

        buildDisabilityOptionCards();
        buildLanguageChips();
        buildInteractionRadioOptions();
        setupListeners();

        if (savedInstanceState != null) {
            restoreDraftState(savedInstanceState);
            syncAllControlsFromProfile();
            showStep(currentStep);
        } else {
            loadExistingProfile();
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBackNavigation();
            }
        });
    }

    private void loadExistingProfile() {
        if (activeUid == null) {
            return;
        }
        profileRepository.loadAccessibilityProfile(activeUid, profile -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            workingProfile = profile.copy();
            selectedTypes.clear();
            selectedTypes.addAll(AccessibilityProfileManager.parseDisabilityTags(profile.disabilityTagsCsv));
            hasAppliedSuggestionsForCurrentSelection = profile.onboardingCompleted;
            syncAllControlsFromProfile();
            showStep(0);
        });
    }

    private void buildDisabilityOptionCards() {
        LayoutInflater inflater = LayoutInflater.from(this);
        binding.containerDisabilityOptions.removeAllViews();
        optionCards.clear();

        for (DisabilityType type : DisabilityType.values()) {
            View itemView = inflater.inflate(
                    R.layout.item_disability_option, binding.containerDisabilityOptions, false);
            ImageView ivIcon = itemView.findViewById(R.id.ivIcon);
            TextView tvTitle = itemView.findViewById(R.id.tvTitle);
            TextView tvDesc = itemView.findViewById(R.id.tvDescription);

            ivIcon.setImageResource(type.getIconRes());
            tvTitle.setText(type.getTitleRes());
            tvDesc.setText(type.getDescriptionRes());

            itemView.setOnClickListener(v -> toggleDisabilitySelection(type));
            optionCards.put(type, itemView);
            binding.containerDisabilityOptions.addView(itemView);
        }
        refreshOptionCardsUi();
    }

    private void toggleDisabilitySelection(DisabilityType clicked) {
        if (clicked == DisabilityType.PREFER_NOT_TO_SPECIFY) {
            if (selectedTypes.contains(clicked)) {
                selectedTypes.remove(clicked);
            } else {
                selectedTypes.clear();
                selectedTypes.add(clicked);
            }
        } else {
            selectedTypes.remove(DisabilityType.PREFER_NOT_TO_SPECIFY);
            if (selectedTypes.contains(clicked)) {
                selectedTypes.remove(clicked);
            } else {
                selectedTypes.add(clicked);
            }
        }
        hasAppliedSuggestionsForCurrentSelection = false;
        hideError();
        HapticManager.performConfirmation(this);
        refreshOptionCardsUi();
    }

    private void refreshOptionCardsUi() {
        int primaryColor = MaterialColors.getColor(
                binding.getRoot(), androidx.appcompat.R.attr.colorPrimary);
        int outlineColor = MaterialColors.getColor(
                binding.getRoot(), com.google.android.material.R.attr.colorOutlineVariant);
        int surfaceColor = MaterialColors.getColor(
                binding.getRoot(), com.google.android.material.R.attr.colorSurface);
        int selectedBg = MaterialColors.getColor(
                binding.getRoot(), com.google.android.material.R.attr.colorPrimaryContainer);
        int onSurface = MaterialColors.getColor(
                binding.getRoot(), com.google.android.material.R.attr.colorOnSurface);
        int onSelected = MaterialColors.getColor(
                binding.getRoot(), com.google.android.material.R.attr.colorOnPrimaryContainer);

        String stateSelected = getString(R.string.onboarding_selected_state);
        String stateUnselected = getString(R.string.onboarding_not_selected_state);

        for (DisabilityType type : DisabilityType.values()) {
            View itemView = optionCards.get(type);
            if (!(itemView instanceof MaterialCardView)) {
                continue;
            }
            MaterialCardView card = (MaterialCardView) itemView;
            boolean selected = selectedTypes.contains(type);

            card.setStrokeColor(selected ? primaryColor : outlineColor);
            card.setStrokeWidth(dpToPx(selected ? 2.5f : 1.5f));
            card.setCardBackgroundColor(ColorStateList.valueOf(selected ? selectedBg : surfaceColor));

            TextView tvTitle = card.findViewById(R.id.tvTitle);
            ImageView ivCheck = card.findViewById(R.id.ivCheck);
            ImageView ivIcon = card.findViewById(R.id.ivIcon);

            tvTitle.setTextColor(selected ? onSelected : onSurface);
            ivCheck.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
            ivIcon.setImageTintList(ColorStateList.valueOf(selected ? onSelected : primaryColor));

            String label = getString(type.getTitleRes()) + ". " + getString(type.getDescriptionRes());
            card.setContentDescription(label);
            ViewCompat.setStateDescription(card, selected ? stateSelected : stateUnselected);
        }
    }

    private void buildLanguageChips() {
        binding.chipGroupLanguage.removeAllViews();
        for (PreferredLanguage lang : PreferredLanguage.values()) {
            Chip chip = new Chip(this);
            chip.setId(View.generateViewId());
            chip.setTag(lang.getCode());
            chip.setText(lang.getLabelRes());
            chip.setCheckable(true);
            chip.setMinHeight(getResources().getDimensionPixelSize(R.dimen.sc_touch_target_min));
            binding.chipGroupLanguage.addView(chip);
        }
    }

    private void buildInteractionRadioOptions() {
        binding.rgInteractionMode.removeAllViews();
        for (InteractionMode mode : InteractionMode.values()) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setTag(mode.getKey());
            rb.setText(getString(mode.getLabelRes()) + "\n" + getString(mode.getDescriptionRes()));
            rb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            rb.setMinHeight(getResources().getDimensionPixelSize(R.dimen.sc_touch_target_min));
            rb.setPadding(dpToPx(8), dpToPx(10), dpToPx(8), dpToPx(10));
            binding.rgInteractionMode.addView(rb);
        }
    }

    private void setupListeners() {
        binding.btnTopBack.setOnClickListener(v -> handleBackNavigation());
        binding.btnReadStep.setOnClickListener(v -> speakCurrentStep());
        binding.btnPrimaryAction.setOnClickListener(v -> handlePrimaryAction());

        binding.cbConsent.setOnCheckedChangeListener((buttonView, isChecked) -> {
            workingProfile.consentAccepted = isChecked;
            if (isChecked) {
                hideError();
            }
        });

        binding.chipGroupLanguage.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (!checkedIds.isEmpty()) {
                View checked = group.findViewById(checkedIds.get(0));
                if (checked != null && checked.getTag() instanceof String) {
                    workingProfile.preferredLanguage = (String) checked.getTag();
                    if (ttsManager != null) {
                        ttsManager.setPreferredLanguage(
                                PreferredLanguage.fromCode(workingProfile.preferredLanguage));
                    }
                }
            }
        });

        binding.rgInteractionMode.setOnCheckedChangeListener((group, checkedId) -> {
            View checked = group.findViewById(checkedId);
            if (checked != null && checked.getTag() instanceof String) {
                workingProfile.interactionMode = (String) checked.getTag();
            }
        });

        binding.chipGroupTextSize.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) {
                return;
            }
            int id = checkedIds.get(0);
            float scale = 1.0f;
            if (id == R.id.chipSizeLarge) {
                scale = 1.15f;
            } else if (id == R.id.chipSizeXLarge) {
                scale = 1.3f;
            } else if (id == R.id.chipSizeMax) {
                scale = 1.5f;
            }
            workingProfile.fontScaleMultiplier = scale;
            binding.tvTextSizePreview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f * scale);
        });

        binding.switchHighContrast.setOnCheckedChangeListener((v, isChecked) ->
                workingProfile.highContrastEnabled = isChecked);
        binding.switchVoiceAssist.setOnCheckedChangeListener((v, isChecked) ->
                workingProfile.voiceAssistanceEnabled = isChecked);
        binding.switchAutoReadOcr.setOnCheckedChangeListener((v, isChecked) ->
                workingProfile.autoReadOcr = isChecked);
        binding.switchHaptics.setOnCheckedChangeListener((v, isChecked) ->
                workingProfile.hapticFeedbackEnabled = isChecked);
        binding.switchSimplifiedUi.setOnCheckedChangeListener((v, isChecked) ->
                workingProfile.simplifiedUiEnabled = isChecked);
        binding.switchScreenReader.setOnCheckedChangeListener((v, isChecked) ->
                workingProfile.screenReaderCompatible = isChecked);

        binding.btnTestVibration.setOnClickListener(v -> {
            if (!binding.switchHaptics.isChecked()) {
                Toast.makeText(this, R.string.haptic_test_disabled, Toast.LENGTH_SHORT).show();
            } else if (!HapticManager.isHardwareAvailable(this)) {
                Toast.makeText(this, R.string.haptic_hardware_unavailable, Toast.LENGTH_SHORT).show();
            } else {
                // Temporarily trigger directly even before saving profile
                new com.senseconnect.app.data.local.SecurePreferences(this)
                        .setHapticFeedbackEnabled(true);
                HapticManager.performAlertPattern(this);
                Toast.makeText(this, R.string.haptic_test_done, Toast.LENGTH_SHORT).show();
            }
        });

        binding.btnEditNeeds.setOnClickListener(v -> showStep(0));
        binding.btnEditPrefs.setOnClickListener(v -> showStep(1));
    }

    private void syncAllControlsFromProfile() {
        binding.cbConsent.setChecked(workingProfile.consentAccepted);
        refreshOptionCardsUi();

        // Language chip
        for (int i = 0; i < binding.chipGroupLanguage.getChildCount(); i++) {
            View child = binding.chipGroupLanguage.getChildAt(i);
            if (child instanceof Chip && workingProfile.preferredLanguage.equals(child.getTag())) {
                ((Chip) child).setChecked(true);
                break;
            }
        }

        // Interaction mode radio
        for (int i = 0; i < binding.rgInteractionMode.getChildCount(); i++) {
            View child = binding.rgInteractionMode.getChildAt(i);
            if (child instanceof RadioButton && workingProfile.interactionMode.equals(child.getTag())) {
                ((RadioButton) child).setChecked(true);
                break;
            }
        }

        // Text size chip
        float scale = workingProfile.fontScaleMultiplier;
        int sizeChipId = R.id.chipSizeNormal;
        if (scale >= 1.45f) {
            sizeChipId = R.id.chipSizeMax;
        } else if (scale >= 1.25f) {
            sizeChipId = R.id.chipSizeXLarge;
        } else if (scale >= 1.1f) {
            sizeChipId = R.id.chipSizeLarge;
        }
        binding.chipGroupTextSize.check(sizeChipId);
        binding.tvTextSizePreview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f * scale);

        // Switches
        binding.switchHighContrast.setChecked(workingProfile.highContrastEnabled);
        binding.switchVoiceAssist.setChecked(workingProfile.voiceAssistanceEnabled);
        binding.switchAutoReadOcr.setChecked(workingProfile.autoReadOcr);
        binding.switchHaptics.setChecked(workingProfile.hapticFeedbackEnabled);
        binding.switchSimplifiedUi.setChecked(workingProfile.simplifiedUiEnabled);
        binding.switchScreenReader.setChecked(workingProfile.screenReaderCompatible);
    }

    private void handlePrimaryAction() {
        hideError();
        if (currentStep == 0) {
            if (!binding.cbConsent.isChecked()) {
                showError(R.string.onboarding_error_consent);
                binding.cbConsent.requestFocus();
                return;
            }
            if (selectedTypes.isEmpty()) {
                showError(R.string.onboarding_error_selection);
                return;
            }
            if (!hasAppliedSuggestionsForCurrentSelection) {
                workingProfile = AccessibilityProfileManager.applySuggestedDefaults(
                        workingProfile, selectedTypes);
                workingProfile.consentAccepted = true;
                hasAppliedSuggestionsForCurrentSelection = true;
                syncAllControlsFromProfile();
            }
            showStep(1);
        } else if (currentStep == 1) {
            populateReviewSummary();
            showStep(2);
        } else {
            saveAndFinish();
        }
    }

    private void handleBackNavigation() {
        if (currentStep > 0) {
            showStep(currentStep - 1);
        } else if (isEditMode) {
            finish();
        } else {
            // Leave onboarding gracefully back to sign-in prompt if user backs out on first run
            finish();
        }
    }

    private void showStep(int step) {
        currentStep = Math.max(0, Math.min(TOTAL_STEPS - 1, step));
        binding.stepFlipper.setDisplayedChild(currentStep);
        binding.stepProgress.setProgressCompat(currentStep + 1, true);
        binding.tvStepIndicator.setText(getString(R.string.onboarding_step_indicator, currentStep + 1, TOTAL_STEPS));

        if (currentStep == 2) {
            populateReviewSummary();
            binding.btnPrimaryAction.setText(R.string.action_complete_setup);
        } else {
            binding.btnPrimaryAction.setText(R.string.action_next);
        }

        binding.btnTopBack.setVisibility((currentStep == 0 && !isEditMode) ? View.INVISIBLE : View.VISIBLE);
        hideError();
    }

    private void populateReviewSummary() {
        // Needs list
        if (selectedTypes.isEmpty()) {
            binding.tvReviewNeeds.setText(R.string.review_none_selected);
        } else {
            StringBuilder needsBuilder = new StringBuilder();
            for (DisabilityType type : selectedTypes) {
                if (needsBuilder.length() > 0) {
                    needsBuilder.append('\n');
                }
                needsBuilder.append("• ").append(getString(type.getTitleRes()));
            }
            binding.tvReviewNeeds.setText(needsBuilder.toString());
        }

        // Preferences list
        PreferredLanguage lang = PreferredLanguage.fromCode(workingProfile.preferredLanguage);
        InteractionMode mode = InteractionMode.fromKey(workingProfile.interactionMode);
        String on = getString(R.string.review_on);
        String off = getString(R.string.review_off);

        StringBuilder prefsBuilder = new StringBuilder();
        appendLine(prefsBuilder, getString(R.string.pref_language_label), getString(lang.getLabelRes()));
        appendLine(prefsBuilder, getString(R.string.pref_interaction_mode_label), getString(mode.getLabelRes()));
        appendLine(prefsBuilder, getString(R.string.pref_text_size_label),
                Math.round(workingProfile.fontScaleMultiplier * 100) + "%");
        appendLine(prefsBuilder, getString(R.string.pref_high_contrast),
                workingProfile.highContrastEnabled ? on : off);
        appendLine(prefsBuilder, getString(R.string.pref_voice_assistance),
                workingProfile.voiceAssistanceEnabled ? on : off);
        appendLine(prefsBuilder, getString(R.string.pref_auto_read_ocr),
                workingProfile.autoReadOcr ? on : off);
        appendLine(prefsBuilder, getString(R.string.pref_haptic_feedback),
                workingProfile.hapticFeedbackEnabled ? on : off);
        appendLine(prefsBuilder, getString(R.string.pref_simplified_ui),
                workingProfile.simplifiedUiEnabled ? on : off);
        appendLine(prefsBuilder, getString(R.string.pref_screen_reader),
                workingProfile.screenReaderCompatible ? on : off);

        binding.tvReviewPrefs.setText(prefsBuilder.toString().trim());
    }

    private void appendLine(StringBuilder sb, String label, String value) {
        if (sb.length() > 0) {
            sb.append('\n');
        }
        sb.append(getString(R.string.review_summary_line, label, value));
    }

    private void saveAndFinish() {
        if (isSaving || activeUid == null) {
            return;
        }
        isSaving = true;
        binding.btnPrimaryAction.setEnabled(false);
        binding.btnPrimaryAction.setText(R.string.action_saving);

        workingProfile.uid = activeUid;
        workingProfile.disabilityTagsCsv = AccessibilityProfileManager.toCsv(selectedTypes);
        workingProfile.consentAccepted = binding.cbConsent.isChecked();
        if (workingProfile.consentAccepted && workingProfile.consentTimestamp == 0L) {
            workingProfile.consentTimestamp = System.currentTimeMillis();
        }
        workingProfile.onboardingCompleted = true;

        profileRepository.saveFullProfile(workingProfile, () -> {
            ThemeHelper.applyUserLocale(this);
            Toast.makeText(this, R.string.onboarding_saved_toast, Toast.LENGTH_SHORT).show();
            Intent intent = new Intent(this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        });
    }

    private void speakCurrentStep() {
        if (ttsManager == null) {
            return;
        }
        ttsManager.setPreferredLanguage(PreferredLanguage.fromCode(workingProfile.preferredLanguage));
        ttsManager.setSpeechRate(workingProfile.speechRate);

        String message;
        if (currentStep == 0) {
            message = getString(R.string.onboarding_title_step1)
                    + " " + getString(R.string.onboarding_subtitle_step1);
        } else if (currentStep == 1) {
            message = getString(R.string.onboarding_title_step2)
                    + " " + getString(R.string.onboarding_subtitle_step2);
        } else {
            message = getString(R.string.onboarding_title_step3)
                    + " " + binding.tvReviewNeeds.getText()
                    + ". " + binding.tvReviewPrefs.getText();
        }

        if (ttsManager.getStatus() == TtsManager.Status.READY) {
            ttsManager.speak(message, "ONBOARDING_STEP");
        } else {
            Toast.makeText(this, R.string.vision_tts_initializing, Toast.LENGTH_SHORT).show();
        }
    }

    private void showError(int messageRes) {
        binding.tvErrorBanner.setText(messageRes);
        binding.tvErrorBanner.setVisibility(View.VISIBLE);
    }

    private void hideError() {
        binding.tvErrorBanner.setVisibility(View.GONE);
    }

    private void redirectToLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private int dpToPx(float dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, getResources().getDisplayMetrics()));
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_STEP, currentStep);
        outState.putString(STATE_TAGS, AccessibilityProfileManager.toCsv(selectedTypes));
        outState.putBoolean(STATE_CONSENT, workingProfile.consentAccepted);
        outState.putString(STATE_LANG, workingProfile.preferredLanguage);
        outState.putString(STATE_MODE, workingProfile.interactionMode);
        outState.putFloat(STATE_FONT_SCALE, workingProfile.fontScaleMultiplier);
        outState.putBoolean(STATE_HIGH_CONTRAST, workingProfile.highContrastEnabled);
        outState.putBoolean(STATE_VOICE, workingProfile.voiceAssistanceEnabled);
        outState.putBoolean(STATE_AUTO_READ, workingProfile.autoReadOcr);
        outState.putBoolean(STATE_HAPTICS, workingProfile.hapticFeedbackEnabled);
        outState.putBoolean(STATE_SIMPLIFIED, workingProfile.simplifiedUiEnabled);
        outState.putBoolean(STATE_SCREEN_READER, workingProfile.screenReaderCompatible);
    }

    private void restoreDraftState(@NonNull Bundle state) {
        currentStep = state.getInt(STATE_STEP, 0);
        selectedTypes.clear();
        selectedTypes.addAll(AccessibilityProfileManager.parseDisabilityTags(state.getString(STATE_TAGS, "")));
        workingProfile.consentAccepted = state.getBoolean(STATE_CONSENT, false);
        workingProfile.preferredLanguage = state.getString(STATE_LANG, "system");
        workingProfile.interactionMode = state.getString(STATE_MODE, "standard");
        workingProfile.fontScaleMultiplier = state.getFloat(STATE_FONT_SCALE, 1.0f);
        workingProfile.highContrastEnabled = state.getBoolean(STATE_HIGH_CONTRAST, false);
        workingProfile.voiceAssistanceEnabled = state.getBoolean(STATE_VOICE, false);
        workingProfile.autoReadOcr = state.getBoolean(STATE_AUTO_READ, true);
        workingProfile.hapticFeedbackEnabled = state.getBoolean(STATE_HAPTICS, true);
        workingProfile.simplifiedUiEnabled = state.getBoolean(STATE_SIMPLIFIED, false);
        workingProfile.screenReaderCompatible = state.getBoolean(STATE_SCREEN_READER, true);
        hasAppliedSuggestionsForCurrentSelection = true;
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
