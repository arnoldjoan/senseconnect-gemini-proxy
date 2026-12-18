package com.senseconnect.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.senseconnect.app.core.ai.ActionRouteDecision;
import com.senseconnect.app.core.ai.AiAssistantResponse;
import com.senseconnect.app.core.ai.AiResponseParser;
import com.senseconnect.app.core.ai.AiTurn;
import com.senseconnect.app.core.ai.AssistantAction;
import com.senseconnect.app.core.ai.AssistantActionRouter;
import com.senseconnect.app.core.ai.ConversationStateManager;
import com.senseconnect.app.core.ai.GeminiProxyClient;
import com.senseconnect.app.core.security.UserRole;

import org.junit.Test;

import java.util.Collections;

public class AiVoiceAssistantTest {

    @Test
    public void parsesValidAndCodeFencedStructuredJsonResponses() {
        String raw = "```json\n"
                + "{\"spokenResponse\":\"Opening Vision Assist to read your document.\","
                + "\"action\":\"VISION_READ_DOCUMENT\","
                + "\"parameters\":{},"
                + "\"requiresConfirmation\":false,"
                + "\"needsClarification\":false}\n"
                + "```";

        AiAssistantResponse parsed = AiResponseParser.parse(raw);
        assertNotNull(parsed);
        assertEquals(AssistantAction.VISION_READ_DOCUMENT, parsed.action);
        assertEquals("Opening Vision Assist to read your document.", parsed.spokenResponse);
        assertFalse(parsed.requiresConfirmation);
        assertFalse(parsed.needsClarification);

        assertNull(AiResponseParser.parse(""));
        assertNull(AiResponseParser.parse("not-valid-json"));
        assertNull(AiResponseParser.parse("{\"action\":\"OPEN_VISION\"}")); // missing spokenResponse
    }

    @Test
    public void rejectsUnknownOrArbitraryActionsOutsideAllowlist() {
        String raw = "{\"spokenResponse\":\"Running system command.\","
                + "\"action\":\"EXECUTE_SHELL_COMMAND\","
                + "\"parameters\":{},"
                + "\"requiresConfirmation\":false,"
                + "\"needsClarification\":false}";

        AiAssistantResponse parsed = AiResponseParser.parse(raw);
        assertNotNull(parsed);
        assertNull(parsed.action);

        ActionRouteDecision decision = AssistantActionRouter.evaluate(parsed, UserRole.PRIMARY_USER);
        assertEquals(ActionRouteDecision.Status.REJECTED_UNKNOWN_ACTION, decision.status);
    }

    @Test
    public void enforcesRbacForCaregiverAcrossCameraMicSosAndSettings() {
        String[] restrictedActions = new String[]{
                "VISION_READ_DOCUMENT",
                "OPEN_COMMUNICATION_STT",
                "PREPARE_SOS",
                "SEND_EMERGENCY_MESSAGE",
                "MANAGE_EMERGENCY_CONTACTS",
                "CHANGE_LANGUAGE",
                "TOGGLE_HIGH_CONTRAST"
        };

        for (String actionName : restrictedActions) {
            AiAssistantResponse resp = new AiAssistantResponse(
                    "Executing " + actionName,
                    actionName,
                    AssistantAction.fromWireName(actionName),
                    Collections.singletonMap("language", "te"),
                    false,
                    false
            );
            ActionRouteDecision decision = AssistantActionRouter.evaluate(resp, UserRole.CAREGIVER);
            assertEquals("Caregiver must be denied " + actionName,
                    ActionRouteDecision.Status.DENIED_BY_RBAC, decision.status);
        }

        // Caregiver IS allowed to view emergency contacts and return to dashboard
        AiAssistantResponse viewContacts = new AiAssistantResponse(
                "Showing emergency contacts.",
                "SHOW_EMERGENCY_CONTACTS",
                AssistantAction.SHOW_EMERGENCY_CONTACTS,
                null,
                false,
                false
        );
        assertEquals(ActionRouteDecision.Status.EXECUTE_NOW,
                AssistantActionRouter.evaluate(viewContacts, UserRole.CAREGIVER).status);
    }

    @Test
    public void sensitiveActionsAlwaysRequireExplicitConfirmation() {
        AssistantAction[] sensitive = new AssistantAction[]{
                AssistantAction.PREPARE_SOS,
                AssistantAction.SEND_EMERGENCY_MESSAGE,
                AssistantAction.MANAGE_EMERGENCY_CONTACTS,
                AssistantAction.CHANGE_ACCOUNT_ROLE
        };
        for (AssistantAction action : sensitive) {
            AiAssistantResponse resp = new AiAssistantResponse(
                    "Please confirm this sensitive action.",
                    action.getWireName(),
                    action,
                    null,
                    false, // Router must STILL enforce explicit confirmation!
                    false
            );
            ActionRouteDecision decision = AssistantActionRouter.evaluate(resp, UserRole.PRIMARY_USER);
            assertEquals("Confirmation required for " + action,
                    ActionRouteDecision.Status.NEEDS_CONFIRMATION, decision.status);
            assertEquals(action, decision.action);
        }

        assertEquals(Boolean.TRUE, AssistantActionRouter.parseConfirmationReply("yes"));
        assertEquals(Boolean.TRUE, AssistantActionRouter.parseConfirmationReply("confirm"));
        assertEquals(Boolean.TRUE, AssistantActionRouter.parseConfirmationReply("हाँ"));
        assertEquals(Boolean.TRUE, AssistantActionRouter.parseConfirmationReply("అవును"));
        assertEquals(Boolean.FALSE, AssistantActionRouter.parseConfirmationReply("no"));
        assertEquals(Boolean.FALSE, AssistantActionRouter.parseConfirmationReply("cancel"));
        assertEquals(Boolean.FALSE, AssistantActionRouter.parseConfirmationReply("వద్దు"));
        assertNull(AssistantActionRouter.parseConfirmationReply("maybe later"));
    }

    @Test
    public void validatesChangeLanguageParametersForTeluguHindiAndEnglish() {
        AiAssistantResponse teluguReq = new AiAssistantResponse(
                "Changing language to Telugu.",
                "CHANGE_LANGUAGE",
                AssistantAction.CHANGE_LANGUAGE,
                Collections.singletonMap("language", "Telugu"),
                false,
                false
        );
        ActionRouteDecision decision = AssistantActionRouter.evaluate(teluguReq, UserRole.PRIMARY_USER);
        assertEquals(ActionRouteDecision.Status.EXECUTE_NOW, decision.status);
        assertEquals("te", decision.validatedParameters.get("language"));

        AiAssistantResponse invalidLang = new AiAssistantResponse(
                "Changing language.",
                "CHANGE_LANGUAGE",
                AssistantAction.CHANGE_LANGUAGE,
                Collections.singletonMap("language", "klingon"),
                false,
                false
        );
        assertEquals(ActionRouteDecision.Status.REJECTED_INVALID_PARAMETERS,
                AssistantActionRouter.evaluate(invalidLang, UserRole.PRIMARY_USER).status);
    }

    @Test
    public void handlesAmbiguousClarificationWithoutExecutingAction() {
        AiAssistantResponse ambiguous = new AiAssistantResponse(
                "Did you want to open Vision Assist or Obstacle Navigation?",
                "OPEN_VISION",
                AssistantAction.OPEN_VISION,
                null,
                false,
                true
        );
        ActionRouteDecision decision = AssistantActionRouter.evaluate(ambiguous, UserRole.PRIMARY_USER);
        assertEquals(ActionRouteDecision.Status.NEEDS_CLARIFICATION, decision.status);
        assertEquals(AssistantAction.NONE, decision.action);
    }

    @Test
    public void enforcesHttpsForRemoteProxyUrlsAndAllowsLocalhostDev() {
        assertTrue(GeminiProxyClient.isAllowedEndpointUrl("https://api.senseconnect.example/api/assistant"));
        assertTrue(GeminiProxyClient.isAllowedEndpointUrl("http://10.0.2.2:8787/api/assistant"));
        assertTrue(GeminiProxyClient.isAllowedEndpointUrl("http://localhost:8787/api/assistant"));
        assertFalse(GeminiProxyClient.isAllowedEndpointUrl("http://insecure.example.com/api/assistant"));
        assertFalse(GeminiProxyClient.isAllowedEndpointUrl("ftp://example.com/api"));
        assertFalse(GeminiProxyClient.isAllowedEndpointUrl(""));
        assertFalse(GeminiProxyClient.isAllowedEndpointUrl(null));
    }

    @Test
    public void managesConversationStateAndBoundsHistory() {
        ConversationStateManager manager = new ConversationStateManager();
        assertEquals(ConversationStateManager.AssistantState.IDLE, manager.getState());
        assertFalse(manager.isMuted());

        manager.setMuted(true);
        assertTrue(manager.isMuted());

        for (int i = 0; i < 20; i++) {
            manager.addTurn(AiTurn.Role.USER, "Turn " + i, i * 1000L);
        }
        assertEquals(16, manager.getHistory().size());
        assertEquals("Turn 4", manager.getHistory().get(0).text);

        ActionRouteDecision confirm = new ActionRouteDecision(
                ActionRouteDecision.Status.NEEDS_CONFIRMATION,
                AssistantAction.PREPARE_SOS,
                "Confirm SOS?",
                null
        );
        manager.setPendingConfirmation(confirm);
        assertEquals(ConversationStateManager.AssistantState.AWAITING_CONFIRMATION, manager.getState());

        manager.clearPendingConfirmation();
        assertNull(manager.getPendingConfirmation());
        assertEquals(ConversationStateManager.AssistantState.IDLE, manager.getState());
    }
}
