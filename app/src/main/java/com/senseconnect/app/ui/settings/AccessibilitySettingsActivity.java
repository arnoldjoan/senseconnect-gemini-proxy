package com.senseconnect.app.ui.settings;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.View;
import android.widget.RadioButton;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.senseconnect.app.R;
import com.senseconnect.app.core.accessibility.AccessibilityProfileManager;
import com.senseconnect.app.core.accessibility.DisabilityType;
import com.senseconnect.app.core.accessibility.HapticManager;
import com.senseconnect.app.core.accessibility.InteractionMode;
import com.senseconnect.app.core.accessibility.PreferredLanguage;
import com.senseconnect.app.core.accessibility.ThemeHelper;
import com.senseconnect.app.core.accessibility.WindowInsetsHelper;
import com.senseconnect.app.core.security.AccessControlManager;
import com.senseconnect.app.data.local.entity.AccessibilityProfileEntity;
import com.senseconnect.app.data.repository.AuthRepository;
import com.senseconnect.app.data.repository.ProfileRepository;
import com.senseconnect.app.data.repository.ScanHistoryRepository;
import com.senseconnect.app.databinding.ActivityAccessibilitySettingsBinding;
import com.senseconnect.app.ui.auth.LoginActivity;
import com.senseconnect.app.ui.onboarding.DisabilityOnboardingActivity;

import java.util.Set;

/**
 * Full personalization settings screen allowing users to review/edit their
 * disability profile and customize every accessibility preference at any time.
 */
public class AccessibilitySettingsActivity extends AppCompatActivity {

    private ActivityAccessibilitySettingsBinding binding;
    private AuthRepository authRepository;
    private ProfileRepository profileRepository;
    private ScanHistoryRepository scanHistoryRepository;
    private String activeUid;
    private AccessibilityProfileEntity currentProfile;
    private boolean bindingControls = false;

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

        binding = ActivityAccessibilitySettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowInsetsHelper.applySystemBarPadding(binding.rootScroll);

        profileRepository = new ProfileRepository(this);
        scanHistoryRepository = new ScanHistoryRepository(this);
        activeUid = authRepository.getActiveUid();

        buildLanguageChips();
        buildInteractionRadioOptions();
        setupListeners();
        observeData();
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
        binding.btnBack.setOnClickListener(v -> finish());

        binding.btnReviewOnboarding.setOnClickListener(v -> {
            Intent intent = new Intent(this, DisabilityOnboardingActivity.class);
            intent.putExtra(DisabilityOnboardingActivity.EXTRA_EDIT_MODE, true);
            startActivity(intent);
        });

        binding.chipGroupTextSize.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (bindingControls || currentProfile == null || checkedIds.isEmpty()) {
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
            AccessibilityProfileEntity updated = currentProfile.copy();
            updated.fontScaleMultiplier = scale;
            saveAndApply(updated, true);
        });

        binding.switchHighContrast.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (bindingControls || currentProfile == null) {
                return;
            }
            AccessibilityProfileEntity updated = currentProfile.copy();
            updated.highContrastEnabled = isChecked;
            saveAndApply(updated, true);
        });

        binding.switchSimplifiedUi.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (bindingControls || currentProfile == null) {
                return;
            }
            AccessibilityProfileEntity updated = currentProfile.copy();
            updated.simplifiedUiEnabled = isChecked;
            saveAndApply(updated, false);
        });

        binding.switchScreenReader.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (bindingControls || currentProfile == null) {
                return;
            }
            AccessibilityProfileEntity updated = currentProfile.copy();
            updated.screenReaderCompatible = isChecked;
            saveAndApply(updated, false);
        });

        binding.chipGroupLanguage.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (bindingControls || currentProfile == null || checkedIds.isEmpty()) {
                return;
            }
            View chip = group.findViewById(checkedIds.get(0));
            if (chip != null && chip.getTag() instanceof String) {
                AccessibilityProfileEntity updated = currentProfile.copy();
                updated.preferredLanguage = (String) chip.getTag();
                saveAndApply(updated, false, true);
            }
        });

        binding.rgInteractionMode.setOnCheckedChangeListener((group, checkedId) -> {
            if (bindingControls || currentProfile == null) {
                return;
            }
            View rb = group.findViewById(checkedId);
            if (rb != null && rb.getTag() instanceof String) {
                AccessibilityProfileEntity updated = currentProfile.copy();
                updated.interactionMode = (String) rb.getTag();
                saveAndApply(updated, false);
            }
        });

        binding.switchVoiceAssist.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (bindingControls || currentProfile == null) {
                return;
            }
            AccessibilityProfileEntity updated = currentProfile.copy();
            updated.voiceAssistanceEnabled = isChecked;
            saveAndApply(updated, false);
        });

        binding.switchAutoReadOcr.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (bindingControls || currentProfile == null) {
                return;
            }
            AccessibilityProfileEntity updated = currentProfile.copy();
            updated.autoReadOcr = isChecked;
            saveAndApply(updated, false);
        });

        binding.sliderSpeechRate.addOnChangeListener((slider, value, fromUser) -> {
            binding.tvSpeechRateLabel.setText(getString(R.string.pref_speech_rate_value, value));
            if (fromUser && !bindingControls && currentProfile != null) {
                AccessibilityProfileEntity updated = currentProfile.copy();
                updated.speechRate = value;
                saveAndApply(updated, false);
            }
        });

        binding.switchHaptics.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (bindingControls || currentProfile == null) {
                return;
            }
            AccessibilityProfileEntity updated = currentProfile.copy();
            updated.hapticFeedbackEnabled = isChecked;
            saveAndApply(updated, false);
        });

        binding.btnTestVibration.setOnClickListener(v -> {
            if (!binding.switchHaptics.isChecked()) {
                Toast.makeText(this, R.string.haptic_test_disabled, Toast.LENGTH_SHORT).show();
            } else if (!HapticManager.isHardwareAvailable(this)) {
                Toast.makeText(this, R.string.haptic_hardware_unavailable, Toast.LENGTH_SHORT).show();
            } else {
                HapticManager.performAlertPattern(this);
                showBanner(R.string.haptic_test_done);
            }
        });

        binding.btnSystemAccessibility.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, R.string.a11y_system_settings_unavailable, Toast.LENGTH_SHORT).show();
            }
        });

        binding.btnResetPreferences.setOnClickListener(v ->
                new MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.a11y_settings_reset_title)
                        .setMessage(R.string.a11y_settings_reset_message)
                        .setNegativeButton(R.string.action_cancel, null)
                        .setPositiveButton(R.string.action_reset_prefs, (dialog, which) -> {
                            if (activeUid != null) {
                                profileRepository.resetAccessibilityPreferences(activeUid, () -> {
                                    Toast.makeText(this, R.string.a11y_settings_reset_done, Toast.LENGTH_SHORT).show();
                                    recreate();
                                });
                            }
                        })
                        .show());
    }

    private void observeData() {
        if (activeUid == null) {
            return;
        }

        profileRepository.observeAccessibilityProfile(activeUid).observe(this, profile -> {
            if (profile == null) {
                return;
            }
            currentProfile = profile;
            bindProfileToUi(profile);
        });

        scanHistoryRepository.observeScanCount(activeUid).observe(this, count -> {
            int value = count != null ? count : 0;
            binding.tvSavedScansCount.setText(getString(R.string.pref_saved_scans_count, value));
        });
    }

    private void bindProfileToUi(AccessibilityProfileEntity profile) {
        bindingControls = true;

        Set<DisabilityType> tags = AccessibilityProfileManager.parseDisabilityTags(profile.disabilityTagsCsv);
        if (tags.isEmpty()) {
            binding.tvSelectedNeeds.setText(R.string.review_none_selected);
        } else {
            StringBuilder sb = new StringBuilder();
            for (DisabilityType type : tags) {
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append("• ").append(getString(type.getTitleRes()));
            }
            binding.tvSelectedNeeds.setText(sb.toString());
        }

        float scale = profile.fontScaleMultiplier;
        int sizeChipId = R.id.chipSizeNormal;
        if (scale >= 1.45f) {
            sizeChipId = R.id.chipSizeMax;
        } else if (scale >= 1.25f) {
            sizeChipId = R.id.chipSizeXLarge;
        } else if (scale >= 1.1f) {
            sizeChipId = R.id.chipSizeLarge;
        }
        binding.chipGroupTextSize.check(sizeChipId);
        binding.tvTextSizePreview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);

        binding.switchHighContrast.setChecked(profile.highContrastEnabled);
        binding.switchSimplifiedUi.setChecked(profile.simplifiedUiEnabled);
        binding.switchScreenReader.setChecked(profile.screenReaderCompatible);
        binding.switchVoiceAssist.setChecked(profile.voiceAssistanceEnabled);
        binding.switchAutoReadOcr.setChecked(profile.autoReadOcr);
        binding.switchHaptics.setChecked(profile.hapticFeedbackEnabled);

        float clampedRate = Math.max(0.5f, Math.min(2.0f, profile.speechRate));
        binding.sliderSpeechRate.setValue(clampedRate);
        binding.tvSpeechRateLabel.setText(getString(R.string.pref_speech_rate_value, clampedRate));

        for (int i = 0; i < binding.chipGroupLanguage.getChildCount(); i++) {
            View child = binding.chipGroupLanguage.getChildAt(i);
            if (child instanceof Chip && profile.preferredLanguage.equals(child.getTag())) {
                ((Chip) child).setChecked(true);
                break;
            }
        }

        for (int i = 0; i < binding.rgInteractionMode.getChildCount(); i++) {
            View child = binding.rgInteractionMode.getChildAt(i);
            if (child instanceof RadioButton && profile.interactionMode.equals(child.getTag())) {
                ((RadioButton) child).setChecked(true);
                break;
            }
        }

        bindingControls = false;
    }

    private void saveAndApply(AccessibilityProfileEntity updated, boolean recreateActivity) {
        saveAndApply(updated, recreateActivity, false);
    }

    private void saveAndApply(
            AccessibilityProfileEntity updated,
            boolean recreateActivity,
            boolean applyLocale
    ) {
        if (!authRepository.hasCapability(AccessControlManager.Capability.EDIT_ACCESSIBILITY_PROFILE)) {
            Toast.makeText(this, R.string.rbac_denied_edit, Toast.LENGTH_LONG).show();
            if (currentProfile != null) {
                bindProfileToUi(currentProfile);
            }
            return;
        }
        currentProfile = updated;
        profileRepository.saveFullProfile(updated, () -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            if (applyLocale) {
                ThemeHelper.applyUserLocale(this);
            }
            if (recreateActivity) {
                recreate();
            } else {
                showBanner(R.string.a11y_settings_saved);
            }
        });
    }

    private void showBanner(int msgRes) {
        binding.tvStatusBanner.setText(msgRes);
        binding.tvStatusBanner.setVisibility(View.VISIBLE);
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
}
