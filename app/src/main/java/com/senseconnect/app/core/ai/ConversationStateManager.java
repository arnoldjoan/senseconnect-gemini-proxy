package com.senseconnect.app.core.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure state machine managing voice assistant lifecycle, listening/thinking/speaking
 * states, bounded conversation history, mute state, and pending confirmations.
 */
public class ConversationStateManager {

    public enum AssistantState {
        IDLE,
        LISTENING,
        THINKING,
        SPEAKING,
        AWAITING_CONFIRMATION,
        ERROR
    }

    private static final int MAX_HISTORY_TURNS = 16;

    private AssistantState state = AssistantState.IDLE;
    private boolean muted = false;
    @Nullable
    private ActionRouteDecision pendingConfirmation;
    private final List<AiTurn> history = new ArrayList<>();

    @NonNull
    public AssistantState getState() {
        return state;
    }

    public void setState(@NonNull AssistantState newState) {
        this.state = newState;
    }

    public boolean isMuted() {
        return muted;
    }

    public void setMuted(boolean muted) {
        this.muted = muted;
    }

    @Nullable
    public ActionRouteDecision getPendingConfirmation() {
        return pendingConfirmation;
    }

    public void setPendingConfirmation(@Nullable ActionRouteDecision decision) {
        this.pendingConfirmation = decision;
        if (decision != null) {
            this.state = AssistantState.AWAITING_CONFIRMATION;
        }
    }

    public void clearPendingConfirmation() {
        this.pendingConfirmation = null;
        if (this.state == AssistantState.AWAITING_CONFIRMATION) {
            this.state = AssistantState.IDLE;
        }
    }

    public void addTurn(@NonNull AiTurn.Role role, @NonNull String text, long timestampMs) {
        if (text.trim().isEmpty()) {
            return;
        }
        history.add(new AiTurn(role, text.trim(), timestampMs));
        while (history.size() > MAX_HISTORY_TURNS) {
            history.remove(0);
        }
    }

    @NonNull
    public List<AiTurn> getHistory() {
        return Collections.unmodifiableList(history);
    }

    public void clearHistory() {
        history.clear();
        pendingConfirmation = null;
        state = AssistantState.IDLE;
    }
}
