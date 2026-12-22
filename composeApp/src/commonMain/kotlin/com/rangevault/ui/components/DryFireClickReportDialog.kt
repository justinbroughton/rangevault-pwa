package com.rangevault.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rangevault.domain.DryFireAcousticEngine
import com.rangevault.domain.DryFireClickModelWeights
import com.rangevault.domain.DryFireDetectorMode
import com.rangevault.domain.DryFireDiagnosticsBuffer
import com.rangevault.domain.DryFireReportEvent
import com.rangevault.domain.DryFireReportPayload
import com.rangevault.domain.DryFireTimerEngine
import com.rangevault.domain.FirearmClickClass
import com.rangevault.i18n.LocalIsSpanish
import com.rangevault.i18n.tr
import com.rangevault.platform.PlatformBridge
import com.rangevault.ui.TestTags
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

const val GUIDED_REPORT_TARGET_CLICKS = 5
const val GUIDED_REPORT_TARGET_HOLSTER = 3
const val GUIDED_REPORT_TARGET_SAFETY = 3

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
    guidedClicks: List<DryFireReportEvent>,
    guidedHolster: List<DryFireReportEvent>,
    holsterSkipped: Boolean,
    guidedSafety: List<DryFireReportEvent>,
    safetySkipped: Boolean,
    resetCountdownSec: Int,
    recentEvents: List<DryFireReportEvent>,
    onStartGuidedClicks: () -> Unit,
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

    AlertDialog(
        modifier = Modifier.enableTestTagsAsResourceId(),
        onDismissRequest = { if (!sending) onDismiss() },
        title = {
            Text(
                text = when (step) {
                    GuidedReportStep.INTRO -> tr("Report Click Issue", "Reportar problema de clic")
                    GuidedReportStep.CLICKS -> tr("Step 1 of 3 • Trigger Clicks", "Paso 1 de 3 • Clics de gatillo")
                    GuidedReportStep.HOLSTER -> tr("Step 2 of 3 • Holster Draws", "Paso 2 de 3 • Desenfundes")
                    GuidedReportStep.SAFETY -> tr("Step 3 of 3 • Safety Clicks", "Paso 3 de 3 • Clics del seguro")
                    GuidedReportStep.REVIEW -> tr("Review & Send Report", "Revisar y enviar reporte")
                    GuidedReportStep.DONE -> tr("Report Sent", "Reporte enviado")
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (step) {
                    GuidedReportStep.INTRO -> {
                        Text(
                            text = tr(
                                "Send quick numeric measurements so we can tune RangeVault for your firearm and phone. Zero audio is ever recorded, saved, or uploaded.",
                                "Envía mediciones numéricas rápidas para ajustar RangeVault a tu arma y teléfono. Nunca se graba, guarda ni sube audio."
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                val sensPct = (sensitivity.coerceIn(0f, 1f) * 100f).roundToInt()
                                Text(
                                    text = "$publicFirearmLabel • ${clickClass.name}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Sensitivity: $sensPct% • Lockout: ${DryFireTimerEngine.formatSeconds(drawLockoutSec)}s",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (deviceInfo.isNotBlank()) {
                                    Text(
                                        text = "$deviceInfo" + (if (appVersion.isNotBlank()) " • v$appVersion" else ""),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = {
                                useRecentOnly = false
                                onStartGuidedClicks()
                            },
                            modifier = Modifier.fillMaxWidth().testTag(TestTags.DRY_FIRE_REPORT_START_GUIDED_BTN),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = tr(
                                    "Start 30s Guided Check (5 clicks)",
                                    "Iniciar prueba de 30s (5 clics)"
                                ),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (recentEvents.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    useRecentOnly = true
                                    onUseRecentEvents()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = tr(
                                        "Send Recent String Data (${recentEvents.size})",
                                        "Enviar datos recientes (${recentEvents.size})"
                                    )
                                )
                            }
                        }
                    }

                    GuidedReportStep.CLICKS -> {
                        val count = guidedClicks.size
                        Text(
                            text = tr(
                                "Unloaded firearm only. Pull the trigger once every few seconds (5 times total). After each click, wait for the reset countdown before racking.",
                                "Solo con el arma descargada. Acciona el gatillo cada pocos segundos (5 veces). Tras cada clic, espera la cuenta regresiva antes de reiniciar."
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                        LinearProgressIndicator(
                            progress = { (count.toFloat() / GUIDED_REPORT_TARGET_CLICKS).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp)
                        )
                        Text(
                            text = if (resetCountdownSec > 0) {
                                tr(
                                    "Click $count/$GUIDED_REPORT_TARGET_CLICKS ✓ — reset trigger (${resetCountdownSec}s)...",
                                    "Clic $count/$GUIDED_REPORT_TARGET_CLICKS ✓ — reinicia gatillo (${resetCountdownSec}s)..."
                                )
                            } else {
                                tr(
                                    "Ready: pull trigger ($count/$GUIDED_REPORT_TARGET_CLICKS)",
                                    "Listo: acciona el gatillo ($count/$GUIDED_REPORT_TARGET_CLICKS)"
                                )
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (resetCountdownSec > 0) RangeColors.SyncEmerald else MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = tr(
                                "Tip: Hold the phone in your normal dry-fire spot so measurements match real practice.",
                                "Consejo: Coloca el teléfono en tu posición normal de práctica."
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    GuidedReportStep.HOLSTER -> {
                        val count = guidedHolster.size
                        Text(
                            text = tr(
                                "Optional: draw from your holster WITHOUT pulling the trigger ($GUIDED_REPORT_TARGET_HOLSTER times). No holster? Tap Skip below.",
                                "Opcional: desenfunda SIN accionar el gatillo ($GUIDED_REPORT_TARGET_HOLSTER veces). ¿No usas funda? Toca Omitir."
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                        LinearProgressIndicator(
                            progress = { (count.toFloat() / GUIDED_REPORT_TARGET_HOLSTER).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp)
                        )
                        Text(
                            text = tr(
                                "Holster sounds captured: $count/$GUIDED_REPORT_TARGET_HOLSTER",
                                "Sonidos de funda capturados: $count/$GUIDED_REPORT_TARGET_HOLSTER"
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = RangeColors.TacticalAmber
                        )
                    }

                    GuidedReportStep.SAFETY -> {
                        val count = guidedSafety.size
                        Text(
                            text = tr(
                                "Optional: toggle your firearm's manual safety ON/OFF WITHOUT pulling the trigger ($GUIDED_REPORT_TARGET_SAFETY times, ~1s apart). No manual safety? Tap Skip below.",
                                "Opcional: acciona el seguro manual de tu arma SIN presionar el gatillo ($GUIDED_REPORT_TARGET_SAFETY veces, ~1s entre sí). ¿Sin seguro manual? Toca Omitir."
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                        LinearProgressIndicator(
                            progress = { (count.toFloat() / GUIDED_REPORT_TARGET_SAFETY).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp)
                        )
                        Text(
                            text = tr(
                                "Safety sounds captured: $count/$GUIDED_REPORT_TARGET_SAFETY",
                                "Sonidos del seguro capturados: $count/$GUIDED_REPORT_TARGET_SAFETY"
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = RangeColors.TacticalAmber
                        )
                    }

                    GuidedReportStep.REVIEW -> {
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
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(summaryText, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "$publicFirearmLabel • ${clickClass.name} • $platformName",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = manufacturerDraft,
                                onValueChange = { manufacturerDraft = it.take(100) },
                                label = { Text(tr("Manufacturer", "Marca")) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = modelDraft,
                                onValueChange = { modelDraft = it.take(100) },
                                label = { Text(tr("Model", "Modelo")) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            text = tr(
                                "Only Manufacturer & Model are sent — never your custom firearm nickname.",
                                "Solo se envía marca y modelo — nunca tu apodo personalizado."
                            ),
                            style = MaterialTheme.typography.labelSmall,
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
                                    "Not signed in or offline — tap Copy Report below to share it manually.",
                                    "Sin sesión o sin conexión — toca Copiar reporte para compartirlo manualmente."
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = RangeColors.TacticalAmber
                            )
                        }
                        sendError?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        if (copiedFlash) {
                            Text(
                                text = tr("Copied to clipboard ✓", "Copiado al portapapeles ✓"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = RangeColors.SyncEmerald
                            )
                        }
                    }

                    GuidedReportStep.DONE -> {
                        Text(
                            text = tr(
                                "Thank you! Your numeric click report was sent. This helps us tune RangeVault for your firearm and phone.",
                                "¡Gracias! Se envió tu reporte numérico. Esto nos ayuda a ajustar RangeVault para tu arma y teléfono."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = RangeColors.SyncEmerald
                        )
                    }
                }
            }
        },
        confirmButton = {
            when (step) {
                GuidedReportStep.CLICKS -> {
                    Button(
                        onClick = onContinueToHolster,
                        enabled = guidedClicks.isNotEmpty()
                    ) {
                        Text(tr("Continue", "Continuar"))
                    }
                }
                GuidedReportStep.HOLSTER -> {
                    Button(onClick = onContinueToSafetyFromHolster) {
                        Text(tr("Continue", "Continuar"))
                    }
                }
                GuidedReportStep.SAFETY -> {
                    Button(onClick = onContinueToReviewFromSafety) {
                        Text(tr("Continue", "Continuar"))
                    }
                }
                GuidedReportStep.REVIEW -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val text = buildPayload().formatShareSummary()
                                clipboardManager.setText(AnnotatedString(text))
                                copiedFlash = true
                            },
                            enabled = !sending
                        ) {
                            Text(
                                text = if (copiedFlash) tr("Copied ✓", "Copiado ✓") else tr("Copy", "Copiar"),
                                maxLines = 1,
                                softWrap = false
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
                                modifier = Modifier.testTag(TestTags.DRY_FIRE_REPORT_SEND_BTN)
                            ) {
                                Text(
                                    text = if (sending) tr("Sending...", "Enviando...") else tr("Send Report", "Enviar reporte"),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
                GuidedReportStep.DONE -> {
                    Button(onClick = onDismiss) {
                        Text(tr("Done", "Listo"))
                    }
                }
                GuidedReportStep.INTRO -> {
                    Spacer(Modifier.height(0.dp))
                }
            }
        },
        dismissButton = {
            when (step) {
                GuidedReportStep.HOLSTER -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = onSkipHolster,
                            modifier = Modifier.testTag(TestTags.DRY_FIRE_REPORT_SKIP_HOLSTER_BTN)
                        ) {
                            Text(tr("Skip", "Omitir"))
                        }
                        TextButton(onClick = onDismiss) {
                            Text(tr("Cancel", "Cancelar"))
                        }
                    }
                }
                GuidedReportStep.SAFETY -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = onSkipSafety,
                            modifier = Modifier.testTag(TestTags.DRY_FIRE_REPORT_SKIP_SAFETY_BTN)
                        ) {
                            Text(tr("Skip", "Omitir"))
                        }
                        TextButton(onClick = onDismiss) {
                            Text(tr("Cancel", "Cancelar"))
                        }
                    }
                }
                GuidedReportStep.DONE -> Unit
                else -> {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !sending
                    ) {
                        Text(tr("Cancel", "Cancelar"))
                    }
                }
            }
        }
    )
}
