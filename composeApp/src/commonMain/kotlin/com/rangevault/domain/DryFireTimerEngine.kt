package com.rangevault.domain

import kotlin.math.roundToInt

const val PREF_DRY_FIRE_SENSITIVITY = "dry_fire_mic_sensitivity"

data class DryFireRepResult(
    val repNumber: Int,
    val elapsedSec: Double,
    val beatPar: Boolean?,
    val stoppedByMic: Boolean
)

data class DryFireRunSummary(
    val repCount: Int = 0,
    val bestSec: Double? = null,
    val averageSec: Double? = null,
    val worstSec: Double? = null,
    val beatParCount: Int = 0
)

object DryFireTimerEngine {
    val defaultDrillPresetsEn: List<String> = listOf(
        "Draw to First Shot",
        "Reload Drill",
        "Presentation from Ready",
        "Trigger Press (Wall Drill)",
        "Target Transition"
    )

    val defaultDrillPresetsEs: List<String> = listOf(
        "Desenfunde al primer tiro",
        "Cambio de cargador",
        "Presentación desde guardia",
        "Control de gatillo (pared)",
        "Transición de blancos"
    )

    fun summarizeReps(reps: List<DryFireRepResult>, parTimeSec: Double?): DryFireRunSummary {
        if (reps.isEmpty()) return DryFireRunSummary()
        val times = reps.map { it.elapsedSec }
        val beatCount = if (parTimeSec != null) {
            reps.count { it.elapsedSec <= parTimeSec + 0.005 }
        } else {
            0
        }
        return DryFireRunSummary(
            repCount = reps.size,
            bestSec = round2(times.min()),
            averageSec = round2(times.average()),
            worstSec = round2(times.max()),
            beatParCount = beatCount
        )
    }

    fun formatSeconds(sec: Double): String {
        val clamped = sec.coerceAtLeast(0.0)
        val hundredths = (clamped * 100.0).roundToInt()
        val whole = hundredths / 100
        val frac = hundredths % 100
        val fracStr = if (frac < 10) "0$frac" else "$frac"
        return "$whole.$fracStr"
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
