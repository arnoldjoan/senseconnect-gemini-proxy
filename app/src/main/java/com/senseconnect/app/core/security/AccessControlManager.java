package com.senseconnect.app.core.security;

import androidx.annotation.NonNull;

/**
 * Centralized Role-Based Access Control (RBAC) policy engine.
 * Enforces least-privilege access to sensitive capabilities:
 * Camera, Microphone, Location (SOS), and Accessibility Profile mutations.
 */
public final class AccessControlManager {

    public enum Capability {
        CAMERA_OCR,
        CAMERA_OBSTACLE,
        MICROPHONE_STT,
        LOCATION_SOS,
        TRIGGER_SOS,
        EDIT_EMERGENCY_CONTACTS,
        VIEW_EMERGENCY_CONTACTS,
        EDIT_ACCESSIBILITY_PROFILE,
        VIEW_ACCESSIBILITY_PROFILE,
        MANAGE_ACCOUNT
    }

    private AccessControlManager() {
    }

    public static boolean isAllowed(@NonNull UserRole role, @NonNull Capability capability) {
        if (role == UserRole.PRIMARY_USER) {
            return true;
        }
        // CAREGIVER role: strictly read/support scope; cannot silently access camera, mic, or GPS
        switch (capability) {
            case VIEW_EMERGENCY_CONTACTS:
            case VIEW_ACCESSIBILITY_PROFILE:
            case MANAGE_ACCOUNT:
                return true;
            case CAMERA_OCR:
            case CAMERA_OBSTACLE:
            case MICROPHONE_STT:
            case LOCATION_SOS:
            case TRIGGER_SOS:
            case EDIT_EMERGENCY_CONTACTS:
            case EDIT_ACCESSIBILITY_PROFILE:
            default:
                return false;
        }
    }
}
