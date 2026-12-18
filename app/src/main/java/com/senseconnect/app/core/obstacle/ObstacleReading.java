package com.senseconnect.app.core.obstacle;

import androidx.annotation.NonNull;

/**
 * Immutable sensor reading for obstacle detection & navigation.
 * Explicitly distinguishes real hardware input from simulated test input.
 */
public final class ObstacleReading {

    public enum Direction {
        LEFT,
        CENTER,
        RIGHT
    }

    public enum ProximityZone {
        DANGER,   // <= 60 cm
        WARNING,  // 61 - 120 cm
        CAUTION,  // 121 - 200 cm
        CLEAR     // > 200 cm
    }

    public enum SourceType {
        HARDWARE_ESP32_BLE,
        SIMULATED_TEST
    }

    public final int distanceCm;
    @NonNull
    public final Direction direction;
    @NonNull
    public final ProximityZone zone;
    @NonNull
    public final SourceType sourceType;
    public final long timestampMs;

    public ObstacleReading(
            int distanceCm,
            @NonNull Direction direction,
            @NonNull ProximityZone zone,
            @NonNull SourceType sourceType,
            long timestampMs
    ) {
        this.distanceCm = Math.max(0, distanceCm);
        this.direction = direction;
        this.zone = zone;
        this.sourceType = sourceType;
        this.timestampMs = timestampMs;
    }
}
