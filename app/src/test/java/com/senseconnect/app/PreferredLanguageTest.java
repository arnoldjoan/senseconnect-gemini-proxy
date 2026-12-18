package com.senseconnect.app;

import static org.junit.Assert.assertEquals;

import com.senseconnect.app.core.accessibility.PreferredLanguage;

import org.junit.Test;

public class PreferredLanguageTest {

    @Test
    public void supportsTeluguHindiAndEnglishCodesAndLocales() {
        assertEquals(PreferredLanguage.TELUGU, PreferredLanguage.fromCode("te"));
        assertEquals("te", PreferredLanguage.TELUGU.toLocale().getLanguage());

        assertEquals(PreferredLanguage.HINDI, PreferredLanguage.fromCode("hi"));
        assertEquals("hi", PreferredLanguage.HINDI.toLocale().getLanguage());

        assertEquals(PreferredLanguage.ENGLISH, PreferredLanguage.fromCode("en"));
        assertEquals("en", PreferredLanguage.ENGLISH.toLocale().getLanguage());

        assertEquals(PreferredLanguage.SYSTEM, PreferredLanguage.fromCode("invalid"));
        assertEquals(PreferredLanguage.SYSTEM, PreferredLanguage.fromCode(null));
    }
}
