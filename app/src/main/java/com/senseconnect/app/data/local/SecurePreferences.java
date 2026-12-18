package com.senseconnect.app.data.local;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Android Keystore-backed encrypted local preferences using AES-256-GCM.
 * Also stores fast-read non-sensitive UI rendering flags (theme, text scale,
 * preferred language, haptics) so Activities can apply accessibility styling
 * synchronously before inflation.
 */
public class SecurePreferences {

    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final String KEY_ALIAS = "senseconnect_prefs_key_v1";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_TAG_LENGTH_BITS = 128;
    private static final int GCM_IV_LENGTH_BYTES = 12;

    private static final String PREFS_FILE = "senseconnect_secure_prefs";
    private static final String THEME_PREFS_FILE = "senseconnect_theme_prefs";

    private static final String KEY_SESSION_UID = "session_uid";
    private static final String KEY_SESSION_EMAIL = "session_email";
    private static final String KEY_SESSION_NAME = "session_name";
    private static final String KEY_SESSION_VERIFIED = "session_verified";
    private static final String KEY_SESSION_ROLE = "session_role";

    private static final String KEY_HIGH_CONTRAST = "high_contrast_enabled";
    private static final String KEY_FONT_SCALE = "font_scale_multiplier";
    private static final String KEY_PREFERRED_LANGUAGE = "preferred_language";
    private static final String KEY_HAPTIC_ENABLED = "haptic_feedback_enabled";
    private static final String KEY_VOICE_ASSIST = "voice_assistance_enabled";
    private static final String KEY_SIMPLIFIED_UI = "simplified_ui_enabled";
    private static final String KEY_UI_CACHE_UID = "ui_cache_uid";
    private static final String KEY_AI_PROXY_URL_OVERRIDE = "ai_proxy_url_override";

    private final SharedPreferences securePrefs;
    private final SharedPreferences themePrefs;

    public SecurePreferences(Context context) {
        Context appContext = context.getApplicationContext();
        this.securePrefs = appContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE);
        this.themePrefs = appContext.getSharedPreferences(THEME_PREFS_FILE, Context.MODE_PRIVATE);
    }

    public void saveSession(String uid, String email, String displayName, boolean verified, String roleKey) {
        securePrefs.edit()
                .putString(KEY_SESSION_UID, encrypt(uid))
                .putString(KEY_SESSION_EMAIL, encrypt(email))
                .putString(KEY_SESSION_NAME, encrypt(displayName))
                .putString(KEY_SESSION_VERIFIED, encrypt(String.valueOf(verified)))
                .putString(KEY_SESSION_ROLE, encrypt(roleKey))
                .apply();
    }

    @Nullable
    public String getSessionUid() {
        return decrypt(securePrefs.getString(KEY_SESSION_UID, null));
    }

    @Nullable
    public String getSessionEmail() {
        return decrypt(securePrefs.getString(KEY_SESSION_EMAIL, null));
    }

    @Nullable
    public String getSessionName() {
        return decrypt(securePrefs.getString(KEY_SESSION_NAME, null));
    }

    public boolean isSessionEmailVerified() {
        String val = decrypt(securePrefs.getString(KEY_SESSION_VERIFIED, null));
        return "true".equalsIgnoreCase(val);
    }

    @NonNull
    public String getSessionRole() {
        String val = decrypt(securePrefs.getString(KEY_SESSION_ROLE, null));
        return val != null ? val : "primary_user";
    }

    public void setSessionRole(@NonNull String roleKey) {
        securePrefs.edit()
                .putString(KEY_SESSION_ROLE, encrypt(roleKey))
                .apply();
    }

    public void clearSession() {
        securePrefs.edit()
                .remove(KEY_SESSION_UID)
                .remove(KEY_SESSION_EMAIL)
                .remove(KEY_SESSION_NAME)
                .remove(KEY_SESSION_VERIFIED)
                .remove(KEY_SESSION_ROLE)
                .apply();
    }

    public void cacheUiPreferences(
            boolean highContrast,
            float fontScale,
            @NonNull String language,
            boolean hapticsEnabled,
            boolean voiceAssistEnabled,
            boolean simplifiedUi
    ) {
        cacheUiPreferences(getSessionUid(), highContrast, fontScale, language,
                hapticsEnabled, voiceAssistEnabled, simplifiedUi);
    }

    public void cacheUiPreferences(
            @Nullable String ownerUid,
            boolean highContrast,
            float fontScale,
            @NonNull String language,
            boolean hapticsEnabled,
            boolean voiceAssistEnabled,
            boolean simplifiedUi
    ) {
        themePrefs.edit()
                .putString(KEY_UI_CACHE_UID, ownerUid)
                .putBoolean(KEY_HIGH_CONTRAST, highContrast)
                .putFloat(KEY_FONT_SCALE, clampFontScale(fontScale))
                .putString(KEY_PREFERRED_LANGUAGE, language)
                .putBoolean(KEY_HAPTIC_ENABLED, hapticsEnabled)
                .putBoolean(KEY_VOICE_ASSIST, voiceAssistEnabled)
                .putBoolean(KEY_SIMPLIFIED_UI, simplifiedUi)
                .apply();
    }

    /**
     * Resets active UI preferences to clean English unauthenticated defaults on logout.
     * Never deletes Room database rows or modifies other users' persisted profiles.
     */
    public void resetUiPreferencesToUnauthenticatedDefaults() {
        themePrefs.edit()
                .remove(KEY_UI_CACHE_UID)
                .putBoolean(KEY_HIGH_CONTRAST, false)
                .putFloat(KEY_FONT_SCALE, 1.0f)
                .putString(KEY_PREFERRED_LANGUAGE, "en")
                .putBoolean(KEY_HAPTIC_ENABLED, true)
                .putBoolean(KEY_VOICE_ASSIST, false)
                .putBoolean(KEY_SIMPLIFIED_UI, false)
                .apply();
    }

    @Nullable
    public String getUiCacheOwnerUid() {
        return themePrefs.getString(KEY_UI_CACHE_UID, null);
    }

    @Nullable
    public String getAiProxyUrlOverride() {
        String encrypted = decrypt(securePrefs.getString(KEY_AI_PROXY_URL_OVERRIDE, null));
        if (encrypted != null && !encrypted.trim().isEmpty()) {
            return encrypted.trim();
        }
        // Migrate any legacy unencrypted override into Android Keystore encrypted storage
        String legacy = themePrefs.getString(KEY_AI_PROXY_URL_OVERRIDE, null);
        if (legacy != null && !legacy.trim().isEmpty()) {
            setAiProxyUrlOverride(legacy.trim());
            themePrefs.edit().remove(KEY_AI_PROXY_URL_OVERRIDE).apply();
            return legacy.trim();
        }
        return null;
    }

    public void setAiProxyUrlOverride(@Nullable String url) {
        themePrefs.edit().remove(KEY_AI_PROXY_URL_OVERRIDE).apply();
        if (url == null || url.trim().isEmpty()) {
            securePrefs.edit().remove(KEY_AI_PROXY_URL_OVERRIDE).apply();
        } else {
            securePrefs.edit().putString(KEY_AI_PROXY_URL_OVERRIDE, encrypt(url.trim())).apply();
        }
    }

    public boolean isHighContrastEnabled() {
        return themePrefs.getBoolean(KEY_HIGH_CONTRAST, false);
    }

    public void setHighContrastEnabled(boolean enabled) {
        themePrefs.edit().putBoolean(KEY_HIGH_CONTRAST, enabled).apply();
    }

    public float getFontScaleMultiplier() {
        return clampFontScale(themePrefs.getFloat(KEY_FONT_SCALE, 1.0f));
    }

    public void setFontScaleMultiplier(float multiplier) {
        themePrefs.edit().putFloat(KEY_FONT_SCALE, clampFontScale(multiplier)).apply();
    }

    @NonNull
    public String getPreferredLanguage() {
        String value = themePrefs.getString(KEY_PREFERRED_LANGUAGE, "en");
        return value != null ? value : "en";
    }

    public boolean isHapticFeedbackEnabled() {
        return themePrefs.getBoolean(KEY_HAPTIC_ENABLED, true);
    }

    public void setHapticFeedbackEnabled(boolean enabled) {
        themePrefs.edit().putBoolean(KEY_HAPTIC_ENABLED, enabled).apply();
    }

    public boolean isVoiceAssistanceEnabled() {
        return themePrefs.getBoolean(KEY_VOICE_ASSIST, false);
    }

    public boolean isSimplifiedUiEnabled() {
        return themePrefs.getBoolean(KEY_SIMPLIFIED_UI, false);
    }

    private static float clampFontScale(float scale) {
        return Math.max(0.85f, Math.min(1.5f, scale));
    }

    @Nullable
    private String encrypt(@Nullable String plaintext) {
        if (plaintext == null) {
            return null;
        }
        try {
            SecretKey key = getOrCreateKey();
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key);
            byte[] iv = cipher.getIV();
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            ByteBuffer buffer = ByteBuffer.allocate(1 + iv.length + ciphertext.length);
            buffer.put((byte) iv.length);
            buffer.put(iv);
            buffer.put(ciphertext);
            return Base64.encodeToString(buffer.array(), Base64.NO_WRAP);
        } catch (Exception e) {
            return null;
        }
    }

    @Nullable
    private String decrypt(@Nullable String encoded) {
        if (encoded == null) {
            return null;
        }
        try {
            byte[] data = Base64.decode(encoded, Base64.NO_WRAP);
            ByteBuffer buffer = ByteBuffer.wrap(data);
            int ivLength = buffer.get() & 0xFF;
            if (ivLength <= 0 || ivLength > 16 || ivLength != GCM_IV_LENGTH_BYTES) {
                return null;
            }
            byte[] iv = new byte[ivLength];
            buffer.get(iv);
            byte[] ciphertext = new byte[buffer.remaining()];
            buffer.get(ciphertext);

            SecretKey key = getOrCreateKey();
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv);
            cipher.init(Cipher.DECRYPT_MODE, key, spec);
            byte[] plaintext = cipher.doFinal(ciphertext);
            return new String(plaintext, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance(ANDROID_KEYSTORE);
        keyStore.load(null);

        if (keyStore.containsAlias(KEY_ALIAS)) {
            KeyStore.Entry entry = keyStore.getEntry(KEY_ALIAS, null);
            if (entry instanceof KeyStore.SecretKeyEntry) {
                return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
            }
        }

        KeyGenerator keyGenerator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build();
        keyGenerator.init(spec);
        return keyGenerator.generateKey();
    }
}
