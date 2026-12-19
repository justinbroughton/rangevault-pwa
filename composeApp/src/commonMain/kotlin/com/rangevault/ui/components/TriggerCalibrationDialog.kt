package com.rangevault.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rangevault.domain.AcousticSpikeEvent
import com.rangevault.domain.DryFireAcousticEngine
import com.rangevault.i18n.LocalIsSpanish
import com.rangevault.i18n.tr
import com.rangevault.model.DryFireClickProfile
import com.rangevault.model.Firearm
import com.rangevault.platform.PlatformBridge
import com.rangevault.ui.TestTags
import com.rangevault.ui.enableTestTagsAsResourceId
import com.rangevault.ui.icons.RangeIcons
import com.rangevault.ui.theme.RangeColors
import kotlin.math.roundToInt

/**
 * Shared California-accurate dry-fire safety confirmation dialog used before starting
 * the Dry-Fire Par Timer, Test Click, or per-firearm Trigger Click Calibration.
 */
@Composable
fun DryFireSafetyCheckDialog(
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        modifier = Modifier.enableTestTagsAsResourceId(),
        onDismissRequest = onCancel,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = RangeIcons.Warning,
                    contentDescription = null,
                    tint = RangeColors.AlertCrimson,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = tr("Dry-Fire Safety Confirmation", "Confirmación de seguridad"),
                    color = RangeColors.AlertCrimson,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = tr(
                        "Before starting dry-fire practice, confirm all three rules:",
                        "Antes de iniciar el tiro en seco, confirma las tres reglas:"
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = tr(
                        "1. Chamber is visually & physically verified EMPTY, and any magazine inserted (e.g., for magazine-disconnect firearms) is verified completely EMPTY.",
                        "1. La recámara está verificada visual y físicamente VACÍA, y cualquier cargador insertado está completamente VACÍO."
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = tr(
                        "2. ALL live ammunition and loaded magazines are completely out of the room.",
                        "2. TODA munición real y cargadores abastecidos están fuera de la habitación."
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = tr(
                        "3. Muzzle will remain pointed strictly at a safe backstop at all times.",
                        "3. El cañón apuntará siempre únicamente hacia un respaldo seguro."
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            Button(
                modifier = Modifier.testTag(TestTags.DRY_FIRE_SAFETY_CONFIRM_BTN),
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = RangeColors.SyncEmerald,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = tr("I Confirm — Firearm & Room Clear", "Confirmo — Arma y sala seguras"),
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                modifier = Modifier.testTag(TestTags.DRY_FIRE_SAFETY_CANCEL_BTN),
                onClick = onCancel
            ) {
                Text(tr("Cancel", "Cancelar"))
            }
        }
    )
}

private enum class CalibrationStep {
    RECORD_TRIGGERS,
    RECORD_NOISE,
    VERIFY_SAVE
}

/**
 * 3-step per-firearm acoustic trigger-click calibration wizard (100% on-device FFT, zero audio saved):
 * 1) Record 3 clean trigger breaks
 * 2) Optional: record safety flip / unholster / hammer cock to reject false sounds
 * 3) Verify live against false sounds and real trigger clicks, then save onto the Firearm profile.
 */
@Composable
fun TriggerCalibrationDialog(
    firearm: Firearm,
    sensitivity: Float,
    onSaveProfile: (DryFireClickProfile?) -> Unit,
    onDismiss: () -> Unit
) {
    val isEs = LocalIsSpanish.current
    var step by remember { mutableStateOf(CalibrationStep.RECORD_TRIGGERS) }
    val triggerSamples = remember { mutableStateListOf<AcousticSpikeEvent>() }
    val noiseSamples = remember { mutableStateListOf<AcousticSpikeEvent>() }
    var micLevel by remember { mutableFloatStateOf(0f) }
    var micError by remember { mutableStateOf<String?>(null) }
    var lastStatus by remember { mutableStateOf<String?>(null) }
    var lastStatusAccepted by remember { mutableStateOf<Boolean?>(null) }
    var candidateProfile by remember { mutableStateOf<DryFireClickProfile?>(null) }

    val latestStep by rememberUpdatedState(step)
    val latestIsEs by rememberUpdatedState(isEs)
    val latestSens by rememberUpdatedState(sensitivity)
    val latestCandidate by rememberUpdatedState(candidateProfile)

    fun rebuildCandidate(): DryFireClickProfile? {
        if (triggerSamples.isEmpty()) return null
        return DryFireAcousticEngine.buildProfile(
            triggerSpikes = triggerSamples.toList(),
            noiseSpikes = noiseSamples.toList(),
            calibratedAt = PlatformBridge.nowIsoTimestamp()
        )
    }

    fun formatKhz(hz: Double): String = "${((hz / 100.0).roundToInt() / 10.0)} kHz"

    DisposableEffect(Unit) {
        PlatformBridge.setKeepScreenOn(true)
        PlatformBridge.startDryFireMicListener(
            sensitivity = latestSens,
            onLevel = { lvl -> micLevel = lvl },
            onAcousticSpike = { spike ->
                when (latestStep) {
                    CalibrationStep.RECORD_TRIGGERS -> {
                        if (DryFireAcousticEngine.isValidCalibrationTriggerCandidate(spike)) {
                            if (triggerSamples.size < DryFireAcousticEngine.CALIBRATION_REQUIRED_CLICKS) {
                                triggerSamples.add(spike)
                                lastStatusAccepted = true
                                lastStatus = tr(
                                    latestIsEs,
                                    "Captured Click ${triggerSamples.size}/${DryFireAcousticEngine.CALIBRATION_REQUIRED_CLICKS} (${formatKhz(spike.centroidHz)})",
                                    "Clic ${triggerSamples.size}/${DryFireAcousticEngine.CALIBRATION_REQUIRED_CLICKS} capturado (${formatKhz(spike.centroidHz)})"
                                )
                                if (triggerSamples.size >= DryFireAcousticEngine.CALIBRATION_REQUIRED_CLICKS) {
                                    candidateProfile = rebuildCandidate()
                                    step = CalibrationStep.RECORD_NOISE
                                }
                            }
                        } else {
                            lastStatusAccepted = false
                            lastStatus = tr(
                                latestIsEs,
                                "Ignored low-freq bump (${formatKhz(spike.centroidHz)}) — dry-fire clearly",
                                "Golpe de baja frec. ignorado (${formatKhz(spike.centroidHz)}) — dispara en seco con claridad"
                            )
                        }
                    }

                    CalibrationStep.RECORD_NOISE -> {
                        if (noiseSamples.size < DryFireAcousticEngine.CALIBRATION_MAX_NOISE_CLICKS) {
                            noiseSamples.add(spike)
                            candidateProfile = rebuildCandidate()
                            lastStatusAccepted = false
                            lastStatus = tr(
                                latestIsEs,
                                "Learned false sound ${noiseSamples.size}/${DryFireAcousticEngine.CALIBRATION_MAX_NOISE_CLICKS} (${formatKhz(spike.centroidHz)})",
                                "Sonido falso ${noiseSamples.size}/${DryFireAcousticEngine.CALIBRATION_MAX_NOISE_CLICKS} aprendido (${formatKhz(spike.centroidHz)})"
                            )
                        }
                    }

                    CalibrationStep.VERIFY_SAVE -> {
                        val prof = latestCandidate ?: rebuildCandidate()
                        val decision = DryFireAcousticEngine.evaluate(spike, prof, latestSens)
                        lastStatusAccepted = decision.accepted
                        lastStatus = decision.diagnosticLabel(latestIsEs)
                    }
                }
            },
            onError = { err ->
                micError = err
            }
        )
        onDispose {
            PlatformBridge.setKeepScreenOn(false)
            PlatformBridge.stopDryFireMicListener()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .enableTestTagsAsResourceId()
                .testTag(TestTags.CALIBRATION_DIALOG)
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 20.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 4.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = RangeIcons.Mic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = tr("Calibrate Trigger Click", "Calibrar clic del gatillo"),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = firearm.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag(TestTags.CALIBRATION_CLOSE_BTN)
                        ) {
                            Icon(RangeIcons.Close, contentDescription = tr("Close", "Cerrar"))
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
                    // Compact Persistent Dry-Fire Safety Banner
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = RangeColors.AlertCrimson.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, RangeColors.AlertCrimson.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = RangeIcons.Warning,
                                contentDescription = null,
                                tint = RangeColors.AlertCrimson,
                                modifier = Modifier.size(18.dp).padding(top = 1.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = tr("DRY-FIRE SAFETY CHECK", "SEGURIDAD EN TIRO EN SECO"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = RangeColors.AlertCrimson
                                )
                                Text(
                                    text = tr(
                                        "Chamber empty, any inserted magazine empty, zero live ammo in the room, safe backstop.",
                                        "Recámara vacía, cargador vacío, sin munición real en la habitación, respaldo seguro."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    // Step Progress Pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val pills = listOf(
                            CalibrationStep.RECORD_TRIGGERS to tr("1. Trigger (3×)", "1. Gatillo (3×)"),
                            CalibrationStep.RECORD_NOISE to tr("2. Ignore (Opt.)", "2. Ignorar (Opc.)"),
                            CalibrationStep.VERIFY_SAVE to tr("3. Verify & Save", "3. Verificar")
                        )
                        pills.forEach { (s, label) ->
                            val active = step == s
                            val done = step.ordinal > s.ordinal
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(8.dp),
                                color = when {
                                    active -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                    done -> RangeColors.SyncEmerald.copy(alpha = 0.16f)
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                },
                                border = BorderStroke(
                                    1.dp,
                                    when {
                                        active -> MaterialTheme.colorScheme.primary
                                        done -> RangeColors.SyncEmerald.copy(alpha = 0.55f)
                                        else -> Color.Transparent
                                    }
                                )
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (active || done) FontWeight.Bold else FontWeight.Normal,
                                    color = when {
                                        active -> MaterialTheme.colorScheme.primary
                                        done -> RangeColors.SyncEmerald
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    // Active Step Card
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            when (step) {
                                CalibrationStep.RECORD_TRIGGERS -> {
                                    Text(
                                        text = tr(
                                            "Step 1: Dry-Fire 3 Times (${triggerSamples.size}/3)",
                                            "Paso 1: Dispara en seco 3 veces (${triggerSamples.size}/3)"
                                        ),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.testTag(TestTags.CALIBRATION_STEP_TITLE)
                                    )
                                    Text(
                                        text = tr(
                                            "Place your phone 2–4 ft away in a quiet room, rack/reset cleanly, and press the trigger 3 times so RangeVault learns ${firearm.name}'s metallic signature.",
                                            "Coloca el teléfono a 1–1.5 m en un cuarto tranquilo y acciona el gatillo 3 veces para aprender la firma metálica de ${firearm.name}."
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        for (i in 0 until DryFireAcousticEngine.CALIBRATION_REQUIRED_CLICKS) {
                                            val sample = triggerSamples.getOrNull(i)
                                            Surface(
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (sample != null) {
                                                    RangeColors.SyncEmerald.copy(alpha = 0.16f)
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceVariant
                                                },
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (sample != null) RangeColors.SyncEmerald else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                                                )
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Text(
                                                        text = if (sample != null) "✓ #${i + 1}" else "#${i + 1}",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (sample != null) RangeColors.SyncEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    Text(
                                                        text = if (sample != null) formatKhz(sample.centroidHz) else tr("Waiting…", "Esperando…"),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (triggerSamples.isNotEmpty()) {
                                        TextButton(
                                            onClick = {
                                                triggerSamples.clear()
                                                lastStatus = null
                                            }
                                        ) {
                                            Text(tr("Reset Clicks", "Reiniciar clics"))
                                        }
                                    }
                                }

                                CalibrationStep.RECORD_NOISE -> {
                                    Text(
                                        text = tr(
                                            "Step 2 (Optional): Teach False Sounds (${noiseSamples.size}/5)",
                                            "Paso 2 (Opcional): Enseña sonidos falsos (${noiseSamples.size}/5)"
                                        ),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.testTag(TestTags.CALIBRATION_STEP_TITLE)
                                    )
                                    Text(
                                        text = tr(
                                            "Flip the safety, unholster, or cock the hammer 1–3 times (do NOT pull the trigger). RangeVault sets a rejection margin between those sounds and your trigger click.",
                                            "Activa el seguro, desenfunda o amartilla 1–3 veces (NO presiones el gatillo). RangeVault fijará un margen de rechazo entre esos sonidos y tu gatillo."
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                candidateProfile = rebuildCandidate()
                                                lastStatus = null
                                                step = CalibrationStep.VERIFY_SAVE
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag(TestTags.CALIBRATION_SKIP_NOISE_BTN),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text(
                                                text = if (noiseSamples.isEmpty()) tr("Skip & Continue", "Omitir y seguir") else tr("Done Recording", "Listo"),
                                                maxLines = 1
                                            )
                                        }
                                        if (noiseSamples.isNotEmpty()) {
                                            Button(
                                                onClick = {
                                                    candidateProfile = rebuildCandidate()
                                                    lastStatus = null
                                                    step = CalibrationStep.VERIFY_SAVE
                                                },
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Text(tr("Continue", "Continuar"))
                                            }
                                        }
                                    }
                                }

                                CalibrationStep.VERIFY_SAVE -> {
                                    val prof = candidateProfile ?: rebuildCandidate()
                                    Text(
                                        text = tr("Step 3: Verify & Save", "Paso 3: Verificar y guardar"),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.testTag(TestTags.CALIBRATION_STEP_TITLE)
                                    )
                                    Text(
                                        text = tr(
                                            "Test a safety flip, unholster, and a real dry-fire click below. Only your trigger click should show green.",
                                            "Prueba el seguro, desenfunde y un disparo en seco real abajo. Solo tu gatillo debe marcar verde."
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (prof != null) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = RangeColors.SkyInfo.copy(alpha = 0.12f),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = tr(
                                                    "Signature: ${prof.sampleCount} trigger clicks • avg ${formatKhz(prof.avgCentroidHz)} • ${prof.noiseSampleCount} ignored false sounds",
                                                    "Firma: ${prof.sampleCount} clics • prom. ${formatKhz(prof.avgCentroidHz)} • ${prof.noiseSampleCount} sonidos falsos ignorados"
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = RangeColors.SkyInfo,
                                                modifier = Modifier.padding(10.dp)
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                triggerSamples.clear()
                                                noiseSamples.clear()
                                                candidateProfile = null
                                                lastStatus = null
                                                step = CalibrationStep.RECORD_TRIGGERS
                                            },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text(tr("Re-do", "Repetir"))
                                        }
                                        Button(
                                            onClick = {
                                                val toSave = candidateProfile ?: rebuildCandidate()
                                                if (toSave != null) {
                                                    onSaveProfile(toSave)
                                                }
                                            },
                                            enabled = prof != null,
                                            modifier = Modifier
                                                .weight(1.4f)
                                                .testTag(TestTags.CALIBRATION_SAVE_BTN),
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = RangeColors.SyncEmerald,
                                                contentColor = Color.White
                                            )
                                        ) {
                                            Text(
                                                text = tr("Save to ${firearm.name}", "Guardar en ${firearm.name}"),
                                                maxLines = 1,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }

                            // Live Audio Meter
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(10.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    val fillColor = when (lastStatusAccepted) {
                                        true -> RangeColors.SyncEmerald
                                        false -> RangeColors.TacticalAmber
                                        null -> RangeColors.SkyInfo
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(micLevel.coerceIn(0.02f, 1f))
                                            .background(fillColor)
                                    )
                                }
                                lastStatus?.let { statusMsg ->
                                    Text(
                                        text = statusMsg,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (lastStatusAccepted == true) RangeColors.SyncEmerald else RangeColors.TacticalAmber
                                    )
                                }
                                micError?.let { err ->
                                    Text(
                                        text = err,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = RangeColors.AlertCrimson
                                    )
                                }
                            }
                        }
                    }

                    if (firearm.dryFireClickProfile != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr(
                                    "Saved signature: ${formatKhz(firearm.dryFireClickProfile.avgCentroidHz)} (${firearm.dryFireClickProfile.sampleCount} clicks)",
                                    "Firma guardada: ${formatKhz(firearm.dryFireClickProfile.avgCentroidHz)} (${firearm.dryFireClickProfile.sampleCount} clics)"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(
                                onClick = { onSaveProfile(null) },
                                modifier = Modifier.testTag(TestTags.CALIBRATION_CLEAR_BTN)
                            ) {
                                Text(
                                    text = tr("Clear Saved Calibration", "Borrar calibración"),
                                    color = RangeColors.AlertCrimson,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = tr(
                            "100% on-device FFT analysis • zero audio is ever recorded, stored, or uploaded.",
                            "Análisis FFT 100% local • nunca se graba ni sube audio."
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
