package com.senseconnect.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.senseconnect.app.core.accessibility.PreferredLanguage;
import com.senseconnect.app.core.accessibility.SessionLocalePolicy;
import com.senseconnect.app.data.local.entity.AccessibilityProfileEntity;

import org.junit.Test;

public class SessionLocalePolicyTest {

    @Test
    public void unauthenticatedAuthScreensAlwaysDefaultToEnglish() {
        assertEquals("en", SessionLocalePolicy.resolveLocaleTag(false, "te"));
        assertEquals("en", SessionLocalePolicy.resolveLocaleTag(false, "hi"));
        assertEquals("en", SessionLocalePolicy.resolveLocaleTag(false, "system"));
        assertEquals("en", SessionLocalePolicy.resolveLocaleTag(false, null));
    }

    @Test
    public void authenticatedUserRetainsSelectedLanguage() {
        assertEquals("te", SessionLocalePolicy.resolveLocaleTag(true, "te"));
        assertEquals("hi", SessionLocalePolicy.resolveLocaleTag(true, "hi"));
        assertEquals("en", SessionLocalePolicy.resolveLocaleTag(true, "en"));
        assertEquals("", SessionLocalePolicy.resolveLocaleTag(true, "system"));
    }

    @Test
    public void cacheIsolationPreventsCrossUserPreferenceLeakage() {
        assertTrue(SessionLocalePolicy.isCacheValidForUser("uid_user_a", "uid_user_a"));
        assertFalse(SessionLocalePolicy.isCacheValidForUser("uid_user_a", "uid_user_b"));
        assertFalse(SessionLocalePolicy.isCacheValidForUser("uid_user_a", null));
        assertFalse(SessionLocalePolicy.isCacheValidForUser(null, "uid_user_b"));
        assertFalse(SessionLocalePolicy.isCacheValidForUser("uid_user_a", "  "));
    }

    @Test
    public void multiUserLogoutAndReloginPreservesIsolatedRoomProfiles() {
        // User A completes onboarding with Telugu
        AccessibilityProfileEntity userA = AccessibilityProfileEntity.createDefault("userA");
        userA.preferredLanguage = PreferredLanguage.TELUGU.getCode();
        userA.highContrastEnabled = true;
        userA.onboardingCompleted = true;

        assertEquals("te", SessionLocalePolicy.resolveLocaleTag(true, userA.preferredLanguage));

        // User A logs out -> auth screens reset to English without mutating User A's profile
        assertEquals("en", SessionLocalePolicy.resolveLocaleTag(false, userA.preferredLanguage));
        assertEquals("te", userA.preferredLanguage);
        assertTrue(userA.onboardingCompleted);

        // User B signs up -> clean isolated profile defaults, selects Hindi
        AccessibilityProfileEntity userB = AccessibilityProfileEntity.createDefault("userB");
        userB.preferredLanguage = PreferredLanguage.HINDI.getCode();
        assertEquals("hi", SessionLocalePolicy.resolveLocaleTag(true, userB.preferredLanguage));
        assertFalse(SessionLocalePolicy.isCacheValidForUser(userA.uid, userB.uid));

        // User A logs back in -> Telugu profile still intact and restored
        assertEquals("te", SessionLocalePolicy.resolveLocaleTag(true, userA.preferredLanguage));
    }
}
