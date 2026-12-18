package com.senseconnect.app.core.ai;

import androidx.annotation.NonNull;

/**
 * Single immutable message in the voice assistant conversation transcript.
 */
public final class AiTurn {

    public enum Role {
        USER,
        ASSISTANT,
        SYSTEM
    }

    @NonNull
    public final Role role;
    @NonNull
    public final String text;
    public final long timestampMs;

    public AiTurn(@NonNull Role role, @NonNull String text, long timestampMs) {
        this.role = role;
        this.text = text;
        this.timestampMs = timestampMs;
    }
}
