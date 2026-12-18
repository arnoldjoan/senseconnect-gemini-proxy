package com.senseconnect.app.core.sos;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.senseconnect.app.data.local.entity.EmergencyContactEntity;

import java.util.List;
import java.util.Locale;

/**
 * Pure deterministic helper for R3 (Emergency Help / SOS):
 * Validates contacts, formats SOS alert payloads with optional GPS coordinates,
 * and selects the active primary emergency contact.
 */
public final class SosWorkflowHelper {

    public static final int COUNTDOWN_SECONDS = 5;

    private SosWorkflowHelper() {
    }

    public static boolean isValidContactName(@Nullable String name) {
        return name != null && name.trim().length() >= 2;
    }

    public static boolean isValidPhoneNumber(@Nullable String phone) {
        if (phone == null) {
            return false;
        }
        String digitsOnly = phone.replaceAll("[^0-9]", "");
        return digitsOnly.length() >= 7 && digitsOnly.length() <= 15;
    }

    @NonNull
    public static String normalizePhoneNumber(@NonNull String phone) {
        String trimmed = phone.trim();
        boolean hasLeadingPlus = trimmed.startsWith("+");
        String digits = trimmed.replaceAll("[^0-9]", "");
        return hasLeadingPlus ? ("+" + digits) : digits;
    }

    @Nullable
    public static EmergencyContactEntity pickPrimaryContact(@Nullable List<EmergencyContactEntity> contacts) {
        if (contacts == null || contacts.isEmpty()) {
            return null;
        }
        for (EmergencyContactEntity c : contacts) {
            if (c.isPrimary) {
                return c;
            }
        }
        return contacts.get(0);
    }

    @NonNull
    public static String buildSosMessage(
            @Nullable String senderName,
            @Nullable Double latitude,
            @Nullable Double longitude
    ) {
        String safeName = (senderName != null && !senderName.trim().isEmpty())
                ? senderName.trim()
                : "a SenseConnect user";
        if (latitude != null && longitude != null
                && !Double.isNaN(latitude) && !Double.isNaN(longitude)
                && latitude >= -90.0 && latitude <= 90.0
                && longitude >= -180.0 && longitude <= 180.0) {
            return String.format(
                    Locale.US,
                    "EMERGENCY SOS from %s via SenseConnect! I need immediate assistance. My location: https://maps.google.com/?q=%.6f,%.6f",
                    safeName,
                    latitude,
                    longitude
            );
        }
        return String.format(
                Locale.US,
                "EMERGENCY SOS from %s via SenseConnect! I need immediate assistance.",
                safeName
        );
    }
}
