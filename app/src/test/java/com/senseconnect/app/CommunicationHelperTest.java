package com.senseconnect.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.speech.SpeechRecognizer;

import com.senseconnect.app.core.accessibility.PreferredLanguage;
import com.senseconnect.app.core.communication.CommunicationHelper;

import org.junit.Test;

public class CommunicationHelperTest {

    @Test
    public void mapsPreferredLanguagesToSpeechLocaleTagsIncludingTeluguAndHindi() {
        assertEquals("te-IN", CommunicationHelper.toSpeechLocaleTag(PreferredLanguage.TELUGU));
        assertEquals("hi-IN", CommunicationHelper.toSpeechLocaleTag(PreferredLanguage.HINDI));
        assertEquals("en-US", CommunicationHelper.toSpeechLocaleTag(PreferredLanguage.ENGLISH));
        assertEquals("es-ES", CommunicationHelper.toSpeechLocaleTag(PreferredLanguage.SPANISH));
        assertEquals("fr-FR", CommunicationHelper.toSpeechLocaleTag(PreferredLanguage.FRENCH));
    }

    @Test
    public void mapsSpeechRecognizerErrorsToAccessibleMessages() {
        assertEquals(R.string.comm_stt_error_no_match,
                CommunicationHelper.mapSpeechErrorRes(SpeechRecognizer.ERROR_NO_MATCH));
        assertEquals(R.string.comm_stt_error_network,
                CommunicationHelper.mapSpeechErrorRes(SpeechRecognizer.ERROR_NETWORK));
        assertEquals(R.string.comm_stt_error_audio,
                CommunicationHelper.mapSpeechErrorRes(SpeechRecognizer.ERROR_AUDIO));
        assertEquals(R.string.comm_stt_error_generic,
                CommunicationHelper.mapSpeechErrorRes(SpeechRecognizer.ERROR_SERVER));
    }

    @Test
    public void providesPracticalSignCommunicationCards() {
        assertFalse(CommunicationHelper.getSignCards().isEmpty());
        assertEquals(6, CommunicationHelper.getSignCards().size());
    }
}
