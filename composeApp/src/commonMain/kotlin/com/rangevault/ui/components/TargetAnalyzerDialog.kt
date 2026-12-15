package com.rangevault.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rangevault.domain.SplatterburstCv
import com.rangevault.domain.TargetAnalyzer
import com.rangevault.model.CaliberSpec
import com.rangevault.model.Firearm
import com.rangevault.model.SessionPhoto
import com.rangevault.model.ShotMarker
import com.rangevault.model.TargetAnalysis
import com.rangevault.model.TargetCalibration
import com.rangevault.model.TargetPreset
import com.rangevault.platform.PlatformBridge
import com.rangevault.ui.icons.RangeIcons
import com.rangevault.ui.theme.RangeColors
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class AnalyzerToolMode {
    MARK_SHOTS,
    ALIGN_RING,
    PAN_ZOOM
}

private data class LoupeState(
    val fingerPx: Offset,
    val normX: Double,
    val normY: Double,
    val editingShotIndex: Int
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TargetAnalyzerDialog(
    photo: SessionPhoto,
    firearms: List<Firearm>,
    autoCalibratedHint: Boolean = false,
    raggedClusterHint: Boolean = false,
    readOnly: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (SessionPhoto) -> Unit
) {
    val existing = photo.analysis
    var preset by remember { mutableStateOf(existing?.preset ?: TargetPreset.SPLATTERBURST_12) }
    var diameterText by remember { mutableStateOf((existing?.targetDiameterIn ?: preset.defaultDiameterIn).toString()) }
    var distanceText by remember { mutableStateOf((existing?.distanceYds ?: photo.distanceYds ?: 25).toString()) }
    var selectedFirearmId by remember {
        mutableStateOf(
            photo.firearmId
                ?: firearms.firstOrNull { it.isActive && it.isDefault }?.id
                ?: firearms.firstOrNull()?.id
        )
    }
    var selectedCaliber by remember {
        val initialGun = firearms.firstOrNull { it.id == selectedFirearmId }
        mutableStateOf(
            if (existing != null) CaliberSpec.nearestToDiameter(existing.caliberDiameterIn)
            else CaliberSpec.fromCaliberString(initialGun?.caliber)
        )
    }
    var caliberManuallyChosen by remember { mutableStateOf(existing != null) }
    var caption by remember { mutableStateOf(photo.caption.orEmpty()) }

    var calibration by remember {
        mutableStateOf(existing?.calibration ?: TargetCalibration(0.5, 0.5, 0.38, 0.75))
    }
    val shots = remember {
        mutableStateListOf<ShotMarker>().apply {
            if (existing != null) addAll(existing.shots)
        }
    }

    var toolMode by remember { mutableStateOf(AnalyzerToolMode.MARK_SHOTS) }
    var zoomLevel by remember { mutableFloatStateOf(1f) }
    var panNormX by remember { mutableFloatStateOf(0f) }
    var panNormY by remember { mutableFloatStateOf(0f) }
    var cvSensitivity by remember { mutableFloatStateOf(0.5f) }
    var hasRaggedHint by remember { mutableStateOf(raggedClusterHint) }
    var detectBanner by remember { mutableStateOf<String?>(null) }

    var presetMenuOpen by remember { mutableStateOf(false) }
    var caliberMenuOpen by remember { mutableStateOf(false) }
    var firearmMenuOpen by remember { mutableStateOf(false) }

    val imageSource = photo.localPreviewUrl ?: photo.thumbnailDataUrl
    val decodedBitmap: ImageBitmap? = remember(imageSource) {
        imageSource?.let { PlatformBridge.decodeDataUrlToImageBitmap(it) }
    }

    val effectiveDiameter = (diameterText.toDoubleOrNull() ?: preset.defaultDiameterIn).coerceIn(1.0, 48.0)
    val effectiveDistance = (distanceText.toIntOrNull() ?: 25).coerceIn(1, 1000)

    val liveAnalysis = remember(
        preset,
        effectiveDiameter,
        effectiveDistance,
        selectedCaliber,
        calibration,
        shots.toList()
    ) {
        TargetAnalyzer.analyze(
            preset = preset,
            targetDiameterIn = effectiveDiameter,
            distanceYds = effectiveDistance,
            calibration = calibration,
            rawShots = shots.toList(),
            caliberDiameterIn = selectedCaliber.diameterIn
        )
    }

    fun runRoiRedetect() {
        val bmp = decodedBitmap ?: run {
            detectBanner = "Target image unavailable for re-detection."
            return
        }
        val res = SplatterburstCv.detectSplatterInRoi(
            bitmap = bmp,
            calibration = calibration,
            targetDiameterIn = effectiveDiameter,
            caliberDiameterIn = selectedCaliber.diameterIn,
            sensitivity = cvSensitivity
        )
        shots.clear()
        shots.addAll(res.candidateShots)
        hasRaggedHint = res.hasRaggedCluster
        val diamLabel = TargetAnalyzer.formatDecimal(effectiveDiameter, if (effectiveDiameter % 1.0 == 0.0) 0 else 1)
        detectBanner = if (res.candidateShots.isEmpty()) {
            "No chartreuse splatter found inside the $diamLabel\" ring. Raise Sensitivity or press & hold on the target to place shots with the magnifying loupe."
        } else {
            "Re-detected ${res.candidateShots.size} candidate impact(s) inside the $diamLabel\" ring."
        }
        toolMode = AnalyzerToolMode.MARK_SHOTS
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.background,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            IconButton(onClick = onDismiss) {
                                Icon(RangeIcons.Close, contentDescription = "Close")
                            }
                            Column {
                                Text(
                                    text = if (readOnly) "Target Accuracy Analysis" else "Analyze Target Group",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${preset.label} • ${selectedCaliber.shortLabel} • ${effectiveDistance} yds • ${liveAnalysis.metrics.shotCount} shots",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        if (!readOnly) {
                            Button(
                                onClick = {
                                    onSave(
                                        photo.copy(
                                            firearmId = selectedFirearmId,
                                            distanceYds = effectiveDistance,
                                            caption = caption.trim().takeIf { it.isNotEmpty() },
                                            analysis = liveAnalysis
                                        )
                                    )
                                },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(RangeIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Save Metrics", fontWeight = FontWeight.Bold)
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
                    // Contextual hints
                    if (!readOnly && (autoCalibratedHint || hasRaggedHint || detectBanner != null)) {
                        val isAmber = hasRaggedHint || (detectBanner != null && shots.isEmpty())
                        val bannerColor = if (isAmber) RangeColors.TacticalAmber else RangeColors.SyncEmerald
                        Surface(
                            color = bannerColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, bannerColor.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val hintMsg = buildString {
                                if (detectBanner != null) {
                                    append(detectBanner)
                                    if (hasRaggedHint) append(" Ragged multi-shot cluster detected — press & hold to open the magnifying loupe and mark each overlapping hole.")
                                } else {
                                    if (autoCalibratedHint) append("Auto-aligned target ring & detected ${shots.size} candidate impact(s). ")
                                    if (hasRaggedHint) append("Ragged multi-shot cluster detected — press & hold (or drag) to open the 3.5× magnifying loupe and place each overlapping shot.")
                                    else append("Tap to add/remove shots, press & hold to aim with the magnifying loupe, or use Align Ring + Re-Detect for smaller 2\"–8\" targets.")
                                }
                            }
                            Text(
                                text = hintMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = bannerColor,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    // Interactive Target Canvas Container
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        val canvasAspect = calibration.aspectRatio.toFloat().coerceIn(0.6f, 1.6f)
                        TargetOverlayCanvas(
                            bitmap = decodedBitmap,
                            analysis = liveAnalysis,
                            toolMode = toolMode,
                            readOnly = readOnly,
                            zoom = zoomLevel,
                            panNormX = panNormX,
                            panNormY = panNormY,
                            onAddShot = { nx, ny ->
                                if (!readOnly && shots.size < 100) {
                                    shots.add(ShotMarker(nx.coerceIn(0.0, 1.0), ny.coerceIn(0.0, 1.0)))
                                }
                            },
                            onRemoveShot = { idx ->
                                if (!readOnly && idx in shots.indices) {
                                    shots.removeAt(idx)
                                }
                            },
                            onMoveShot = { idx, nx, ny ->
                                if (!readOnly && idx in shots.indices) {
                                    shots[idx] = shots[idx].copy(
                                        x = nx.coerceIn(0.0, 1.0),
                                        y = ny.coerceIn(0.0, 1.0)
                                    )
                                }
                            },
                            onAlignRingCenter = { nx, ny ->
                                if (!readOnly) {
                                    calibration = calibration.copy(
                                        centerX = nx.coerceIn(0.03, 0.97),
                                        centerY = ny.coerceIn(0.03, 0.97)
                                    )
                                }
                            },
                            onAlignRingRadiusScale = { scaleFactor ->
                                if (!readOnly) {
                                    calibration = calibration.copy(
                                        radiusNorm = (calibration.radiusNorm * scaleFactor).coerceIn(0.04, 0.48)
                                    )
                                }
                            },
                            onZoomPanChanged = { newZoom, newPanX, newPanY ->
                                zoomLevel = newZoom
                                panNormX = newPanX
                                panNormY = newPanY
                            },
                            modifier = Modifier
                                .widthIn(max = 520.dp)
                                .fillMaxWidth()
                                .aspectRatio(canvasAspect)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF0E0F11))
                        )
                    }

                    // Mode + Re-Detect + Zoom + Undo toolbar
                    if (!readOnly) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = toolMode == AnalyzerToolMode.MARK_SHOTS,
                                onClick = { toolMode = AnalyzerToolMode.MARK_SHOTS },
                                label = { Text("Mark Shots (${shots.size})") }
                            )
                            FilterChip(
                                selected = toolMode == AnalyzerToolMode.ALIGN_RING,
                                onClick = { toolMode = AnalyzerToolMode.ALIGN_RING },
                                label = { Text("Align Ring") }
                            )
                            FilterChip(
                                selected = toolMode == AnalyzerToolMode.PAN_ZOOM,
                                onClick = { toolMode = AnalyzerToolMode.PAN_ZOOM },
                                label = { Text("Pan") }
                            )
                            if (decodedBitmap != null) {
                                AssistChip(
                                    onClick = { runRoiRedetect() },
                                    label = { Text("Re-Detect Shots", fontWeight = FontWeight.SemiBold) }
                                )
                            }
                            listOf(1f, 2f, 3f).forEach { z ->
                                FilterChip(
                                    selected = kotlin.math.abs(zoomLevel - z) < 0.15f,
                                    onClick = {
                                        zoomLevel = z
                                        if (z == 1f) { panNormX = 0f; panNormY = 0f }
                                        else {
                                            val maxPan = (1f - 1f / z) / 2f
                                            panNormX = panNormX.coerceIn(-maxPan, maxPan)
                                            panNormY = panNormY.coerceIn(-maxPan, maxPan)
                                        }
                                    },
                                    label = { Text("${z.toInt()}×") }
                                )
                            }
                            TextButton(
                                onClick = { if (shots.isNotEmpty()) shots.removeAt(shots.lastIndex) },
                                enabled = shots.isNotEmpty()
                            ) {
                                Text("Undo")
                            }
                            TextButton(
                                onClick = { shots.clear() },
                                enabled = shots.isNotEmpty()
                            ) {
                                Text("Clear")
                            }
                        }

                        if (toolMode == AnalyzerToolMode.MARK_SHOTS) {
                            Text(
                                text = "Tip: Press & hold or drag to aim with the 3.5× magnifying loupe • Drag a shot to move it • Pinch with two fingers to zoom.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (toolMode == AnalyzerToolMode.ALIGN_RING) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Drag to center the red crosshair on the bullseye (works for 2\"–12\" targets or one bullseye on a multi-target sheet). Pinch or slide to match the ${TargetAnalyzer.formatDecimal(effectiveDiameter, 1)}\" outer rim:",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Slider(
                                        value = calibration.radiusNorm.toFloat().coerceIn(0.04f, 0.48f),
                                        onValueChange = { r ->
                                            calibration = calibration.copy(radiusNorm = r.toDouble().coerceIn(0.04, 0.48))
                                        },
                                        valueRange = 0.04f..0.48f
                                    )
                                    if (decodedBitmap != null) {
                                        HorizontalDivider()
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Splatter Sensitivity (${(cvSensitivity * 100).roundToInt()}%)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Button(
                                                onClick = { runRoiRedetect() },
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Text("Re-Detect Inside Ring", fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                        Slider(
                                            value = cvSensitivity,
                                            onValueChange = { cvSensitivity = it },
                                            valueRange = 0f..1f
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Live Accuracy Metrics Grid
                    MetricsSummaryPanel(analysis = liveAnalysis)

                    // Target Settings (Distance, Preset, Caliber, Firearm, Caption)
                    if (!readOnly) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Target Parameters", style = MaterialTheme.typography.titleSmall)

                                // Quick distance chips + input
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = distanceText,
                                        onValueChange = { distanceText = it.filter(Char::isDigit) },
                                        label = { Text("Distance (yds)") },
                                        singleLine = true,
                                        modifier = Modifier.width(130.dp)
                                    )
                                    Row(
                                        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(7, 10, 15, 25).forEach { d ->
                                            AssistChip(
                                                onClick = { distanceText = d.toString() },
                                                label = { Text("${d}yd") }
                                            )
                                        }
                                    }
                                }

                                // Preset, Caliber & Firearm pickers
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box {
                                        OutlinedButton(onClick = { presetMenuOpen = true }, shape = RoundedCornerShape(10.dp)) {
                                            Text("Target: ${preset.label}")
                                            Spacer(Modifier.width(4.dp))
                                            Icon(RangeIcons.ChevronDown, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                        DropdownMenu(expanded = presetMenuOpen, onDismissRequest = { presetMenuOpen = false }) {
                                            TargetPreset.entries.forEach { p ->
                                                DropdownMenuItem(
                                                    text = { Text("${p.label} (${TargetAnalyzer.formatDecimal(p.defaultDiameterIn, if (p.defaultDiameterIn % 1.0 == 0.0) 0 else 1)}\")") },
                                                    onClick = {
                                                        preset = p
                                                        diameterText = p.defaultDiameterIn.toString()
                                                        presetMenuOpen = false
                                                        if (p.defaultDiameterIn <= 6.0) {
                                                            toolMode = AnalyzerToolMode.ALIGN_RING
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    Box {
                                        OutlinedButton(onClick = { caliberMenuOpen = true }, shape = RoundedCornerShape(10.dp)) {
                                            Text("Caliber: ${selectedCaliber.shortLabel}")
                                            Spacer(Modifier.width(4.dp))
                                            Icon(RangeIcons.ChevronDown, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                        DropdownMenu(expanded = caliberMenuOpen, onDismissRequest = { caliberMenuOpen = false }) {
                                            CaliberSpec.entries.forEach { cal ->
                                                DropdownMenuItem(
                                                    text = { Text(cal.label) },
                                                    onClick = {
                                                        selectedCaliber = cal
                                                        caliberManuallyChosen = true
                                                        caliberMenuOpen = false
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    if (firearms.isNotEmpty()) {
                                        val selectedGunName = firearms.firstOrNull { it.id == selectedFirearmId }?.name ?: "Select Pistol"
                                        Box {
                                            OutlinedButton(onClick = { firearmMenuOpen = true }, shape = RoundedCornerShape(10.dp)) {
                                                Text("Pistol: $selectedGunName")
                                                Spacer(Modifier.width(4.dp))
                                                Icon(RangeIcons.ChevronDown, contentDescription = null, modifier = Modifier.size(16.dp))
                                            }
                                            DropdownMenu(expanded = firearmMenuOpen, onDismissRequest = { firearmMenuOpen = false }) {
                                                firearms.forEach { gun ->
                                                    DropdownMenuItem(
                                                        text = { Text("${gun.name} (${gun.caliber})") },
                                                        onClick = {
                                                            selectedFirearmId = gun.id
                                                            if (!caliberManuallyChosen) {
                                                                selectedCaliber = CaliberSpec.fromCaliberString(gun.caliber)
                                                            }
                                                            firearmMenuOpen = false
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (preset == TargetPreset.CUSTOM) {
                                    OutlinedTextField(
                                        value = diameterText,
                                        onValueChange = { diameterText = it.filter { c -> c.isDigit() || c == '.' } },
                                        label = { Text("Outer Target Diameter (inches)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                OutlinedTextField(
                                    value = caption,
                                    onValueChange = { caption = it },
                                    label = { Text("Target Notes / Caption (optional)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MetricsSummaryPanel(analysis: TargetAnalysis) {
    val m = analysis.metrics
    val calSpec = CaliberSpec.nearestToDiameter(analysis.caliberDiameterIn)
    val edgeToEdge = if (m.edgeToEdgeSpreadIn > 0.0) m.edgeToEdgeSpreadIn else (m.extremeSpreadIn + analysis.caliberDiameterIn)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Accuracy Metrics", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "${calSpec.shortLabel} • ${analysis.distanceYds} yds • ${m.shotCount} shots",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (m.shotCount == 0) {
                Text(
                    text = "Tap or press & hold on bullet impacts to compute group size, MOA, ring score, and POI offset.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatTile(
                        label = "Mean Radius",
                        primary = "${TargetAnalyzer.formatDecimal(m.meanRadiusMoa)} MOA",
                        secondary = "${TargetAnalyzer.formatDecimal(m.meanRadiusIn)}\"",
                        accent = RangeColors.TacticalOrange
                    )
                    StatTile(
                        label = "Extreme Spread",
                        primary = "${TargetAnalyzer.formatDecimal(m.extremeSpreadMoa)} MOA",
                        secondary = "${TargetAnalyzer.formatDecimal(m.extremeSpreadIn)}\" C-C • ${TargetAnalyzer.formatDecimal(edgeToEdge)}\" E-E",
                        accent = RangeColors.SkyInfo
                    )
                    StatTile(
                        label = "Ring Score (Gauge)",
                        primary = "${TargetAnalyzer.formatDecimal(m.ringScorePercent, 1)}%",
                        secondary = "${m.ringScoreTotal} / ${m.ringScoreMax} pts",
                        accent = RangeColors.SyncEmerald
                    )
                    StatTile(
                        label = "H × V Spread",
                        primary = "${TargetAnalyzer.formatDecimal(m.horizontalSpreadIn)}\" × ${TargetAnalyzer.formatDecimal(m.verticalSpreadIn)}\"",
                        secondary = "center-to-center",
                        accent = RangeColors.TacticalAmber
                    )
                }

                HorizontalDivider()

                Column(modifier = Modifier.fillMaxWidth()) {
                    Text("Point of Impact (POI)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = TargetAnalyzer.formatPoiSummary(m),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    primary: String,
    secondary: String,
    accent: Color
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = accent.copy(alpha = 0.13f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(primary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = accent)
            Text(secondary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
fun TargetOverlayCanvas(
    bitmap: ImageBitmap?,
    analysis: TargetAnalysis,
    toolMode: AnalyzerToolMode = AnalyzerToolMode.MARK_SHOTS,
    readOnly: Boolean = false,
    zoom: Float = 1f,
    panNormX: Float = 0f,
    panNormY: Float = 0f,
    onAddShot: (Double, Double) -> Unit = { _, _ -> },
    onRemoveShot: (Int) -> Unit = {},
    onMoveShot: (Int, Double, Double) -> Unit = { _, _, _ -> },
    onAlignRingCenter: (Double, Double) -> Unit = { _, _ -> },
    onAlignRingRadiusScale: (Double) -> Unit = {},
    onZoomPanChanged: (Float, Float, Float) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    var activeLoupe by remember { mutableStateOf<LoupeState?>(null) }

    val latestAnalysis by rememberUpdatedState(analysis)
    val latestZoom by rememberUpdatedState(zoom)
    val latestPanX by rememberUpdatedState(panNormX)
    val latestPanY by rememberUpdatedState(panNormY)
    val latestAddShot by rememberUpdatedState(onAddShot)
    val latestRemoveShot by rememberUpdatedState(onRemoveShot)
    val latestMoveShot by rememberUpdatedState(onMoveShot)
    val latestAlignCenter by rememberUpdatedState(onAlignRingCenter)
    val latestAlignRadiusScale by rememberUpdatedState(onAlignRingRadiusScale)
    val latestZoomPanChanged by rememberUpdatedState(onZoomPanChanged)

    fun viewToNorm(offset: Offset): Pair<Double, Double> {
        val w = canvasSize.width.coerceAtLeast(1).toFloat()
        val h = canvasSize.height.coerceAtLeast(1).toFloat()
        val z = latestZoom
        val viewX = offset.x / w
        val viewY = offset.y / h
        val nx = (viewX - 0.5f) / z + 0.5f + latestPanX
        val ny = (viewY - 0.5f) / z + 0.5f + latestPanY
        return nx.toDouble() to ny.toDouble()
    }

    fun normToView(nx: Double, ny: Double, w: Float, h: Float): Offset {
        val vx = ((nx.toFloat() - 0.5f - panNormX) * zoom + 0.5f) * w
        val vy = ((ny.toFloat() - 0.5f - panNormY) * zoom + 0.5f) * h
        return Offset(vx, vy)
    }

    fun findHitShotIndex(nx: Double, ny: Double): Int {
        val cal = latestAnalysis.calibration
        val hitThresh = 0.036 / latestZoom
        var bestIdx = -1
        var bestDist = hitThresh
        latestAnalysis.shots.forEachIndexed { idx, s ->
            val d = hypot(s.x - nx, (s.y - ny) / cal.aspectRatio.coerceIn(0.2, 5.0))
            if (d < bestDist) {
                bestDist = d
                bestIdx = idx
            }
        }
        return bestIdx
    }

    fun applyPinchAndPan(scaleChange: Float, panDxPx: Float, panDyPx: Float) {
        val w = canvasSize.width.coerceAtLeast(1).toFloat()
        val h = canvasSize.height.coerceAtLeast(1).toFloat()
        val nextZoom = (latestZoom * scaleChange).coerceIn(1f, 5f)
        val maxPan = (1f - 1f / nextZoom) / 2f
        val nextPanX = if (nextZoom <= 1.01f) 0f else (latestPanX - panDxPx / (w * nextZoom)).coerceIn(-maxPan, maxPan)
        val nextPanY = if (nextZoom <= 1.01f) 0f else (latestPanY - panDyPx / (h * nextZoom)).coerceIn(-maxPan, maxPan)
        latestZoomPanChanged(nextZoom, nextPanX, nextPanY)
    }

    Canvas(
        modifier = modifier
            .onSizeChanged { canvasSize = it }
            .pointerInput(toolMode, readOnly) {
                if (readOnly) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downPos = down.position
                    val (downNx, downNy) = viewToNorm(downPos)
                    val hitIdx = if (toolMode == AnalyzerToolMode.MARK_SHOTS) findHitShotIndex(downNx, downNy) else -1

                    var loupeOpen = false
                    var multiTouch = false
                    var movedBeyondSlop = false
                    var lastPos = downPos
                    var lastPinchDist = 0f
                    var lastCentroid = downPos

                    while (true) {
                        val event = if (toolMode == AnalyzerToolMode.MARK_SHOTS && !loupeOpen && !multiTouch) {
                            withTimeoutOrNull(170L) { awaitPointerEvent() }
                        } else {
                            awaitPointerEvent()
                        }

                        if (event == null) {
                            // Press-and-hold threshold reached -> open magnifying loupe
                            loupeOpen = true
                            val (nx, ny) = viewToNorm(lastPos)
                            activeLoupe = LoupeState(lastPos, nx, ny, hitIdx)
                            continue
                        }

                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) {
                            if (!multiTouch) {
                                val inBounds = lastPos.x in 0f..canvasSize.width.toFloat() &&
                                    lastPos.y in 0f..canvasSize.height.toFloat()
                                val (endNx, endNy) = viewToNorm(lastPos)

                                when (toolMode) {
                                    AnalyzerToolMode.MARK_SHOTS -> {
                                        if (loupeOpen) {
                                            activeLoupe = null
                                            if (inBounds) {
                                                if (hitIdx >= 0) latestMoveShot(hitIdx, endNx, endNy)
                                                else latestAddShot(endNx, endNy)
                                            }
                                        } else if (inBounds) {
                                            if (hitIdx >= 0) latestRemoveShot(hitIdx)
                                            else latestAddShot(downNx, downNy)
                                        }
                                    }
                                    AnalyzerToolMode.ALIGN_RING -> {
                                        if (!movedBeyondSlop && inBounds) {
                                            latestAlignCenter(downNx, downNy)
                                        }
                                    }
                                    AnalyzerToolMode.PAN_ZOOM -> Unit
                                }
                            }
                            activeLoupe = null
                            break
                        }

                        if (pressed.size >= 2) {
                            val dist = (pressed[0].position - pressed[1].position).getDistance()
                            val centroid = (pressed[0].position + pressed[1].position) / 2f
                            if (!multiTouch) {
                                multiTouch = true
                                loupeOpen = false
                                activeLoupe = null
                                lastPinchDist = dist
                                lastCentroid = centroid
                            } else {
                                val scaleFactor = if (lastPinchDist > 12f) dist / lastPinchDist else 1f
                                val delta = centroid - lastCentroid
                                if (toolMode == AnalyzerToolMode.ALIGN_RING) {
                                    if (scaleFactor in 0.7f..1.4f && kotlin.math.abs(scaleFactor - 1f) > 0.002f) {
                                        latestAlignRadiusScale(scaleFactor.toDouble())
                                    }
                                } else {
                                    applyPinchAndPan(scaleFactor, delta.x, delta.y)
                                }
                                lastPinchDist = dist
                                lastCentroid = centroid
                            }
                            event.changes.forEach { it.consume() }
                            continue
                        }

                        if (multiTouch) {
                            event.changes.forEach { it.consume() }
                            continue
                        }

                        val p = pressed.first()
                        val deltaPx = p.position - lastPos
                        lastPos = p.position
                        if (!movedBeyondSlop && (lastPos - downPos).getDistance() > viewConfiguration.touchSlop) {
                            movedBeyondSlop = true
                        }

                        when (toolMode) {
                            AnalyzerToolMode.MARK_SHOTS -> {
                                if (!loupeOpen && movedBeyondSlop) {
                                    loupeOpen = true
                                }
                                if (loupeOpen) {
                                    p.consume()
                                    val (nx, ny) = viewToNorm(lastPos)
                                    activeLoupe = LoupeState(lastPos, nx, ny, hitIdx)
                                }
                            }
                            AnalyzerToolMode.ALIGN_RING -> {
                                if (movedBeyondSlop) {
                                    p.consume()
                                    val w = canvasSize.width.coerceAtLeast(1).toDouble()
                                    val h = canvasSize.height.coerceAtLeast(1).toDouble()
                                    val cal = latestAnalysis.calibration
                                    latestAlignCenter(
                                        cal.centerX + deltaPx.x / (w * latestZoom),
                                        cal.centerY + deltaPx.y / (h * latestZoom)
                                    )
                                }
                            }
                            AnalyzerToolMode.PAN_ZOOM -> {
                                if (movedBeyondSlop && latestZoom > 1f) {
                                    p.consume()
                                    applyPinchAndPan(1f, deltaPx.x, deltaPx.y)
                                }
                            }
                        }
                    }
                }
            }
    ) {
        val w = size.width
        val h = size.height

        // 1. Background: actual target photo (zoomed/panned) or clean vector fallback
        if (bitmap != null) {
            val topLeft = normToView(0.0, 0.0, w, h)
            val bottomRight = normToView(1.0, 1.0, w, h)
            drawImage(
                image = bitmap,
                dstOffset = IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()),
                dstSize = IntSize(
                    (bottomRight.x - topLeft.x).roundToInt().coerceAtLeast(1),
                    (bottomRight.y - topLeft.y).roundToInt().coerceAtLeast(1)
                )
            )
        } else {
            drawVectorSplatterburstBackground(analysis, w, h, ::normToView)
        }

        // 2. Calibrated concentric target rings & red bullseye crosshair
        val cal = analysis.calibration
        val centerPx = normToView(cal.centerX, cal.centerY, w, h)
        val outerRadiusPx = (cal.radiusNorm * w * zoom).toFloat()
        val halfDiam = analysis.targetDiameterIn.coerceAtLeast(0.5) / 2.0
        val preset = analysis.preset
        val scaleRatio = if (preset.defaultDiameterIn > 0.0) analysis.targetDiameterIn / preset.defaultDiameterIn else 1.0

        val ringColor = if (toolMode == AnalyzerToolMode.ALIGN_RING) Color(0xFFFFEB3B) else Color(0xAAFFEB3B)
        drawCircle(
            color = ringColor,
            radius = outerRadiusPx,
            center = centerPx,
            style = Stroke(width = if (toolMode == AnalyzerToolMode.ALIGN_RING) 3.5f else 2f)
        )
        listOf(preset.ring8RadiusIn, preset.ring9RadiusIn, preset.bullseyeRadiusIn).forEach { rIn ->
            val frac = ((rIn * scaleRatio) / halfDiam).toFloat().coerceIn(0.02f, 0.99f)
            drawCircle(
                color = Color(0x66FFEB3B),
                radius = outerRadiusPx * frac,
                center = centerPx,
                style = Stroke(width = 1.4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
            )
        }
        drawLine(Color(0xBBFF5252), Offset(centerPx.x - 14f, centerPx.y), Offset(centerPx.x + 14f, centerPx.y), strokeWidth = 2f)
        drawLine(Color(0xBBFF5252), Offset(centerPx.x, centerPx.y - 14f), Offset(centerPx.x, centerPx.y + 14f), strokeWidth = 2f)

        // 3. MPI Crosshair, Group Circle & POI Offset Vector
        val m = analysis.metrics
        if (m.shotCount > 0) {
            val mpiPx = normToView(m.mpiNormX, m.mpiNormY, w, h)
            val groupCirclePx = ((m.groupRadiusIn / halfDiam) * outerRadiusPx).toFloat()

            if (m.shotCount >= 2 && groupCirclePx > 2f) {
                drawCircle(
                    color = RangeColors.SkyInfo.copy(alpha = 0.85f),
                    radius = groupCirclePx,
                    center = mpiPx,
                    style = Stroke(width = 2.4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f)))
                )
            }
            drawLine(
                color = RangeColors.SyncEmerald,
                start = centerPx,
                end = mpiPx,
                strokeWidth = 2.5f
            )
            drawLine(RangeColors.SyncEmerald, Offset(mpiPx.x - 10f, mpiPx.y), Offset(mpiPx.x + 10f, mpiPx.y), strokeWidth = 3f)
            drawLine(RangeColors.SyncEmerald, Offset(mpiPx.x, mpiPx.y - 10f), Offset(mpiPx.x, mpiPx.y + 10f), strokeWidth = 3f)
        }

        // 4. Caliber-Scaled Shot Markers
        val bulletRadiusIn = analysis.caliberDiameterIn.coerceIn(0.17, 0.75) / 2.0
        val trueBulletRadiusPx = ((bulletRadiusIn / halfDiam) * outerRadiusPx).toFloat()
        val displayBulletR = max(6.5f, trueBulletRadiusPx)

        val loupe = activeLoupe
        analysis.shots.forEachIndexed { idx, shot ->
            if (loupe != null && loupe.editingShotIndex == idx) return@forEachIndexed
            val p = normToView(shot.x, shot.y, w, h)
            drawCircle(color = RangeColors.TacticalOrange.copy(alpha = 0.42f), radius = displayBulletR, center = p)
            drawCircle(color = Color.White, radius = displayBulletR, center = p, style = Stroke(width = 2f))
            drawCircle(color = RangeColors.TacticalOrange, radius = 2.4f, center = p)
        }

        // 5. Floating 3.5x Precision Magnifying Loupe while placing or moving a shot
        if (loupe != null) {
            val previewPos = normToView(loupe.normX, loupe.normY, w, h)
            // Subtle preview ring under finger
            drawCircle(
                color = RangeColors.TacticalOrange.copy(alpha = 0.6f),
                radius = displayBulletR,
                center = previewPos,
                style = Stroke(width = 2f)
            )
            drawMagnifyingLoupe(
                bitmap = bitmap,
                analysis = analysis,
                loupe = loupe,
                canvasW = w,
                canvasH = h,
                viewZoom = zoom,
                outerRadiusPxAt1x = (cal.radiusNorm * w).toFloat()
            )
        }
    }
}

private fun DrawScope.drawMagnifyingLoupe(
    bitmap: ImageBitmap?,
    analysis: TargetAnalysis,
    loupe: LoupeState,
    canvasW: Float,
    canvasH: Float,
    viewZoom: Float,
    outerRadiusPxAt1x: Float
) {
    val lensRadius = 58.dp.toPx()
    val offsetY = 96.dp.toPx()
    val margin = 8.dp.toPx()

    val cx = loupe.fingerPx.x.coerceIn(lensRadius + margin, (canvasW - lensRadius - margin).coerceAtLeast(lensRadius))
    val cy = if (loupe.fingerPx.y - offsetY - lensRadius >= margin) {
        loupe.fingerPx.y - offsetY
    } else {
        (loupe.fingerPx.y + offsetY).coerceAtMost((canvasH - lensRadius - margin).coerceAtLeast(lensRadius))
    }
    val lensCenter = Offset(cx, cy)

    // Tether line from loupe edge to aim point
    drawLine(
        color = Color.White.copy(alpha = 0.55f),
        start = lensCenter,
        end = loupe.fingerPx,
        strokeWidth = 1.5f
    )

    val loupeMagnification = 3.5f
    val totalZoom = viewZoom * loupeMagnification
    val halfDiam = analysis.targetDiameterIn.coerceAtLeast(0.5) / 2.0
    val bulletRadiusIn = analysis.caliberDiameterIn.coerceIn(0.17, 0.75) / 2.0
    val loupeBulletRadiusPx = ((bulletRadiusIn / halfDiam) * outerRadiusPxAt1x * totalZoom).toFloat().coerceIn(5f, lensRadius * 0.85f)

    // Clipped lens interior
    val lensPath = Path().apply {
        addOval(Rect(cx - lensRadius, cy - lensRadius, cx + lensRadius, cy + lensRadius))
    }

    clipPath(lensPath) {
        drawRect(
            color = Color(0xFF101214),
            topLeft = Offset(cx - lensRadius, cy - lensRadius),
            size = androidx.compose.ui.geometry.Size(lensRadius * 2f, lensRadius * 2f)
        )

        if (bitmap != null && bitmap.width > 0 && bitmap.height > 0) {
            val normSpanX = (2f * lensRadius) / (canvasW * totalZoom)
            val normSpanY = (2f * lensRadius) / (canvasH * totalZoom)

            val srcW = (normSpanX * bitmap.width).roundToInt().coerceIn(4, bitmap.width)
            val srcH = (normSpanY * bitmap.height).roundToInt().coerceIn(4, bitmap.height)
            val centerImgX = (loupe.normX * bitmap.width).roundToInt()
            val centerImgY = (loupe.normY * bitmap.height).roundToInt()

            val idealSrcLeft = centerImgX - srcW / 2
            val idealSrcTop = centerImgY - srcH / 2
            val clampedSrcLeft = idealSrcLeft.coerceIn(0, (bitmap.width - srcW).coerceAtLeast(0))
            val clampedSrcTop = idealSrcTop.coerceIn(0, (bitmap.height - srcH).coerceAtLeast(0))

            // Shift destination slightly if source clamped at image boundary so reticle stays aligned with pixels
            val shiftPxX = ((clampedSrcLeft - idealSrcLeft).toFloat() / srcW.toFloat()) * (lensRadius * 2f)
            val shiftPxY = ((clampedSrcTop - idealSrcTop).toFloat() / srcH.toFloat()) * (lensRadius * 2f)

            drawImage(
                image = bitmap,
                srcOffset = IntOffset(clampedSrcLeft, clampedSrcTop),
                srcSize = IntSize(srcW, srcH),
                dstOffset = IntOffset((cx - lensRadius + shiftPxX).roundToInt(), (cy - lensRadius + shiftPxY).roundToInt()),
                dstSize = IntSize((lensRadius * 2f).roundToInt(), (lensRadius * 2f).roundToInt())
            )
        }

        // Draw neighboring shots magnified inside the loupe for ragged one-hole separation
        analysis.shots.forEachIndexed { idx, s ->
            if (idx == loupe.editingShotIndex) return@forEachIndexed
            val dxPx = ((s.x - loupe.normX) * canvasW * totalZoom).toFloat()
            val dyPx = ((s.y - loupe.normY) * canvasH * totalZoom).toFloat()
            if (hypot(dxPx, dyPx) <= lensRadius + loupeBulletRadiusPx) {
                val p = Offset(cx + dxPx, cy + dyPx)
                drawCircle(color = RangeColors.SkyInfo.copy(alpha = 0.25f), radius = loupeBulletRadiusPx, center = p)
                drawCircle(color = RangeColors.SkyInfo, radius = loupeBulletRadiusPx, center = p, style = Stroke(width = 1.6f))
                drawCircle(color = Color.White, radius = 2f, center = p)
            }
        }

        // Center crosshair & true caliber ring
        drawLine(Color.White.copy(alpha = 0.55f), Offset(cx - lensRadius, cy), Offset(cx - loupeBulletRadiusPx - 3f, cy), strokeWidth = 1f)
        drawLine(Color.White.copy(alpha = 0.55f), Offset(cx + loupeBulletRadiusPx + 3f, cy), Offset(cx + lensRadius, cy), strokeWidth = 1f)
        drawLine(Color.White.copy(alpha = 0.55f), Offset(cx, cy - lensRadius), Offset(cx, cy - loupeBulletRadiusPx - 3f), strokeWidth = 1f)
        drawLine(Color.White.copy(alpha = 0.55f), Offset(cx, cy + loupeBulletRadiusPx + 3f), Offset(cx, cy + lensRadius), strokeWidth = 1f)

        drawCircle(color = RangeColors.TacticalOrange.copy(alpha = 0.22f), radius = loupeBulletRadiusPx, center = lensCenter)
        drawCircle(color = RangeColors.TacticalOrange, radius = loupeBulletRadiusPx, center = lensCenter, style = Stroke(width = 2.2f))
        drawCircle(color = Color.White, radius = 2.2f, center = lensCenter)
    }

    // Outer bezel
    drawCircle(color = Color.Black.copy(alpha = 0.7f), radius = lensRadius + 2.5f, center = lensCenter, style = Stroke(width = 5f))
    drawCircle(color = Color.White, radius = lensRadius, center = lensCenter, style = Stroke(width = 2.4f))
}

private fun DrawScope.drawVectorSplatterburstBackground(
    analysis: TargetAnalysis,
    w: Float,
    h: Float,
    normToView: (Double, Double, Float, Float) -> Offset
) {
    val cal = analysis.calibration
    val center = normToView(cal.centerX, cal.centerY, w, h)
    val outerR = (cal.radiusNorm * w).toFloat()
    drawRect(Color(0xFF1A1C1E))
    drawCircle(Color(0xFF101112), radius = outerR, center = center)
    drawCircle(Color(0xFFD32F2F), radius = outerR * (1f / 6f), center = center)
    drawLine(Color(0x44FFEB3B), Offset(center.x - outerR, center.y), Offset(center.x + outerR, center.y), strokeWidth = 1.2f)
    drawLine(Color(0x44FFEB3B), Offset(center.x, center.y - outerR), Offset(center.x, center.y + outerR), strokeWidth = 1.2f)
}
