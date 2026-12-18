package com.senseconnect.app.core.accessibility;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.senseconnect.app.R;

import java.util.Locale;

/**
 * Preferred language options persisted in the user's accessibility profile.
 * Applied to both UI localization (AppCompatDelegate locales) and Text-to-Speech.
 */
public enum PreferredLanguage {

    SYSTEM("system", R.string.lang_system),
    ENGLISH("en", R.string.lang_english),
    HINDI("hi", R.string.lang_hindi),
    TELUGU("te", R.string.lang_telugu),
    SPANISH("es", R.string.lang_spanish),
    FRENCH("fr", R.string.lang_french);

    private final String code;
    @StringRes
    private final int labelRes;

    PreferredLanguage(@NonNull String code, @StringRes int labelRes) {
        this.code = code;
        this.labelRes = labelRes;
    }

    @NonNull
    public String getCode() {
        return code;
    }

    @StringRes
    public int getLabelRes() {
        return labelRes;
    }

    @NonNull
    public Locale toLocale() {
        if (this == SYSTEM) {
            return Locale.getDefault();
        }
        return new Locale(code);
    }

    @NonNull
    public static PreferredLanguage fromCode(@Nullable String code) {
        if (code == null) {
            return SYSTEM;
        }
        String normalized = code.trim().toLowerCase(Locale.ROOT);
        for (PreferredLanguage lang : values()) {
            if (lang.code.equals(normalized)) {
                return lang;
            }
        }
        return SYSTEM;
    }
}
