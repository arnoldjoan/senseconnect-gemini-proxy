package com.senseconnect.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.senseconnect.app.core.sos.SosWorkflowHelper;
import com.senseconnect.app.data.local.entity.EmergencyContactEntity;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class SosWorkflowHelperTest {

    @Test
    public void validatesContactNameAndPhoneNumber() {
        assertTrue(SosWorkflowHelper.isValidContactName("Ananya Rao"));
        assertFalse(SosWorkflowHelper.isValidContactName("A"));
        assertFalse(SosWorkflowHelper.isValidContactName("   "));

        assertTrue(SosWorkflowHelper.isValidPhoneNumber("+91 98765 43210"));
        assertTrue(SosWorkflowHelper.isValidPhoneNumber("9876543210"));
        assertFalse(SosWorkflowHelper.isValidPhoneNumber("12345"));
        assertEquals("+919876543210", SosWorkflowHelper.normalizePhoneNumber("+91 98765-43210"));
    }

    @Test
    public void picksPrimaryContactOrFallsBackToFirst() {
        EmergencyContactEntity secondary = new EmergencyContactEntity("u1", "Ravi", "9999999991", "Friend", false, 1L);
        EmergencyContactEntity primary = new EmergencyContactEntity("u1", "Lakshmi", "9999999992", "Mother", true, 2L);

        EmergencyContactEntity chosen = SosWorkflowHelper.pickPrimaryContact(Arrays.asList(secondary, primary));
        assertNotNull(chosen);
        assertEquals("Lakshmi", chosen.name);

        EmergencyContactEntity fallback = SosWorkflowHelper.pickPrimaryContact(Collections.singletonList(secondary));
        assertNotNull(fallback);
        assertEquals("Ravi", fallback.name);

        assertNull(SosWorkflowHelper.pickPrimaryContact(Collections.emptyList()));
    }

    @Test
    public void formatsSosMessageWithAndWithoutValidCoordinates() {
        String withCoords = SosWorkflowHelper.buildSosMessage("Arnold", 17.385044, 78.486671);
        assertTrue(withCoords.contains("Arnold"));
        assertTrue(withCoords.contains("https://maps.google.com/?q=17.385044,78.486671"));

        String withoutCoords = SosWorkflowHelper.buildSosMessage("Arnold", null, null);
        assertTrue(withoutCoords.contains("Arnold"));
        assertFalse(withoutCoords.contains("maps.google.com"));

        String invalidCoords = SosWorkflowHelper.buildSosMessage("Arnold", 200.0, 500.0);
        assertFalse(invalidCoords.contains("maps.google.com"));
    }
}
