package com.senseconnect.app.core.obstacle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.senseconnect.app.R;

import java.util.Locale;

/**
 * Pure deterministic guidance engine for R1 (Obstacle Detection & Navigation).
 * Classifies proximity zones, computes avoidance directions, parses ESP32 BLE
 * telemetry packets, throttles repetitive voice alerts, and maps compass heading.
 */
public final class ObstacleGuidanceEngine {

    public static final int DANGER_MAX_CM = 60;
    public static final int WARNING_MAX_CM = 120;
    public static final int CAUTION_MAX_CM = 200;

    private ObstacleGuidanceEngine() {
    }

    @NonNull
    public static ObstacleReading.ProximityZone classifyZone(int distanceCm) {
        if (distanceCm <= DANGER_MAX_CM) {
            return ObstacleReading.ProximityZone.DANGER;
        } else if (distanceCm <= WARNING_MAX_CM) {
            return ObstacleReading.ProximityZone.WARNING;
        } else if (distanceCm <= CAUTION_MAX_CM) {
            return ObstacleReading.ProximityZone.CAUTION;
        }
        return ObstacleReading.ProximityZone.CLEAR;
    }

    @NonNull
    public static ObstacleReading createReading(
            int distanceCm,
            @NonNull ObstacleReading.Direction direction,
            @NonNull ObstacleReading.SourceType sourceType,
            long timestampMs
    ) {
        int clamped = Math.max(0, distanceCm);
        return new ObstacleReading(clamped, direction, classifyZone(clamped), sourceType, timestampMs);
    }

    @StringRes
    public static int getZoneLabelRes(@NonNull ObstacleReading.ProximityZone zone) {
        switch (zone) {
            case DANGER:
                return R.string.obstacle_zone_danger;
            case WARNING:
                return R.string.obstacle_zone_warning;
            case CAUTION:
                return R.string.obstacle_zone_caution;
            case CLEAR:
            default:
                return R.string.obstacle_zone_clear;
        }
    }

    @StringRes
    public static int getDirectionLabelRes(@NonNull ObstacleReading.Direction direction) {
        switch (direction) {
            case LEFT:
                return R.string.obstacle_direction_left;
            case RIGHT:
                return R.string.obstacle_direction_right;
            case CENTER:
            default:
                return R.string.obstacle_direction_center;
        }
    }

    @StringRes
    public static int getAvoidanceSuggestionRes(
            @NonNull ObstacleReading.Direction direction,
            @NonNull ObstacleReading.ProximityZone zone
    ) {
        if (zone == ObstacleReading.ProximityZone.DANGER && direction == ObstacleReading.Direction.CENTER) {
            return R.string.obstacle_suggest_stop;
        }
        switch (direction) {
            case LEFT:
                return R.string.obstacle_suggest_right;
            case RIGHT:
                return R.string.obstacle_suggest_left;
            case CENTER:
            default:
                return R.string.obstacle_suggest_right;
        }
    }

    /**
     * Parses simple ASCII telemetry frames from an ESP32 pendant, e.g.:
     * "DIST:45,DIR:L" | "DIST:110,DIR:C" | "DIST:180,DIR:R" | "DIST:95"
     * Returns null if malformed or missing distance.
     */
    @Nullable
    public static ObstacleReading parseTelemetryPacket(@Nullable String rawPacket, long timestampMs) {
        if (rawPacket == null || rawPacket.trim().isEmpty()) {
            return null;
        }
        Integer distance = null;
        ObstacleReading.Direction direction = ObstacleReading.Direction.CENTER;

        String[] parts = rawPacket.trim().toUpperCase(Locale.ROOT).split("[,;\\s]+");
        for (String part : parts) {
            if (part.startsWith("DIST:")) {
                try {
                    distance = Integer.parseInt(part.substring(5).trim());
                } catch (NumberFormatException ignored) {
                    return null;
                }
            } else if (part.startsWith("DIR:")) {
                String d = part.substring(4).trim();
                if ("L".equals(d) || "LEFT".equals(d)) {
                    direction = ObstacleReading.Direction.LEFT;
                } else if ("R".equals(d) || "RIGHT".equals(d)) {
                    direction = ObstacleReading.Direction.RIGHT;
                } else {
                    direction = ObstacleReading.Direction.CENTER;
                }
            }
        }
        if (distance == null || distance < 0 || distance > 1000) {
            return null;
        }
        return createReading(distance, direction, ObstacleReading.SourceType.HARDWARE_ESP32_BLE, timestampMs);
    }

    /**
     * Prevents audio flooding by announcing immediately on zone escalation or
     * direction change, otherwise waiting at least minIntervalMs.
     */
    public static boolean shouldAnnounce(
            @NonNull ObstacleReading current,
            @Nullable ObstacleReading previous,
            long nowMs,
            long minIntervalMs
    ) {
        if (previous == null) {
            return true;
        }
        if (current.zone != previous.zone) {
            return true;
        }
        if (current.direction != previous.direction
                && current.zone != ObstacleReading.ProximityZone.CLEAR) {
            return true;
        }
        return (nowMs - previous.timestampMs) >= minIntervalMs;
    }

    @StringRes
    public static int azimuthToCardinalRes(int azimuthDegrees) {
        int normalized = ((azimuthDegrees % 360) + 360) % 360;
        if (normalized >= 338 || normalized < 23) {
            return R.string.compass_n;
        } else if (normalized < 68) {
            return R.string.compass_ne;
        } else if (normalized < 113) {
            return R.string.compass_e;
        } else if (normalized < 158) {
            return R.string.compass_se;
        } else if (normalized < 203) {
            return R.string.compass_s;
        } else if (normalized < 248) {
            return R.string.compass_sw;
        } else if (normalized < 293) {
            return R.string.compass_w;
        }
        return R.string.compass_nw;
    }
}
