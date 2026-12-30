package com.rangevault.domain

import com.rangevault.i18n.AppLocale
import com.rangevault.i18n.L10n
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

    private val defaultPresetKeys: List<String> = listOf(
        "dryfire.preset.draw",
        "dryfire.preset.reload",
        "dryfire.preset.ready",
        "dryfire.preset.wall",
        "dryfire.preset.transition"
    )

    private val presetKeyByLowerName: Map<String, String> by lazy {
        buildMap {
            for (loc in AppLocale.entries) {
                for (key in defaultPresetKeys) {
                    put(L10n.str(loc, key).trim().lowercase(), key)
                }
            }
            defaultDrillPresetsEn.forEachIndexed { idx, label ->
                put(label.trim().lowercase(), defaultPresetKeys[idx])
            }
            defaultDrillPresetsEs.forEachIndexed { idx, label ->
                put(label.trim().lowercase(), defaultPresetKeys[idx])
            }
        }
    }

    /**
     * Maps any of the 5 built-in dry-fire drill preset names (saved in any supported locale)
     * to its localized display label in [locale]. Custom user-entered drill names pass through unchanged.
     */
    fun localizedDrillName(rawName: String, locale: AppLocale): String {
        val key = presetKeyByLowerName[rawName.trim().lowercase()] ?: return rawName
        return L10n.str(locale, key)
    }

    fun defaultDrillPresets(locale: AppLocale): List<String> =
        defaultPresetKeys.map { L10n.str(locale, it) }

    private val wallKeywords = listOf("wall", "pared", "parede", "mur", "wand", "muro", "ściana", "zeď", "muur", "vägg", "vegg", "seinä", "trigger press", "control de gatillo", "abzugskontrolle")
    private val readyOrTransitionKeywords = listOf(
        "ready", "guardia", "pronta", "garde", "bereitschaft", "gotowości", "pohotovosti", "gereed", "färdig", "klar", "valmiudesta",
        "transition", "transición", "transicion", "transição", "zielwechsel", "transizione", "zmiana celów", "přechod", "doelwissel", "målbyte", "maalinvaihto"
    )

    fun defaultLockoutSecForDrill(drillName: String): Double {
        val lower = drillName.lowercase()
        return when {
            wallKeywords.any { it in lower } -> 0.25
            readyOrTransitionKeywords.any { it in lower } -> 0.45
            else -> DRY_FIRE_DEFAULT_LOCKOUT_SEC // 0.80s for Draw to First Shot, Reload Drill, custom drills
        }
    }

    /** True only during the initial draw lockout window after the GO beep; never after the Par beep. */
    fun isWithinDrawLockout(elapsedSec: Double, drawLockoutSec: Double): Boolean =
        elapsedSec < drawLockoutSec

    const val DRY_FIRE_GO_BEEP_HZ = 2400
    const val DRY_FIRE_GO_BEEP_MS = 120
    /** Lower pitch keeps up to the 8th harmonic (6.0 kHz) below the 6.5 kHz HPF cutoff. */
    const val DRY_FIRE_PAR_BEEP_HZ = 750
    const val DRY_FIRE_PAR_BEEP_MS = 220
    /** Covers the 220 ms Par beep plus ~230 ms of room/speaker decay. */
    const val DRY_FIRE_PAR_TAIL_WINDOW_MS = 450L

    /** Only high-frequency GO beeps (>= 2000 Hz) need brief mic blanking; 750 Hz Par beeps stay well below the 6.5 kHz HPF. */
    fun shouldBlankMicForTimerTone(frequencyHz: Int): Boolean =
        frequencyHz >= 2000

    /** True during the active Par beep and its immediate speaker/room decay tail. */
    fun isWithinParTailWindow(elapsedSinceParBeepMs: Long): Boolean =
        elapsedSinceParBeepMs in 0L..DRY_FIRE_PAR_TAIL_WINDOW_MS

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

    const val MIN_SESSION_DURATION_SECONDS = 30L
    const val MAX_SESSION_DURATION_MINUTES = 60

    /**
     * Converts elapsed time inside the Dry-Fire page into billable session minutes:
     * - Under 30 seconds -> 0 (ignores accidental brief opens)
     * - 30 seconds or more -> rounded to nearest minute (minimum 1, capped at 60 minutes / 1 hour)
     */
    fun computeSessionDurationMinutes(elapsedSeconds: Long): Int {
        if (elapsedSeconds < MIN_SESSION_DURATION_SECONDS) return 0
        val rounded = ((elapsedSeconds + 30L) / 60L).toInt()
        return rounded.coerceIn(1, MAX_SESSION_DURATION_MINUTES)
    }

    /** Formats elapsed seconds as MM:SS, capped at 60:00 (1 hour). */
    fun formatElapsedClock(elapsedSeconds: Long): String {
        val capped = elapsedSeconds.coerceIn(0L, MAX_SESSION_DURATION_MINUTES * 60L)
        val mins = capped / 60L
        val secs = capped % 60L
        val mStr = if (mins < 10L) "0$mins" else "$mins"
        val sStr = if (secs < 10L) "0$secs" else "$secs"
        return "$mStr:$sStr"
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
