package com.rangevault.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rangevault.domain.DryFireClickModelWeights
import com.rangevault.domain.DryFireDetectorMode
import com.rangevault.domain.DryFireReportEvent
import com.rangevault.domain.DryFireReportPayload
import com.rangevault.domain.DryFireTimerEngine
import com.rangevault.domain.FirearmCatalog
import com.rangevault.domain.FirearmClickClass
import com.rangevault.domain.RangePresetCatalog
import com.rangevault.i18n.LocalIsSpanish
import com.rangevault.i18n.tr
import com.rangevault.platform.PlatformBridge
import com.rangevault.ui.TestTags
import com.rangevault.ui.components.ComboDropdownField
import com.rangevault.ui.enableTestTagsAsResourceId
import com.rangevault.ui.theme.RangeColors
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

enum class GuidedReportStep {
    INTRO,
    CLICKS,
    HOLSTER,
    SAFETY,
    REVIEW,
    DONE
}

enum class GuidedStepPhase {
    READY,
    COUNTDOWN,
    LISTENING,
    COMPLETE
}

const val GUIDED_REPORT_TARGET_CLICKS = 5
const val GUIDED_REPORT_TARGET_HOLSTER = 3
const val GUIDED_REPORT_TARGET_SAFETY = 3

const val GUIDED_GET_READY_SECONDS = 4
const val GUIDED_CLICK_RESET_SECONDS = 4
const val GUIDED_HOLSTER_RESET_SECONDS = 4
const val GUIDED_SAFETY_RESET_SECONDS = 2

@Composable
fun DryFireClickReportDialog(
    initialManufacturer: String,
    initialModel: String,
    clickClass: FirearmClickClass,
    sensitivity: Float,
    drawLockoutSec: Double,
    detectorMode: DryFireDetectorMode,
    isSignedInForCloudReport: Boolean,
    step: GuidedReportStep,
    stepPhase: GuidedStepPhase,
    guidedClicks: List<DryFireReportEvent>,
    guidedHolster: List<DryFireReportEvent>,
    holsterSkipped: Boolean,
    guidedSafety: List<DryFireReportEvent>,
    safetySkipped: Boolean,
    getReadyCountdownSec: Int,
    resetCountdownSec: Int,
    micLevel: Float,
    recentEvents: List<DryFireReportEvent>,
    onStartGuidedClicks: () -> Unit,
    onBeginStep: () -> Unit,
    onRedoStep: () -> Unit,
    onContinueToHolster: () -> Unit,
    onSkipHolster: () -> Unit,
    onContinueToSafetyFromHolster: () -> Unit,
    onSkipSafety: () -> Unit,
    onContinueToReviewFromSafety: () -> Unit,
    onUseRecentEvents: () -> Unit,
    onMarkDone: () -> Unit,
    onDismiss: () -> Unit
) {
    val isEs = LocalIsSpanish.current
    val clipboardManager = LocalClipboardManager.current
    var manufacturerDraft by remember(initialManufacturer) { mutableStateOf(initialManufacturer.trim().take(100)) }
    var modelDraft by remember(initialModel) { mutableStateOf(initialModel.trim().take(100)) }
    var userNote by remember { mutableStateOf("") }
    var useRecentOnly by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var sendError by remember { mutableStateOf<String?>(null) }
    var copiedFlash by remember { mutableStateOf(false) }
    var statusTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(copiedFlash) {
        if (copiedFlash) {
            delay(1500L)
            copiedFlash = false
        }
    }

    val deviceInfo = remember { PlatformBridge.getDeviceInfoSummary() }
    val appVersion = remember { PlatformBridge.getAppVersionName() }
    val platformName = remember { PlatformBridge.getPlatformName() }
    val canUploadToCloud = isSignedInForCloudReport && PlatformBridge.isFirebaseConfigured() && PlatformBridge.isOnline()

    val publicFirearmLabel = DryFireReportPayload.publicFirearmLabel(manufacturerDraft, modelDraft)

    fun buildPayload(): DryFireReportPayload {
        val eventsToSend = if (useRecentOnly) {
            recentEvents
        } else {
            (guidedClicks + guidedHolster + guidedSafety).ifEmpty { recentEvents }
        }
        val cleanMfr = manufacturerDraft.trim().take(100)
        val cleanModel = modelDraft.trim().take(100)
        return DryFireReportPayload(
            createdAt = PlatformBridge.nowIsoTimestamp(),
            firearmName = DryFireReportPayload.publicFirearmLabel(cleanMfr, cleanModel),
            manufacturer = cleanMfr,
            model = cleanModel,
            clickClass = clickClass.name,
            sensitivity = sensitivity.coerceIn(0f, 1f).toDouble(),
            drawLockoutSec = drawLockoutSec.coerceIn(0.0, 5.0),
            platform = platformName,
            deviceInfo = deviceInfo.take(160),
            appVersion = appVersion.take(40),
            sampleRate = 48000,
            detectorMode = detectorMode.storageKey,
            modelVersion = DryFireClickModelWeights.MODEL_VERSION,
            guidedClickCount = if (useRecentOnly) 0 else guidedClicks.size,
            guidedHolsterCount = if (useRecentOnly) 0 else guidedHolster.size,
            holsterSkipped = if (useRecentOnly) false else holsterSkipped,
            guidedSafetyCount = if (useRecentOnly) 0 else guidedSafety.size,
            safetySkipped = if (useRecentOnly) false else safetySkipped,
            userNote = userNote.trim().take(1000),
            events = eventsToSend.takeLast(80)
        )
    }

    Dialog(
        onDismissRequest = { if (!sending) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .padding(vertical = 16.dp)
                .enableTestTagsAsResourceId(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (step) {
                    GuidedReportStep.INTRO -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("Report Click Issue", "Reportar problema de clic"),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            TextButton(
                                onClick = onDismiss,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = tr("Cancel", "Cancelar"),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Text(
                            text = tr(
                                "Send quick numeric measurements so we can tune RangeVault for your firearm and phone. Zero audio is ever recorded, saved, or uploaded.",
                                "Envía mediciones numéricas rápidas para ajustar RangeVault a tu arma y teléfono. Nunca se graba, guarda ni sube audio."
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val sensPct = (sensitivity.coerceIn(0f, 1f) * 100f).roundToInt()
                                Text(
                                    text = "$publicFirearmLabel • ${clickClass.name}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Sensitivity: $sensPct% • Lockout: ${DryFireTimerEngine.formatSeconds(drawLockoutSec)}s",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (deviceInfo.isNotBlank()) {
                                    Text(
                                        text = "$deviceInfo" + (if (appVersion.isNotBlank()) " • v$appVersion" else ""),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        Text(
                            text = tr(
                                "3 calm steps (mic stays paused between steps):\n• Step 1: 5 trigger clicks (4s reset)\n• Step 2: 3 holster draws — optional (4s re-holster)\n• Step 3: 3 safety clicks — optional (2s pause)",
                                "3 pasos con calma (el micrófono se pausa entre pasos):\n• Paso 1: 5 clics de gatillo (4s para rearmar)\n• Paso 2: 3 desenfundes — opcional (4s para enfundar)\n• Paso 3: 3 clics del seguro — opcional (2s de pausa)"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                useRecentOnly = false
                                onStartGuidedClicks()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag(TestTags.DRY_FIRE_REPORT_START_GUIDED_BTN),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = tr(
                                    "Start Guided Check",
                                    "Iniciar prueba guiada"
                                ),
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                        }
                        if (recentEvents.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    useRecentOnly = true
                                    onUseRecentEvents()
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = tr(
                                        "Send Recent String Data (${recentEvents.size})",
                                        "Enviar datos recientes (${recentEvents.size})"
                                    ),
                                    fontSize = 15.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    GuidedReportStep.CLICKS,
                    GuidedReportStep.HOLSTER,
                    GuidedReportStep.SAFETY -> {
                        val stepNumber = when (step) {
                            GuidedReportStep.CLICKS -> 1
                            GuidedReportStep.HOLSTER -> 2
                            else -> 3
                        }
                        val count = when (step) {
                            GuidedReportStep.CLICKS -> guidedClicks.size
                            GuidedReportStep.HOLSTER -> guidedHolster.size
                            else -> guidedSafety.size
                        }
                        val target = when (step) {
                            GuidedReportStep.CLICKS -> GUIDED_REPORT_TARGET_CLICKS
                            GuidedReportStep.HOLSTER -> GUIDED_REPORT_TARGET_HOLSTER
                            else -> GUIDED_REPORT_TARGET_SAFETY
                        }
                        val accentColor = when (step) {
                            GuidedReportStep.CLICKS -> MaterialTheme.colorScheme.primary
                            else -> RangeColors.TacticalAmber
                        }
                        val stepBadgeText = when (step) {
                            GuidedReportStep.CLICKS -> tr("STEP 1/3 • TRIGGER CLICKS", "PASO 1/3 • CLICS DE GATILLO")
                            GuidedReportStep.HOLSTER -> tr("STEP 2/3 • HOLSTER DRAWS", "PASO 2/3 • DESENFUNDES")
                            else -> tr("STEP 3/3 • SAFETY CLICKS", "PASO 3/3 • CLICS DEL SEGURO")
                        }
                        val readyInstructions = when (step) {
                            GuidedReportStep.CLICKS -> tr(
                                "Unloaded firearm only. Place your phone in your normal dry-fire spot. Pull the trigger 5 times — you'll get 4 seconds after each click to reset.",
                                "Solo con el arma descargada. Coloca el teléfono en tu posición normal. Acciona el gatillo 5 veces — tendrás 4 segundos tras cada clic para rearmar."
                            )
                            GuidedReportStep.HOLSTER -> tr(
                                "Holster your unloaded firearm first. When listening starts, draw 3 times WITHOUT pulling the trigger — you'll get 4 seconds to re-holster between draws. No holster? Tap Skip.",
                                "Enfunda primero tu arma descargada. Al iniciar la escucha, desenfunda 3 veces SIN accionar el gatillo — tendrás 4 segundos para re-enfundar. ¿Sin funda? Toca Omitir."
                            )
                            else -> tr(
                                "Remove your unloaded firearm from the holster and cock the hammer or slide if needed so the manual safety moves freely. Click the safety ON/OFF 3 times WITHOUT pulling the trigger. No manual safety? Tap Skip.",
                                "Saca tu arma descargada de la funda y monta el martillo o la corredera si es necesario para mover el seguro manual. Acciona el seguro 3 veces SIN presionar el gatillo. ¿Sin seguro manual? Toca Omitir."
                            )
                        }
                        val startButtonLabel = when (step) {
                            GuidedReportStep.CLICKS -> tr("Start Step 1 (${GUIDED_GET_READY_SECONDS}s)", "Iniciar Paso 1 (${GUIDED_GET_READY_SECONDS}s)")
                            GuidedReportStep.HOLSTER -> tr("Start Step 2 (${GUIDED_GET_READY_SECONDS}s)", "Iniciar Paso 2 (${GUIDED_GET_READY_SECONDS}s)")
                            else -> tr("Start Step 3 (${GUIDED_GET_READY_SECONDS}s)", "Iniciar Paso 3 (${GUIDED_GET_READY_SECONDS}s)")
                        }
                        val activePrompt = when (step) {
                            GuidedReportStep.CLICKS -> tr("PULL TRIGGER", "ACCIONA EL GATILLO")
                            GuidedReportStep.HOLSTER -> tr("DRAW NOW", "DESENFUNDA")
                            else -> tr("CLICK SAFETY", "MUEVE EL SEGURO")
                        }
                        val resetHeadline = when (step) {
                            GuidedReportStep.CLICKS -> tr("RESET TRIGGER", "REARMA EL GATILLO")
                            GuidedReportStep.HOLSTER -> tr("RE-HOLSTER", "RE-ENFUNDA")
                            else -> tr("WAIT", "ESPERA")
                        }
                        val nextLabel = when (step) {
                            GuidedReportStep.CLICKS -> tr("Next: Holster Draws", "Siguiente: Desenfundes")
                            GuidedReportStep.HOLSTER -> tr("Next: Safety Clicks", "Siguiente: Clics del seguro")
                            else -> tr("Review & Send", "Revisar y enviar")
                        }
                        val onNext: () -> Unit = when (step) {
                            GuidedReportStep.CLICKS -> onContinueToHolster
                            GuidedReportStep.HOLSTER -> onContinueToSafetyFromHolster
                            else -> onContinueToReviewFromSafety
                        }
                        val skipTag = when (step) {
                            GuidedReportStep.HOLSTER -> TestTags.DRY_FIRE_REPORT_SKIP_HOLSTER_BTN
                            GuidedReportStep.SAFETY -> TestTags.DRY_FIRE_REPORT_SKIP_SAFETY_BTN
                            else -> null
                        }
                        val onSkip: (() -> Unit)? = when (step) {
                            GuidedReportStep.HOLSTER -> onSkipHolster
                            GuidedReportStep.SAFETY -> onSkipSafety
                            else -> null
                        }

                        // Top header with step pill & Cancel
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = accentColor.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f))
                                ) {
                                    Text(
                                        text = stepBadgeText,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = accentColor
                                    )
                                }
                            }
                            TextButton(
                                onClick = onDismiss,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = tr("Cancel", "Cancelar"),
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        // 3-segment step indicator
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (idx in 1..3) {
                                val segColor = when {
                                    idx < stepNumber -> RangeColors.SyncEmerald
                                    idx == stepNumber -> accentColor
                                    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(segColor)
                                )
                            }
                        }

                        // Main high-contrast 4-foot-readable card
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(
                                width = 1.5.dp,
                                color = when (stepPhase) {
                                    GuidedStepPhase.READY -> RangeColors.SkyInfo.copy(alpha = 0.45f)
                                    GuidedStepPhase.COUNTDOWN -> RangeColors.TacticalAmber.copy(alpha = 0.7f)
                                    GuidedStepPhase.LISTENING -> if (resetCountdownSec > 0) {
                                        RangeColors.SyncEmerald.copy(alpha = 0.7f)
                                    } else {
                                        accentColor.copy(alpha = 0.75f)
                                    }
                                    GuidedStepPhase.COMPLETE -> RangeColors.SyncEmerald.copy(alpha = 0.75f)
                                }
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                when (stepPhase) {
                                    GuidedStepPhase.READY -> {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = RangeColors.SkyInfo.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = tr("MIC PAUSED • GET READY", "MICRÓFONO EN PAUSA • PREPÁRATE"),
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = RangeColors.SkyInfo,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                        Text(
                                            text = readyInstructions,
                                            fontSize = 18.sp,
                                            lineHeight = 25.sp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            textAlign = TextAlign.Center
                                        )
                                        Text(
                                            text = tr(
                                                "Tap Start when ready, then set your phone down during the 4s countdown.",
                                                "Toca Iniciar cuando estés listo y apoya el teléfono durante la cuenta de 4s."
                                            ),
                                            fontSize = 14.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                    }

                                    GuidedStepPhase.COUNTDOWN -> {
                                        Text(
                                            text = if (getReadyCountdownSec > 0) "$getReadyCountdownSec" else "1",
                                            fontSize = 76.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = RangeColors.TacticalAmber,
                                            style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum")
                                        )
                                        Text(
                                            text = tr("GET READY", "PREPÁRATE"),
                                            fontSize = 28.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = RangeColors.TacticalAmber,
                                            textAlign = TextAlign.Center
                                        )
                                        Text(
                                            text = tr(
                                                "Place phone & take your stance...",
                                                "Coloca el teléfono y toma posición..."
                                            ),
                                            fontSize = 18.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                    }

                                    GuidedStepPhase.LISTENING -> {
                                        if (resetCountdownSec > 0) {
                                            Text(
                                                text = "$resetCountdownSec",
                                                fontSize = 72.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = RangeColors.SyncEmerald,
                                                style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum")
                                            )
                                            Text(
                                                text = resetHeadline,
                                                fontSize = 28.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = RangeColors.SyncEmerald,
                                                textAlign = TextAlign.Center
                                            )
                                            Text(
                                                text = tr(
                                                    "Captured $count / $target ✓",
                                                    "Capturados $count / $target ✓"
                                                ),
                                                fontSize = 20.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        } else {
                                            Text(
                                                text = "$count / $target",
                                                fontSize = 64.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = accentColor,
                                                style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum")
                                            )
                                            Text(
                                                text = activePrompt,
                                                fontSize = 30.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                textAlign = TextAlign.Center
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(10.dp)
                                                        .clip(CircleShape)
                                                        .background(RangeColors.SyncEmerald)
                                                )
                                                Text(
                                                    text = tr("MIC LIVE", "MICRÓFONO ACTIVO"),
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = RangeColors.SyncEmerald
                                                )
                                            }
                                            // Live level meter bar for 4-foot confirmation
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(10.dp)
                                                    .clip(RoundedCornerShape(5.dp))
                                                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.28f))
                                            ) {
                                                val fillFrac = micLevel.coerceIn(0f, 1f)
                                                if (fillFrac > 0.01f) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth(fillFrac)
                                                            .fillMaxHeight()
                                                            .clip(RoundedCornerShape(5.dp))
                                                            .background(
                                                                if (fillFrac > 0.65f) RangeColors.TacticalAmber
                                                                else RangeColors.SyncEmerald
                                                            )
                                                    )
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        LinearProgressIndicator(
                                            progress = { (count.toFloat() / target).coerceIn(0f, 1f) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(12.dp)
                                                .clip(RoundedCornerShape(6.dp)),
                                            color = if (resetCountdownSec > 0) RangeColors.SyncEmerald else accentColor,
                                            trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                        )
                                    }

                                    GuidedStepPhase.COMPLETE -> {
                                        Text(
                                            text = "✓ $count / $target",
                                            fontSize = 60.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = RangeColors.SyncEmerald,
                                            style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum")
                                        )
                                        Text(
                                            text = tr("STEP COMPLETE", "PASO COMPLETO"),
                                            fontSize = 26.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = RangeColors.SyncEmerald,
                                            textAlign = TextAlign.Center
                                        )
                                        Text(
                                            text = tr(
                                                "Mic is paused. Take your time setting up the next step.",
                                                "Micrófono en pausa. Tómate tu tiempo para preparar el siguiente paso."
                                            ),
                                            fontSize = 17.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }

                        // Action buttons per phase
                        when (stepPhase) {
                            GuidedStepPhase.READY -> {
                                Button(
                                    onClick = onBeginStep,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .testTag(TestTags.DRY_FIRE_REPORT_BEGIN_STEP_BTN),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = accentColor)
                                ) {
                                    Text(
                                        text = startButtonLabel,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF140A07),
                                        textAlign = TextAlign.Center
                                    )
                                }
                                if (onSkip != null && skipTag != null) {
                                    OutlinedButton(
                                        onClick = onSkip,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag(skipTag),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                                    ) {
                                        Text(
                                            text = tr("Skip", "Omitir"),
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }

                            GuidedStepPhase.COUNTDOWN -> {
                                OutlinedButton(
                                    onClick = onRedoStep,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                                ) {
                                    Text(
                                        text = tr("Pause", "Pausar"),
                                        fontSize = 16.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }

                            GuidedStepPhase.LISTENING -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = onRedoStep,
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
                                    ) {
                                        Text(
                                            text = tr("Redo Step", "Rehacer"),
                                            fontSize = 15.sp,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                    Button(
                                        onClick = onNext,
                                        enabled = if (step == GuidedReportStep.CLICKS) count > 0 else true,
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
                                    ) {
                                        Text(
                                            text = tr("Continue", "Continuar"),
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }

                            GuidedStepPhase.COMPLETE -> {
                                Button(
                                    onClick = onNext,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = RangeColors.SyncEmerald)
                                ) {
                                    Text(
                                        text = nextLabel,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF061A08),
                                        textAlign = TextAlign.Center
                                    )
                                }
                                OutlinedButton(
                                    onClick = onRedoStep,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                                ) {
                                    Text(
                                        text = tr("Redo Step", "Rehacer paso"),
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }

                    GuidedReportStep.REVIEW -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("Review & Send Report", "Revisar y enviar reporte"),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            TextButton(
                                onClick = onDismiss,
                                enabled = !sending,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = tr("Cancel", "Cancelar"),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        val summaryText = if (useRecentOnly) {
                            tr(
                                "${recentEvents.size} recent numeric events • zero audio",
                                "${recentEvents.size} eventos numéricos recientes • cero audio"
                            )
                        } else {
                            val holsterPart = if (holsterSkipped) {
                                tr("holster skipped", "funda omitida")
                            } else {
                                tr("${guidedHolster.size} holster", "${guidedHolster.size} funda")
                            }
                            val safetyPart = if (safetySkipped) {
                                tr("safety skipped", "seguro omitido")
                            } else {
                                tr("${guidedSafety.size} safety", "${guidedSafety.size} seguro")
                            }
                            tr(
                                "${guidedClicks.size} clicks • $holsterPart • $safetyPart • zero audio",
                                "${guidedClicks.size} clics • $holsterPart • $safetyPart • cero audio"
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(summaryText, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "$publicFirearmLabel • ${clickClass.name} • $platformName",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        val mfgOptions = remember(initialManufacturer) {
                            RangePresetCatalog.mergeHistoryWithPresets(
                                history = listOf(initialManufacturer),
                                presets = FirearmCatalog.manufacturerNames
                            )
                        }
                        val modelOptions = remember(initialModel, manufacturerDraft) {
                            RangePresetCatalog.mergeHistoryWithPresets(
                                history = listOf(initialModel),
                                presets = FirearmCatalog.modelsForManufacturer(manufacturerDraft).map { it.model }
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ComboDropdownField(
                                value = manufacturerDraft,
                                onValueChange = { manufacturerDraft = it.take(100) },
                                label = tr("Manufacturer", "Marca"),
                                options = mfgOptions,
                                modifier = Modifier.weight(1f)
                            )
                            ComboDropdownField(
                                value = modelDraft,
                                onValueChange = { modelDraft = it.take(100) },
                                label = tr("Model", "Modelo"),
                                options = modelOptions,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            text = tr(
                                "Only Manufacturer & Model are sent — never your custom firearm nickname.",
                                "Solo se envía marca y modelo — nunca tu apodo personalizado."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = userNote,
                            onValueChange = { userNote = it.take(1000) },
                            label = { Text(tr("Optional note (e.g. room, distance, issue)", "Nota opcional (ej. cuarto, distancia, falla)")) },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (!canUploadToCloud) {
                            Text(
                                text = tr(
                                    "Not signed in or offline — tap Copy below to share it manually.",
                                    "Sin sesión o sin conexión — toca Copiar para compartirlo manualmente."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = RangeColors.TacticalAmber
                            )
                        }
                        sendError?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        if (copiedFlash) {
                            Text(
                                text = tr("Copied to clipboard ✓", "Copiado al portapapeles ✓"),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = RangeColors.SyncEmerald
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val text = buildPayload().formatShareSummary()
                                    clipboardManager.setText(AnnotatedString(text))
                                    copiedFlash = true
                                },
                                enabled = !sending,
                                modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = if (copiedFlash) tr("Copied ✓", "Copiado ✓") else tr("Copy", "Copiar"),
                                    fontSize = 16.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                            if (canUploadToCloud) {
                                Button(
                                    onClick = {
                                        sending = true
                                        sendError = null
                                        val payload = buildPayload()
                                        val reportId = PlatformBridge.generateUuid()
                                        PlatformBridge.submitDryFireReport(
                                            reportId = reportId,
                                            reportJson = payload.toJson(),
                                            onSuccess = {
                                                sending = false
                                                statusTick++
                                                onMarkDone()
                                            },
                                            onError = { err ->
                                                sending = false
                                                sendError = err
                                            }
                                        )
                                    },
                                    enabled = !sending,
                                    modifier = Modifier
                                        .weight(1.4f)
                                        .heightIn(min = 50.dp)
                                        .testTag(TestTags.DRY_FIRE_REPORT_SEND_BTN),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
                                ) {
                                    Text(
                                        text = if (sending) tr("Sending...", "Enviando...") else tr("Send Report", "Enviar reporte"),
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }

                    GuidedReportStep.DONE -> {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text(
                                text = "✓",
                                fontSize = 56.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = RangeColors.SyncEmerald
                            )
                            Text(
                                text = tr("Report Sent", "Reporte enviado"),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = RangeColors.SyncEmerald
                            )
                            Text(
                                text = tr(
                                    "Thank you! Your numeric click report was sent. This helps us tune RangeVault for your firearm and phone.",
                                    "¡Gracias! Se envió tu reporte numérico. Esto nos ayuda a ajustar RangeVault para tu arma y teléfono."
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = onDismiss,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = tr("Done", "Listo"),
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
