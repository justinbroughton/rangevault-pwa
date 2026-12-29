package com.rangevault.domain

import com.rangevault.i18n.AppLocale
import com.rangevault.model.TargetMetrics
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UnitFormatterTest {

    @Test
    fun autoResolvesByRegionAndFallbackLanguage() {
        assertEquals(ActiveUnitSystem.IMPERIAL, MeasurementSystem.AUTO.resolve("US", "en"))
        assertEquals(ActiveUnitSystem.IMPERIAL, MeasurementSystem.AUTO.resolve("LR", "en"))
        assertEquals(ActiveUnitSystem.IMPERIAL, MeasurementSystem.AUTO.resolve("MM", "my"))
        assertEquals(ActiveUnitSystem.METRIC, MeasurementSystem.AUTO.resolve("DE", "de"))
        assertEquals(ActiveUnitSystem.METRIC, MeasurementSystem.AUTO.resolve("GB", "en"))
        assertEquals(ActiveUnitSystem.METRIC, MeasurementSystem.AUTO.resolve("CA", "fr"))
        assertEquals(ActiveUnitSystem.IMPERIAL, MeasurementSystem.AUTO.resolve("", "en"))
        assertEquals(ActiveUnitSystem.METRIC, MeasurementSystem.AUTO.resolve("", "es"))
        assertEquals(ActiveUnitSystem.METRIC, MeasurementSystem.METRIC.resolve("US", "en"))
        assertEquals(ActiveUnitSystem.IMPERIAL, MeasurementSystem.IMPERIAL.resolve("DE", "de"))
        // Explicit OS measurement system overrides region heuristic when Auto is selected
        assertEquals(ActiveUnitSystem.METRIC, MeasurementSystem.AUTO.resolve("US", "en", osMeasurementSystem = "metric"))
        assertEquals(ActiveUnitSystem.IMPERIAL, MeasurementSystem.AUTO.resolve("GB", "en", osMeasurementSystem = "imperial"))
        assertEquals(ActiveUnitSystem.IMPERIAL, MeasurementSystem.AUTO.resolve("DE", "de", osMeasurementSystem = "ussystem"))
        assertEquals(ActiveUnitSystem.METRIC, MeasurementSystem.AUTO.resolve("DE", "de", osMeasurementSystem = ""))
    }

    @Test
    fun convertsDistancesGroupSizesAndAnglesAccurately() {
        val m = UnitFormatter.yardsToMeters(100.0)
        assertTrue(abs(m - 91.44) < 0.001)
        assertEquals("100 yd", UnitFormatter.formatDistance(100.0, ActiveUnitSystem.IMPERIAL))
        assertEquals("91 m", UnitFormatter.formatDistance(100.0, ActiveUnitSystem.METRIC))

        // 25 meters stored canonically in yards formats cleanly back to 25 m
        val ydsFor25m = UnitFormatter.metersToYards(25.0)
        assertEquals("25 m", UnitFormatter.formatDistance(ydsFor25m, ActiveUnitSystem.METRIC))

        // Group size: 1.0 in = 2.54 cm
        assertEquals("1.00\"", UnitFormatter.formatGroupSize(1.0, ActiveUnitSystem.IMPERIAL))
        assertEquals("2.54 cm", UnitFormatter.formatGroupSize(1.0, ActiveUnitSystem.METRIC))

        // Angle: 3.43774677 MOA = 1.00 MRAD
        assertEquals("1.00 MRAD", UnitFormatter.formatAngle(UnitFormatter.MOA_PER_MRAD, ActiveUnitSystem.METRIC))
        assertEquals("3.44 MOA", UnitFormatter.formatAngle(UnitFormatter.MOA_PER_MRAD, ActiveUnitSystem.IMPERIAL))

        // Geofence radius: 500 ft ~ 152 m
        assertEquals("500 ft", UnitFormatter.formatGeofenceRadius(500, ActiveUnitSystem.IMPERIAL))
        assertEquals("152 m", UnitFormatter.formatGeofenceRadius(500, ActiveUnitSystem.METRIC))

        // Nearby distance: 50 mi ~ 80 km
        assertEquals("50 mi", UnitFormatter.formatNearbyDistance(50.0, ActiveUnitSystem.IMPERIAL, 0))
        assertEquals("80 km", UnitFormatter.formatNearbyDistance(50.0, ActiveUnitSystem.METRIC, 0))
    }

    @Test
    fun formatPoiSummaryAndOpticClicksHonorMetricAndLocale() {
        val metrics = TargetMetrics(
            shotCount = 5,
            poiOffsetXIn = -1.0,
            poiOffsetYIn = 1.0,
            poiOffsetXMoa = -3.43775,
            poiOffsetYMoa = 3.43775,
            elevationClicks = -14,
            windageClicks = 14,
            opticClickMoa = 0.25
        )
        val enMetric = TargetAnalyzer.formatPoiSummary(metrics, AppLocale.EN, ActiveUnitSystem.METRIC)
        assertEquals("2.54 cm High, 2.54 cm Left", enMetric)

        val clicksMetric = TargetAnalyzer.formatOpticClicks(metrics, AppLocale.EN, ActiveUnitSystem.METRIC)
        assertTrue(clicksMetric.contains("10 Down"), "Expected ~10 Down clicks for -1.0 MRAD, got: $clicksMetric")
        assertTrue(clicksMetric.contains("10 Right"), "Expected ~10 Right clicks for +1.0 MRAD, got: $clicksMetric")
        assertTrue(clicksMetric.contains("0.10 MRAD"), "Expected 0.10 MRAD note, got: $clicksMetric")
    }
}
