package com.senseconnect.app.data.repository;

import android.content.Context;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseAuthWeakPasswordException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.UserProfileChangeRequest;
import com.senseconnect.app.R;
import com.senseconnect.app.core.accessibility.ThemeHelper;
import com.senseconnect.app.core.firebase.FirebaseStatusHelper;
import com.senseconnect.app.core.security.AccessControlManager;
import com.senseconnect.app.core.security.UserRole;
import com.senseconnect.app.core.utils.AppExecutors;
import com.senseconnect.app.data.local.SecurePreferences;
import com.senseconnect.app.data.local.SenseConnectDatabase;
import com.senseconnect.app.data.local.entity.AccessibilityProfileEntity;
import com.senseconnect.app.data.local.entity.UserProfileEntity;

/**
 * Handles Firebase Authentication, Keystore-encrypted session caching, and
 * Room profile synchronization without fake auth or hardcoded credentials.
 */
public class AuthRepository {

    public interface Callback<T> {
        void onComplete(AuthResult<T> result);
    }

    private final Context appContext;
    private final SenseConnectDatabase database;
    private final SecurePreferences securePrefs;
    private final AppExecutors executors;

    public AuthRepository(Context context) {
        this.appContext = context.getApplicationContext();
        this.database = SenseConnectDatabase.getInstance(appContext);
        this.securePrefs = new SecurePreferences(appContext);
        this.executors = AppExecutors.getInstance();
    }

    public boolean isFirebaseConfigured() {
        return FirebaseStatusHelper.isConfigured(appContext);
    }

    @Nullable
    public FirebaseUser getCurrentUser() {
        if (!isFirebaseConfigured()) {
            return null;
        }
        return FirebaseAuth.getInstance().getCurrentUser();
    }

    public boolean hasActiveSession() {
        return getCurrentUser() != null;
    }

    @Nullable
    public String getActiveUid() {
        FirebaseUser user = getCurrentUser();
        if (user != null) {
            return user.getUid();
        }
        return securePrefs.getSessionUid();
    }

    @Nullable
    public String getCachedDisplayName() {
        FirebaseUser user = getCurrentUser();
        if (user != null && user.getDisplayName() != null && !user.getDisplayName().trim().isEmpty()) {
            return user.getDisplayName().trim();
        }
        return securePrefs.getSessionName();
    }

    @Nullable
    public String getCachedEmail() {
        FirebaseUser user = getCurrentUser();
        if (user != null && user.getEmail() != null) {
            return user.getEmail();
        }
        return securePrefs.getSessionEmail();
    }

    public boolean isCurrentEmailVerified() {
        FirebaseUser user = getCurrentUser();
        if (user != null) {
            return user.isEmailVerified();
        }
        return securePrefs.isSessionEmailVerified();
    }

    public UserRole getActiveUserRole() {
        return UserRole.fromKey(securePrefs.getSessionRole());
    }

    public boolean hasCapability(AccessControlManager.Capability capability) {
        return AccessControlManager.isAllowed(getActiveUserRole(), capability);
    }

    public void updateActiveUserRole(UserRole newRole, Runnable onComplete) {
        String uid = getActiveUid();
        securePrefs.setSessionRole(newRole.getKey());
        if (uid == null) {
            if (onComplete != null) {
                executors.runOnMainThread(onComplete);
            }
            return;
        }
        executors.diskIO().execute(() -> {
            UserProfileEntity existing = database.userProfileDao().getByUidSync(uid);
            if (existing != null) {
                existing.role = newRole.getKey();
                database.userProfileDao().upsert(existing);
            }
            if (onComplete != null) {
                executors.runOnMainThread(onComplete);
            }
        });
    }

    public void signIn(String email, String password, Callback<FirebaseUser> callback) {
        if (!isFirebaseConfigured()) {
            callback.onComplete(AuthResult.error(R.string.firebase_not_configured_body));
            return;
        }
        FirebaseAuth auth = FirebaseAuth.getInstance();
        auth.signInWithEmailAndPassword(email.trim(), password)
                .addOnSuccessListener(authResult -> {
                    FirebaseUser user = authResult.getUser();
                    if (user == null) {
                        callback.onComplete(AuthResult.error(R.string.auth_error_generic));
                        return;
                    }
                    syncUserToLocal(user, user.getDisplayName());
                    callback.onComplete(AuthResult.success(user));
                })
                .addOnFailureListener(e -> callback.onComplete(AuthResult.error(mapFirebaseError(e))));
    }

    public void register(String fullName, String email, String password, Callback<FirebaseUser> callback) {
        if (!isFirebaseConfigured()) {
            callback.onComplete(AuthResult.error(R.string.firebase_not_configured_body));
            return;
        }
        String cleanName = fullName.trim();
        String cleanEmail = email.trim();
        FirebaseAuth auth = FirebaseAuth.getInstance();

        auth.createUserWithEmailAndPassword(cleanEmail, password)
                .addOnSuccessListener(authResult -> {
                    FirebaseUser user = authResult.getUser();
                    if (user == null) {
                        callback.onComplete(AuthResult.error(R.string.auth_error_generic));
                        return;
                    }

                    UserProfileChangeRequest profileUpdate = new UserProfileChangeRequest.Builder()
                            .setDisplayName(cleanName)
                            .build();

                    user.updateProfile(profileUpdate)
                            .addOnCompleteListener(updateTask -> {
                                user.sendEmailVerification();
                                syncUserToLocal(user, cleanName);
                                callback.onComplete(AuthResult.success(user));
                            });
                })
                .addOnFailureListener(e -> callback.onComplete(AuthResult.error(mapFirebaseError(e))));
    }

    public void sendPasswordReset(String email, Callback<Void> callback) {
        if (!isFirebaseConfigured()) {
            callback.onComplete(AuthResult.error(R.string.firebase_not_configured_body));
            return;
        }
        FirebaseAuth.getInstance().sendPasswordResetEmail(email.trim())
                .addOnSuccessListener(unused -> callback.onComplete(AuthResult.success(null)))
                .addOnFailureListener(e -> {
                    // For security against email enumeration, treat unknown user softly only if desired;
                    // here we map network/rate-limit errors honestly and confirm dispatch otherwise.
                    if (e instanceof FirebaseAuthInvalidUserException) {
                        callback.onComplete(AuthResult.success(null));
                    } else {
                        callback.onComplete(AuthResult.error(mapFirebaseError(e)));
                    }
                });
    }

    public void resendEmailVerification(Callback<Void> callback) {
        FirebaseUser user = getCurrentUser();
        if (user == null) {
            callback.onComplete(AuthResult.error(R.string.auth_error_generic));
            return;
        }
        user.sendEmailVerification()
                .addOnSuccessListener(unused -> callback.onComplete(AuthResult.success(null)))
                .addOnFailureListener(e -> callback.onComplete(AuthResult.error(mapFirebaseError(e))));
    }

    public void reloadVerificationStatus(Callback<Boolean> callback) {
        FirebaseUser user = getCurrentUser();
        if (user == null) {
            callback.onComplete(AuthResult.error(R.string.auth_error_generic));
            return;
        }
        user.reload()
                .addOnSuccessListener(unused -> {
                    boolean verified = user.isEmailVerified();
                    syncUserToLocal(user, user.getDisplayName());
                    callback.onComplete(AuthResult.success(verified));
                })
                .addOnFailureListener(e -> callback.onComplete(AuthResult.error(mapFirebaseError(e))));
    }

    public void updateDisplayName(String newName, Callback<Void> callback) {
        FirebaseUser user = getCurrentUser();
        if (user == null) {
            callback.onComplete(AuthResult.error(R.string.auth_error_generic));
            return;
        }
        String cleanName = newName.trim();
        UserProfileChangeRequest req = new UserProfileChangeRequest.Builder()
                .setDisplayName(cleanName)
                .build();
        user.updateProfile(req)
                .addOnSuccessListener(unused -> {
                    syncUserToLocal(user, cleanName);
                    callback.onComplete(AuthResult.success(null));
                })
                .addOnFailureListener(e -> callback.onComplete(AuthResult.error(mapFirebaseError(e))));
    }

    public void signOut() {
        if (isFirebaseConfigured()) {
            FirebaseAuth.getInstance().signOut();
        }
        securePrefs.clearSession();
        securePrefs.resetUiPreferencesToUnauthenticatedDefaults();
        executors.runOnMainThread(ThemeHelper::applyUnauthenticatedEnglishLocale);
    }

    private void syncUserToLocal(FirebaseUser user, @Nullable String preferredName) {
        String uid = user.getUid();
        String email = user.getEmail() != null ? user.getEmail() : "";
        String name = (preferredName != null && !preferredName.trim().isEmpty())
                ? preferredName.trim()
                : (user.getDisplayName() != null ? user.getDisplayName() : "");
        boolean verified = user.isEmailVerified();
        long now = System.currentTimeMillis();

        executors.diskIO().execute(() -> {
            UserProfileEntity existing = database.userProfileDao().getByUidSync(uid);
            long createdAt = existing != null ? existing.createdAt : now;
            String role = existing != null ? existing.role : UserRole.PRIMARY_USER.getKey();
            securePrefs.saveSession(uid, email, name, verified, role);
            database.userProfileDao().upsert(
                    new UserProfileEntity(uid, name, email, verified, createdAt, now, role)
            );
            AccessibilityProfileEntity accessProfile =
                    database.accessibilityProfileDao().getByUidSync(uid);
            if (accessProfile == null) {
                // Start cleanly with neutral English defaults so previous user's preferences never leak
                accessProfile = AccessibilityProfileEntity.createDefault(uid);
                accessProfile.preferredLanguage = "en";
                database.accessibilityProfileDao().upsert(accessProfile);
            }
            AccessibilityProfileEntity finalProfile = accessProfile;
            securePrefs.cacheUiPreferences(
                    uid,
                    finalProfile.highContrastEnabled,
                    finalProfile.fontScaleMultiplier,
                    finalProfile.preferredLanguage,
                    finalProfile.hapticFeedbackEnabled,
                    finalProfile.voiceAssistanceEnabled,
                    finalProfile.simplifiedUiEnabled
            );
            executors.runOnMainThread(() ->
                    ThemeHelper.applyLocaleForAuthenticatedUser(finalProfile.preferredLanguage));
        });
    }

    @StringRes
    private int mapFirebaseError(Exception e) {
        if (e instanceof FirebaseNetworkException) {
            return R.string.auth_error_network;
        }
        if (e instanceof FirebaseTooManyRequestsException) {
            return R.string.auth_error_too_many_requests;
        }
        if (e instanceof FirebaseAuthWeakPasswordException) {
            return R.string.auth_error_weak_password;
        }
        if (e instanceof FirebaseAuthUserCollisionException) {
            return R.string.auth_error_email_in_use;
        }
        if (e instanceof FirebaseAuthInvalidUserException) {
            String code = ((FirebaseAuthInvalidUserException) e).getErrorCode();
            if ("ERROR_USER_DISABLED".equals(code)) {
                return R.string.auth_error_user_disabled;
            }
            return R.string.auth_error_user_not_found;
        }
        if (e instanceof FirebaseAuthInvalidCredentialsException) {
            return R.string.auth_error_invalid_credentials;
        }
        if (e instanceof FirebaseAuthException) {
            String code = ((FirebaseAuthException) e).getErrorCode();
            if ("ERROR_OPERATION_NOT_ALLOWED".equals(code)) {
                return R.string.auth_error_operation_not_allowed;
            }
            if ("ERROR_INVALID_CREDENTIAL".equals(code) || "ERROR_WRONG_PASSWORD".equals(code)) {
                return R.string.auth_error_invalid_credentials;
            }
            if ("ERROR_EMAIL_ALREADY_IN_USE".equals(code)) {
                return R.string.auth_error_email_in_use;
            }
            if ("ERROR_TOO_MANY_REQUESTS".equals(code)) {
                return R.string.auth_error_too_many_requests;
            }
        }
        return R.string.auth_error_generic;
    }
}
