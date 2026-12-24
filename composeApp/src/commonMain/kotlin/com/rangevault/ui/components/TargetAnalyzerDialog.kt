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
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rangevault.domain.PaperTargetCv
import com.rangevault.domain.RangePresetCatalog
import com.rangevault.domain.ShooterHandedness
import com.rangevault.domain.SplatterburstCv
import com.rangevault.domain.TargetAnalyzer
import com.rangevault.domain.TargetDetectorMode
import com.rangevault.i18n.HandednessSelectorRow
import com.rangevault.i18n.LocalIsSpanish
import com.rangevault.i18n.localizedLabel
import com.rangevault.i18n.tr
import com.rangevault.model.CalibrationMode
import com.rangevault.model.CaliberSpec
import com.rangevault.model.Firearm
import com.rangevault.model.SessionPhoto
import com.rangevault.model.ShotMarker
import com.rangevault.model.TargetAnalysis
import com.rangevault.model.TargetCalibration
import com.rangevault.model.TargetGeometryType
import com.rangevault.model.TargetPreset
import com.rangevault.platform.PlatformBridge
import com.rangevault.ui.TestTags
import com.rangevault.ui.components.ComboDropdownField
import com.rangevault.ui.enableTestTagsAsResourceId
import com.rangevault.ui.icons.RangeIcons
import com.rangevault.ui.theme.RangeColors
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class AnalyzerToolMode {
    MARK_SHOTS,
    ALIGN_RING,
    RULER_CALIBRATE
}

private enum class RulerDragTarget {
    NONE,
    POINT_A,
    POINT_B,
    POA_CENTER
}

private data class CornerScopeState(
    val normX: Double,
    val normY: Double,
    val fingerPx: Offset,
    val draggingShotIndex: Int?,
    val accentColor: Color,
    val showBulletRing: Boolean
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TargetAnalyzerDialog(
    photo: SessionPhoto,
    firearms: List<Firearm>,
    customDistancesYds: List<Int> = emptyList(),
    autoCalibratedHint: Boolean = false,
    raggedClusterHint: Boolean = false,
    readOnly: Boolean = false,
    handedness: ShooterHandedness = ShooterHandedness.RIGHT,
    onSelectHandedness: ((ShooterHandedness) -> Unit)? = null,
    onLoadPhotoBlob: (photoId: String, onLoaded: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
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
    var rulerLengthText by remember {
        mutableStateOf(
            (existing?.calibration?.rulerLengthIn ?: preset.defaultRulerLengthIn).toString()
        )
    }
    val shots = remember {
        mutableStateListOf<ShotMarker>().apply {
            if (existing != null) addAll(existing.shots)
        }
    }

    var toolMode by remember { mutableStateOf(AnalyzerToolMode.MARK_SHOTS) }
    var selectedShotIndex by remember { mutableStateOf<Int?>(null) }
    var zoomLevel by remember { mutableFloatStateOf(1f) }
    var panNormX by remember { mutableFloatStateOf(0f) }
    var panNormY by remember { mutableFloatStateOf(0f) }
    var cvSensitivity by remember { mutableFloatStateOf(0.5f) }
    var detectorMode by remember { mutableStateOf(TargetDetectorMode.AUTO) }
    var showDetectorControls by remember { mutableStateOf(false) }
    var hasRaggedHint by remember { mutableStateOf(raggedClusterHint) }
    var detectBanner by remember { mutableStateOf<String?>(null) }

    var presetMenuOpen by remember { mutableStateOf(false) }
    var caliberMenuOpen by remember { mutableStateOf(false) }
    var firearmMenuOpen by remember { mutableStateOf(false) }

    var hydratedDataUrl by remember(photo.photoId) { mutableStateOf<String?>(null) }
    var isLoadingPhotoBlob by remember(photo.photoId) {
        mutableStateOf(photo.localPreviewUrl == null && photo.thumbnailDataUrl == null && photo.hasPhotoBlob)
    }
    LaunchedEffect(photo.photoId, photo.hasPhotoBlob, photo.localPreviewUrl, photo.thumbnailDataUrl) {
        if (photo.localPreviewUrl == null && photo.thumbnailDataUrl == null && photo.hasPhotoBlob) {
            isLoadingPhotoBlob = true
            onLoadPhotoBlob(photo.photoId) { loaded ->
                hydratedDataUrl = loaded
                isLoadingPhotoBlob = false
            }
        } else {
            isLoadingPhotoBlob = false
        }
    }

    val imageSource = photo.localPreviewUrl ?: photo.thumbnailDataUrl ?: hydratedDataUrl
    val decodedBitmap: ImageBitmap? = remember(imageSource) {
        imageSource?.let { PlatformBridge.decodeDataUrlToImageBitmap(it) }
    }

    // Keep calibration aspect ratio strictly synced with actual decoded bitmap dimensions
    LaunchedEffect(decodedBitmap) {
        val bmp = decodedBitmap ?: return@LaunchedEffect
        if (bmp.width > 0 && bmp.height > 0) {
            val trueAspect = bmp.width.toDouble() / bmp.height.toDouble()
            if (abs(calibration.aspectRatio - trueAspect) > 0.005) {
                calibration = calibration.copy(aspectRatio = trueAspect)
            }
        }
    }

    val effectiveDiameter = (diameterText.toDoubleOrNull() ?: preset.defaultDiameterIn).coerceIn(1.0, 48.0)
    val effectiveDistance = (distanceText.toIntOrNull() ?: 25).coerceIn(1, 1000)
    val effectiveRulerLength = (rulerLengthText.toDoubleOrNull() ?: preset.defaultRulerLengthIn).coerceIn(0.25, 48.0)

    val effectiveCalibration = remember(calibration, effectiveRulerLength) {
        if (calibration.calibrationMode == CalibrationMode.TWO_POINT_RULER) {
            calibration.copy(rulerLengthIn = effectiveRulerLength)
        } else {
            calibration
        }
    }

    val liveAnalysis = remember(
        preset,
        effectiveDiameter,
        effectiveDistance,
        selectedCaliber,
        effectiveCalibration,
        shots.toList()
    ) {
        TargetAnalyzer.analyze(
            preset = preset,
            targetDiameterIn = effectiveDiameter,
            distanceYds = effectiveDistance,
            calibration = effectiveCalibration,
            rawShots = shots.toList(),
            caliberDiameterIn = selectedCaliber.diameterIn
        )
    }

    fun activateRulerMode(defaultLengthIn: Double? = null) {
        selectedShotIndex = null
        val len = defaultLengthIn ?: effectiveRulerLength
        if (defaultLengthIn != null) {
            rulerLengthText = TargetAnalyzer.formatDecimal(len, if (len % 1.0 == 0.0) 0 else 2)
        }
        val hasExisting = calibration.rulerX1 != null && calibration.rulerY1 != null &&
            calibration.rulerX2 != null && calibration.rulerY2 != null
        val spanHalf = (calibration.radiusNorm * 0.65).coerceIn(0.10, 0.28)
        val cx = calibration.centerX.coerceIn(0.25, 0.75)
        val cy = calibration.centerY.coerceIn(0.25, 0.75)
        calibration = calibration.copy(
            calibrationMode = CalibrationMode.TWO_POINT_RULER,
            rulerX1 = if (hasExisting) calibration.rulerX1 else (cx - spanHalf).coerceIn(0.08, 0.92),
            rulerY1 = if (hasExisting) calibration.rulerY1 else (cy + 0.14).coerceIn(0.12, 0.90),
            rulerX2 = if (hasExisting) calibration.rulerX2 else (cx + spanHalf).coerceIn(0.08, 0.92),
            rulerY2 = if (hasExisting) calibration.rulerY2 else (cy + 0.14).coerceIn(0.12, 0.90),
            rulerLengthIn = len
        )
        toolMode = AnalyzerToolMode.RULER_CALIBRATE
    }

    val isEs = LocalIsSpanish.current

    fun runRoiRedetect() {
        val bmp = decodedBitmap ?: run {
            detectBanner = tr(isEs, "Target image unavailable for re-detection.", "Imagen del blanco no disponible para detección.")
            return
        }
        val resolvedMode = detectorMode.resolveForPreset(preset)
        val res = when (resolvedMode) {
            TargetDetectorMode.SPLATTERBURST -> SplatterburstCv.detectSplatterInRoi(
                bitmap = bmp,
                calibration = effectiveCalibration,
                targetDiameterIn = effectiveDiameter,
                caliberDiameterIn = selectedCaliber.diameterIn,
                sensitivity = cvSensitivity
            )
            TargetDetectorMode.PAPER_DARK_HOLES,
            TargetDetectorMode.AUTO -> PaperTargetCv.detectDarkHolesInRoi(
                bitmap = bmp,
                preset = preset,
                calibration = effectiveCalibration,
                targetDiameterIn = effectiveDiameter,
                caliberDiameterIn = selectedCaliber.diameterIn,
                sensitivity = cvSensitivity
            )
        }
        shots.clear()
        shots.addAll(res.candidateShots)
        selectedShotIndex = null
        hasRaggedHint = res.hasRaggedCluster
        showDetectorControls = true
        val modeName = if (resolvedMode == TargetDetectorMode.SPLATTERBURST) "Splatterburst" else tr(isEs, "Paper/Cardboard", "Papel/Cartón")
        detectBanner = if (res.candidateShots.isEmpty()) {
            tr(
                isEs,
                "$modeName detector found 0 holes. Adjust Sensitivity below and tap Re-Detect, or tap holes manually.",
                "El detector ($modeName) encontró 0 impactos. Ajusta la sensibilidad abajo y toca Re-detectar, o marca los impactos manualmente."
            )
        } else {
            tr(
                isEs,
                "$modeName detector found ${res.candidateShots.size} candidate impact(s). Tap any false positive to delete, or drag any shot to fine-tune.",
                "El detector ($modeName) encontró ${res.candidateShots.size} impacto(s). Toca un falso positivo para eliminarlo o arrastra cualquier tiro para ajustar."
            )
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
                .padding(12.dp)
                .enableTestTagsAsResourceId(),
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
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag(TestTags.TARGET_CLOSE_BTN)
                            ) {
                                Icon(RangeIcons.Close, contentDescription = tr("Close", "Cerrar"))
                            }
                            Column {
                                Text(
                                    text = if (readOnly) tr("Target Accuracy Analysis", "Análisis del blanco") else tr("Analyze Target Group", "Analizar agrupación"),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                val calModeTag = if (effectiveCalibration.calibrationMode == CalibrationMode.TWO_POINT_RULER) tr("Ruler", "Regla") else tr("Ring", "Anillo")
                                Text(
                                    text = "${preset.localizedLabel(isEs)} • ${selectedCaliber.shortLabel} • ${effectiveDistance} yds • $calModeTag",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        if (!readOnly) {
                            Button(
                                modifier = Modifier.testTag(TestTags.TARGET_SAVE_BTN),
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
                                Text(tr("Save Metrics", "Guardar"), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
                                    if (hasRaggedHint) append(tr(isEs, " Ragged cluster detected — tap to add overlapping shots, then drag any shot to fine-tune with the corner zoom.", " Se detectó un grupo superpuesto — toca para agregar impactos y arrastra para ajustar con el zoom."))
                                } else {
                                    if (autoCalibratedHint) append(tr(isEs, "Auto-aligned target ring & detected ${shots.size} candidate impact(s). ", "Anillo alineado automáticamente con ${shots.size} impacto(s) detectado(s). "))
                                    if (hasRaggedHint) append(tr(isEs, "Ragged cluster detected — zoom in, tap overlapping holes, and drag any shot to aim with the corner zoom.", "Grupo superpuesto detectado — haz zoom, toca impactos superpuestos y arrastra para ajustar."))
                                    else append(tr(isEs, "Tap a hole to add a shot, tap a shot to select/delete it, or drag a shot to fine-tune with the corner zoom.", "Toca un impacto para agregarlo, toca un tiro para seleccionarlo/eliminarlo o arrastra para ajustar."))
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
                        val canvasAspect = if (decodedBitmap != null && decodedBitmap.height > 0) {
                            (decodedBitmap.width.toFloat() / decodedBitmap.height.toFloat()).coerceIn(0.45f, 1.8f)
                        } else {
                            effectiveCalibration.aspectRatio.toFloat().coerceIn(0.5f, 1.8f)
                        }
                        TargetOverlayCanvas(
                            bitmap = decodedBitmap,
                            analysis = liveAnalysis,
                            toolMode = toolMode,
                            selectedShotIndex = selectedShotIndex,
                            readOnly = readOnly,
                            zoom = zoomLevel,
                            panNormX = panNormX,
                            panNormY = panNormY,
                            onAddShot = { nx, ny ->
                                if (!readOnly && shots.size < 100) {
                                    shots.add(ShotMarker(nx.coerceIn(0.0, 1.0), ny.coerceIn(0.0, 1.0)))
                                    selectedShotIndex = shots.lastIndex
                                }
                            },
                            onSelectShot = { idx ->
                                selectedShotIndex = if (selectedShotIndex == idx) null else idx
                            },
                            onMoveShot = { idx, nx, ny ->
                                if (!readOnly && idx in shots.indices) {
                                    shots[idx] = shots[idx].copy(
                                        x = nx.coerceIn(0.0, 1.0),
                                        y = ny.coerceIn(0.0, 1.0)
                                    )
                                    selectedShotIndex = idx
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
                            onRulerPointAMoved = { nx, ny ->
                                if (!readOnly) {
                                    calibration = calibration.copy(
                                        calibrationMode = CalibrationMode.TWO_POINT_RULER,
                                        rulerX1 = nx.coerceIn(0.02, 0.98),
                                        rulerY1 = ny.coerceIn(0.02, 0.98)
                                    )
                                }
                            },
                            onRulerPointBMoved = { nx, ny ->
                                if (!readOnly) {
                                    calibration = calibration.copy(
                                        calibrationMode = CalibrationMode.TWO_POINT_RULER,
                                        rulerX2 = nx.coerceIn(0.02, 0.98),
                                        rulerY2 = ny.coerceIn(0.02, 0.98)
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
                                .testTag(TestTags.TARGET_CANVAS)
                        )
                        if (isLoadingPhotoBlob && decodedBitmap == null) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xCC121418),
                                border = BorderStroke(1.dp, RangeColors.SkyInfo.copy(alpha = 0.55f))
                            ) {
                                Text(
                                    text = tr("Loading target photo...", "Cargando foto de blanco..."),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = RangeColors.SkyInfo,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    // Selected-shot action bar (with scored zone readout)
                    val selIdx = selectedShotIndex
                    if (!readOnly && toolMode == AnalyzerToolMode.MARK_SHOTS && selIdx != null && selIdx in liveAnalysis.shots.indices) {
                        val selShot = liveAnalysis.shots[selIdx]
                        val zoneInfo = selShot.zoneLabel?.let { z ->
                            when (preset.geometry) {
                                TargetGeometryType.IDPA_SILHOUETTE -> " • Zone $z"
                                TargetGeometryType.USPSA_METRIC -> " • Zone $z (${selShot.ringScore} pts)"
                                TargetGeometryType.NRA_B8 -> " • ${if (z == "X") "X-Ring" else "Ring $z"} (${selShot.ringScore} pts)"
                                TargetGeometryType.CONCENTRIC_CIRCLE -> " • ${if (z == "M") "Miss" else "Ring $z"} (${selShot.ringScore} pts)"
                                TargetGeometryType.SIGHT_IN_GRID -> ""
                            }
                        }.orEmpty()

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = RangeColors.SkyInfo.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, RangeColors.SkyInfo.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tr("Shot #${selIdx + 1}$zoneInfo", "Tiro #${selIdx + 1}$zoneInfo"),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = RangeColors.SkyInfo
                                    )
                                    Text(
                                        text = tr("Drag the cyan ring to fine-tune with corner zoom", "Arrastra el aro cian para ajustar con el zoom"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Button(
                                    onClick = {
                                        if (selIdx in shots.indices) {
                                            shots.removeAt(selIdx)
                                        }
                                        selectedShotIndex = null
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    ),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(tr("Delete Shot", "Eliminar tiro"), fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }

                    // Mode + Ruler + Re-Detect + Zoom + Undo toolbar
                    if (!readOnly) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = toolMode == AnalyzerToolMode.MARK_SHOTS,
                                onClick = {
                                    if (toolMode != AnalyzerToolMode.MARK_SHOTS && shots.isEmpty() && decodedBitmap != null) {
                                        runRoiRedetect()
                                    } else {
                                        toolMode = AnalyzerToolMode.MARK_SHOTS
                                    }
                                },
                                label = { Text(tr("Mark (${shots.size})", "Marcar (${shots.size})")) },
                                modifier = Modifier.testTag(TestTags.TARGET_MODE_MARK)
                            )
                            FilterChip(
                                selected = toolMode == AnalyzerToolMode.ALIGN_RING,
                                onClick = {
                                    selectedShotIndex = null
                                    calibration = calibration.copy(calibrationMode = CalibrationMode.CIRCLE_RING)
                                    toolMode = AnalyzerToolMode.ALIGN_RING
                                },
                                label = { Text(tr("Align Ring", "Alinear anillo")) },
                                modifier = Modifier.testTag(TestTags.TARGET_MODE_RING)
                            )
                            FilterChip(
                                selected = toolMode == AnalyzerToolMode.RULER_CALIBRATE,
                                onClick = { activateRulerMode() },
                                label = { Text(tr("2-Pt Ruler", "Regla 2 pts")) },
                                modifier = Modifier.testTag(TestTags.TARGET_MODE_RULER)
                            )
                            if (decodedBitmap != null) {
                                AssistChip(
                                    onClick = { runRoiRedetect() },
                                    label = { Text(tr("Re-Detect", "Re-detectar"), fontWeight = FontWeight.SemiBold) },
                                    modifier = Modifier.testTag(TestTags.TARGET_REDETECT_BTN)
                                )
                            }
                            listOf(1f, 2f, 3f).forEach { z ->
                                FilterChip(
                                    selected = abs(zoomLevel - z) < 0.15f,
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
                                onClick = {
                                    if (shots.isNotEmpty()) {
                                        shots.removeAt(shots.lastIndex)
                                        if (selectedShotIndex != null && selectedShotIndex!! >= shots.size) {
                                            selectedShotIndex = null
                                        }
                                    }
                                },
                                enabled = shots.isNotEmpty()
                            ) {
                                Text(tr("Undo", "Deshacer"))
                            }
                            TextButton(
                                onClick = {
                                    shots.clear()
                                    selectedShotIndex = null
                                },
                                enabled = shots.isNotEmpty()
                            ) {
                                Text(tr("Clear", "Limpiar"))
                            }
                        }

                        if (toolMode == AnalyzerToolMode.MARK_SHOTS) {
                            Text(
                                text = tr(
                                    "Tap hole to add • Tap shot to select/delete • Drag any shot to fine-tune in corner zoom • Drag empty area or pinch to zoom/pan.",
                                    "Toca un impacto para agregar • Toca un tiro para seleccionar/eliminar • Arrastra para ajustar en el zoom • Pellizca o arrastra para mover."
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (showDetectorControls && decodedBitmap != null) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    DetectorControlsSection(
                                        preset = preset,
                                        detectorMode = detectorMode,
                                        sensitivity = cvSensitivity,
                                        onModeChanged = { detectorMode = it },
                                        onSensitivityChanged = { cvSensitivity = it },
                                        onRedetect = { runRoiRedetect() },
                                        onHide = { showDetectorControls = false }
                                    )
                                }
                            }
                        }

                        if (toolMode == AnalyzerToolMode.ALIGN_RING) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    val alignLabel = when (preset.geometry) {
                                        TargetGeometryType.NRA_B8 -> tr("5.54\" black 9-ring bullseye", "centro negro 5.54\" (anillo 9)")
                                        TargetGeometryType.IDPA_SILHOUETTE -> tr("8\" chest -0 circle", "círculo -0 de 8\"")
                                        else -> tr("${TargetAnalyzer.formatDecimal(effectiveDiameter, 1)}\" outer rim", "borde exterior de ${TargetAnalyzer.formatDecimal(effectiveDiameter, 1)}\"")
                                    }
                                    Text(
                                        text = tr(
                                            "Drag to center the red + on your Point of Aim (corner zoom shows exact center). Pinch or slide to match the $alignLabel:",
                                            "Arrastra para centrar la cruz roja (+) en tu punto de mira. Pellizca o desliza para ajustar al $alignLabel:"
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Slider(
                                        value = calibration.radiusNorm.toFloat().coerceIn(0.04f, 0.48f),
                                        onValueChange = { r ->
                                            calibration = calibration.copy(
                                                calibrationMode = CalibrationMode.CIRCLE_RING,
                                                radiusNorm = r.toDouble().coerceIn(0.04, 0.48)
                                            )
                                        },
                                        valueRange = 0.04f..0.48f
                                    )
                                    if (decodedBitmap != null) {
                                        HorizontalDivider()
                                        DetectorControlsSection(
                                            preset = preset,
                                            detectorMode = detectorMode,
                                            sensitivity = cvSensitivity,
                                            onModeChanged = { detectorMode = it },
                                            onSensitivityChanged = { cvSensitivity = it },
                                            onRedetect = { runRoiRedetect() },
                                            onHide = null
                                        )
                                    }
                                }
                            }
                        }

                        if (toolMode == AnalyzerToolMode.RULER_CALIBRATE) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, RangeColors.SkyInfo.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = tr("2-Point Reference Ruler Calibration", "Calibración con regla de 2 puntos"),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = RangeColors.SkyInfo
                                    )
                                    Text(
                                        text = tr(
                                            "1. Drag the cyan & orange dots across any known distance (corner zoom opens while dragging).\n2. Select or type that length in inches.\n3. Tap or drag the red + onto your Point of Aim (POA).",
                                            "1. Arrastra los puntos cian y naranja sobre una distancia conocida.\n2. Selecciona o escribe esa medida en pulgadas.\n3. Coloca la cruz roja (+) en tu punto de mira (POA)."
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedTextField(
                                            value = rulerLengthText,
                                            onValueChange = { raw ->
                                                rulerLengthText = raw.filter { c -> c.isDigit() || c == '.' }
                                            },
                                            label = { Text(tr("Ruler (in)", "Regla (in)")) },
                                            singleLine = true,
                                            modifier = Modifier.width(116.dp)
                                        )
                                        Row(
                                            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            listOf(
                                                "1\" Grid" to 1.0,
                                                "2\"" to 2.0,
                                                "5.54\" B-8" to 5.54,
                                                "6\" USPSA A" to 6.0,
                                                "8\" IDPA -0" to 8.0,
                                                "8.5\" Letter" to 8.5,
                                                "11\"" to 11.0
                                            ).forEach { (chipLabel, inches) ->
                                                AssistChip(
                                                    onClick = {
                                                        rulerLengthText = if (inches % 1.0 == 0.0) inches.toInt().toString() else inches.toString()
                                                    },
                                                    label = { Text(chipLabel) }
                                                )
                                            }
                                        }
                                    }
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val rx1 = calibration.rulerX1
                                        val ry1 = calibration.rulerY1
                                        val rx2 = calibration.rulerX2
                                        val ry2 = calibration.rulerY2
                                        if (rx1 != null && ry1 != null && rx2 != null && ry2 != null) {
                                            OutlinedButton(
                                                onClick = {
                                                    calibration = calibration.copy(
                                                        centerX = ((rx1 + rx2) / 2.0).coerceIn(0.03, 0.97),
                                                        centerY = ((ry1 + ry2) / 2.0).coerceIn(0.03, 0.97)
                                                    )
                                                },
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Text(tr("Center + Between Dots", "Centrar + entre puntos"))
                                            }
                                        }
                                        if (decodedBitmap != null && shots.isNotEmpty()) {
                                            OutlinedButton(
                                                onClick = { runRoiRedetect() },
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Text(tr("Re-Detect Holes", "Re-detectar impactos"), fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                        Button(
                                            modifier = Modifier.testTag(TestTags.TARGET_RULER_DONE_BTN),
                                            onClick = {
                                                if (shots.isEmpty() && decodedBitmap != null) {
                                                    runRoiRedetect()
                                                } else {
                                                    toolMode = AnalyzerToolMode.MARK_SHOTS
                                                }
                                            },
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text(
                                                if (shots.isEmpty() && decodedBitmap != null) tr("Detect & Mark Shots", "Detectar y marcar") else tr("Done → Mark Shots", "Listo → Marcar tiros"),
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Live Accuracy Metrics Grid
                    MetricsSummaryPanel(
                        analysis = liveAnalysis,
                        handedness = handedness,
                        onSelectHandedness = onSelectHandedness
                    )

                    // Target Settings (Distance, Preset, Caliber, Firearm, Caption)
                    if (!readOnly) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(tr("Target Parameters", "Parámetros del blanco"), style = MaterialTheme.typography.titleSmall)

                                // Quick distance chips + input
                                val distanceOptions = remember(customDistancesYds) {
                                    RangePresetCatalog.mergeNumericHistoryWithPresets(
                                        history = customDistancesYds,
                                        presets = RangePresetCatalog.TARGET_DISTANCES_YDS
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    ComboDropdownField(
                                        value = distanceText,
                                        onValueChange = { distanceText = it },
                                        label = tr("Distance (yds)", "Distancia (yds)"),
                                        options = distanceOptions,
                                        digitsOnly = true,
                                        optionLabel = { "${it} yds" },
                                        fieldTestTag = TestTags.TARGET_DISTANCE_INPUT,
                                        modifier = Modifier.width(142.dp)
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
                                        OutlinedButton(
                                            onClick = { presetMenuOpen = true },
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.testTag(TestTags.TARGET_PRESET_BTN)
                                        ) {
                                            TargetPresetIcon(
                                                preset = preset,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(tr("Target: ${preset.label}", "Blanco: ${preset.localizedLabel(true)}"))
                                            Spacer(Modifier.width(4.dp))
                                            Icon(RangeIcons.ChevronDown, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                        DropdownMenu(expanded = presetMenuOpen, onDismissRequest = { presetMenuOpen = false }) {
                                            TargetPreset.entries.forEach { p ->
                                                DropdownMenuItem(
                                                    leadingIcon = {
                                                        TargetPresetIcon(
                                                            preset = p,
                                                            modifier = Modifier.size(30.dp)
                                                        )
                                                    },
                                                    text = {
                                                        Column {
                                                            Text(p.localizedLabel(isEs), fontWeight = FontWeight.Medium)
                                                            Text(
                                                                text = presetVisualSubtitle(p, isEs),
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    },
                                                    onClick = {
                                                        preset = p
                                                        diameterText = p.defaultDiameterIn.toString()
                                                        presetMenuOpen = false
                                                        when (p.geometry) {
                                                            TargetGeometryType.USPSA_METRIC,
                                                            TargetGeometryType.SIGHT_IN_GRID -> {
                                                                activateRulerMode(defaultLengthIn = p.defaultRulerLengthIn)
                                                            }
                                                            TargetGeometryType.NRA_B8,
                                                            TargetGeometryType.IDPA_SILHOUETTE -> {
                                                                selectedShotIndex = null
                                                                calibration = calibration.copy(calibrationMode = CalibrationMode.CIRCLE_RING)
                                                                toolMode = AnalyzerToolMode.ALIGN_RING
                                                            }
                                                            TargetGeometryType.CONCENTRIC_CIRCLE -> {
                                                                calibration = calibration.copy(calibrationMode = CalibrationMode.CIRCLE_RING)
                                                                if (p.defaultDiameterIn <= 6.0) {
                                                                    selectedShotIndex = null
                                                                    toolMode = AnalyzerToolMode.ALIGN_RING
                                                                }
                                                            }
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    Box {
                                        OutlinedButton(onClick = { caliberMenuOpen = true }, shape = RoundedCornerShape(10.dp)) {
                                            Text(tr("Caliber: ${selectedCaliber.shortLabel}", "Calibre: ${selectedCaliber.shortLabel}"))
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
                                        val selectedGunName = firearms.firstOrNull { it.id == selectedFirearmId }?.name ?: tr("Select Firearm", "Elegir arma")
                                        Box {
                                            OutlinedButton(onClick = { firearmMenuOpen = true }, shape = RoundedCornerShape(10.dp)) {
                                                Text(tr("Firearm: $selectedGunName", "Arma: $selectedGunName"))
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

                                if (preset == TargetPreset.CUSTOM && effectiveCalibration.calibrationMode == CalibrationMode.CIRCLE_RING) {
                                    OutlinedTextField(
                                        value = diameterText,
                                        onValueChange = { diameterText = it.filter { c -> c.isDigit() || c == '.' } },
                                        label = { Text(tr("Outer Target Diameter (inches)", "Diámetro exterior (pulgadas)")) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                OutlinedTextField(
                                    value = caption,
                                    onValueChange = { caption = it },
                                    label = { Text(tr("Target Notes / Caption (optional)", "Notas / descripción del blanco (opcional)")) },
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

private fun presetVisualSubtitle(preset: TargetPreset, isEs: Boolean = false): String = when (preset.geometry) {
    TargetGeometryType.USPSA_METRIC -> tr(isEs, "Tan silhouette • 6\"×11\" rectangular A-box", "Silueta cartón • zona A rectangular 6\"×11\"")
    TargetGeometryType.IDPA_SILHOUETTE -> tr(isEs, "Tan silhouette • 8\" round -0 chest zone", "Silueta cartón • círculo -0 de 8\" en pecho")
    TargetGeometryType.NRA_B8 -> tr(isEs, "Cream paper • 5.5\" black bullseye (X/10/9/8/7)", "Papel crema • centro negro 5.5\" (X/10/9/8/7)")
    TargetGeometryType.SIGHT_IN_GRID -> tr(isEs, "1\" square sight-in graph grid", "Cuadrícula de ajuste de 1\" por cuadro")
    TargetGeometryType.CONCENTRIC_CIRCLE -> if (preset.isSplatterburst) {
        "Black round target • neon yellow splatter"
    } else {
        "Custom round or ruler-calibrated target"
    }
}

/**
 * Miniature recognizable vector thumbnail for each TargetPreset so users can identify
 * USPSA, IDPA, NRA B-8, 1" Sight-In Grid, and Splatterburst targets at a glance.
 */
@Composable
private fun TargetPresetIcon(
    preset: TargetPreset,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF1A1C20))
    ) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val tan = Color(0xFFCBA678)
        val tanDark = Color(0xFF6B5335)
        val cream = Color(0xFFF0ECE1)
        val charcoal = Color(0xFF141518)
        val neonYellow = Color(0xFFD9EE3A)

        when (preset.geometry) {
            TargetGeometryType.USPSA_METRIC,
            TargetGeometryType.IDPA_SILHOUETTE -> {
                // Classic octagonal cardboard torso + square head silhouette
                val silhouette = Path().apply {
                    moveTo(w * 0.36f, h * 0.08f)
                    lineTo(w * 0.64f, h * 0.08f)
                    lineTo(w * 0.64f, h * 0.28f)
                    lineTo(w * 0.78f, h * 0.28f)
                    lineTo(w * 0.88f, h * 0.40f)
                    lineTo(w * 0.88f, h * 0.80f)
                    lineTo(w * 0.76f, h * 0.93f)
                    lineTo(w * 0.24f, h * 0.93f)
                    lineTo(w * 0.12f, h * 0.80f)
                    lineTo(w * 0.12f, h * 0.40f)
                    lineTo(w * 0.22f, h * 0.28f)
                    lineTo(w * 0.36f, h * 0.28f)
                    close()
                }
                drawPath(silhouette, color = tan)
                drawPath(silhouette, color = tanDark, style = Stroke(width = 1.2f))

                if (preset.geometry == TargetGeometryType.USPSA_METRIC) {
                    // Rectangular torso A-box + small head A-box
                    drawRect(
                        color = tanDark,
                        topLeft = Offset(w * 0.36f, h * 0.38f),
                        size = Size(w * 0.28f, h * 0.34f),
                        style = Stroke(width = 1.4f)
                    )
                    drawRect(
                        color = tanDark,
                        topLeft = Offset(w * 0.40f, h * 0.13f),
                        size = Size(w * 0.20f, h * 0.09f),
                        style = Stroke(width = 1.1f)
                    )
                } else {
                    // Circular 8" chest -0 ring + square head -0 box
                    drawCircle(
                        color = tanDark,
                        radius = w * 0.19f,
                        center = Offset(cx, h * 0.55f),
                        style = Stroke(width = 1.5f)
                    )
                    drawRect(
                        color = tanDark,
                        topLeft = Offset(w * 0.39f, h * 0.11f),
                        size = Size(w * 0.22f, h * 0.14f),
                        style = Stroke(width = 1.1f)
                    )
                }
            }
            TargetGeometryType.NRA_B8 -> {
                // Cream B-8 paper card with outer rings & solid black 5.5" center bullseye
                drawRect(color = cream, topLeft = Offset(w * 0.06f, h * 0.06f), size = Size(w * 0.88f, h * 0.88f))
                drawCircle(color = Color(0xFF8C867B), radius = w * 0.40f, center = Offset(cx, cy), style = Stroke(width = 1f))
                drawCircle(color = charcoal, radius = w * 0.25f, center = Offset(cx, cy))
                drawCircle(color = Color.White.copy(alpha = 0.65f), radius = w * 0.14f, center = Offset(cx, cy), style = Stroke(width = 0.9f))
                drawCircle(color = Color.White.copy(alpha = 0.75f), radius = w * 0.06f, center = Offset(cx, cy), style = Stroke(width = 0.9f))
            }
            TargetGeometryType.SIGHT_IN_GRID -> {
                // White paper with red-orange 1" grid & orange center diamond
                drawRect(color = cream, topLeft = Offset(w * 0.06f, h * 0.06f), size = Size(w * 0.88f, h * 0.88f))
                val gridColor = Color(0xFFD84E2A)
                for (i in 1..4) {
                    val pos = w * (0.06f + i * 0.176f)
                    drawLine(gridColor.copy(alpha = 0.65f), Offset(pos, h * 0.06f), Offset(pos, h * 0.94f), strokeWidth = 1f)
                    drawLine(gridColor.copy(alpha = 0.65f), Offset(w * 0.06f, pos), Offset(w * 0.94f, pos), strokeWidth = 1f)
                }
                val diamond = Path().apply {
                    moveTo(cx, cy - h * 0.15f)
                    lineTo(cx + w * 0.15f, cy)
                    lineTo(cx, cy + h * 0.15f)
                    lineTo(cx - w * 0.15f, cy)
                    close()
                }
                drawPath(diamond, color = Color(0xFFEB5F23))
            }
            TargetGeometryType.CONCENTRIC_CIRCLE -> {
                if (preset.isSplatterburst) {
                    // Subtle relative sizing so 12" vs 6" vs 2" are distinguishable at a glance
                    val relScale = when {
                        preset.defaultDiameterIn >= 10.0 -> 0.43f
                        preset.defaultDiameterIn >= 7.0 -> 0.39f
                        preset.defaultDiameterIn >= 5.0 -> 0.35f
                        preset.defaultDiameterIn >= 3.5 -> 0.31f
                        else -> 0.27f
                    }
                    val r = min(w, h) * relScale
                    drawCircle(color = charcoal, radius = r, center = Offset(cx, cy))
                    drawCircle(color = Color(0xFFEBD93B), radius = r, center = Offset(cx, cy), style = Stroke(width = 1.4f))
                    drawCircle(color = Color(0xFFD93829), radius = r * 0.26f, center = Offset(cx, cy))
                    // Two tiny chartreuse splatter hits
                    drawCircle(color = neonYellow, radius = max(1.6f, r * 0.11f), center = Offset(cx + r * 0.38f, cy - r * 0.25f))
                    drawCircle(color = neonYellow, radius = max(1.6f, r * 0.10f), center = Offset(cx - r * 0.30f, cy + r * 0.32f))
                } else {
                    // Custom target reticle
                    val r = min(w, h) * 0.36f
                    drawCircle(color = RangeColors.SkyInfo, radius = r, center = Offset(cx, cy), style = Stroke(width = 1.6f))
                    drawLine(RangeColors.SkyInfo, Offset(cx - r * 1.2f, cy), Offset(cx + r * 1.2f, cy), strokeWidth = 1.2f)
                    drawLine(RangeColors.SkyInfo, Offset(cx, cy - r * 1.2f), Offset(cx, cy + r * 1.2f), strokeWidth = 1.2f)
                }
            }
        }
    }
}

@Composable
private fun DetectorControlsSection(
    preset: TargetPreset,
    detectorMode: TargetDetectorMode,
    sensitivity: Float,
    onModeChanged: (TargetDetectorMode) -> Unit,
    onSensitivityChanged: (Float) -> Unit,
    onRedetect: () -> Unit,
    onHide: (() -> Unit)?
) {
    val resolved = detectorMode.resolveForPreset(preset)
    val isEs = LocalIsSpanish.current
    val resolvedName = if (resolved == TargetDetectorMode.SPLATTERBURST) "Splatterburst" else tr("Paper/Cardboard", "Papel/Cartón")

    Column(
        modifier = Modifier.fillMaxWidth().padding(if (onHide != null) 12.dp else 0.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tr("Auto-Detect ($resolvedName) • ${(sensitivity * 100).roundToInt()}%", "Auto-detección ($resolvedName) • ${(sensitivity * 100).roundToInt()}%"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onHide != null) {
                    TextButton(onClick = onHide) {
                        Text(tr("Hide", "Ocultar"), maxLines = 1)
                    }
                }
                Button(
                    onClick = onRedetect,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(tr("Re-Detect", "Re-detectar"), fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TargetDetectorMode.entries.forEach { mode ->
                val modeLabel = when (mode) {
                    TargetDetectorMode.AUTO -> tr(isEs, "Auto", "Auto")
                    TargetDetectorMode.SPLATTERBURST -> "Splatterburst"
                    TargetDetectorMode.PAPER_DARK_HOLES -> tr(isEs, "Paper / Cardboard", "Papel / Cartón")
                }
                FilterChip(
                    selected = detectorMode == mode,
                    onClick = { onModeChanged(mode) },
                    label = { Text(modeLabel) }
                )
            }
        }
        Slider(
            value = sensitivity,
            onValueChange = onSensitivityChanged,
            valueRange = 0f..1f
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MetricsSummaryPanel(
    analysis: TargetAnalysis,
    handedness: ShooterHandedness = ShooterHandedness.RIGHT,
    onSelectHandedness: ((ShooterHandedness) -> Unit)? = null
) {
    val isEs = LocalIsSpanish.current
    val m = analysis.metrics
    val calSpec = CaliberSpec.nearestToDiameter(analysis.caliberDiameterIn)
    val edgeToEdge = if (m.edgeToEdgeSpreadIn > 0.0) m.edgeToEdgeSpreadIn else (m.extremeSpreadIn + analysis.caliberDiameterIn)
    val coaching = remember(m, handedness, isEs) {
        TargetAnalyzer.diagnosePoiCoaching(m, handedness, isEs)
    }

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
                Text(tr("Accuracy Metrics", "Métricas de precisión"), style = MaterialTheme.typography.titleSmall)
                Text(
                    text = tr(
                        "${calSpec.shortLabel} • ${analysis.distanceYds} yds • ${m.shotCount} shots",
                        "${calSpec.shortLabel} • ${analysis.distanceYds} yds • ${m.shotCount} tiros"
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (m.shotCount == 0) {
                Text(
                    text = tr(
                        "Tap bullet impacts on the target to compute group size, MOA, zone score, and POI offset.",
                        "Toca los impactos en el blanco para calcular agrupación, MOA, puntaje y desviación del POI."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatTile(
                        label = tr("Mean Radius", "Radio medio"),
                        primary = "${TargetAnalyzer.formatDecimal(m.meanRadiusMoa)} MOA",
                        secondary = "${TargetAnalyzer.formatDecimal(m.meanRadiusIn)}\"",
                        accent = RangeColors.TacticalOrange
                    )
                    StatTile(
                        label = tr("Extreme Spread", "Dispersión máx."),
                        primary = "${TargetAnalyzer.formatDecimal(m.extremeSpreadMoa)} MOA",
                        secondary = "${TargetAnalyzer.formatDecimal(m.extremeSpreadIn)}\" C-C • ${TargetAnalyzer.formatDecimal(edgeToEdge)}\" E-E",
                        accent = RangeColors.SkyInfo
                    )
                    when (analysis.preset.geometry) {
                        TargetGeometryType.NRA_B8 -> {
                            StatTile(
                                label = tr("NRA B-8 Score", "Puntaje NRA B-8"),
                                primary = "${m.ringScoreTotal}-${m.xCount}X / ${m.ringScoreMax}",
                                secondary = "${TargetAnalyzer.formatDecimal(m.ringScorePercent, 1)}%",
                                accent = RangeColors.SyncEmerald
                            )
                        }
                        TargetGeometryType.USPSA_METRIC -> {
                            StatTile(
                                label = tr("USPSA Score", "Puntaje USPSA"),
                                primary = m.scoreSummaryLabel ?: "${m.ringScoreTotal} / ${m.ringScoreMax}",
                                secondary = "${TargetAnalyzer.formatDecimal(m.ringScorePercent, 1)}%",
                                accent = RangeColors.SyncEmerald
                            )
                        }
                        TargetGeometryType.IDPA_SILHOUETTE -> {
                            StatTile(
                                label = tr("IDPA Score", "Puntaje IDPA"),
                                primary = m.scoreSummaryLabel ?: "${m.ringScoreTotal} / ${m.ringScoreMax}",
                                secondary = "${TargetAnalyzer.formatDecimal(m.ringScorePercent, 1)}%",
                                accent = RangeColors.SyncEmerald
                            )
                        }
                        TargetGeometryType.SIGHT_IN_GRID -> {
                            StatTile(
                                label = tr("POI Shift (MOA)", "Desvío POI (MOA)"),
                                primary = "${TargetAnalyzer.formatDecimal(abs(m.poiOffsetYMoa), 1)}V / ${TargetAnalyzer.formatDecimal(abs(m.poiOffsetXMoa), 1)}H",
                                secondary = tr("Sight-In Grid", "Cuadrícula 1\""),
                                accent = RangeColors.SyncEmerald
                            )
                        }
                        TargetGeometryType.CONCENTRIC_CIRCLE -> {
                            StatTile(
                                label = tr("Ring Score (Gauge)", "Puntaje de anillos"),
                                primary = "${TargetAnalyzer.formatDecimal(m.ringScorePercent, 1)}%",
                                secondary = "${m.ringScoreTotal} / ${m.ringScoreMax} pts",
                                accent = RangeColors.SyncEmerald
                            )
                        }
                    }
                    StatTile(
                        label = tr("H × V Spread", "Dispersión H × V"),
                        primary = "${TargetAnalyzer.formatDecimal(m.horizontalSpreadIn)}\" × ${TargetAnalyzer.formatDecimal(m.verticalSpreadIn)}\"",
                        secondary = tr("center-to-center", "centro a centro"),
                        accent = RangeColors.TacticalAmber
                    )
                }

                HorizontalDivider()

                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr("Point of Impact (POI)", "Punto de impacto (POI)"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = TargetAnalyzer.formatPoiSummary(m, isEs),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (onSelectHandedness != null) {
                            HandednessSelectorRow(
                                selected = handedness,
                                onSelect = onSelectHandedness,
                                compact = true
                            )
                        }
                    }

                    val coachColor = if (coaching.isOnCenter) RangeColors.SyncEmerald else RangeColors.TacticalAmber
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = coachColor.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, coachColor.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = coaching.title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = coachColor
                            )
                            Text(
                                text = coaching.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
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
    selectedShotIndex: Int? = null,
    readOnly: Boolean = false,
    zoom: Float = 1f,
    panNormX: Float = 0f,
    panNormY: Float = 0f,
    onAddShot: (Double, Double) -> Unit = { _, _ -> },
    onSelectShot: (Int?) -> Unit = {},
    onMoveShot: (Int, Double, Double) -> Unit = { _, _, _ -> },
    onAlignRingCenter: (Double, Double) -> Unit = { _, _ -> },
    onAlignRingRadiusScale: (Double) -> Unit = {},
    onRulerPointAMoved: (Double, Double) -> Unit = { _, _ -> },
    onRulerPointBMoved: (Double, Double) -> Unit = { _, _ -> },
    onZoomPanChanged: (Float, Float, Float) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    var activeScope by remember { mutableStateOf<CornerScopeState?>(null) }

    val density = LocalDensity.current
    val minGrabPx = with(density) { 26.dp.toPx() }
    val rulerGrabPx = with(density) { 30.dp.toPx() }
    val grabPaddingPx = with(density) { 10.dp.toPx() }

    val latestAnalysis by rememberUpdatedState(analysis)
    val latestZoom by rememberUpdatedState(zoom)
    val latestPanX by rememberUpdatedState(panNormX)
    val latestPanY by rememberUpdatedState(panNormY)
    val latestAddShot by rememberUpdatedState(onAddShot)
    val latestSelectShot by rememberUpdatedState(onSelectShot)
    val latestMoveShot by rememberUpdatedState(onMoveShot)
    val latestAlignCenter by rememberUpdatedState(onAlignRingCenter)
    val latestAlignRadiusScale by rememberUpdatedState(onAlignRingRadiusScale)
    val latestRulerA by rememberUpdatedState(onRulerPointAMoved)
    val latestRulerB by rememberUpdatedState(onRulerPointBMoved)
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

    fun normToView(nx: Double, ny: Double, w: Float, h: Float, z: Float = zoom, px: Float = panNormX, py: Float = panNormY): Offset {
        val vx = ((nx.toFloat() - 0.5f - px) * z + 0.5f) * w
        val vy = ((ny.toFloat() - 0.5f - py) * z + 0.5f) * h
        return Offset(vx, vy)
    }

    fun findHitShotIndexByPx(touchPx: Offset): Int {
        val w = canvasSize.width.coerceAtLeast(1).toFloat()
        val h = canvasSize.height.coerceAtLeast(1).toFloat()
        val a = latestAnalysis
        val unitsPerInX = TargetAnalyzer.normUnitsPerInchX(a.calibration, a.targetDiameterIn)
        val bulletR = (unitsPerInX * (a.caliberDiameterIn.coerceIn(0.17, 0.75) / 2.0) * w * latestZoom).toFloat()
        val grabR = max(minGrabPx, bulletR + grabPaddingPx)

        var bestIdx = -1
        var bestDist = grabR
        a.shots.forEachIndexed { idx, s ->
            val p = normToView(s.x, s.y, w, h, latestZoom, latestPanX, latestPanY)
            val d = hypot(p.x - touchPx.x, p.y - touchPx.y)
            if (d < bestDist) {
                bestDist = d
                bestIdx = idx
            }
        }
        return bestIdx
    }

    fun findRulerDragTarget(touchPx: Offset): Pair<RulerDragTarget, Offset> {
        val w = canvasSize.width.coerceAtLeast(1).toFloat()
        val h = canvasSize.height.coerceAtLeast(1).toFloat()
        val cal = latestAnalysis.calibration
        val pA = if (cal.rulerX1 != null && cal.rulerY1 != null) {
            normToView(cal.rulerX1, cal.rulerY1, w, h, latestZoom, latestPanX, latestPanY)
        } else null
        val pB = if (cal.rulerX2 != null && cal.rulerY2 != null) {
            normToView(cal.rulerX2, cal.rulerY2, w, h, latestZoom, latestPanX, latestPanY)
        } else null
        val pCenter = normToView(cal.centerX, cal.centerY, w, h, latestZoom, latestPanX, latestPanY)

        val dA = pA?.let { hypot(it.x - touchPx.x, it.y - touchPx.y) } ?: Float.MAX_VALUE
        val dB = pB?.let { hypot(it.x - touchPx.x, it.y - touchPx.y) } ?: Float.MAX_VALUE
        val dC = hypot(pCenter.x - touchPx.x, pCenter.y - touchPx.y)

        return when {
            dA <= rulerGrabPx && dA <= dB && dA <= dC -> RulerDragTarget.POINT_A to (pA!! - touchPx)
            dB <= rulerGrabPx && dB <= dC -> RulerDragTarget.POINT_B to (pB!! - touchPx)
            dC <= rulerGrabPx -> RulerDragTarget.POA_CENTER to (pCenter - touchPx)
            else -> RulerDragTarget.NONE to Offset.Zero
        }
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
                    val hitIdx = if (toolMode == AnalyzerToolMode.MARK_SHOTS) findHitShotIndexByPx(downPos) else -1
                    val grabOffsetPx = if (hitIdx >= 0) {
                        val s = latestAnalysis.shots[hitIdx]
                        val sp = normToView(
                            s.x, s.y,
                            canvasSize.width.coerceAtLeast(1).toFloat(),
                            canvasSize.height.coerceAtLeast(1).toFloat(),
                            latestZoom, latestPanX, latestPanY
                        )
                        sp - downPos
                    } else {
                        Offset.Zero
                    }
                    val (rulerTarget, rulerOffsetPx) = if (toolMode == AnalyzerToolMode.RULER_CALIBRATE) {
                        findRulerDragTarget(downPos)
                    } else {
                        RulerDragTarget.NONE to Offset.Zero
                    }

                    var multiTouch = false
                    var movedBeyondSlop = false
                    var lastPos = downPos
                    var lastPinchDist = 0f
                    var lastCentroid = downPos

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }

                        if (pressed.isEmpty()) {
                            if (!multiTouch && !movedBeyondSlop) {
                                val inBounds = downPos.x in 0f..canvasSize.width.toFloat() &&
                                    downPos.y in 0f..canvasSize.height.toFloat()
                                if (inBounds) {
                                    val (downNx, downNy) = viewToNorm(downPos)
                                    when (toolMode) {
                                        AnalyzerToolMode.MARK_SHOTS -> {
                                            if (hitIdx >= 0) {
                                                latestSelectShot(hitIdx)
                                            } else {
                                                latestAddShot(downNx, downNy)
                                            }
                                        }
                                        AnalyzerToolMode.ALIGN_RING -> {
                                            latestAlignCenter(downNx, downNy)
                                        }
                                        AnalyzerToolMode.RULER_CALIBRATE -> {
                                            if (rulerTarget == RulerDragTarget.NONE) {
                                                latestAlignCenter(downNx, downNy)
                                            }
                                        }
                                    }
                                }
                            }
                            activeScope = null
                            break
                        }

                        if (pressed.size >= 2) {
                            val dist = (pressed[0].position - pressed[1].position).getDistance()
                            val centroid = (pressed[0].position + pressed[1].position) / 2f
                            if (!multiTouch) {
                                multiTouch = true
                                activeScope = null
                                lastPinchDist = dist
                                lastCentroid = centroid
                            } else {
                                val scaleFactor = if (lastPinchDist > 12f) dist / lastPinchDist else 1f
                                val delta = centroid - lastCentroid
                                if (toolMode == AnalyzerToolMode.ALIGN_RING) {
                                    if (scaleFactor in 0.7f..1.4f && abs(scaleFactor - 1f) > 0.002f) {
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

                        if (!movedBeyondSlop) continue

                        when (toolMode) {
                            AnalyzerToolMode.MARK_SHOTS -> {
                                if (hitIdx >= 0) {
                                    p.consume()
                                    val targetPos = lastPos + grabOffsetPx
                                    val (nx, ny) = viewToNorm(targetPos)
                                    val clampedX = nx.coerceIn(0.0, 1.0)
                                    val clampedY = ny.coerceIn(0.0, 1.0)
                                    latestMoveShot(hitIdx, clampedX, clampedY)
                                    activeScope = CornerScopeState(
                                        normX = clampedX,
                                        normY = clampedY,
                                        fingerPx = lastPos,
                                        draggingShotIndex = hitIdx,
                                        accentColor = RangeColors.SkyInfo,
                                        showBulletRing = true
                                    )
                                } else if (latestZoom > 1.01f) {
                                    p.consume()
                                    applyPinchAndPan(1f, deltaPx.x, deltaPx.y)
                                }
                            }
                            AnalyzerToolMode.ALIGN_RING -> {
                                p.consume()
                                val w = canvasSize.width.coerceAtLeast(1).toDouble()
                                val h = canvasSize.height.coerceAtLeast(1).toDouble()
                                val cal = latestAnalysis.calibration
                                val nextX = (cal.centerX + deltaPx.x / (w * latestZoom)).coerceIn(0.03, 0.97)
                                val nextY = (cal.centerY + deltaPx.y / (h * latestZoom)).coerceIn(0.03, 0.97)
                                latestAlignCenter(nextX, nextY)
                                activeScope = CornerScopeState(
                                    normX = nextX,
                                    normY = nextY,
                                    fingerPx = lastPos,
                                    draggingShotIndex = null,
                                    accentColor = Color(0xFFFF5252),
                                    showBulletRing = false
                                )
                            }
                            AnalyzerToolMode.RULER_CALIBRATE -> {
                                when (rulerTarget) {
                                    RulerDragTarget.POINT_A -> {
                                        p.consume()
                                        val (nx, ny) = viewToNorm(lastPos + rulerOffsetPx)
                                        val cx = nx.coerceIn(0.02, 0.98)
                                        val cy = ny.coerceIn(0.02, 0.98)
                                        latestRulerA(cx, cy)
                                        activeScope = CornerScopeState(cx, cy, lastPos, null, RangeColors.SkyInfo, false)
                                    }
                                    RulerDragTarget.POINT_B -> {
                                        p.consume()
                                        val (nx, ny) = viewToNorm(lastPos + rulerOffsetPx)
                                        val cx = nx.coerceIn(0.02, 0.98)
                                        val cy = ny.coerceIn(0.02, 0.98)
                                        latestRulerB(cx, cy)
                                        activeScope = CornerScopeState(cx, cy, lastPos, null, RangeColors.TacticalAmber, false)
                                    }
                                    RulerDragTarget.POA_CENTER -> {
                                        p.consume()
                                        val (nx, ny) = viewToNorm(lastPos + rulerOffsetPx)
                                        val cx = nx.coerceIn(0.03, 0.97)
                                        val cy = ny.coerceIn(0.03, 0.97)
                                        latestAlignCenter(cx, cy)
                                        activeScope = CornerScopeState(cx, cy, lastPos, null, Color(0xFFFF5252), false)
                                    }
                                    RulerDragTarget.NONE -> {
                                        if (latestZoom > 1.01f) {
                                            p.consume()
                                            applyPinchAndPan(1f, deltaPx.x, deltaPx.y)
                                        }
                                    }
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
            drawVectorSplatterburstBackground(analysis, w, h) { nx, ny, cw, ch -> normToView(nx, ny, cw, ch) }
        }

        // 2. Regulation Target Zone Overlay & Red POA Crosshair
        val cal = analysis.calibration
        val unitsPerInX = TargetAnalyzer.normUnitsPerInchX(cal, analysis.targetDiameterIn)
        val pxPerInch = (unitsPerInX * w * zoom).toFloat()
        val centerPx = normToView(cal.centerX, cal.centerY, w, h)

        drawTargetZoneOverlay(
            analysis = analysis,
            toolMode = toolMode,
            pxPerInch = pxPerInch,
            centerPx = centerPx,
            normToView = { nx, ny -> normToView(nx, ny, w, h) }
        )

        // 2b. 2-Point Reference Ruler Overlay (when in Ruler mode or Ruler calibration is active)
        if (cal.calibrationMode == CalibrationMode.TWO_POINT_RULER &&
            cal.rulerX1 != null && cal.rulerY1 != null &&
            cal.rulerX2 != null && cal.rulerY2 != null
        ) {
            val pA = normToView(cal.rulerX1, cal.rulerY1, w, h)
            val pB = normToView(cal.rulerX2, cal.rulerY2, w, h)
            val isEditingRuler = toolMode == AnalyzerToolMode.RULER_CALIBRATE
            val lineAlpha = if (isEditingRuler) 0.95f else 0.45f

            drawLine(
                color = RangeColors.SkyInfo.copy(alpha = lineAlpha),
                start = pA,
                end = pB,
                strokeWidth = if (isEditingRuler) 3f else 1.8f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))
            )

            val handleR = if (isEditingRuler) 11.dp.toPx() else 5.dp.toPx()
            // Handle A (cyan)
            drawCircle(color = RangeColors.SkyInfo.copy(alpha = if (isEditingRuler) 0.35f else 0.25f), radius = handleR, center = pA)
            drawCircle(color = RangeColors.SkyInfo.copy(alpha = lineAlpha), radius = handleR, center = pA, style = Stroke(width = 2.4f))
            drawCircle(color = Color.White, radius = 2.6f, center = pA)

            // Handle B (amber)
            drawCircle(color = RangeColors.TacticalAmber.copy(alpha = if (isEditingRuler) 0.35f else 0.25f), radius = handleR, center = pB)
            drawCircle(color = RangeColors.TacticalAmber.copy(alpha = lineAlpha), radius = handleR, center = pB, style = Stroke(width = 2.4f))
            drawCircle(color = Color.White, radius = 2.6f, center = pB)
        }

        // 3. MPI Crosshair, Group Circle & POI Offset Vector
        val m = analysis.metrics
        if (m.shotCount > 0) {
            val mpiPx = normToView(m.mpiNormX, m.mpiNormY, w, h)
            val groupCirclePx = (m.groupRadiusIn * pxPerInch).toFloat()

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
        val trueBulletRadiusPx = (bulletRadiusIn * pxPerInch).toFloat()
        val displayBulletR = max(6.5f, trueBulletRadiusPx)

        analysis.shots.forEachIndexed { idx, shot ->
            val p = normToView(shot.x, shot.y, w, h)
            val isSelected = idx == selectedShotIndex
            val fillColor = if (isSelected) RangeColors.SkyInfo.copy(alpha = 0.35f) else RangeColors.TacticalOrange.copy(alpha = 0.38f)
            val rimColor = if (isSelected) RangeColors.SkyInfo else Color.White
            val dotColor = if (isSelected) Color.White else RangeColors.TacticalOrange
            drawCircle(color = fillColor, radius = displayBulletR, center = p)
            drawCircle(color = rimColor, radius = displayBulletR, center = p, style = Stroke(width = if (isSelected) 3f else 2f))
            drawCircle(color = dotColor, radius = 2.5f, center = p)
        }

        // 5. Docked Pixel-Exact Corner Scope Zoom PiP while dragging a shot, ruler handle, or POA center
        val scope = activeScope
        if (scope != null && bitmap != null && bitmap.width > 0 && bitmap.height > 0) {
            drawCornerScopePip(
                bitmap = bitmap,
                analysis = analysis,
                scope = scope,
                canvasW = w,
                canvasH = h,
                viewZoom = zoom
            )
        }
    }
}

private fun DrawScope.drawTargetZoneOverlay(
    analysis: TargetAnalysis,
    toolMode: AnalyzerToolMode,
    pxPerInch: Float,
    centerPx: Offset,
    normToView: (Double, Double) -> Offset
) {
    val cal = analysis.calibration
    val diam = analysis.targetDiameterIn.coerceAtLeast(0.5)
    val preset = analysis.preset
    val isAlign = toolMode == AnalyzerToolMode.ALIGN_RING || toolMode == AnalyzerToolMode.RULER_CALIBRATE
    val primaryColor = if (isAlign) Color(0xFFFFEB3B) else Color(0xAAFFEB3B)
    val secondaryColor = Color(0x66FFEB3B)
    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))

    fun drawInchRect(cxIn: Double, cyIn: Double, widthIn: Double, heightIn: Double, color: Color, strokeWidth: Float, dashed: Boolean) {
        val (leftNorm, topNorm) = TargetAnalyzer.toNormalized(cxIn - widthIn / 2.0, cyIn + heightIn / 2.0, cal, diam)
        val (rightNorm, bottomNorm) = TargetAnalyzer.toNormalized(cxIn + widthIn / 2.0, cyIn - heightIn / 2.0, cal, diam)
        val tl = normToView(leftNorm, topNorm)
        val br = normToView(rightNorm, bottomNorm)
        drawRect(
            color = color,
            topLeft = tl,
            size = Size((br.x - tl.x).coerceAtLeast(1f), (br.y - tl.y).coerceAtLeast(1f)),
            style = Stroke(width = strokeWidth, pathEffect = if (dashed) dash else null)
        )
    }

    when (preset.geometry) {
        TargetGeometryType.NRA_B8 -> {
            // 9-ring (5.54" black edge) solid bold; X, 10, 8, 7 dashed
            drawCircle(primaryColor, radius = 2.77f * pxPerInch, center = centerPx, style = Stroke(width = if (isAlign) 3f else 2f))
            listOf(0.8475f, 1.68f, 4.00f, 5.50f).forEach { rIn ->
                drawCircle(secondaryColor, radius = rIn * pxPerInch, center = centerPx, style = Stroke(width = 1.5f, pathEffect = dash))
            }
        }
        TargetGeometryType.USPSA_METRIC -> {
            // D-zone (18"x23" top at +7.5" shoulder), C-zone (12"x17" + head 6"x6"), A-zone (6"x11" + head 4"x2")
            drawInchRect(0.0, -4.0, 18.0, 23.0, secondaryColor, 1.4f, dashed = true)
            drawInchRect(0.0, -1.0, 12.0, 17.0, secondaryColor, 1.6f, dashed = true)
            drawInchRect(0.0, 10.5, 6.0, 6.0, secondaryColor, 1.5f, dashed = true)
            drawInchRect(0.0, 0.0, 6.0, 11.0, primaryColor, if (isAlign) 3f else 2.2f, dashed = false)
            drawInchRect(0.0, 10.5, 4.0, 2.0, primaryColor, 2f, dashed = false)
        }
        TargetGeometryType.IDPA_SILHOUETTE -> {
            // Outer -3 (18"x23" top at +7.5" shoulder), Body -1 (12"x17"), Chest -0 (8" circle), Head -0 (6"x6")
            drawInchRect(0.0, -4.0, 18.0, 23.0, secondaryColor, 1.4f, dashed = true)
            drawInchRect(0.0, -1.0, 12.0, 17.0, secondaryColor, 1.6f, dashed = true)
            drawInchRect(0.0, 10.5, 6.0, 6.0, primaryColor, 2f, dashed = false)
            drawCircle(primaryColor, radius = 4.0f * pxPerInch, center = centerPx, style = Stroke(width = if (isAlign) 3f else 2.2f))
        }
        TargetGeometryType.SIGHT_IN_GRID -> {
            val gridSpan = 6
            for (i in -gridSpan..gridSpan) {
                val color = if (i == 0) primaryColor else Color(0x55FFEB3B)
                val sw = if (i == 0) 1.8f else 1.1f
                // Vertical line at x = i"
                val (vx1, vy1) = TargetAnalyzer.toNormalized(i.toDouble(), gridSpan.toDouble(), cal, diam)
                val (vx2, vy2) = TargetAnalyzer.toNormalized(i.toDouble(), -gridSpan.toDouble(), cal, diam)
                drawLine(color, normToView(vx1, vy1), normToView(vx2, vy2), strokeWidth = sw)
                // Horizontal line at y = i"
                val (hx1, hy1) = TargetAnalyzer.toNormalized(-gridSpan.toDouble(), i.toDouble(), cal, diam)
                val (hx2, hy2) = TargetAnalyzer.toNormalized(gridSpan.toDouble(), i.toDouble(), cal, diam)
                drawLine(color, normToView(hx1, hy1), normToView(hx2, hy2), strokeWidth = sw)
            }
        }
        TargetGeometryType.CONCENTRIC_CIRCLE -> {
            val halfDiam = diam / 2.0
            val outerRadiusPx = (halfDiam * pxPerInch).toFloat()
            val scaleRatio = if (preset.defaultDiameterIn > 0.0) diam / preset.defaultDiameterIn else 1.0
            drawCircle(
                color = primaryColor,
                radius = outerRadiusPx,
                center = centerPx,
                style = Stroke(width = if (isAlign) 3.5f else 2f)
            )
            listOf(preset.ring8RadiusIn, preset.ring9RadiusIn, preset.bullseyeRadiusIn).forEach { rIn ->
                val frac = ((rIn * scaleRatio) / halfDiam).toFloat().coerceIn(0.02f, 0.99f)
                drawCircle(
                    color = secondaryColor,
                    radius = outerRadiusPx * frac,
                    center = centerPx,
                    style = Stroke(width = 1.4f, pathEffect = dash)
                )
            }
        }
    }

    // Center POA red crosshair (always visible; slightly larger in Ruler/Align mode so it's easy to grab)
    val crossArm = if (isAlign) 18f else 14f
    val crossStroke = if (isAlign) 2.8f else 2f
    drawLine(Color(0xDDFF5252), Offset(centerPx.x - crossArm, centerPx.y), Offset(centerPx.x + crossArm, centerPx.y), strokeWidth = crossStroke)
    drawLine(Color(0xDDFF5252), Offset(centerPx.x, centerPx.y - crossArm), Offset(centerPx.x, centerPx.y + crossArm), strokeWidth = crossStroke)
    if (toolMode == AnalyzerToolMode.RULER_CALIBRATE) {
        drawCircle(Color(0x88FF5252), radius = 10f, center = centerPx, style = Stroke(width = 1.8f))
    }
}

private fun DrawScope.drawCornerScopePip(
    bitmap: ImageBitmap,
    analysis: TargetAnalysis,
    scope: CornerScopeState,
    canvasW: Float,
    canvasH: Float,
    viewZoom: Float
) {
    val boxSize = 114.dp.toPx().coerceAtMost(min(canvasW, canvasH) * 0.42f)
    val margin = 10.dp.toPx()
    val cornerRadius = 12.dp.toPx()

    val fingerInTopLeft = scope.fingerPx.x < (boxSize + margin * 2.5f) && scope.fingerPx.y < (boxSize + margin * 2.5f)
    val boxLeft = if (fingerInTopLeft) (canvasW - boxSize - margin).coerceAtLeast(margin) else margin
    val boxTop = margin

    val bmpW = bitmap.width
    val bmpH = bitmap.height
    val imgCx = (scope.normX * bmpW).toFloat()
    val imgCy = (scope.normY * bmpH).toFloat()

    val screenPxPerBmpPx = (canvasW * viewZoom) / bmpW.toFloat()
    val bmpPxAcrossBoxAt1x = boxSize / screenPxPerBmpPx.coerceAtLeast(0.01f)
    val minCrop = min(48, min(bmpW, bmpH)).coerceAtLeast(8)
    val maxCrop = min(bmpW, bmpH)
    val srcSide = (bmpPxAcrossBoxAt1x / 2.5f).roundToInt().coerceIn(minCrop, maxCrop)

    val srcLeft = (imgCx - srcSide / 2f).roundToInt().coerceIn(0, (bmpW - srcSide).coerceAtLeast(0))
    val srcTop = (imgCy - srcSide / 2f).roundToInt().coerceIn(0, (bmpH - srcSide).coerceAtLeast(0))

    fun bmpToPip(bx: Float, by: Float): Offset {
        val rx = (bx - srcLeft) / srcSide.toFloat()
        val ry = (by - srcTop) / srcSide.toFloat()
        return Offset(boxLeft + rx * boxSize, boxTop + ry * boxSize)
    }

    val boxRect = Rect(boxLeft, boxTop, boxLeft + boxSize, boxTop + boxSize)
    val clipRoundRect = Path().apply {
        addRoundRect(RoundRect(boxRect, CornerRadius(cornerRadius, cornerRadius)))
    }

    val unitsPerInX = TargetAnalyzer.normUnitsPerInchX(analysis.calibration, analysis.targetDiameterIn)
    val bulletRadiusIn = analysis.caliberDiameterIn.coerceIn(0.17, 0.75) / 2.0
    val bulletRadiusBmpPx = (unitsPerInX * bulletRadiusIn * bmpW).toFloat()
    val bulletRadiusPipPx = ((bulletRadiusBmpPx / srcSide.toFloat()) * boxSize).coerceIn(5f, boxSize * 0.42f)

    clipPath(clipRoundRect) {
        drawRect(color = Color(0xFF101214), topLeft = Offset(boxLeft, boxTop), size = Size(boxSize, boxSize))
        drawImage(
            image = bitmap,
            srcOffset = IntOffset(srcLeft, srcTop),
            srcSize = IntSize(srcSide, srcSide),
            dstOffset = IntOffset(boxLeft.roundToInt(), boxTop.roundToInt()),
            dstSize = IntSize(boxSize.roundToInt(), boxSize.roundToInt())
        )

        if (scope.showBulletRing) {
            analysis.shots.forEachIndexed { idx, s ->
                if (idx == scope.draggingShotIndex) return@forEachIndexed
                val p = bmpToPip((s.x * bmpW).toFloat(), (s.y * bmpH).toFloat())
                if (p.x in (boxLeft - bulletRadiusPipPx)..(boxLeft + boxSize + bulletRadiusPipPx) &&
                    p.y in (boxTop - bulletRadiusPipPx)..(boxTop + boxSize + bulletRadiusPipPx)
                ) {
                    drawCircle(color = RangeColors.TacticalOrange.copy(alpha = 0.25f), radius = bulletRadiusPipPx, center = p)
                    drawCircle(color = Color.White.copy(alpha = 0.85f), radius = bulletRadiusPipPx, center = p, style = Stroke(width = 1.5f))
                    drawCircle(color = RangeColors.TacticalOrange, radius = 2f, center = p)
                }
            }
        }

        val aimPx = bmpToPip(imgCx, imgCy)
        val gap = if (scope.showBulletRing) (bulletRadiusPipPx + 3f) else 6f
        drawLine(Color.White.copy(alpha = 0.65f), Offset(boxLeft, aimPx.y), Offset((aimPx.x - gap).coerceAtLeast(boxLeft), aimPx.y), strokeWidth = 1.1f)
        drawLine(Color.White.copy(alpha = 0.65f), Offset((aimPx.x + gap).coerceAtMost(boxLeft + boxSize), aimPx.y), Offset(boxLeft + boxSize, aimPx.y), strokeWidth = 1.1f)
        drawLine(Color.White.copy(alpha = 0.65f), Offset(aimPx.x, boxTop), Offset(aimPx.x, (aimPx.y - gap).coerceAtLeast(boxTop)), strokeWidth = 1.1f)
        drawLine(Color.White.copy(alpha = 0.65f), Offset(aimPx.x, (aimPx.y + gap).coerceAtMost(boxTop + boxSize)), Offset(aimPx.x, boxTop + boxSize), strokeWidth = 1.1f)

        if (scope.showBulletRing) {
            drawCircle(color = scope.accentColor.copy(alpha = 0.18f), radius = bulletRadiusPipPx, center = aimPx)
            drawCircle(color = scope.accentColor, radius = bulletRadiusPipPx, center = aimPx, style = Stroke(width = 2.2f))
        }
        drawCircle(color = scope.accentColor, radius = 2.6f, center = aimPx)
    }

    drawRoundRect(
        color = Color.Black.copy(alpha = 0.75f),
        topLeft = Offset(boxLeft - 2f, boxTop - 2f),
        size = Size(boxSize + 4f, boxSize + 4f),
        cornerRadius = CornerRadius(cornerRadius + 2f, cornerRadius + 2f),
        style = Stroke(width = 4f)
    )
    drawRoundRect(
        color = scope.accentColor,
        topLeft = Offset(boxLeft, boxTop),
        size = Size(boxSize, boxSize),
        cornerRadius = CornerRadius(cornerRadius, cornerRadius),
        style = Stroke(width = 2.2f)
    )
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
