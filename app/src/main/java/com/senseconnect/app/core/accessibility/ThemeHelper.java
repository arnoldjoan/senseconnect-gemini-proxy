package com.senseconnect.app.core.accessibility;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import com.senseconnect.app.R;
import com.senseconnect.app.data.local.SecurePreferences;

/**
 * Applies the user's accessibility theme overlay, scalable text multiplier,
 * and preferred UI locale consistently across Activities while enforcing
 * English defaults on unauthenticated auth screens and logout.
 */
public final class ThemeHelper {

    private ThemeHelper() {
    }

    public static Context wrapContextWithFontScale(Context base) {
        SecurePreferences prefs = new SecurePreferences(base);
        float userScale = prefs.getFontScaleMultiplier();
        if (Math.abs(userScale - 1.0f) < 0.01f) {
            return base;
        }
        Configuration current = base.getResources().getConfiguration();
        Configuration updated = new Configuration(current);
        updated.fontScale = Math.min(2.0f, current.fontScale * userScale);
        return base.createConfigurationContext(updated);
    }

    public static void applyUserTheme(Activity activity) {
        SecurePreferences prefs = new SecurePreferences(activity);
        if (prefs.isHighContrastEnabled()) {
            activity.getTheme().applyStyle(R.style.ThemeOverlay_SenseConnect_HighContrast, true);
        }
    }

    public static void applyUnauthenticatedEnglishLocale() {
        applyLocaleTag(SessionLocalePolicy.resolveLocaleTag(false, null));
    }

    public static void applyLocaleForAuthenticatedUser(@Nullable String preferredLanguageCode) {
        applyLocaleTag(SessionLocalePolicy.resolveLocaleTag(true, preferredLanguageCode));
    }

    public static void applyUserLocale(Context context) {
        SecurePreferences prefs = new SecurePreferences(context);
        boolean hasCachedSession = prefs.getSessionUid() != null;
        String tag = SessionLocalePolicy.resolveLocaleTag(
                hasCachedSession,
                hasCachedSession ? prefs.getPreferredLanguage() : null
        );
        applyLocaleTag(tag);
    }

    private static void applyLocaleTag(String languageTag) {
        LocaleListCompat target = (languageTag == null || languageTag.isEmpty())
                ? LocaleListCompat.getEmptyLocaleList()
                : LocaleListCompat.forLanguageTags(languageTag);
        if (!target.equals(AppCompatDelegate.getApplicationLocales())) {
            AppCompatDelegate.setApplicationLocales(target);
        }
    }
}
