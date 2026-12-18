package com.senseconnect.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.senseconnect.app.core.security.AccessControlManager;
import com.senseconnect.app.core.security.AccessControlManager.Capability;
import com.senseconnect.app.core.security.UserRole;

import org.junit.Test;

public class AccessControlManagerTest {

    @Test
    public void primaryUserHasFullAssistiveCapabilities() {
        for (Capability cap : Capability.values()) {
            assertTrue("Primary user should have " + cap,
                    AccessControlManager.isAllowed(UserRole.PRIMARY_USER, cap));
        }
    }

    @Test
    public void caregiverIsRestrictedFromCameraMicLocationAndMutations() {
        assertFalse(AccessControlManager.isAllowed(UserRole.CAREGIVER, Capability.CAMERA_OCR));
        assertFalse(AccessControlManager.isAllowed(UserRole.CAREGIVER, Capability.CAMERA_OBSTACLE));
        assertFalse(AccessControlManager.isAllowed(UserRole.CAREGIVER, Capability.MICROPHONE_STT));
        assertFalse(AccessControlManager.isAllowed(UserRole.CAREGIVER, Capability.LOCATION_SOS));
        assertFalse(AccessControlManager.isAllowed(UserRole.CAREGIVER, Capability.TRIGGER_SOS));
        assertFalse(AccessControlManager.isAllowed(UserRole.CAREGIVER, Capability.EDIT_EMERGENCY_CONTACTS));
        assertFalse(AccessControlManager.isAllowed(UserRole.CAREGIVER, Capability.EDIT_ACCESSIBILITY_PROFILE));

        assertTrue(AccessControlManager.isAllowed(UserRole.CAREGIVER, Capability.VIEW_EMERGENCY_CONTACTS));
        assertTrue(AccessControlManager.isAllowed(UserRole.CAREGIVER, Capability.VIEW_ACCESSIBILITY_PROFILE));
        assertTrue(AccessControlManager.isAllowed(UserRole.CAREGIVER, Capability.MANAGE_ACCOUNT));
    }

    @Test
    public void unknownRoleSafelyDefaultsToPrimaryUser() {
        assertEquals(UserRole.PRIMARY_USER, UserRole.fromKey(null));
        assertEquals(UserRole.PRIMARY_USER, UserRole.fromKey("unknown_role"));
        assertEquals(UserRole.CAREGIVER, UserRole.fromKey("caregiver"));
    }
}
