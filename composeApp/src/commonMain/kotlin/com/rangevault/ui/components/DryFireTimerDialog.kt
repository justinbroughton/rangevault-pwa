package com.rangevault.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rangevault.domain.DRY_FIRE_DEFAULT_LOCKOUT_SEC
import com.rangevault.domain.DryFireAcousticEngine
import com.rangevault.domain.DryFireClickModel
import com.rangevault.domain.DryFireDetectorMode
import com.rangevault.domain.DryFireDiagnosticsBuffer
import com.rangevault.domain.DryFireRepResult
import com.rangevault.domain.DryFireReportEvent
import com.rangevault.domain.DryFireTimerEngine
import com.rangevault.domain.FirearmClickClass
import com.rangevault.domain.PREF_DRY_FIRE_DETECTOR_MODE
import com.rangevault.domain.PREF_DRY_FIRE_LOCKOUT_SEC
import com.rangevault.domain.PREF_DRY_FIRE_SENSITIVITY
import com.rangevault.i18n.LocalIsSpanish
import com.rangevault.i18n.tr
import com.rangevault.model.Firearm
import com.rangevault.platform.PlatformBridge
import com.rangevault.ui.TestTags
import com.rangevault.ui.enableTestTagsAsResourceId
import com.rangevault.ui.icons.RangeIcons
import com.rangevault.ui.theme.RangeColors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.time.TimeSource

private const val PREF_DRY_FIRE_MIC_ENABLED = "dry_fire_mic_enabled"

private enum class DryFirePhase {
    IDLE,
    STANDBY,
    RUNNING,
    REST,
    DONE
}

data class DryFireSavedString(
    val id: String,
    val firearm: Firearm?,
    val drillName: String,
    val repTimesSec: List<Double>,
    val parTimeSec: Double?,
    val notes: String?
)

data class DryFireTimerCompletedResult(
    val strings: List<DryFireSavedString>,
    val durationMinutes: Int
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DryFireTimerDialog(
    firearms: List<Firearm>,
    initialFirearmId: String? = null,
    saveButtonLabel: String? = null,
    dryFireModelBetaEnabled: Boolean = false,
    isSignedInForCloudReport: Boolean = false,
    onDismiss: (elapsedMinutes: Int, firearm: Firearm?) -> Unit,
    onSaveResult: (DryFireTimerCompletedResult) -> Unit,
    onSaveFirearm: (Firearm) -> Unit = {}
) {
    val isEs = LocalIsSpanish.current
    val activeFirearms = remember(firearms) { firearms.filter { it.isActive } }
    val presets = if (isEs) DryFireTimerEngine.defaultDrillPresetsEs else DryFireTimerEngine.defaultDrillPresetsEn

    var drillName by remember { mutableStateOf(presets.first()) }
    var selectedFirearmId by remember {
        mutableStateOf(
            initialFirearmId
                ?: activeFirearms.firstOrNull { it.isDefault }?.id
                ?: activeFirearms.firstOrNull()?.id
        )
    }
    var firearmMenuOpen by remember { mutableStateOf(false) }

    var targetReps by remember { mutableIntStateOf(5) }
    var randomDelay by remember { mutableStateOf(true) }
    var parTimeEnabled by remember { mutableStateOf(true) }
    var parTimeText by remember { mutableStateOf("1.50") }
    var restSeconds by remember { mutableIntStateOf(4) }

    var micEnabled by remember {
        mutableStateOf(PlatformBridge.getLocalBoolPref(PREF_DRY_FIRE_MIC_ENABLED, true))
    }
    var micTuningExpanded by remember { mutableStateOf(false) }
    var micSensitivity by remember {
        val saved = PlatformBridge.getLocalStringPref(PREF_DRY_FIRE_SENSITIVITY, "0.65").toFloatOrNull() ?: 0.65f
        mutableFloatStateOf(saved.coerceIn(0f, 1f))
    }
    var drawLockoutSec by remember {
        val saved = PlatformBridge.getLocalStringPref(PREF_DRY_FIRE_LOCKOUT_SEC, DRY_FIRE_DEFAULT_LOCKOUT_SEC.toString())
            .toDoubleOrNull() ?: DRY_FIRE_DEFAULT_LOCKOUT_SEC
        mutableStateOf(saved.coerceIn(0.25, 1.2))
    }
    var micTestActive by remember { mutableStateOf(false) }
    var autoCalActive by remember { mutableStateOf(false) }
    val autoCalClicks = remember { mutableStateListOf<com.rangevault.domain.AcousticSpikeEvent>() }
    var autoCalLastClickMark by remember { mutableStateOf<TimeSource.Monotonic.ValueTimeMark?>(null) }
    var autoCalCooldownToken by remember { mutableIntStateOf(0) }
    val latestAutoCalActive by rememberUpdatedState(autoCalActive)
    val latestAutoCalLastClickMark by rememberUpdatedState(autoCalLastClickMark)
    var micLevel by remember { mutableFloatStateOf(0f) }
    var micError by remember { mutableStateOf<String?>(null) }
    var lastTestClickFlash by remember { mutableStateOf(false) }
    var lastDiagnosticText by remember { mutableStateOf<String?>(null) }
    var lastDiagnosticAccepted by remember { mutableStateOf<Boolean?>(null) }
    var lastShadowText by remember { mutableStateOf<String?>(null) }
    var lastShadowDisagrees by remember { mutableStateOf(false) }
    var detectorMode by remember {
        val saved = PlatformBridge.getLocalStringPref(PREF_DRY_FIRE_DETECTOR_MODE, DryFireDetectorMode.CLASSIC_RULES.storageKey)
        mutableStateOf(DryFireDetectorMode.fromStorageKey(saved))
    }
    val effectiveDetectorMode = if (dryFireModelBetaEnabled) detectorMode else DryFireDetectorMode.CLASSIC_RULES

    fun setMicMode(enabled: Boolean) {
        micEnabled = enabled
        PlatformBridge.setLocalBoolPref(PREF_DRY_FIRE_MIC_ENABLED, enabled)
        if (!enabled) {
            autoCalActive = false
            autoCalLastClickMark = null
            autoCalClicks.clear()
            micTestActive = false
            micTuningExpanded = false
            PlatformBridge.stopDryFireMicListener()
        }
    }
    val latestEffectiveDetectorMode by rememberUpdatedState(effectiveDetectorMode)

    // Guided click report modal state (numbers only, zero audio)
    var showClickReportDialog by remember { mutableStateOf(false) }
    var guidedReportStep by remember { mutableStateOf(GuidedReportStep.INTRO) }
    var guidedStepPhase by remember { mutableStateOf(GuidedStepPhase.READY) }
    val guidedClicks = remember { mutableStateListOf<DryFireReportEvent>() }
    val guidedHolster = remember { mutableStateListOf<DryFireReportEvent>() }
    var guidedHolsterSkipped by remember { mutableStateOf(false) }
    val guidedSafety = remember { mutableStateListOf<DryFireReportEvent>() }
    var guidedSafetySkipped by remember { mutableStateOf(false) }
    var guidedLastClickMark by remember { mutableStateOf<TimeSource.Monotonic.ValueTimeMark?>(null) }
    var guidedLastHolsterMark by remember { mutableStateOf<TimeSource.Monotonic.ValueTimeMark?>(null) }
    var guidedLastSafetyMark by remember { mutableStateOf<TimeSource.Monotonic.ValueTimeMark?>(null) }
    var guidedGetReadyToken by remember { mutableIntStateOf(0) }
    var guidedGetReadyCountdownSec by remember { mutableIntStateOf(0) }
    var guidedCooldownToken by remember { mutableIntStateOf(0) }
    var guidedResetCountdownSec by remember { mutableIntStateOf(0) }
    val latestShowClickReportDialog by rememberUpdatedState(showClickReportDialog)
    val latestGuidedReportStep by rememberUpdatedState(guidedReportStep)
    val latestGuidedStepPhase by rememberUpdatedState(guidedStepPhase)
    val latestGuidedResetCountdownSec by rememberUpdatedState(guidedResetCountdownSec)
    val latestGuidedLastClickMark by rememberUpdatedState(guidedLastClickMark)
    val latestGuidedLastHolsterMark by rememberUpdatedState(guidedLastHolsterMark)
    val latestGuidedLastSafetyMark by rememberUpdatedState(guidedLastSafetyMark)
    var testClickCount by remember { mutableIntStateOf(0) }
    var safetyConfirmed by remember { mutableStateOf(false) }
    var showSafetyDialog by remember { mutableStateOf(false) }
    var pendingAfterSafety by remember { mutableStateOf<(() -> Unit)?>(null) }

    var phase by remember { mutableStateOf(DryFirePhase.IDLE) }
    var currentRep by remember { mutableIntStateOf(1) }
    var liveElapsedSec by remember { mutableStateOf(0.0) }
    var restRemainingSec by remember { mutableIntStateOf(0) }
    var parBeepedThisRep by remember { mutableStateOf(false) }
    var parBeepMark by remember { mutableStateOf<TimeSource.Monotonic.ValueTimeMark?>(null) }
    var runStartedMark by remember { mutableStateOf<TimeSource.Monotonic.ValueTimeMark?>(null) }
    var repStartedMark by remember { mutableStateOf<TimeSource.Monotonic.ValueTimeMark?>(null) }
    val completedReps = remember { mutableStateListOf<DryFireRepResult>() }
    val savedStrings = remember { mutableStateListOf<DryFireSavedString>() }
    var lastStringFeedback by remember { mutableStateOf<String?>(null) }
    var showUnsavedStringsCloseDialog by remember { mutableStateOf(false) }
    var runToken by remember { mutableIntStateOf(0) }

    // Entry-to-exit session duration clock (keeps running on screen dim/lock, capped at 1 hour)
    val sessionEnteredMark = remember { TimeSource.Monotonic.markNow() }
    var sessionElapsedSec by remember { mutableStateOf(0L) }
    var exitCommitted by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            sessionElapsedSec = sessionEnteredMark.elapsedNow().inWholeSeconds
            delay(1000L)
        }
    }

    fun currentBillableMinutes(): Int =
        DryFireTimerEngine.computeSessionDurationMinutes(sessionEnteredMark.elapsedNow().inWholeSeconds)

    fun dismissWithElapsed() {
        if (exitCommitted) return
        exitCommitted = true
        PlatformBridge.stopDryFireMicListener()
        PlatformBridge.stopTimerAudio()
        val gun = activeFirearms.firstOrNull { it.id == selectedFirearmId }
        onDismiss(currentBillableMinutes(), gun)
    }

    fun requestClose() {
        if (savedStrings.isNotEmpty()) {
            showUnsavedStringsCloseDialog = true
        } else {
            dismissWithElapsed()
        }
    }

    val parsedParSec = if (parTimeEnabled) parTimeText.toDoubleOrNull()?.coerceIn(0.2, 30.0) else null
    val summary = remember(completedReps.toList(), parsedParSec) {
        DryFireTimerEngine.summarizeReps(completedReps.toList(), parsedParSec)
    }

    fun buildActiveStringOrNull(): DryFireSavedString? {
        if (completedReps.isEmpty()) return null
        val gun = activeFirearms.firstOrNull { it.id == selectedFirearmId }
        return DryFireSavedString(
            id = "str-${PlatformBridge.generateUuid().take(8)}",
            firearm = gun,
            drillName = drillName.trim().ifBlank { tr(isEs, "Dry-Fire Par Timer", "Temporizador tiro en seco") },
            repTimesSec = completedReps.map { it.elapsedSec },
            parTimeSec = parsedParSec,
            notes = if (micEnabled) tr(isEs, "Mic click stop", "Detección por micrófono") else tr(isEs, "Par-time-only mode", "Modo solo tiempo Par")
        )
    }

    fun saveCurrentStringToWorkout() {
        val activeStr = buildActiveStringOrNull() ?: return
        savedStrings.add(activeStr)
        completedReps.clear()
        currentRep = 1
        liveElapsedSec = 0.0
        phase = DryFirePhase.IDLE
        lastStringFeedback = tr(
            isEs,
            "Saved string #${savedStrings.size} (${activeStr.drillName}) — ready for next string.",
            "Serie #${savedStrings.size} guardada (${activeStr.drillName}) — listo para la siguiente."
        )
    }

    fun discardCurrentString() {
        completedReps.clear()
        currentRep = 1
        liveElapsedSec = 0.0
        phase = DryFirePhase.IDLE
        lastStringFeedback = tr(
            isEs,
            "String discarded — ready for next string.",
            "Serie descartada — listo para la siguiente."
        )
    }

    fun removeCompletedRepAt(index: Int) {
        if (index !in completedReps.indices) return
        completedReps.removeAt(index)
        // Renumber remaining reps cleanly (1..N)
        val renumbered = completedReps.mapIndexed { i, rep -> rep.copy(repNumber = i + 1) }
        completedReps.clear()
        completedReps.addAll(renumbered)
        if (completedReps.isEmpty()) {
            currentRep = 1
            liveElapsedSec = 0.0
            phase = DryFirePhase.IDLE
        }
    }

    fun commitStringsAndClose(includeActiveReps: Boolean) {
        val toCommit = buildList {
            addAll(savedStrings)
            if (includeActiveReps) {
                buildActiveStringOrNull()?.let { add(it) }
            }
        }
        if (toCommit.isEmpty()) {
            dismissWithElapsed()
            return
        }
        if (exitCommitted) return
        exitCommitted = true
        PlatformBridge.stopDryFireMicListener()
        PlatformBridge.stopTimerAudio()
        onSaveResult(
            DryFireTimerCompletedResult(
                strings = toCommit,
                durationMinutes = currentBillableMinutes()
            )
        )
    }

    // Keep the screen awake while Dry-Fire Timer is open; always clean up audio & wake lock on close
    DisposableEffect(Unit) {
        PlatformBridge.setKeepScreenOn(true)
        onDispose {
            PlatformBridge.setKeepScreenOn(false)
            PlatformBridge.stopDryFireMicListener()
            PlatformBridge.stopTimerAudio()
        }
    }

    fun recordCurrentRep(elapsed: Double, byMic: Boolean) {
        val safeElapsed = elapsed.coerceAtLeast(0.05)
        val beat = parsedParSec?.let { safeElapsed <= it + 0.005 }
        completedReps.add(
            DryFireRepResult(
                repNumber = currentRep,
                elapsedSec = safeElapsed,
                beatPar = beat,
                stoppedByMic = byMic
            )
        )
        liveElapsedSec = safeElapsed
        // Silent instant stop on click (just like real shot timers — avoids any confusing extra beep)
        if (currentRep >= targetReps) {
            phase = DryFirePhase.DONE
            PlatformBridge.stopDryFireMicListener()
        } else {
            currentRep += 1
            phase = DryFirePhase.REST
        }
    }

    val latestPhase by rememberUpdatedState(phase)
    val latestRepStart by rememberUpdatedState(repStartedMark)
    val latestParBeepMark by rememberUpdatedState(parBeepMark)
    val latestDrawLockoutSec by rememberUpdatedState(drawLockoutSec)
    val latestMicTest by rememberUpdatedState(micTestActive)
    val latestIsEs by rememberUpdatedState(isEs)
    val latestMicSensitivity by rememberUpdatedState(micSensitivity)
    val selectedFirearm = activeFirearms.firstOrNull { it.id == selectedFirearmId }
    val autoClickClass = remember(
        selectedFirearm?.id,
        selectedFirearm?.name,
        selectedFirearm?.manufacturer,
        selectedFirearm?.model
    ) {
        DryFireAcousticEngine.classifyFirearm(selectedFirearm)
    }
    val clickClassPrefKey = selectedFirearm?.id?.let { "dry_fire_click_class_$it" }
    var selectedClickClass by remember(selectedFirearm?.id, autoClickClass) {
        val saved = clickClassPrefKey?.let { PlatformBridge.getLocalStringPref(it, "") }
            ?.takeIf { it.isNotBlank() }
            ?.let { raw -> runCatching { FirearmClickClass.valueOf(raw) }.getOrNull() }
        mutableStateOf(saved ?: autoClickClass)
    }
    val latestClickClass by rememberUpdatedState(selectedClickClass)

    fun startMicStream(sensitivity: Float) {
        micError = null
        PlatformBridge.startDryFireMicListener(
            sensitivity = sensitivity,
            onLevel = { lvl -> micLevel = lvl },
            onAcousticSpike = { spike ->
                val activeMode = latestEffectiveDetectorMode
                val inParTailWindow = latestPhase == DryFirePhase.RUNNING &&
                    latestParBeepMark?.let {
                        DryFireTimerEngine.isWithinParTailWindow(it.elapsedNow().inWholeMilliseconds)
                    } == true
                val classicDecision = DryFireAcousticEngine.evaluateUniversal(
                    spike = spike,
                    sensitivity = latestMicSensitivity,
                    clickClass = latestClickClass,
                    inParTailWindow = inParTailWindow
                )
                val inGuidedCapture = latestShowClickReportDialog &&
                    (latestGuidedReportStep == GuidedReportStep.CLICKS ||
                        latestGuidedReportStep == GuidedReportStep.HOLSTER ||
                        latestGuidedReportStep == GuidedReportStep.SAFETY) &&
                    latestGuidedStepPhase == GuidedStepPhase.LISTENING
                val modelPred = if (activeMode != DryFireDetectorMode.CLASSIC_RULES || inGuidedCapture) {
                    DryFireClickModel.predict(spike, latestClickClass, latestMicSensitivity)
                } else {
                    null
                }
                val decision = if (activeMode == DryFireDetectorMode.MODEL_LIVE && modelPred != null) {
                    modelPred.toSpikeDecision(spike.centroidHz, spike.dur20Ms)
                } else {
                    classicDecision
                }
                if (activeMode == DryFireDetectorMode.SHADOW_COMPARE && modelPred != null) {
                    val disagrees = modelPred.accepted != classicDecision.accepted
                    lastShadowDisagrees = disagrees
                    val modelTag = if (modelPred.accepted) tr(latestIsEs, "Trigger", "Clic") else tr(latestIsEs, "Ignore", "Ignorar")
                    lastShadowText = if (disagrees) {
                        tr(
                            latestIsEs,
                            "Shadow: Model ${modelPred.confidencePercent}% $modelTag (disagrees with Rules)",
                            "Sombra: Modelo ${modelPred.confidencePercent}% $modelTag (difiere de Reglas)"
                        )
                    } else {
                        tr(
                            latestIsEs,
                            "Shadow: Model ${modelPred.confidencePercent}% $modelTag (agrees)",
                            "Sombra: Modelo ${modelPred.confidencePercent}% $modelTag (coincide)"
                        )
                    }
                } else {
                    lastShadowText = null
                    lastShadowDisagrees = false
                }
                if (inGuidedCapture) {
                    if (latestGuidedResetCountdownSec > 0) {
                        return@startDryFireMicListener
                    }
                    when (latestGuidedReportStep) {
                        GuidedReportStep.CLICKS -> {
                            val lastClick = latestGuidedLastClickMark
                            val elapsedMs = lastClick?.elapsedNow()?.inWholeMilliseconds
                            if (elapsedMs != null && elapsedMs < GUIDED_CLICK_RESET_SECONDS * 1000L) {
                                return@startDryFireMicListener
                            }
                            if (spike.crestFactor >= 2.8 && spike.dur20Ms <= 60) {
                                val ev = DryFireDiagnosticsBuffer.buildSpikeEvent(
                                    kind = "SPIKE",
                                    spike = spike,
                                    label = "trigger_click",
                                    classicAccepted = classicDecision.accepted,
                                    classicReason = classicDecision.reason.name,
                                    modelPrediction = modelPred
                                )
                                guidedClicks.add(ev)
                                if (guidedClicks.size >= GUIDED_REPORT_TARGET_CLICKS) {
                                    guidedLastClickMark = null
                                    guidedResetCountdownSec = 0
                                    guidedStepPhase = GuidedStepPhase.COMPLETE
                                } else {
                                    guidedLastClickMark = TimeSource.Monotonic.markNow()
                                    guidedCooldownToken++
                                }
                            }
                        }
                        GuidedReportStep.HOLSTER -> {
                            val lastHolster = latestGuidedLastHolsterMark
                            val elapsedMs = lastHolster?.elapsedNow()?.inWholeMilliseconds
                            if (elapsedMs != null && elapsedMs < GUIDED_HOLSTER_RESET_SECONDS * 1000L) {
                                return@startDryFireMicListener
                            }
                            val ev = DryFireDiagnosticsBuffer.buildSpikeEvent(
                                kind = "SPIKE",
                                spike = spike,
                                label = "holster_noise",
                                classicAccepted = classicDecision.accepted,
                                classicReason = classicDecision.reason.name,
                                modelPrediction = modelPred
                            )
                            guidedHolster.add(ev)
                            if (guidedHolster.size >= GUIDED_REPORT_TARGET_HOLSTER) {
                                guidedLastHolsterMark = null
                                guidedResetCountdownSec = 0
                                guidedStepPhase = GuidedStepPhase.COMPLETE
                            } else {
                                guidedLastHolsterMark = TimeSource.Monotonic.markNow()
                                guidedCooldownToken++
                            }
                        }
                        GuidedReportStep.SAFETY -> {
                            val lastSafety = latestGuidedLastSafetyMark
                            val elapsedMs = lastSafety?.elapsedNow()?.inWholeMilliseconds
                            if (elapsedMs != null && elapsedMs < GUIDED_SAFETY_RESET_SECONDS * 1000L) {
                                return@startDryFireMicListener
                            }
                            val ev = DryFireDiagnosticsBuffer.buildSpikeEvent(
                                kind = "SPIKE",
                                spike = spike,
                                label = "safety_noise",
                                classicAccepted = classicDecision.accepted,
                                classicReason = classicDecision.reason.name,
                                modelPrediction = modelPred
                            )
                            guidedSafety.add(ev)
                            if (guidedSafety.size >= GUIDED_REPORT_TARGET_SAFETY) {
                                guidedLastSafetyMark = null
                                guidedResetCountdownSec = 0
                                guidedStepPhase = GuidedStepPhase.COMPLETE
                            } else {
                                guidedLastSafetyMark = TimeSource.Monotonic.markNow()
                                guidedCooldownToken++
                            }
                        }
                        else -> Unit
                    }
                    return@startDryFireMicListener
                }
                if (latestMicTest && latestPhase == DryFirePhase.IDLE) {
                    // Silent visual confirmation only so the speaker never loops back into the mic
                    DryFireDiagnosticsBuffer.recordSpike(
                        spike = spike,
                        decision = classicDecision,
                        blockedByLockout = false,
                        modelPrediction = modelPred
                    )
                    if (latestAutoCalActive) {
                        val lastClick = latestAutoCalLastClickMark
                        val elapsedSinceClickMs = lastClick?.elapsedNow()?.inWholeMilliseconds
                        if (elapsedSinceClickMs != null &&
                            DryFireAcousticEngine.isWithinAutoCalResetLockout(elapsedSinceClickMs)
                        ) {
                            // Ignore slide-rack / trigger-reset sounds during the 4s reset window
                            return@startDryFireMicListener
                        }
                        if (DryFireAcousticEngine.isValidCalibrationClick(spike)) {
                            autoCalClicks.add(spike)
                            val count = autoCalClicks.size
                            testClickCount = count
                            lastTestClickFlash = true
                            lastDiagnosticAccepted = true
                            if (count >= DryFireAcousticEngine.CALIBRATION_REQUIRED_CLICKS) {
                                autoCalLastClickMark = null
                                val rec = DryFireAcousticEngine.recommendedSensitivityForClicks(
                                    clicks = autoCalClicks.toList(),
                                    clickClass = latestClickClass
                                )
                                if (rec != null) {
                                    micSensitivity = rec
                                    PlatformBridge.setLocalStringPref(PREF_DRY_FIRE_SENSITIVITY, rec.toString())
                                    val pct = (rec * 100f).roundToInt()
                                    lastDiagnosticText = tr(
                                        latestIsEs,
                                        "Sensitivity set to $pct% ✓",
                                        "Sensibilidad ajustada a $pct% ✓"
                                    )
                                } else {
                                    lastDiagnosticAccepted = false
                                    lastDiagnosticText = tr(
                                        latestIsEs,
                                        "Could not calibrate — try again closer to phone",
                                        "No se pudo calibrar — acércate más al teléfono"
                                    )
                                }
                                autoCalActive = false
                                micTestActive = false
                                autoCalClicks.clear()
                            } else {
                                autoCalLastClickMark = TimeSource.Monotonic.markNow()
                                autoCalCooldownToken++
                            }
                        } else {
                            lastDiagnosticAccepted = false
                            lastDiagnosticText = decision.diagnosticLabel(latestIsEs)
                        }
                    } else {
                        lastDiagnosticAccepted = decision.accepted
                        lastDiagnosticText = decision.diagnosticLabel(latestIsEs)
                        if (decision.accepted) {
                            testClickCount += 1
                            lastTestClickFlash = true
                        }
                    }
                } else if (latestPhase == DryFirePhase.RUNNING) {
                    val mark = latestRepStart
                    if (mark != null) {
                        val elapsed = mark.elapsedNow().inWholeMilliseconds / 1000.0
                        if (DryFireTimerEngine.isWithinDrawLockout(elapsed, latestDrawLockoutSec)) {
                            DryFireDiagnosticsBuffer.recordSpike(
                                spike = spike,
                                decision = classicDecision,
                                blockedByLockout = true,
                                modelPrediction = modelPred
                            )
                            val secLabel = ((elapsed * 100.0).roundToInt() / 100.0).toString()
                            lastDiagnosticAccepted = false
                            lastDiagnosticText = tr(
                                latestIsEs,
                                "Ignored: Draw Lockout (${secLabel}s)",
                                "Ignorado: Bloqueo (${secLabel}s)"
                            )
                        } else {
                            DryFireDiagnosticsBuffer.recordSpike(
                                spike = spike,
                                decision = classicDecision,
                                blockedByLockout = false,
                                modelPrediction = modelPred
                            )
                            lastDiagnosticAccepted = decision.accepted
                            lastDiagnosticText = decision.diagnosticLabel(latestIsEs)
                            if (decision.accepted) {
                                recordCurrentRep(elapsed, byMic = true)
                            }
                        }
                    }
                }
            },
            onError = { err ->
                micError = err
                micTestActive = false
                if (latestPhase != DryFirePhase.IDLE) {
                    // Gracefully degrade to Par-Time-Only mode mid-session
                    micEnabled = false
                }
            }
        )
    }

    // Guided report: 4s Get Ready countdown before mic begins listening on each step
    LaunchedEffect(guidedGetReadyToken, showClickReportDialog, guidedReportStep, guidedStepPhase) {
        if (!showClickReportDialog || guidedStepPhase != GuidedStepPhase.COUNTDOWN) {
            guidedGetReadyCountdownSec = 0
            return@LaunchedEffect
        }
        val activeStep = guidedReportStep
        for (remaining in GUIDED_GET_READY_SECONDS downTo 1) {
            if (!showClickReportDialog || guidedReportStep != activeStep || guidedStepPhase != GuidedStepPhase.COUNTDOWN) {
                return@LaunchedEffect
            }
            guidedGetReadyCountdownSec = remaining
            delay(1000L)
        }
        guidedGetReadyCountdownSec = 0
        if (showClickReportDialog && guidedReportStep == activeStep && guidedStepPhase == GuidedStepPhase.COUNTDOWN) {
            guidedLastClickMark = null
            guidedLastHolsterMark = null
            guidedLastSafetyMark = null
            guidedResetCountdownSec = 0
            guidedStepPhase = GuidedStepPhase.LISTENING
        }
    }

    // Guided report: between-capture reset countdown (4s trigger reset, 4s re-holster, 2s safety pause)
    LaunchedEffect(guidedCooldownToken, showClickReportDialog, guidedReportStep, guidedStepPhase) {
        val totalSec = when (guidedReportStep) {
            GuidedReportStep.CLICKS -> GUIDED_CLICK_RESET_SECONDS
            GuidedReportStep.HOLSTER -> GUIDED_HOLSTER_RESET_SECONDS
            GuidedReportStep.SAFETY -> GUIDED_SAFETY_RESET_SECONDS
            else -> 0
        }
        if (!showClickReportDialog || guidedStepPhase != GuidedStepPhase.LISTENING || guidedCooldownToken == 0 || totalSec <= 0) {
            guidedResetCountdownSec = 0
            return@LaunchedEffect
        }
        val activeStep = guidedReportStep
        for (remaining in totalSec downTo 1) {
            if (!showClickReportDialog || guidedReportStep != activeStep || guidedStepPhase != GuidedStepPhase.LISTENING) {
                return@LaunchedEffect
            }
            guidedResetCountdownSec = remaining
            delay(1000L)
        }
        guidedResetCountdownSec = 0
    }

    // Visible 4s reset-trigger countdown after each Auto-Set (3) click
    LaunchedEffect(autoCalCooldownToken, autoCalActive) {
        if (!autoCalActive || autoCalCooldownToken == 0) return@LaunchedEffect
        val totalSec = (DryFireAcousticEngine.AUTO_CAL_RESET_LOCKOUT_MS / 1000L).toInt()
        for (rem in totalSec downTo 1) {
            if (!autoCalActive) return@LaunchedEffect
            val count = autoCalClicks.size
            lastDiagnosticAccepted = true
            lastDiagnosticText = tr(
                isEs,
                "Click $count/3 ✓ — reset trigger (${rem}s)",
                "Clic $count/3 ✓ — rearma (${rem}s)"
            )
            delay(1000L)
        }
        if (autoCalActive) {
            val count = autoCalClicks.size
            lastDiagnosticAccepted = true
            lastDiagnosticText = tr(
                isEs,
                "Ready: pull trigger ($count/3)",
                "Listo: acciona el gatillo ($count/3)"
            )
        }
    }

    // Auto-clear test click flash badge
    LaunchedEffect(lastTestClickFlash) {
        if (lastTestClickFlash) {
            delay(650L)
            lastTestClickFlash = false
        }
    }

    // Keep sensitivity synced live to native mic detector & local prefs
    val guidedMicActive = showClickReportDialog &&
        (guidedReportStep == GuidedReportStep.CLICKS ||
            guidedReportStep == GuidedReportStep.HOLSTER ||
            guidedReportStep == GuidedReportStep.SAFETY) &&
        guidedStepPhase == GuidedStepPhase.LISTENING
    LaunchedEffect(micSensitivity, micTestActive, guidedMicActive, phase, micEnabled, selectedFirearmId) {
        val shouldListen = guidedMicActive ||
            (micTestActive && phase == DryFirePhase.IDLE) ||
            (micEnabled && (phase == DryFirePhase.STANDBY || phase == DryFirePhase.RUNNING || phase == DryFirePhase.REST))
        if (shouldListen) {
            startMicStream(micSensitivity)
        } else {
            PlatformBridge.stopDryFireMicListener()
            micLevel = 0f
        }
    }

    // Keep native tone engine warm across STANDBY/RUNNING/REST so GO and Par beeps fire with minimal latency
    LaunchedEffect(phase, micEnabled) {
        when (phase) {
            DryFirePhase.STANDBY, DryFirePhase.RUNNING, DryFirePhase.REST -> {
                PlatformBridge.prepareTimerAudio(micEnabled)
            }
            DryFirePhase.DONE -> {
                // Allow any final Par-Up tone (220ms) to finish cleanly before releasing hardware
                delay(450L)
                PlatformBridge.stopTimerAudio()
            }
            DryFirePhase.IDLE -> {
                PlatformBridge.stopTimerAudio()
            }
        }
    }

    // Core timer phase coroutine loop
    LaunchedEffect(phase, currentRep, runToken) {
        when (phase) {
            DryFirePhase.STANDBY -> {
                liveElapsedSec = 0.0
                parBeepedThisRep = false
                parBeepMark = null
                lastDiagnosticText = null
                lastDiagnosticAccepted = null
                val waitMs = if (randomDelay) {
                    Random.nextLong(1500L, 3500L)
                } else {
                    1500L
                }
                delay(waitMs)
                if (phase == DryFirePhase.STANDBY) {
                    // Start tone (2400 Hz crisp high shot-timer beep) + generous blanking window.
                    // Wait for the native audio engine to commit playback (+ output latency) before
                    // starting the visible/measured clock so 0.00s aligns tightly with the speaker beep.
                    val startedSignal = CompletableDeferred<Unit>()
                    DryFireDiagnosticsBuffer.recordGoBeep(
                        DryFireTimerEngine.DRY_FIRE_GO_BEEP_HZ,
                        DryFireTimerEngine.DRY_FIRE_GO_BEEP_MS,
                        DryFireTimerEngine.shouldBlankMicForTimerTone(DryFireTimerEngine.DRY_FIRE_GO_BEEP_HZ)
                    )
                    PlatformBridge.playTimerTone(
                        DryFireTimerEngine.DRY_FIRE_GO_BEEP_HZ,
                        DryFireTimerEngine.DRY_FIRE_GO_BEEP_MS
                    ) {
                        startedSignal.complete(Unit)
                    }
                    withTimeoutOrNull(750L) {
                        startedSignal.await()
                    }
                    if (phase == DryFirePhase.STANDBY) {
                        repStartedMark = TimeSource.Monotonic.markNow()
                        phase = DryFirePhase.RUNNING
                    }
                }
            }

            DryFirePhase.RUNNING -> {
                val mark = repStartedMark ?: TimeSource.Monotonic.markNow().also { repStartedMark = it }
                val par = parsedParSec
                val maxAutoWaitSec = when {
                    !micEnabled && par != null -> par
                    par != null -> par + 4.5
                    else -> 15.0
                }
                while (phase == DryFirePhase.RUNNING) {
                    val elapsed = mark.elapsedNow().inWholeMilliseconds / 1000.0
                    liveElapsedSec = elapsed
                    if (par != null && !parBeepedThisRep && elapsed >= par) {
                        parBeepedThisRep = true
                        parBeepMark = TimeSource.Monotonic.markNow()
                        // 750 Hz softer Par beep keeps harmonics below the 6.5 kHz HPF; Par-tail window handles any speaker decay
                        DryFireDiagnosticsBuffer.recordParBeep(
                            DryFireTimerEngine.DRY_FIRE_PAR_BEEP_HZ,
                            DryFireTimerEngine.DRY_FIRE_PAR_BEEP_MS,
                            DryFireTimerEngine.shouldBlankMicForTimerTone(DryFireTimerEngine.DRY_FIRE_PAR_BEEP_HZ)
                        )
                        PlatformBridge.playTimerTone(
                            DryFireTimerEngine.DRY_FIRE_PAR_BEEP_HZ,
                            DryFireTimerEngine.DRY_FIRE_PAR_BEEP_MS
                        )
                        if (!micEnabled) {
                            recordCurrentRep(par, byMic = false)
                            break
                        }
                    }
                    if (elapsed >= maxAutoWaitSec) {
                        recordCurrentRep(elapsed, byMic = false)
                        break
                    }
                    delay(20L)
                }
            }

            DryFirePhase.REST -> {
                val totalRest = restSeconds.coerceIn(1, 30)
                for (rem in totalRest downTo 1) {
                    if (phase != DryFirePhase.REST) break
                    restRemainingSec = rem
                    delay(1000L)
                }
                if (phase == DryFirePhase.REST) {
                    phase = DryFirePhase.STANDBY
                }
            }

            else -> Unit
        }
    }

    fun runAfterSafetyCheck(action: () -> Unit) {
        if (safetyConfirmed) {
            action()
        } else {
            pendingAfterSafety = action
            showSafetyDialog = true
        }
    }

    fun startNewRun() {
        runAfterSafetyCheck {
            PlatformBridge.prepareTimerAudio(micEnabled)
            micTestActive = false
            micError = null
            lastStringFeedback = null
            completedReps.clear()
            currentRep = 1
            liveElapsedSec = 0.0
            runStartedMark = TimeSource.Monotonic.markNow()
            runToken += 1
            phase = DryFirePhase.STANDBY
        }
    }

    fun stopRun() {
        PlatformBridge.stopDryFireMicListener()
        phase = if (completedReps.isNotEmpty()) DryFirePhase.DONE else DryFirePhase.IDLE
    }

    Dialog(
        onDismissRequest = { requestClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().padding(12.dp).enableTestTagsAsResourceId(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.background,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(RangeIcons.Timer, contentDescription = null, tint = RangeColors.SkyInfo, modifier = Modifier.size(22.dp))
                            Column {
                                Text(
                                    text = tr("Dry-Fire Par Timer", "Temporizador de tiro en seco"),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                                Text(
                                    text = if (micEnabled) {
                                        tr("Mic click stop • Home", "Detección de clic • Casa")
                                    } else {
                                        tr("Par-Time-Only • Home", "Solo tiempo Par • Casa")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val isCapped = sessionElapsedSec >= DryFireTimerEngine.MAX_SESSION_DURATION_MINUTES * 60L
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = RangeColors.SkyInfo.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, RangeColors.SkyInfo.copy(alpha = 0.45f))
                            ) {
                                Text(
                                    text = DryFireTimerEngine.formatElapsedClock(sessionElapsedSec) +
                                        if (isCapped) " max" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = RangeColors.SkyInfo,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            IconButton(
                                onClick = { requestClose() },
                                modifier = Modifier.testTag(TestTags.DRY_FIRE_CLOSE_BTN)
                            ) {
                                Icon(RangeIcons.Close, contentDescription = tr("Close", "Cerrar"))
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Persistent Dry-Fire Safety Banner
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = RangeColors.AlertCrimson.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, RangeColors.AlertCrimson.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth().testTag(TestTags.DRY_FIRE_SAFETY_BANNER)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = RangeIcons.Warning,
                                contentDescription = null,
                                tint = RangeColors.AlertCrimson,
                                modifier = Modifier.size(20.dp).padding(top = 1.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = tr("DRY-FIRE SAFETY CHECK", "SEGURIDAD EN TIRO EN SECO"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = RangeColors.AlertCrimson
                                )
                                Text(
                                    text = tr(
                                        "Verify firearm is completely unloaded (chamber visually & physically empty; any magazine inserted is verified completely empty), remove ALL live ammunition from the room, and aim only at a safe backstop.",
                                        "Verifica que el arma esté totalmente descargada (recámara visual y físicamente vacía; cualquier cargador insertado esté completamente vacío), retira TODA munición real de la habitación y apunta solo a un respaldo seguro."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    // Top Active Firearm Selector & Auto Acoustic Mode Strip
                    val editableTop = phase == DryFirePhase.IDLE || phase == DryFirePhase.DONE
                    if (activeFirearms.isNotEmpty()) {
                        val gunName = selectedFirearm?.name ?: tr("Select Firearm", "Elegir arma")
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = { if (editableTop) firearmMenuOpen = true },
                                        enabled = editableTop,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag(TestTags.DRY_FIRE_FIREARM_SELECTOR)
                                    ) {
                                        Text(
                                            text = gunName,
                                            maxLines = 1,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Icon(RangeIcons.ChevronDown, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                    DropdownMenu(
                                        expanded = firearmMenuOpen,
                                        onDismissRequest = { firearmMenuOpen = false },
                                        modifier = Modifier.enableTestTagsAsResourceId()
                                    ) {
                                        activeFirearms.forEach { gun ->
                                            DropdownMenuItem(
                                                text = { Text("${gun.name} (${gun.caliber})") },
                                                onClick = {
                                                    selectedFirearmId = gun.id
                                                    firearmMenuOpen = false
                                                },
                                                modifier = Modifier.testTag(TestTags.dryFireFirearmOption(gun.name))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Big Live Timer Display Card
                    val stageColor = when (phase) {
                        DryFirePhase.STANDBY -> RangeColors.TacticalAmber
                        DryFirePhase.RUNNING -> if (parBeepedThisRep) RangeColors.AlertCrimson else RangeColors.SyncEmerald
                        DryFirePhase.REST -> RangeColors.SkyInfo
                        DryFirePhase.DONE -> RangeColors.SyncEmerald
                        DryFirePhase.IDLE -> MaterialTheme.colorScheme.primary
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.5.dp, stageColor.copy(alpha = 0.65f))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val phaseBadge = when (phase) {
                                DryFirePhase.IDLE -> tr("READY • $targetReps REPS", "LISTO • $targetReps REPS")
                                DryFirePhase.STANDBY -> tr("STANDBY — REP $currentRep / $targetReps", "PREPARADO — REP $currentRep / $targetReps")
                                DryFirePhase.RUNNING -> if (parBeepedThisRep) {
                                    tr("PAR ELAPSED — REP $currentRep / $targetReps", "PAR CUMPLIDO — REP $currentRep / $targetReps")
                                } else {
                                    tr("GO! LISTENING — REP $currentRep / $targetReps", "¡YA! ESCUCHANDO — REP $currentRep / $targetReps")
                                }
                                DryFirePhase.REST -> tr("REST • NEXT REP IN ${restRemainingSec}s", "DESCANSO • SIGUIENTE EN ${restRemainingSec}s")
                                DryFirePhase.DONE -> tr("STRING COMPLETE", "SERIE COMPLETADA")
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = stageColor.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, stageColor.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = phaseBadge,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = stageColor,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }

                            val bigDisplay = when (phase) {
                                DryFirePhase.STANDBY -> "..."
                                DryFirePhase.REST -> "${restRemainingSec}s"
                                DryFirePhase.DONE -> summary.bestSec?.let { "${DryFireTimerEngine.formatSeconds(it)}s" } ?: "0.00s"
                                else -> "${DryFireTimerEngine.formatSeconds(liveElapsedSec)}s"
                            }
                            Text(
                                text = bigDisplay,
                                fontSize = 52.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = stageColor
                            )

                            if (phase == DryFirePhase.DONE && summary.repCount > 0) {
                                Text(
                                    text = buildString {
                                        append(tr("Best ", "Mejor "))
                                        append("${DryFireTimerEngine.formatSeconds(summary.bestSec ?: 0.0)}s")
                                        append("  •  ")
                                        append(tr("Avg ", "Prom. "))
                                        append("${DryFireTimerEngine.formatSeconds(summary.averageSec ?: 0.0)}s")
                                        if (parsedParSec != null) {
                                            append("  •  ")
                                            append(tr("${summary.beatParCount}/${summary.repCount} under par", "${summary.beatParCount}/${summary.repCount} bajo par"))
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else if (parsedParSec != null) {
                                Text(
                                    text = tr(
                                        "Par target: ${DryFireTimerEngine.formatSeconds(parsedParSec)}s  •  High beep = GO • Low beep = Par up",
                                        "Objetivo Par: ${DryFireTimerEngine.formatSeconds(parsedParSec)}s  •  Tono alto = YA • Tono bajo = Fin Par"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Text(
                                    text = tr(
                                        "High beep = GO (draw & dry-fire)",
                                        "Tono alto = YA (desenfunda y acciona el gatillo)"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            // Primary Controls
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                when (phase) {
                                    DryFirePhase.IDLE, DryFirePhase.DONE -> {
                                        Button(
                                            onClick = { startNewRun() },
                                            modifier = Modifier.weight(1f).height(48.dp).testTag(TestTags.DRY_FIRE_START_BTN),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(
                                                text = if (phase == DryFirePhase.DONE) {
                                                    tr("Run Again", "Repetir serie")
                                                } else {
                                                    tr("Start Timer", "Iniciar")
                                                },
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    DryFirePhase.RUNNING -> {
                                        Button(
                                            onClick = {
                                                val elapsed = repStartedMark?.elapsedNow()?.inWholeMilliseconds?.div(1000.0) ?: liveElapsedSec
                                                recordCurrentRep(elapsed, byMic = false)
                                            },
                                            modifier = Modifier.weight(1f).height(48.dp).testTag(TestTags.DRY_FIRE_STOP_REP_BTN),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = RangeColors.SyncEmerald)
                                        ) {
                                            Text(tr("Tap to Stop Rep", "Tocar para detener"), fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = { stopRun() },
                                            modifier = Modifier.height(48.dp).testTag(TestTags.DRY_FIRE_END_BTN),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(tr("End", "Fin"))
                                        }
                                    }
                                    DryFirePhase.STANDBY -> {
                                        OutlinedButton(
                                            onClick = { stopRun() },
                                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag(TestTags.DRY_FIRE_END_BTN),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(tr("Cancel", "Cancelar"), fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    DryFirePhase.REST -> {
                                        Button(
                                            onClick = { phase = DryFirePhase.STANDBY },
                                            modifier = Modifier.weight(1f).height(48.dp).testTag(TestTags.DRY_FIRE_SKIP_REST_BTN),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(tr("Skip Rest", "Saltar descanso"), fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = { stopRun() },
                                            modifier = Modifier.height(48.dp).testTag(TestTags.DRY_FIRE_END_BTN),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(tr("End", "Fin"))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Feedback strip after saving or discarding a string
                    lastStringFeedback?.let { fb ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = RangeColors.SyncEmerald.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, RangeColors.SyncEmerald.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = fb,
                                style = MaterialTheme.typography.labelMedium,
                                color = RangeColors.SyncEmerald,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    // Completed Rep Chips & Per-String Save / Discard Controls
                    if (completedReps.isNotEmpty()) {
                        val canEditReps = phase == DryFirePhase.DONE || phase == DryFirePhase.IDLE
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = tr("Completed Reps (${completedReps.size})", "Repeticiones completadas (${completedReps.size})"),
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    if (canEditReps) {
                                        Text(
                                            text = tr("Tap rep to drop", "Toca para quitar"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    completedReps.forEachIndexed { idx, rep ->
                                        val chipColor = when (rep.beatPar) {
                                            true -> RangeColors.SyncEmerald
                                            false -> RangeColors.TacticalAmber
                                            null -> RangeColors.SkyInfo
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = chipColor.copy(alpha = 0.16f),
                                            border = BorderStroke(1.dp, chipColor.copy(alpha = 0.45f)),
                                            modifier = Modifier
                                                .testTag(TestTags.dryFireRepChip(idx))
                                                .then(
                                                    if (canEditReps) {
                                                        Modifier.clickable { removeCompletedRepAt(idx) }
                                                    } else {
                                                        Modifier
                                                    }
                                                )
                                        ) {
                                            Text(
                                                text = "#${rep.repNumber}  ${DryFireTimerEngine.formatSeconds(rep.elapsedSec)}s" +
                                                    (if (rep.beatPar == true) " ✓" else "") +
                                                    (if (canEditReps) "  ×" else ""),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = chipColor,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                            )
                                        }
                                    }
                                }

                                if (canEditReps) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = { saveCurrentStringToWorkout() },
                                            modifier = Modifier.weight(1f).height(44.dp).testTag(TestTags.DRY_FIRE_SAVE_STRING_BTN),
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = RangeColors.SyncEmerald,
                                                contentColor = Color.White
                                            )
                                        ) {
                                            Icon(RangeIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(tr("Save String", "Guardar serie"), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                        }
                                        OutlinedButton(
                                            onClick = { discardCurrentString() },
                                            modifier = Modifier.height(44.dp).testTag(TestTags.DRY_FIRE_DISCARD_STRING_BTN),
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                        ) {
                                            Text(tr("Discard", "Descartar"), fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Queued Saved Strings Card (for multi-string dry-fire workouts)
                    if (savedStrings.isNotEmpty()) {
                        Card(
                            modifier = Modifier.fillMaxWidth().testTag(TestTags.DRY_FIRE_SAVED_STRINGS_CARD),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, RangeColors.SyncEmerald.copy(alpha = 0.45f))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = tr(
                                        "Saved Strings (${savedStrings.size})",
                                        "Series guardadas (${savedStrings.size})"
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = RangeColors.SyncEmerald,
                                    fontWeight = FontWeight.Bold
                                )
                                savedStrings.forEachIndexed { idx, str ->
                                    val best = str.repTimesSec.minOrNull()
                                    val avg = if (str.repTimesSec.isNotEmpty()) str.repTimesSec.average() else null
                                    val underPar = str.parTimeSec?.let { p -> str.repTimesSec.count { it <= p + 0.005 } }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "#${idx + 1} ${str.drillName}" + (str.firearm?.name?.let { " • $it" } ?: ""),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = buildString {
                                                    append("${str.repTimesSec.size} reps")
                                                    best?.let { append(" • Best ${DryFireTimerEngine.formatSeconds(it)}s") }
                                                    avg?.let { append(" • Avg ${DryFireTimerEngine.formatSeconds(it)}s") }
                                                    if (str.parTimeSec != null && underPar != null) {
                                                        append(" • $underPar/${str.repTimesSec.size} < ${DryFireTimerEngine.formatSeconds(str.parTimeSec)}s")
                                                    }
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(
                                            onClick = { savedStrings.removeAt(idx) },
                                            modifier = Modifier.size(32.dp).testTag(TestTags.dryFireSavedStringRemove(idx))
                                        ) {
                                            Icon(
                                                imageVector = RangeIcons.Close,
                                                contentDescription = tr("Remove string", "Quitar serie"),
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    if (idx < savedStrings.lastIndex) {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                                    }
                                }
                            }
                        }
                    }

                    // Finish & Commit Workout Button (commits all Saved Strings + any active completed string)
                    val totalCommitCount = savedStrings.size + if (completedReps.isNotEmpty()) 1 else 0
                    if (totalCommitCount > 0 && (phase == DryFirePhase.DONE || phase == DryFirePhase.IDLE)) {
                        Button(
                            onClick = { commitStringsAndClose(includeActiveReps = true) },
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag(TestTags.DRY_FIRE_SAVE_SESSION_BTN),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(RangeIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            val commitLabel = when {
                                saveButtonLabel != null && totalCommitCount == 1 -> saveButtonLabel
                                saveButtonLabel != null -> tr(
                                    "Add $totalCommitCount Strings to This Session",
                                    "Agregar $totalCommitCount series a esta sesión"
                                )
                                totalCommitCount == 1 -> tr("Log Dry-Fire Session (Home)", "Guardar sesión en Casa")
                                else -> tr(
                                    "Finish & Log $totalCommitCount Strings (Home)",
                                    "Guardar $totalCommitCount series en Casa"
                                )
                            }
                            Text(text = commitLabel, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Timer Mode Pill (Mic Click Stop | Par Beep Only) & Collapsible Mic Tuning Card
                    val modeEditable = phase == DryFirePhase.IDLE || phase == DryFirePhase.DONE
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            // 2-button segmented mode pill
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val micSelected = micEnabled
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(9.dp))
                                            .testTag(TestTags.DRY_FIRE_MODE_MIC_CLICK)
                                            .clickable(enabled = modeEditable) { setMicMode(true) },
                                        shape = RoundedCornerShape(9.dp),
                                        color = if (micSelected) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                        } else {
                                            Color.Transparent
                                        },
                                        border = if (micSelected) {
                                            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                                        } else {
                                            null
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = RangeIcons.Mic,
                                                contentDescription = null,
                                                tint = if (micSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = tr("Mic Click Stop", "Clic del mic"),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = if (micSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (micSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                textAlign = TextAlign.Center,
                                                maxLines = 2
                                            )
                                        }
                                    }

                                    val parOnlySelected = !micEnabled
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(9.dp))
                                            .testTag(TestTags.DRY_FIRE_MIC_SWITCH)
                                            .clickable(enabled = modeEditable) { setMicMode(false) },
                                        shape = RoundedCornerShape(9.dp),
                                        color = if (parOnlySelected) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                        } else {
                                            Color.Transparent
                                        },
                                        border = if (parOnlySelected) {
                                            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                                        } else {
                                            null
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = RangeIcons.Timer,
                                                contentDescription = null,
                                                tint = if (parOnlySelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = tr("Par Beep Only", "Solo tono Par"),
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = if (parOnlySelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (parOnlySelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                textAlign = TextAlign.Center,
                                                maxLines = 2
                                            )
                                        }
                                    }
                                }
                            }

                            if (!micEnabled) {
                                Text(
                                    text = tr(
                                        "Classic Start → Par beep timer. Mic stays off.",
                                        "Cronómetro clásico de tonos Inicio → Par. Micrófono apagado."
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                // Slim live audio level meter (always visible in Mic Click Stop mode)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                    ) {
                                        val fillColor = when {
                                            lastTestClickFlash -> RangeColors.SyncEmerald
                                            micLevel > 0.72f -> RangeColors.TacticalOrange
                                            else -> RangeColors.SkyInfo
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .fillMaxWidth(micLevel.coerceIn(0.02f, 1f))
                                                .background(fillColor)
                                        )
                                    }
                                    if (lastTestClickFlash) {
                                        Text(
                                            text = tr("Click #$testClickCount ✓", "Clic #$testClickCount ✓"),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = RangeColors.SyncEmerald
                                        )
                                    }
                                }
                                lastDiagnosticText?.let { diag ->
                                    Text(
                                        text = diag,
                                        modifier = Modifier.testTag(TestTags.DRY_FIRE_DIAGNOSTIC_TEXT),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (lastDiagnosticAccepted == true) RangeColors.SyncEmerald else RangeColors.TacticalAmber
                                    )
                                }
                                lastShadowText?.let { shadow ->
                                    Text(
                                        text = shadow,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (lastShadowDisagrees) RangeColors.TacticalAmber else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                micError?.let { err ->
                                    Surface(
                                        color = RangeColors.TacticalAmber.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = err,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = RangeColors.TacticalAmber,
                                            modifier = Modifier.padding(8.dp)
                                        )
                                    }
                                }

                                val showTuning = micTuningExpanded || autoCalActive || micTestActive
                                val profileLabel = if (selectedClickClass == FirearmClickClass.QUIET_STRIKER) {
                                    tr("Quiet Striker", "Aguja suave")
                                } else {
                                    tr("Standard", "Estándar")
                                }
                                // Collapsible Mic Tuning header
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .testTag(TestTags.DRY_FIRE_MIC_TUNING_TOGGLE)
                                        .clickable { micTuningExpanded = !showTuning }
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = tr(
                                                "Mic Tuning • ${(micSensitivity * 100).roundToInt()}% • $profileLabel",
                                                "Ajustes de mic • ${(micSensitivity * 100).roundToInt()}% • $profileLabel"
                                            ),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = tr(
                                                "100% on-device • zero audio saved",
                                                "100% local • no graba ni sube audio"
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(
                                        imageVector = if (showTuning) RangeIcons.ChevronUp else RangeIcons.ChevronDown,
                                        contentDescription = tr("Toggle mic tuning", "Mostrar u ocultar ajustes"),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                if (showTuning) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                    // Trigger Click Profile (moved out of top card with plain-English label)
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = tr("Trigger Click Profile", "Perfil de clic"),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = if (autoClickClass == FirearmClickClass.QUIET_STRIKER) {
                                                    tr("Auto-detected: Quiet", "Auto: Suave")
                                                } else {
                                                    tr("Auto-detected: Standard", "Auto: Estándar")
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.testTag(TestTags.DRY_FIRE_MODE_AUTO_LABEL)
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            FilterChip(
                                                selected = selectedClickClass == FirearmClickClass.STANDARD,
                                                onClick = {
                                                    selectedClickClass = FirearmClickClass.STANDARD
                                                    clickClassPrefKey?.let {
                                                        PlatformBridge.setLocalStringPref(it, FirearmClickClass.STANDARD.name)
                                                    }
                                                },
                                                enabled = modeEditable,
                                                label = { Text(tr("Standard", "Estándar")) },
                                                modifier = Modifier.testTag(TestTags.DRY_FIRE_MODE_STANDARD)
                                            )
                                            FilterChip(
                                                selected = selectedClickClass == FirearmClickClass.QUIET_STRIKER,
                                                onClick = {
                                                    selectedClickClass = FirearmClickClass.QUIET_STRIKER
                                                    clickClassPrefKey?.let {
                                                        PlatformBridge.setLocalStringPref(it, FirearmClickClass.QUIET_STRIKER.name)
                                                    }
                                                },
                                                enabled = modeEditable,
                                                label = { Text(tr("Quiet Striker", "Aguja suave")) },
                                                modifier = Modifier.testTag(TestTags.DRY_FIRE_MODE_QUIET)
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (effectiveDetectorMode == DryFireDetectorMode.MODEL_LIVE) {
                                                val cutPct = (DryFireClickModel.thresholdForSensitivity(micSensitivity) * 100.0).roundToInt()
                                                tr(
                                                    "Sensitivity: ${(micSensitivity * 100).roundToInt()}% (counts ≥ $cutPct% sure)",
                                                    "Sensibilidad: ${(micSensitivity * 100).roundToInt()}% (≥ $cutPct% seguro)"
                                                )
                                            } else {
                                                tr(
                                                    "Sensitivity: ${(micSensitivity * 100).roundToInt()}%",
                                                    "Sensibilidad: ${(micSensitivity * 100).roundToInt()}%"
                                                )
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (phase == DryFirePhase.IDLE) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                OutlinedButton(
                                                    onClick = {
                                                        if (autoCalActive) {
                                                            autoCalActive = false
                                                            autoCalLastClickMark = null
                                                            micTestActive = false
                                                            autoCalClicks.clear()
                                                        } else {
                                                            runAfterSafetyCheck {
                                                                autoCalClicks.clear()
                                                                autoCalLastClickMark = null
                                                                autoCalCooldownToken = 0
                                                                testClickCount = 0
                                                                autoCalActive = true
                                                                micTestActive = true
                                                                lastDiagnosticAccepted = true
                                                                lastDiagnosticText = tr(
                                                                    isEs,
                                                                    "Ready: pull trigger (0/3)",
                                                                    "Listo: acciona el gatillo (0/3)"
                                                                )
                                                            }
                                                        }
                                                    },
                                                    shape = RoundedCornerShape(8.dp),
                                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                                ) {
                                                    Text(
                                                        text = if (autoCalActive) {
                                                            tr("Cancel (${autoCalClicks.size}/3)", "Cancelar (${autoCalClicks.size}/3)")
                                                        } else {
                                                            tr("Auto-Set (3)", "Auto (3)")
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                                OutlinedButton(
                                                    onClick = {
                                                        if (micTestActive) {
                                                            autoCalActive = false
                                                            autoCalLastClickMark = null
                                                            autoCalClicks.clear()
                                                            micTestActive = false
                                                        } else {
                                                            runAfterSafetyCheck {
                                                                autoCalActive = false
                                                                autoCalLastClickMark = null
                                                                autoCalClicks.clear()
                                                                testClickCount = 0
                                                                micTestActive = true
                                                            }
                                                        }
                                                    },
                                                    shape = RoundedCornerShape(8.dp),
                                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                                ) {
                                                    Text(
                                                        text = if (micTestActive && !autoCalActive) {
                                                            tr("Stop Test", "Detener prueba")
                                                        } else {
                                                            tr("Test Click", "Probar clic")
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Text(
                                        text = tr(
                                            "Start at 65% or tap Auto-Set (3 clicks). Missing clicks? Slide right. False triggers? Slide left.",
                                            "Inicia en 65% o toca Auto (3 clics). ¿Faltan clics? Sube. ¿Falsos disparos? Baja."
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Slider(
                                        value = micSensitivity,
                                        onValueChange = { v ->
                                            micSensitivity = v
                                            PlatformBridge.setLocalStringPref(PREF_DRY_FIRE_SENSITIVITY, v.toString())
                                        },
                                        valueRange = 0f..1f
                                    )
                                    if (dryFireModelBetaEnabled && phase == DryFirePhase.IDLE) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState())
                                                .testTag(TestTags.DRY_FIRE_DETECTOR_MODE_ROW),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = tr("Beta Detector:", "Detector beta:"),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            listOf(
                                                DryFireDetectorMode.CLASSIC_RULES to tr("Classic", "Clásico"),
                                                DryFireDetectorMode.SHADOW_COMPARE to tr("Shadow", "Sombra"),
                                                DryFireDetectorMode.MODEL_LIVE to tr("Model", "Modelo")
                                            ).forEach { (mode, label) ->
                                                FilterChip(
                                                    selected = detectorMode == mode,
                                                    onClick = {
                                                        detectorMode = mode
                                                        PlatformBridge.setLocalStringPref(PREF_DRY_FIRE_DETECTOR_MODE, mode.storageKey)
                                                        if (mode != DryFireDetectorMode.SHADOW_COMPARE) {
                                                            lastShadowText = null
                                                            lastShadowDisagrees = false
                                                        }
                                                    },
                                                    label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                                                )
                                            }
                                        }
                                    }
                                    if (phase == DryFirePhase.IDLE || phase == DryFirePhase.DONE) {
                                        TextButton(
                                            onClick = {
                                                runAfterSafetyCheck {
                                                    autoCalActive = false
                                                    micTestActive = false
                                                    guidedClicks.clear()
                                                    guidedHolster.clear()
                                                    guidedHolsterSkipped = false
                                                    guidedSafety.clear()
                                                    guidedSafetySkipped = false
                                                    guidedLastClickMark = null
                                                    guidedLastHolsterMark = null
                                                    guidedLastSafetyMark = null
                                                    guidedGetReadyCountdownSec = 0
                                                    guidedResetCountdownSec = 0
                                                    guidedCooldownToken = 0
                                                    guidedStepPhase = GuidedStepPhase.READY
                                                    guidedReportStep = GuidedReportStep.INTRO
                                                    showClickReportDialog = true
                                                }
                                            },
                                            modifier = Modifier.height(32.dp).testTag(TestTags.DRY_FIRE_REPORT_BTN),
                                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = tr(
                                                    "Clicks not registering? Send report",
                                                    "¿No detecta clics? Enviar reporte"
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Drill & Par Settings Card (editable while IDLE / DONE)
                    val editable = phase == DryFirePhase.IDLE || phase == DryFirePhase.DONE
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(tr("Drill & Par Setup", "Configuración del ejercicio"), style = MaterialTheme.typography.titleSmall)

                            // Drill presets
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                presets.forEachIndexed { idx, presetLabel ->
                                    FilterChip(
                                        selected = drillName == presetLabel,
                                        enabled = editable,
                                        onClick = {
                                            drillName = presetLabel
                                            val presetLockout = DryFireTimerEngine.defaultLockoutSecForDrill(presetLabel)
                                            drawLockoutSec = presetLockout
                                            PlatformBridge.setLocalStringPref(PREF_DRY_FIRE_LOCKOUT_SEC, presetLockout.toString())
                                        },
                                        label = { Text(presetLabel, maxLines = 1) },
                                        modifier = Modifier.testTag(TestTags.dryFireDrillPreset(idx))
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = drillName,
                                onValueChange = { if (editable) drillName = it },
                                enabled = editable,
                                label = { Text(tr("Drill Name", "Nombre del ejercicio")) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            HorizontalDivider()

                            // Par Time row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(tr("Par Time Goal (seconds)", "Tiempo Par objetivo (seg)"), style = MaterialTheme.typography.labelLarge)
                                Switch(
                                    checked = parTimeEnabled,
                                    enabled = editable,
                                    onCheckedChange = { parTimeEnabled = it }
                                )
                            }
                            if (parTimeEnabled) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = parTimeText,
                                        onValueChange = { if (editable) parTimeText = it.filter { c -> c.isDigit() || c == '.' } },
                                        enabled = editable,
                                        label = { Text(tr("Par (s)", "Par (s)")) },
                                        singleLine = true,
                                        modifier = Modifier.width(100.dp)
                                    )
                                    Row(
                                        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf("0.80", "1.00", "1.25", "1.50", "2.00", "3.00").forEach { presetPar ->
                                            AssistChip(
                                                enabled = editable,
                                                onClick = { parTimeText = presetPar },
                                                label = { Text("${presetPar}s") }
                                            )
                                        }
                                    }
                                }
                            }

                            // Reps + Rest + Random Delay
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(tr("Reps:", "Reps:"), style = MaterialTheme.typography.labelMedium)
                                listOf(1, 3, 5, 10, 15).forEach { r ->
                                    FilterChip(
                                        selected = targetReps == r,
                                        enabled = editable,
                                        onClick = { targetReps = r },
                                        label = { Text("$r") }
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(tr("Rest:", "Descanso:"), style = MaterialTheme.typography.labelMedium)
                                listOf(2, 4, 6, 8).forEach { s ->
                                    FilterChip(
                                        selected = restSeconds == s,
                                        enabled = editable,
                                        onClick = { restSeconds = s },
                                        label = { Text("${s}s") }
                                    )
                                }
                            }

                            if (micEnabled) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(tr("Draw Lockout:", "Bloqueo:"), style = MaterialTheme.typography.labelMedium)
                                    val lockouts = listOf(
                                        0.25 to TestTags.DRY_FIRE_LOCKOUT_CHIP_25,
                                        0.45 to TestTags.DRY_FIRE_LOCKOUT_CHIP_45,
                                        0.60 to TestTags.DRY_FIRE_LOCKOUT_CHIP_60,
                                        0.80 to TestTags.DRY_FIRE_LOCKOUT_CHIP_80
                                    )
                                    lockouts.forEach { (sec, chipTag) ->
                                        val selected = kotlin.math.abs(drawLockoutSec - sec) < 0.02
                                        val label = when (sec) {
                                            0.25 -> "0.25s"
                                            0.45 -> "0.45s"
                                            0.60 -> "0.60s"
                                            else -> "0.80s"
                                        }
                                        FilterChip(
                                            selected = selected,
                                            enabled = editable,
                                            onClick = {
                                                drawLockoutSec = sec
                                                PlatformBridge.setLocalStringPref(PREF_DRY_FIRE_LOCKOUT_SEC, sec.toString())
                                            },
                                            label = { Text(label, maxLines = 1) },
                                            modifier = Modifier.testTag(chipTag)
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tr("Random start delay (1.5–3.5s)", "Retraso aleatorio de inicio (1.5–3.5s)"),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Switch(
                                    checked = randomDelay,
                                    enabled = editable,
                                    onCheckedChange = { randomDelay = it }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showUnsavedStringsCloseDialog) {
        AlertDialog(
            modifier = Modifier.enableTestTagsAsResourceId(),
            onDismissRequest = { showUnsavedStringsCloseDialog = false },
            title = {
                Text(
                    tr(
                        "Save ${savedStrings.size} Saved ${if (savedStrings.size == 1) "String" else "Strings"}?",
                        "¿Guardar ${savedStrings.size} ${if (savedStrings.size == 1) "serie guardada" else "series guardadas"}?"
                    )
                )
            },
            text = {
                Text(
                    tr(
                        "You have ${savedStrings.size} saved dry-fire ${if (savedStrings.size == 1) "string" else "strings"} in this workout. Save them to your logbook before closing?",
                        "Tienes ${savedStrings.size} ${if (savedStrings.size == 1) "serie guardada" else "series guardadas"} en esta práctica. ¿Guardarlas antes de cerrar?"
                    )
                )
            },
            confirmButton = {
                Button(
                    modifier = Modifier.testTag(TestTags.DRY_FIRE_CLOSE_SAVE_BTN),
                    onClick = {
                        showUnsavedStringsCloseDialog = false
                        commitStringsAndClose(includeActiveReps = false)
                    }
                ) {
                    Text(tr("Save & Close", "Guardar y cerrar"), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        modifier = Modifier.testTag(TestTags.DRY_FIRE_CLOSE_DISCARD_BTN),
                        onClick = {
                            showUnsavedStringsCloseDialog = false
                            savedStrings.clear()
                            dismissWithElapsed()
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text(tr("Discard All", "Descartar"))
                    }
                    TextButton(
                        modifier = Modifier.testTag(TestTags.DRY_FIRE_CLOSE_STAY_BTN),
                        onClick = { showUnsavedStringsCloseDialog = false }
                    ) {
                        Text(tr("Stay", "Quedarse"))
                    }
                }
            }
        )
    }

    if (showClickReportDialog) {
        DryFireClickReportDialog(
            initialManufacturer = selectedFirearm?.manufacturer.orEmpty(),
            initialModel = selectedFirearm?.model.orEmpty(),
            clickClass = selectedClickClass,
            sensitivity = micSensitivity,
            drawLockoutSec = drawLockoutSec,
            detectorMode = effectiveDetectorMode,
            isSignedInForCloudReport = isSignedInForCloudReport,
            step = guidedReportStep,
            stepPhase = guidedStepPhase,
            guidedClicks = guidedClicks.toList(),
            guidedHolster = guidedHolster.toList(),
            holsterSkipped = guidedHolsterSkipped,
            guidedSafety = guidedSafety.toList(),
            safetySkipped = guidedSafetySkipped,
            getReadyCountdownSec = guidedGetReadyCountdownSec,
            resetCountdownSec = guidedResetCountdownSec,
            micLevel = micLevel,
            recentEvents = DryFireDiagnosticsBuffer.snapshotEvents(),
            onStartGuidedClicks = {
                guidedClicks.clear()
                guidedHolster.clear()
                guidedHolsterSkipped = false
                guidedSafety.clear()
                guidedSafetySkipped = false
                guidedLastClickMark = null
                guidedLastHolsterMark = null
                guidedLastSafetyMark = null
                guidedGetReadyCountdownSec = 0
                guidedResetCountdownSec = 0
                guidedCooldownToken = 0
                guidedStepPhase = GuidedStepPhase.READY
                guidedReportStep = GuidedReportStep.CLICKS
            },
            onBeginStep = {
                guidedLastClickMark = null
                guidedLastHolsterMark = null
                guidedLastSafetyMark = null
                guidedResetCountdownSec = 0
                guidedCooldownToken = 0
                guidedGetReadyCountdownSec = GUIDED_GET_READY_SECONDS
                guidedStepPhase = GuidedStepPhase.COUNTDOWN
                guidedGetReadyToken++
            },
            onRedoStep = {
                when (guidedReportStep) {
                    GuidedReportStep.CLICKS -> {
                        guidedClicks.clear()
                        guidedLastClickMark = null
                    }
                    GuidedReportStep.HOLSTER -> {
                        guidedHolster.clear()
                        guidedHolsterSkipped = false
                        guidedLastHolsterMark = null
                    }
                    GuidedReportStep.SAFETY -> {
                        guidedSafety.clear()
                        guidedSafetySkipped = false
                        guidedLastSafetyMark = null
                    }
                    else -> Unit
                }
                guidedGetReadyCountdownSec = 0
                guidedResetCountdownSec = 0
                guidedCooldownToken = 0
                guidedStepPhase = GuidedStepPhase.READY
            },
            onContinueToHolster = {
                guidedLastClickMark = null
                guidedLastHolsterMark = null
                guidedGetReadyCountdownSec = 0
                guidedResetCountdownSec = 0
                guidedCooldownToken = 0
                guidedStepPhase = GuidedStepPhase.READY
                guidedReportStep = GuidedReportStep.HOLSTER
            },
            onSkipHolster = {
                guidedHolster.clear()
                guidedHolsterSkipped = true
                guidedLastHolsterMark = null
                guidedLastSafetyMark = null
                guidedGetReadyCountdownSec = 0
                guidedResetCountdownSec = 0
                guidedCooldownToken = 0
                guidedStepPhase = GuidedStepPhase.READY
                guidedReportStep = GuidedReportStep.SAFETY
            },
            onContinueToSafetyFromHolster = {
                guidedHolsterSkipped = false
                guidedLastHolsterMark = null
                guidedLastSafetyMark = null
                guidedGetReadyCountdownSec = 0
                guidedResetCountdownSec = 0
                guidedCooldownToken = 0
                guidedStepPhase = GuidedStepPhase.READY
                guidedReportStep = GuidedReportStep.SAFETY
            },
            onSkipSafety = {
                guidedSafety.clear()
                guidedSafetySkipped = true
                guidedLastSafetyMark = null
                guidedGetReadyCountdownSec = 0
                guidedResetCountdownSec = 0
                guidedCooldownToken = 0
                guidedStepPhase = GuidedStepPhase.READY
                guidedReportStep = GuidedReportStep.REVIEW
            },
            onContinueToReviewFromSafety = {
                guidedSafetySkipped = false
                guidedLastSafetyMark = null
                guidedGetReadyCountdownSec = 0
                guidedResetCountdownSec = 0
                guidedCooldownToken = 0
                guidedStepPhase = GuidedStepPhase.READY
                guidedReportStep = GuidedReportStep.REVIEW
            },
            onUseRecentEvents = {
                guidedGetReadyCountdownSec = 0
                guidedResetCountdownSec = 0
                guidedCooldownToken = 0
                guidedStepPhase = GuidedStepPhase.READY
                guidedReportStep = GuidedReportStep.REVIEW
            },
            onMarkDone = {
                guidedGetReadyCountdownSec = 0
                guidedResetCountdownSec = 0
                guidedCooldownToken = 0
                guidedStepPhase = GuidedStepPhase.READY
                guidedReportStep = GuidedReportStep.DONE
            },
            onDismiss = {
                showClickReportDialog = false
                guidedLastClickMark = null
                guidedLastHolsterMark = null
                guidedLastSafetyMark = null
                guidedGetReadyCountdownSec = 0
                guidedResetCountdownSec = 0
                guidedCooldownToken = 0
                guidedStepPhase = GuidedStepPhase.READY
                guidedReportStep = GuidedReportStep.INTRO
            }
        )
    }

    if (showSafetyDialog) {
        DryFireSafetyCheckDialog(
            onConfirm = {
                safetyConfirmed = true
                showSafetyDialog = false
                val next = pendingAfterSafety
                pendingAfterSafety = null
                next?.invoke()
            },
            onCancel = {
                showSafetyDialog = false
                pendingAfterSafety = null
            }
        )
    }
}
