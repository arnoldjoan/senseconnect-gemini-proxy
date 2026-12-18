package com.senseconnect.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.senseconnect.app.core.obstacle.ObstacleGuidanceEngine;
import com.senseconnect.app.core.obstacle.ObstacleReading;

import org.junit.Test;

public class ObstacleGuidanceEngineTest {

    @Test
    public void classifiesDistanceZonesAccurately() {
        assertEquals(ObstacleReading.ProximityZone.DANGER, ObstacleGuidanceEngine.classifyZone(30));
        assertEquals(ObstacleReading.ProximityZone.DANGER, ObstacleGuidanceEngine.classifyZone(60));
        assertEquals(ObstacleReading.ProximityZone.WARNING, ObstacleGuidanceEngine.classifyZone(95));
        assertEquals(ObstacleReading.ProximityZone.CAUTION, ObstacleGuidanceEngine.classifyZone(160));
        assertEquals(ObstacleReading.ProximityZone.CLEAR, ObstacleGuidanceEngine.classifyZone(250));
    }

    @Test
    public void computesAvoidanceDirectionsSafely() {
        assertEquals(
                R.string.obstacle_suggest_right,
                ObstacleGuidanceEngine.getAvoidanceSuggestionRes(
                        ObstacleReading.Direction.LEFT, ObstacleReading.ProximityZone.WARNING)
        );
        assertEquals(
                R.string.obstacle_suggest_left,
                ObstacleGuidanceEngine.getAvoidanceSuggestionRes(
                        ObstacleReading.Direction.RIGHT, ObstacleReading.ProximityZone.DANGER)
        );
        assertEquals(
                R.string.obstacle_suggest_stop,
                ObstacleGuidanceEngine.getAvoidanceSuggestionRes(
                        ObstacleReading.Direction.CENTER, ObstacleReading.ProximityZone.DANGER)
        );
    }

    @Test
    public void parsesValidAndMalformedBleTelemetryPackets() {
        ObstacleReading leftDanger = ObstacleGuidanceEngine.parseTelemetryPacket("DIST:45,DIR:L", 1000L);
        assertNotNull(leftDanger);
        assertEquals(45, leftDanger.distanceCm);
        assertEquals(ObstacleReading.Direction.LEFT, leftDanger.direction);
        assertEquals(ObstacleReading.ProximityZone.DANGER, leftDanger.zone);
        assertEquals(ObstacleReading.SourceType.HARDWARE_ESP32_BLE, leftDanger.sourceType);

        ObstacleReading defaultCenter = ObstacleGuidanceEngine.parseTelemetryPacket("DIST:140", 1000L);
        assertNotNull(defaultCenter);
        assertEquals(ObstacleReading.Direction.CENTER, defaultCenter.direction);
        assertEquals(ObstacleReading.ProximityZone.CAUTION, defaultCenter.zone);

        assertNull(ObstacleGuidanceEngine.parseTelemetryPacket("", 1000L));
        assertNull(ObstacleGuidanceEngine.parseTelemetryPacket("DIST:abc", 1000L));
        assertNull(ObstacleGuidanceEngine.parseTelemetryPacket("DIST:-10", 1000L));
        assertNull(ObstacleGuidanceEngine.parseTelemetryPacket("BAT:90", 1000L));
    }

    @Test
    public void throttlesIdenticalAlertsAndEscalatesImmediatelyOnZoneChange() {
        ObstacleReading prev = ObstacleGuidanceEngine.createReading(
                150, ObstacleReading.Direction.CENTER, ObstacleReading.SourceType.SIMULATED_TEST, 1000L);
        ObstacleReading sameZoneSoon = ObstacleGuidanceEngine.createReading(
                145, ObstacleReading.Direction.CENTER, ObstacleReading.SourceType.SIMULATED_TEST, 1500L);
        ObstacleReading dangerNow = ObstacleGuidanceEngine.createReading(
                40, ObstacleReading.Direction.CENTER, ObstacleReading.SourceType.SIMULATED_TEST, 1500L);
        ObstacleReading sameZoneLater = ObstacleGuidanceEngine.createReading(
                145, ObstacleReading.Direction.CENTER, ObstacleReading.SourceType.SIMULATED_TEST, 4000L);

        assertFalse(ObstacleGuidanceEngine.shouldAnnounce(sameZoneSoon, prev, 1500L, 2500L));
        assertTrue(ObstacleGuidanceEngine.shouldAnnounce(dangerNow, prev, 1500L, 2500L));
        assertTrue(ObstacleGuidanceEngine.shouldAnnounce(sameZoneLater, prev, 4000L, 2500L));
    }

    @Test
    public void mapsCompassAzimuthToCardinals() {
        assertEquals(R.string.compass_n, ObstacleGuidanceEngine.azimuthToCardinalRes(0));
        assertEquals(R.string.compass_n, ObstacleGuidanceEngine.azimuthToCardinalRes(355));
        assertEquals(R.string.compass_e, ObstacleGuidanceEngine.azimuthToCardinalRes(90));
        assertEquals(R.string.compass_s, ObstacleGuidanceEngine.azimuthToCardinalRes(180));
        assertEquals(R.string.compass_w, ObstacleGuidanceEngine.azimuthToCardinalRes(270));
    }
}
