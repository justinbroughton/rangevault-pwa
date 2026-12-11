package com.rangevault.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rangevault.domain.TargetAnalyzer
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
import kotlin.math.min
import kotlin.math.roundToInt

enum class AnalyzerToolMode {
    MARK_SHOTS,
    ALIGN_RING
}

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
    var selectedFirearmId by remember { mutableStateOf(photo.firearmId ?: firearms.firstOrNull()?.id) }
    var caption by remember { mutableStateOf(photo.caption.orEmpty()) }

    val defaultClickMoa = existing?.metrics?.opticClickMoa
        ?: firearms.firstOrNull { it.id == selectedFirearmId }?.attachmentsConfig?.opticClickMoa
        ?: 1.0
    var opticClickMoa by remember { mutableStateOf(defaultClickMoa) }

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
    var presetMenuOpen by remember { mutableStateOf(false) }
    var firearmMenuOpen by remember { mutableStateOf(false) }

    val imageSource = photo.localPreviewUrl ?: photo.thumbnailDataUrl
    val decodedBitmap: ImageBitmap? = remember(imageSource) {
        imageSource?.let { PlatformBridge.decodeDataUrlToImageBitmap(it) }
    }

    val effectiveDiameter = (diameterText.toDoubleOrNull() ?: preset.defaultDiameterIn).coerceIn(1.0, 48.0)
    val effectiveDistance = (distanceText.toIntOrNull() ?: 25).coerceIn(1, 1000)

    val liveAnalysis = remember(preset, effectiveDiameter, effectiveDistance, calibration, shots.toList(), opticClickMoa) {
        TargetAnalyzer.analyze(
            preset = preset,
            targetDiameterIn = effectiveDiameter,
            distanceYds = effectiveDistance,
            calibration = calibration,
            rawShots = shots.toList(),
            opticClickMoa = opticClickMoa
        )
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
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                    text = "${preset.label} • ${effectiveDistance} yds • ${liveAnalysis.metrics.shotCount} shots",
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
                    if (!readOnly && (autoCalibratedHint || raggedClusterHint)) {
                        Surface(
                            color = if (raggedClusterHint) RangeColors.TacticalAmber.copy(alpha = 0.14f) else RangeColors.SyncEmerald.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                (if (raggedClusterHint) RangeColors.TacticalAmber else RangeColors.SyncEmerald).copy(alpha = 0.45f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val hintMsg = buildString {
                                if (autoCalibratedHint) append("Auto-aligned 12\" target ring & detected ${shots.size} candidate impact(s). ")
                                if (raggedClusterHint) append("Ragged multi-shot cluster detected — zoom in (2×/3×) and tap each overlapping shot in the cluster.")
                                else append("Tap to add missing shots, tap any marker to remove false positives, or switch to Align Ring to fine-tune.")
                            }
                            Text(
                                text = hintMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (raggedClusterHint) RangeColors.TacticalAmber else RangeColors.SyncEmerald,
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
                            onTapNormalized = { nx, ny ->
                                if (readOnly) return@TargetOverlayCanvas
                                when (toolMode) {
                                    AnalyzerToolMode.MARK_SHOTS -> {
                                        // Remove existing shot if tapped close to it; otherwise add new shot
                                        val hitThresh = 0.032 / zoomLevel
                                        val existingIdx = shots.indexOfFirst { s ->
                                            hypot(s.x - nx, (s.y - ny) / calibration.aspectRatio) < hitThresh
                                        }
                                        if (existingIdx >= 0) {
                                            shots.removeAt(existingIdx)
                                        } else if (shots.size < 100) {
                                            shots.add(ShotMarker(nx.coerceIn(0.0, 1.0), ny.coerceIn(0.0, 1.0)))
                                        }
                                    }
                                    AnalyzerToolMode.ALIGN_RING -> {
                                        calibration = calibration.copy(
                                            centerX = nx.coerceIn(0.05, 0.95),
                                            centerY = ny.coerceIn(0.05, 0.95)
                                        )
                                    }
                                }
                            },
                            onDragDeltaNormalized = { dx, dy ->
                                if (toolMode == AnalyzerToolMode.ALIGN_RING && !readOnly) {
                                    calibration = calibration.copy(
                                        centerX = (calibration.centerX + dx).coerceIn(0.05, 0.95),
                                        centerY = (calibration.centerY + dy).coerceIn(0.05, 0.95)
                                    )
                                } else if (zoomLevel > 1f) {
                                    val maxPan = (1f - 1f / zoomLevel) / 2f
                                    panNormX = (panNormX - dx.toFloat()).coerceIn(-maxPan, maxPan)
                                    panNormY = (panNormY - dy.toFloat()).coerceIn(-maxPan, maxPan)
                                }
                            },
                            modifier = Modifier
                                .widthIn(max = 520.dp)
                                .fillMaxWidth()
                                .aspectRatio(canvasAspect)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF0E0F11))
                        )
                    }

                    // Mode + Zoom + Undo toolbar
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
                                label = { Text("Align Target Ring") }
                            )
                            listOf(1f, 2f, 3f).forEach { z ->
                                FilterChip(
                                    selected = zoomLevel == z,
                                    onClick = {
                                        zoomLevel = z
                                        if (z == 1f) { panNormX = 0f; panNormY = 0f }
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

                        if (toolMode == AnalyzerToolMode.ALIGN_RING) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Tap or drag target image to center the red crosshair on the bullseye. Adjust slider to match outer ${TargetAnalyzer.formatDecimal(effectiveDiameter, 1)}\" rim:",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Slider(
                                        value = calibration.radiusNorm.toFloat(),
                                        onValueChange = { r ->
                                            calibration = calibration.copy(radiusNorm = r.toDouble().coerceIn(0.10, 0.49))
                                        },
                                        valueRange = 0.12f..0.48f
                                    )
                                }
                            }
                        }
                    }

                    // Live Accuracy Metrics Grid
                    MetricsSummaryPanel(analysis = liveAnalysis)

                    // Target Settings (Distance, Preset, Firearm, Optic Clicks, Caption)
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

                                // Preset & Firearm pickers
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
                                                    text = { Text("${p.label} (${p.defaultDiameterIn}\")") },
                                                    onClick = {
                                                        preset = p
                                                        diameterText = p.defaultDiameterIn.toString()
                                                        presetMenuOpen = false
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
                                                        text = { Text(gun.name) },
                                                        onClick = {
                                                            selectedFirearmId = gun.id
                                                            opticClickMoa = gun.attachmentsConfig.opticClickMoa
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

                                // Optic click value chips
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("Optic Click:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    listOf(0.25, 0.5, 1.0).forEach { click ->
                                        FilterChip(
                                            selected = opticClickMoa == click,
                                            onClick = { opticClickMoa = click },
                                            label = { Text("$click MOA") }
                                        )
                                    }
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
                    text = "${analysis.distanceYds} yds • ${m.shotCount} shots",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (m.shotCount == 0) {
                Text(
                    text = "Tap bullet impacts on the target to compute group size, MOA, ring score, and optic adjustments.",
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
                        secondary = "${TargetAnalyzer.formatDecimal(m.extremeSpreadIn)}\"",
                        accent = RangeColors.SkyInfo
                    )
                    StatTile(
                        label = "Ring Score",
                        primary = "${TargetAnalyzer.formatDecimal(m.ringScorePercent, 1)}%",
                        secondary = "${m.ringScoreTotal} / ${m.ringScoreMax} pts",
                        accent = RangeColors.SyncEmerald
                    )
                    StatTile(
                        label = "H × V Spread",
                        primary = "${TargetAnalyzer.formatDecimal(m.horizontalSpreadIn)}\" × ${TargetAnalyzer.formatDecimal(m.verticalSpreadIn)}\"",
                        secondary = "width × height",
                        accent = RangeColors.TacticalAmber
                    )
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Point of Impact (POI)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = TargetAnalyzer.formatPoiSummary(m),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                        Text("Optic Adjustment", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = TargetAnalyzer.formatOpticClicks(m),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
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
    onTapNormalized: (Double, Double) -> Unit = { _, _ -> },
    onDragDeltaNormalized: (Double, Double) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }

    // Coordinate transform helpers accounting for zoom centered at (0.5 + panNormX, 0.5 + panNormY)
    fun viewToNorm(offset: Offset): Pair<Double, Double> {
        val w = canvasSize.width.coerceAtLeast(1).toFloat()
        val h = canvasSize.height.coerceAtLeast(1).toFloat()
        val viewX = offset.x / w
        val viewY = offset.y / h
        val nx = (viewX - 0.5f) / zoom + 0.5f + panNormX
        val ny = (viewY - 0.5f) / zoom + 0.5f + panNormY
        return nx.toDouble() to ny.toDouble()
    }

    fun normToView(nx: Double, ny: Double, w: Float, h: Float): Offset {
        val vx = ((nx.toFloat() - 0.5f - panNormX) * zoom + 0.5f) * w
        val vy = ((ny.toFloat() - 0.5f - panNormY) * zoom + 0.5f) * h
        return Offset(vx, vy)
    }

    Canvas(
        modifier = modifier
            .onSizeChanged { canvasSize = it }
            .pointerInput(toolMode, readOnly, zoom, panNormX, panNormY) {
                if (!readOnly) {
                    detectTapGestures { pos ->
                        val (nx, ny) = viewToNorm(pos)
                        onTapNormalized(nx, ny)
                    }
                }
            }
            .pointerInput(toolMode, readOnly, zoom) {
                detectDragGestures { change, dragAmount ->
                    if (toolMode == AnalyzerToolMode.ALIGN_RING || zoom > 1f) {
                        change.consume()
                        val w = canvasSize.width.coerceAtLeast(1).toDouble()
                        val h = canvasSize.height.coerceAtLeast(1).toDouble()
                        onDragDeltaNormalized(dragAmount.x / (w * zoom), dragAmount.y / (h * zoom))
                    }
                }
            }
    ) {
        val w = size.width
        val h = size.height

        // 1. Background: actual target photo (zoomed/panned) or clean vector 12" Splatterburst fallback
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
        // Outer 12" rim
        drawCircle(
            color = ringColor,
            radius = outerRadiusPx,
            center = centerPx,
            style = Stroke(width = if (toolMode == AnalyzerToolMode.ALIGN_RING) 3.5f else 2f)
        )
        // 8-ring & 9-ring & bullseye rings
        listOf(preset.ring8RadiusIn, preset.ring9RadiusIn, preset.bullseyeRadiusIn).forEach { rIn ->
            val frac = ((rIn * scaleRatio) / halfDiam).toFloat().coerceIn(0.02f, 0.99f)
            drawCircle(
                color = Color(0x66FFEB3B),
                radius = outerRadiusPx * frac,
                center = centerPx,
                style = Stroke(width = 1.4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
            )
        }
        // Center POA crosshair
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
            // POI shift line from bullseye POA to group center MPI
            drawLine(
                color = RangeColors.SyncEmerald,
                start = centerPx,
                end = mpiPx,
                strokeWidth = 2.5f
            )
            // MPI crosshair
            drawLine(RangeColors.SyncEmerald, Offset(mpiPx.x - 10f, mpiPx.y), Offset(mpiPx.x + 10f, mpiPx.y), strokeWidth = 3f)
            drawLine(RangeColors.SyncEmerald, Offset(mpiPx.x, mpiPx.y - 10f), Offset(mpiPx.x, mpiPx.y + 10f), strokeWidth = 3f)
        }

        // 4. Numbered Shot Markers
        analysis.shots.forEach { shot ->
            val p = normToView(shot.x, shot.y, w, h)
            val r = (9f * min(1.5f, 0.85f + zoom * 0.15f))
            drawCircle(color = RangeColors.TacticalOrange.copy(alpha = 0.85f), radius = r, center = p)
            drawCircle(color = Color.White, radius = r, center = p, style = Stroke(width = 2.2f))
            drawCircle(color = Color.Black, radius = 2.2f, center = p)
        }
    }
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
