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
import com.rangevault.i18n.LocalAppLocale
import com.rangevault.i18n.t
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
    val locale = LocalAppLocale.current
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
                                text = t("dfreport.report_click_issue"),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            TextButton(
                                onClick = onDismiss,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = t("dfreport.cancel"),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Text(
                            text = t("dfreport.send_quick_numeric_measurements_so_we"),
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
                            text = t("dfreport.3_calm_steps_mic_stays_paused_between"),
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
                                text = t("dfreport.start_guided_check"),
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
                                    text = t("dfreport.send_recent_string_data", recentEvents.size),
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
                            GuidedReportStep.CLICKS -> t("dfreport.step_1_3_trigger_clicks")
                            GuidedReportStep.HOLSTER -> t("dfreport.step_2_3_holster_draws")
                            else -> t("dfreport.step_3_3_safety_clicks")
                        }
                        val readyInstructions = when (step) {
                            GuidedReportStep.CLICKS -> t("dfreport.unloaded_firearm_only_place_your_phone")
                            GuidedReportStep.HOLSTER -> t("dfreport.holster_your_unloaded_firearm_first_wh")
                            else -> t("dfreport.remove_your_unloaded_firearm_from_the")
                        }
                        val startButtonLabel = when (step) {
                            GuidedReportStep.CLICKS -> t("dfreport.start_step_1_s", GUIDED_GET_READY_SECONDS)
                            GuidedReportStep.HOLSTER -> t("dfreport.start_step_2_s", GUIDED_GET_READY_SECONDS)
                            else -> t("dfreport.start_step_3_s", GUIDED_GET_READY_SECONDS)
                        }
                        val activePrompt = when (step) {
                            GuidedReportStep.CLICKS -> t("dfreport.pull_trigger")
                            GuidedReportStep.HOLSTER -> t("dfreport.draw_now")
                            else -> t("dfreport.click_safety")
                        }
                        val resetHeadline = when (step) {
                            GuidedReportStep.CLICKS -> t("dfreport.reset_trigger")
                            GuidedReportStep.HOLSTER -> t("dfreport.re_holster")
                            else -> t("dfreport.wait")
                        }
                        val nextLabel = when (step) {
                            GuidedReportStep.CLICKS -> t("dfreport.next_holster_draws")
                            GuidedReportStep.HOLSTER -> t("dfreport.next_safety_clicks")
                            else -> t("dfreport.review_send")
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
                                    text = t("dfreport.cancel"),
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
                                                text = t("dfreport.mic_paused_get_ready"),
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
                                            text = t("dfreport.tap_start_when_ready_then_set_your_pho"),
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
                                            text = t("dfreport.get_ready"),
                                            fontSize = 28.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = RangeColors.TacticalAmber,
                                            textAlign = TextAlign.Center
                                        )
                                        Text(
                                            text = t("dfreport.place_phone_take_your_stance"),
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
                                                text = t("dfreport.captured", count, target),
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
                                                    text = t("dfreport.mic_live"),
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
                                            text = t("dfreport.step_complete"),
                                            fontSize = 26.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = RangeColors.SyncEmerald,
                                            textAlign = TextAlign.Center
                                        )
                                        Text(
                                            text = t("dfreport.mic_is_paused_take_your_time_setting_u"),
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
                                            text = t("dfreport.skip"),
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
                                        text = t("dfreport.pause"),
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
                                            text = t("dfreport.redo_step"),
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
                                            text = t("dfreport.continue"),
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
                                        text = t("dfreport.redo_step_2"),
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
                                text = t("dfreport.review_send_report"),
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
                                    text = t("dfreport.cancel"),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        val summaryText = if (useRecentOnly) {
                            t("dfreport.recent_numeric_events_zero_audio", recentEvents.size)
                        } else {
                            val holsterPart = if (holsterSkipped) {
                                t("dfreport.holster_skipped")
                            } else {
                                t("dfreport.holster", guidedHolster.size)
                            }
                            val safetyPart = if (safetySkipped) {
                                t("dfreport.safety_skipped")
                            } else {
                                t("dfreport.safety", guidedSafety.size)
                            }
                            t("dfreport.clicks_zero_audio", guidedClicks.size, holsterPart, safetyPart)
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
                                label = t("dfreport.manufacturer"),
                                options = mfgOptions,
                                modifier = Modifier.weight(1f)
                            )
                            ComboDropdownField(
                                value = modelDraft,
                                onValueChange = { modelDraft = it.take(100) },
                                label = t("dfreport.model"),
                                options = modelOptions,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            text = t("dfreport.only_manufacturer_model_are_sent_never"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = userNote,
                            onValueChange = { userNote = it.take(1000) },
                            label = { Text(t("dfreport.optional_note_e_g_room_distance_issue")) },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (!canUploadToCloud) {
                            Text(
                                text = t("dfreport.not_signed_in_or_offline_tap_copy_belo"),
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
                                text = t("dfreport.copied_to_clipboard"),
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
                                    text = if (copiedFlash) t("dfreport.copied") else t("dfreport.copy"),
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
                                        text = if (sending) t("dfreport.sending") else t("dfreport.send_report"),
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
                                text = t("dfreport.report_sent"),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = RangeColors.SyncEmerald
                            )
                            Text(
                                text = t("dfreport.thank_you_your_numeric_click_report_wa"),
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
                                    text = t("dfreport.done"),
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
