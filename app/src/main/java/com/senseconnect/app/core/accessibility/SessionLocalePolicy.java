package com.senseconnect.app.core.accessibility;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Pure deterministic policy governing UI language across authenticated and
 * unauthenticated states so logout always resets auth screens to English
 * without affecting persisted Room profiles of any user.
 */
public final class SessionLocalePolicy {

    public static final String UNAUTHENTICATED_DEFAULT_LANGUAGE = "en";

    private SessionLocalePolicy() {
    }

    /**
     * Resolves the BCP-47 locale tag to apply to AppCompatDelegate.
     * - Unauthenticated (logged out / Login / Register / Forgot Password): always "en" (English).
     * - Authenticated with explicit language (e.g. "te", "hi", "en"): returns that language code.
     * - Authenticated with "system": returns empty string (follow device system locale).
     */
    @NonNull
    public static String resolveLocaleTag(
            boolean isAuthenticated,
            @Nullable String userPreferredLanguageCode
    ) {
        if (!isAuthenticated) {
            return UNAUTHENTICATED_DEFAULT_LANGUAGE;
        }
        PreferredLanguage lang = PreferredLanguage.fromCode(userPreferredLanguageCode);
        if (lang == PreferredLanguage.SYSTEM) {
            return "";
        }
        return lang.getCode();
    }

    /**
     * Checks whether cached UI preferences belong to the currently authenticated user.
     * Prevents preferences from User A from leaking to User B or unauthenticated screens.
     */
    public static boolean isCacheValidForUser(
            @Nullable String cachedUid,
            @Nullable String activeUid
    ) {
        if (activeUid == null || activeUid.trim().isEmpty()) {
            return false;
        }
        return activeUid.equals(cachedUid);
    }
}
