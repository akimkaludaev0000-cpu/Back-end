package com.example.demo.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GeoUtilsTest {

    @Test
    void samePointIsZero() {
        assertEquals(0.0, GeoUtils.distanceMeters(42.8746, 74.5698, 42.8746, 74.5698), 1e-9);
    }

    @Test
    void oneThousandthOfLatitudeIsAbout111Meters() {
        double d = GeoUtils.distanceMeters(42.8746, 74.5698, 42.8756, 74.5698);
        assertEquals(111.2, d, 0.5);
    }

    @Test
    void thirtyMeterRadiusSeparatesNearAndFar() {
        // 0.00020° широты ≈ 22 м (внутри радиуса), 0.00040° ≈ 44 м (снаружи)
        assertTrue(GeoUtils.distanceMeters(42.8746, 74.5698, 42.87480, 74.5698) <= 30);
        assertTrue(GeoUtils.distanceMeters(42.8746, 74.5698, 42.87500, 74.5698) > 30);
    }
}
