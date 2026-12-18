package com.senseconnect.app.ui.launch;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import com.senseconnect.app.MainActivity;
import com.senseconnect.app.core.accessibility.ThemeHelper;
import com.senseconnect.app.data.local.SecurePreferences;
import com.senseconnect.app.data.repository.AuthRepository;
import com.senseconnect.app.data.repository.ProfileRepository;
import com.senseconnect.app.ui.auth.LoginActivity;
import com.senseconnect.app.ui.onboarding.DisabilityOnboardingActivity;

/**
 * Entry router implementing:
 * - Unauthenticated -> Reset UI locale/theme cache to English default -> LoginActivity
 * - Authenticated + onboarding incomplete -> Restore user locale -> DisabilityOnboardingActivity
 * - Authenticated + onboarding complete -> Restore user locale -> MainActivity
 */
public class LauncherActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        AuthRepository authRepository = new AuthRepository(this);
        if (!authRepository.hasActiveSession()) {
            new SecurePreferences(this).resetUiPreferencesToUnauthenticatedDefaults();
            ThemeHelper.applyUnauthenticatedEnglishLocale();
            routeTo(LoginActivity.class);
            return;
        }

        String uid = authRepository.getActiveUid();
        if (uid == null) {
            new SecurePreferences(this).resetUiPreferencesToUnauthenticatedDefaults();
            ThemeHelper.applyUnauthenticatedEnglishLocale();
            routeTo(LoginActivity.class);
            return;
        }

        ProfileRepository profileRepository = new ProfileRepository(this);
        profileRepository.loadAccessibilityProfile(uid, profile -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            ThemeHelper.applyLocaleForAuthenticatedUser(profile.preferredLanguage);
            routeTo(profile.onboardingCompleted ? MainActivity.class : DisabilityOnboardingActivity.class);
        });
    }

    private void routeTo(Class<?> target) {
        Intent nextIntent = new Intent(this, target);
        nextIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(nextIntent);
        finish();
    }
}
