package com.senseconnect.app.data.repository;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;

import com.senseconnect.app.core.utils.AppExecutors;
import com.senseconnect.app.data.local.SecurePreferences;
import com.senseconnect.app.data.local.SenseConnectDatabase;
import com.senseconnect.app.data.local.entity.AccessibilityProfileEntity;
import com.senseconnect.app.data.local.entity.UserProfileEntity;

/**
 * Offline-first repository for the user's accessibility profile and preferences.
 * Synchronizes Room persistence with fast-read SecurePreferences UI caches.
 */
public class ProfileRepository {

    public interface ResultCallback<T> {
        void onResult(T value);
    }

    private final SenseConnectDatabase database;
    private final SecurePreferences securePrefs;
    private final AppExecutors executors;

    public ProfileRepository(Context context) {
        Context appContext = context.getApplicationContext();
        this.database = SenseConnectDatabase.getInstance(appContext);
        this.securePrefs = new SecurePreferences(appContext);
        this.executors = AppExecutors.getInstance();
    }

    public LiveData<UserProfileEntity> observeUserProfile(String uid) {
        return database.userProfileDao().observeByUid(uid);
    }

    public LiveData<AccessibilityProfileEntity> observeAccessibilityProfile(String uid) {
        return database.accessibilityProfileDao().observeByUid(uid);
    }

    public void loadAccessibilityProfile(String uid, @NonNull ResultCallback<AccessibilityProfileEntity> callback) {
        executors.diskIO().execute(() -> {
            AccessibilityProfileEntity profile = getOrCreate(uid);
            syncCache(profile);
            executors.runOnMainThread(() -> callback.onResult(profile));
        });
    }

    public void isOnboardingCompleted(String uid, @NonNull ResultCallback<Boolean> callback) {
        executors.diskIO().execute(() -> {
            Boolean completed = database.accessibilityProfileDao().isOnboardingCompletedSync(uid);
            boolean result = Boolean.TRUE.equals(completed);
            if (result) {
                AccessibilityProfileEntity profile = database.accessibilityProfileDao().getByUidSync(uid);
                if (profile != null) {
                    syncCache(profile);
                }
            }
            executors.runOnMainThread(() -> callback.onResult(result));
        });
    }

    public void ensureDefaultAccessibilityProfile(String uid) {
        executors.diskIO().execute(() -> {
            AccessibilityProfileEntity existing =
                    database.accessibilityProfileDao().getByUidSync(uid);
            if (existing == null) {
                AccessibilityProfileEntity profile = AccessibilityProfileEntity.createDefault(uid);
                profile.preferredLanguage = "en";
                database.accessibilityProfileDao().upsert(profile);
                syncCache(profile);
            } else {
                syncCache(existing);
            }
        });
    }

    public void saveFullProfile(@NonNull AccessibilityProfileEntity profile, @Nullable Runnable onComplete) {
        profile.updatedAt = System.currentTimeMillis();
        syncCache(profile);
        executors.diskIO().execute(() -> {
            database.accessibilityProfileDao().upsert(profile);
            if (onComplete != null) {
                executors.runOnMainThread(onComplete);
            }
        });
    }

    public void setHighContrastEnabled(String uid, boolean enabled) {
        securePrefs.setHighContrastEnabled(enabled);
        executors.diskIO().execute(() -> {
            AccessibilityProfileEntity profile = getOrCreate(uid);
            profile.highContrastEnabled = enabled;
            profile.updatedAt = System.currentTimeMillis();
            database.accessibilityProfileDao().upsert(profile);
        });
    }

    public void setAutoReadOcr(String uid, boolean enabled) {
        executors.diskIO().execute(() -> {
            AccessibilityProfileEntity profile = getOrCreate(uid);
            profile.autoReadOcr = enabled;
            profile.updatedAt = System.currentTimeMillis();
            database.accessibilityProfileDao().upsert(profile);
        });
    }

    public void setSpeechRate(String uid, float rate) {
        float clamped = Math.max(0.5f, Math.min(2.0f, rate));
        executors.diskIO().execute(() -> {
            AccessibilityProfileEntity profile = getOrCreate(uid);
            profile.speechRate = clamped;
            profile.updatedAt = System.currentTimeMillis();
            database.accessibilityProfileDao().upsert(profile);
        });
    }

    public void resetAccessibilityPreferences(String uid, @Nullable Runnable onComplete) {
        executors.diskIO().execute(() -> {
            AccessibilityProfileEntity existing = getOrCreate(uid);
            AccessibilityProfileEntity reset = AccessibilityProfileEntity.createDefault(uid);
            reset.onboardingCompleted = existing.onboardingCompleted;
            reset.consentAccepted = existing.consentAccepted;
            reset.consentTimestamp = existing.consentTimestamp;
            reset.disabilityTagsCsv = existing.disabilityTagsCsv;
            reset.updatedAt = System.currentTimeMillis();
            database.accessibilityProfileDao().upsert(reset);
            syncCache(reset);
            if (onComplete != null) {
                executors.runOnMainThread(onComplete);
            }
        });
    }

    private void syncCache(@NonNull AccessibilityProfileEntity profile) {
        securePrefs.cacheUiPreferences(
                profile.uid,
                profile.highContrastEnabled,
                profile.fontScaleMultiplier,
                profile.preferredLanguage,
                profile.hapticFeedbackEnabled,
                profile.voiceAssistanceEnabled,
                profile.simplifiedUiEnabled
        );
    }

    private AccessibilityProfileEntity getOrCreate(String uid) {
        AccessibilityProfileEntity existing =
                database.accessibilityProfileDao().getByUidSync(uid);
        if (existing != null) {
            return existing;
        }
        return AccessibilityProfileEntity.createDefault(uid);
    }
}
