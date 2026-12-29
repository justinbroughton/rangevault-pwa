package com.rangevault.domain

import androidx.compose.runtime.staticCompositionLocalOf
import com.rangevault.i18n.AppLocale
import com.rangevault.i18n.L10n
import kotlin.math.abs
import kotlin.math.roundToInt

const val PREF_MEASUREMENT_SYSTEM = "measurement_system"

enum class ActiveUnitSystem {
    IMPERIAL,
    METRIC
}

enum class MeasurementSystem(val storageKey: String) {
    AUTO("auto"),
    IMPERIAL("imperial"),
    METRIC("metric");

    fun resolve(
        regionCode: String,
        languageCode: String = "en",
        osMeasurementSystem: String = ""
    ): ActiveUnitSystem = when (this) {
        IMPERIAL -> ActiveUnitSystem.IMPERIAL
        METRIC -> ActiveUnitSystem.METRIC
        AUTO -> {
            when (osMeasurementSystem.trim().lowercase()) {
                "metric" -> ActiveUnitSystem.METRIC
                "imperial", "us", "uk", "ussystem", "uksystem" -> ActiveUnitSystem.IMPERIAL
                else -> {
                    val region = regionCode.trim().uppercase()
                    when {
                        region in IMPERIAL_REGIONS -> ActiveUnitSystem.IMPERIAL
                        region.isNotEmpty() -> ActiveUnitSystem.METRIC
                        languageCode.trim().lowercase().startsWith("en") -> ActiveUnitSystem.IMPERIAL
                        else -> ActiveUnitSystem.METRIC
                    }
                }
            }
        }
    }

    fun localizedLabel(locale: AppLocale): String = when (this) {
        AUTO -> L10n.str(locale, "units.auto")
        IMPERIAL -> L10n.str(locale, "units.imperial")
        METRIC -> L10n.str(locale, "units.metric")
    }

    companion object {
        private val IMPERIAL_REGIONS = setOf("US", "LR", "MM")

        fun fromStorageKey(raw: String?): MeasurementSystem = when (raw?.trim()?.lowercase()) {
            "imperial" -> IMPERIAL
            "metric" -> METRIC
            else -> AUTO
        }
    }
}

val LocalMeasurementSystem = staticCompositionLocalOf { ActiveUnitSystem.IMPERIAL }

/**
 * Pure presentation/input unit conversion layer.
 * All persisted Firestore records remain canonical (yards, inches, feet, MOA) for zero data migration
 * and 100% cross-device / backward compatibility.
 */
object UnitFormatter {
    const val METERS_PER_YARD = 0.9144
    const val CM_PER_INCH = 2.54
    const val METERS_PER_FOOT = 0.3048
    const val KM_PER_MILE = 1.609344
    const val MOA_PER_MRAD = 3.43774677

    val DISTANCE_PRESETS_IMPERIAL = listOf(3, 5, 7, 10, 15, 25, 50, 100, 200, 300)
    val DISTANCE_PRESETS_METRIC = listOf(5, 7, 10, 15, 25, 50, 100, 200, 300)

    val GEOFENCE_RADII_IMPERIAL_FT = listOf(300, 500, 750, 1000, 1500)
    val GEOFENCE_RADII_METRIC_M = listOf(100, 150, 250, 300, 500)

    fun distancePresetsForSystem(system: ActiveUnitSystem): List<Int> =
        if (system == ActiveUnitSystem.METRIC) DISTANCE_PRESETS_METRIC else DISTANCE_PRESETS_IMPERIAL

    fun geofenceRadiiForSystem(system: ActiveUnitSystem): List<Int> =
        if (system == ActiveUnitSystem.METRIC) GEOFENCE_RADII_METRIC_M else GEOFENCE_RADII_IMPERIAL_FT

    fun distanceUnitShort(system: ActiveUnitSystem): String =
        if (system == ActiveUnitSystem.METRIC) "m" else "yd"

    fun distanceUnitLong(system: ActiveUnitSystem): String =
        if (system == ActiveUnitSystem.METRIC) "meters" else "yards"

    fun groupSizeUnitShort(system: ActiveUnitSystem): String =
        if (system == ActiveUnitSystem.METRIC) "cm" else "in"

    fun angleUnitLabel(system: ActiveUnitSystem): String =
        if (system == ActiveUnitSystem.METRIC) "MRAD" else "MOA"

    fun geofenceUnitShort(system: ActiveUnitSystem): String =
        if (system == ActiveUnitSystem.METRIC) "m" else "ft"

    fun nearbyDistanceUnitShort(system: ActiveUnitSystem): String =
        if (system == ActiveUnitSystem.METRIC) "km" else "mi"

    fun yardsToMeters(yards: Double): Double = yards * METERS_PER_YARD
    fun metersToYards(meters: Double): Double = meters / METERS_PER_YARD

    fun inchesToCm(inches: Double): Double = inches * CM_PER_INCH
    fun cmToInches(cm: Double): Double = cm / CM_PER_INCH

    fun feetToMeters(feet: Double): Double = feet * METERS_PER_FOOT
    fun metersToFeet(meters: Double): Double = meters / METERS_PER_FOOT

    fun milesToKm(miles: Double): Double = miles * KM_PER_MILE

    fun moaToMrad(moa: Double): Double = moa / MOA_PER_MRAD
    fun mradToMoa(mrad: Double): Double = mrad * MOA_PER_MRAD

    fun yardsToDisplayInt(yards: Double, system: ActiveUnitSystem): Int =
        if (system == ActiveUnitSystem.METRIC) yardsToMeters(yards).roundToInt()
        else yards.roundToInt()

    fun displayDistanceToYards(value: Double, system: ActiveUnitSystem): Double =
        if (system == ActiveUnitSystem.METRIC) metersToYards(value) else value

    fun parseDistanceToYards(rawText: String, system: ActiveUnitSystem): Double? {
        val parsed = rawText.trim().replace(',', '.').toDoubleOrNull() ?: return null
        if (parsed <= 0.0) return null
        return displayDistanceToYards(parsed, system)
    }

    fun formatDistance(yards: Double, system: ActiveUnitSystem): String {
        val value = yardsToDisplayInt(yards, system)
        return "$value ${distanceUnitShort(system)}"
    }

    fun formatDistanceNumber(yards: Double, system: ActiveUnitSystem): String =
        yardsToDisplayInt(yards, system).toString()

    fun groupSizeValue(inches: Double, system: ActiveUnitSystem): Double =
        if (system == ActiveUnitSystem.METRIC) inchesToCm(inches) else inches

    fun formatGroupSize(inches: Double, system: ActiveUnitSystem, decimals: Int = 2): String {
        val v = groupSizeValue(inches, system)
        val num = formatDecimal(v, decimals)
        return if (system == ActiveUnitSystem.METRIC) "$num cm" else "$num\""
    }

    fun formatGroupSizeNumber(inches: Double, system: ActiveUnitSystem, decimals: Int = 2): String =
        formatDecimal(groupSizeValue(inches, system), decimals)

    fun angleValue(moa: Double, system: ActiveUnitSystem): Double =
        if (system == ActiveUnitSystem.METRIC) moaToMrad(moa) else moa

    fun formatAngle(moa: Double, system: ActiveUnitSystem, decimals: Int = 2): String {
        val v = angleValue(moa, system)
        val unit = angleUnitLabel(system)
        return "${formatDecimal(v, decimals)} $unit"
    }

    fun formatAngleNumber(moa: Double, system: ActiveUnitSystem, decimals: Int = 2): String =
        formatDecimal(angleValue(moa, system), decimals)

    fun geofenceFeetToDisplay(feet: Int, system: ActiveUnitSystem): Int =
        if (system == ActiveUnitSystem.METRIC) feetToMeters(feet.toDouble()).roundToInt() else feet

    fun geofenceDisplayToFeet(displayValue: Int, system: ActiveUnitSystem): Int =
        if (system == ActiveUnitSystem.METRIC) metersToFeet(displayValue.toDouble()).roundToInt() else displayValue

    fun formatGeofenceRadius(feet: Int, system: ActiveUnitSystem): String {
        val v = geofenceFeetToDisplay(feet, system)
        return "$v ${geofenceUnitShort(system)}"
    }

    fun formatNearbyDistance(miles: Double, system: ActiveUnitSystem, decimals: Int = 1): String {
        val v = if (system == ActiveUnitSystem.METRIC) milesToKm(miles) else miles
        return "${formatDecimal(v, decimals)} ${nearbyDistanceUnitShort(system)}"
    }

    fun formatSmallLength(inches: Double, system: ActiveUnitSystem, decimals: Int = 1): String {
        return if (system == ActiveUnitSystem.METRIC) {
            "${formatDecimal(inchesToCm(inches), decimals)} cm"
        } else {
            "${formatDecimal(inches, decimals)}\""
        }
    }

    fun displaySmallLengthToInches(value: Double, system: ActiveUnitSystem): Double =
        if (system == ActiveUnitSystem.METRIC) cmToInches(value) else value

    fun inchesToDisplaySmallLength(inches: Double, system: ActiveUnitSystem): Double =
        if (system == ActiveUnitSystem.METRIC) inchesToCm(inches) else inches

    fun formatDecimal(value: Double, decimals: Int = 2): String {
        val safeDec = decimals.coerceIn(0, 4)
        if (!value.isFinite()) return if (safeDec == 0) "0" else "0." + "0".repeat(safeDec)
        var scale = 1L
        repeat(safeDec) { scale *= 10L }
        val rounded = kotlin.math.round(value * scale).toLong()
        val neg = rounded < 0
        val absVal = abs(rounded)
        val whole = absVal / scale
        if (safeDec == 0) return if (neg) "-$whole" else "$whole"
        val frac = (absVal % scale).toString().padStart(safeDec, '0')
        return if (neg) "-$whole.$frac" else "$whole.$frac"
    }
}
