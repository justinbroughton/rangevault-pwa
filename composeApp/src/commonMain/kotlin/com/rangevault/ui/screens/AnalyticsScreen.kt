package com.rangevault.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.rangevault.domain.AnalyzedTargetPoint
import com.rangevault.domain.TargetAnalyzer
import com.rangevault.model.TargetMetrics
import com.rangevault.platform.PlatformBridge
import com.rangevault.state.RangeVaultUiState
import com.rangevault.ui.components.TargetAnalyzerDialog
import com.rangevault.ui.icons.RangeIcons
import com.rangevault.ui.theme.RangeColors
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

private enum class ChartMetricMode(val label: String) {
    MOA("MOA"),
    INCHES("Inches"),
    SCORE("Ring Score %")
}

private enum class TimeWindow(val label: String, val days: Int?) {
    D30("30D", 30),
    D90("90D", 90),
    YTD("YTD", -1),
    ALL("All", null)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalyticsScreen(
    state: RangeVaultUiState,
    onOpenNewSession: () -> Unit
) {
    val allPoints = remember(state.sessions, state.firearms) {
        TargetAnalyzer.extractAnalyticsPoints(state.sessions, state.firearms)
    }

    var selectedFirearmId by remember { mutableStateOf<String?>(null) }
    var selectedDistanceYds by remember { mutableStateOf<Int?>(null) }
    var metricMode by remember { mutableStateOf(ChartMetricMode.MOA) }
    var timeWindow by remember { mutableStateOf(TimeWindow.ALL) }
    var selectedPointIdx by remember { mutableStateOf<Int?>(null) }
    var inspectingPoint by remember { mutableStateOf<AnalyzedTargetPoint?>(null) }

    val distinctDistances = remember(allPoints) {
        allPoints.map { it.analysis.distanceYds }.distinct().sorted()
    }

    val filteredPoints = remember(allPoints, selectedFirearmId, selectedDistanceYds, timeWindow) {
        val today = runCatching { LocalDate.parse(PlatformBridge.todayIsoDate()) }.getOrNull()
        allPoints.filter { pt ->
            val okGun = selectedFirearmId == null || pt.firearmId == selectedFirearmId
            val okDist = selectedDistanceYds == null || pt.analysis.distanceYds == selectedDistanceYds
            val okDate = if (today == null || timeWindow == TimeWindow.ALL) {
                true
            } else {
                val d = runCatching { LocalDate.parse(pt.sessionDate) }.getOrNull()
                if (d == null) true
                else when (timeWindow) {
                    TimeWindow.D30 -> d >= today.minus(30, DateTimeUnit.DAY)
                    TimeWindow.D90 -> d >= today.minus(90, DateTimeUnit.DAY)
                    TimeWindow.YTD -> d >= LocalDate(today.year, 1, 1)
                    TimeWindow.ALL -> true
                }
            }
            okGun && okDist && okDate
        }
    }

    val summary = remember(filteredPoints) { TargetAnalyzer.summarizePoints(filteredPoints) }
    val selectedFirearmClickMoa = remember(selectedFirearmId, state.firearms) {
        state.firearms.firstOrNull { it.id == selectedFirearmId }?.attachmentsConfig?.opticClickMoa ?: 1.0
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Accuracy & Target Analytics", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "Track MOA, Mean Radius, Extreme Spread, 12\" Splatterburst ring scores, and POI drift over time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Filter Bar
        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Firearm chips
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = selectedFirearmId == null,
                            onClick = { selectedFirearmId = null; selectedPointIdx = null },
                            label = { Text("All Pistols") }
                        )
                        state.firearms.forEach { gun ->
                            FilterChip(
                                selected = selectedFirearmId == gun.id,
                                onClick = {
                                    selectedFirearmId = if (selectedFirearmId == gun.id) null else gun.id
                                    selectedPointIdx = null
                                },
                                label = { Text(gun.name) }
                            )
                        }
                    }

                    // Distance + Time Window + Metric toggles
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = selectedDistanceYds == null,
                            onClick = { selectedDistanceYds = null; selectedPointIdx = null },
                            label = { Text("All Yds") }
                        )
                        distinctDistances.forEach { yds ->
                            FilterChip(
                                selected = selectedDistanceYds == yds,
                                onClick = {
                                    selectedDistanceYds = if (selectedDistanceYds == yds) null else yds
                                    selectedPointIdx = null
                                },
                                label = { Text("${yds}yd") }
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        TimeWindow.entries.forEach { tw ->
                            FilterChip(
                                selected = timeWindow == tw,
                                onClick = { timeWindow = tw; selectedPointIdx = null },
                                label = { Text(tw.label) }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ChartMetricMode.entries.forEach { mode ->
                            FilterChip(
                                selected = metricMode == mode,
                                onClick = { metricMode = mode },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                }
            }
        }

        if (filteredPoints.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = RangeIcons.Target,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp)
                        )
                        Text("No analyzed targets yet for this filter", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Tap + Log Session (or edit any past range visit) and use \"Attach & Analyze Target Photo\" to score a 12\" Splatterburst target and chart your accuracy over time.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = onOpenNewSession, shape = RoundedCornerShape(10.dp)) {
                            Icon(RangeIcons.Camera, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Log Session with Target Photo")
                        }
                    }
                }
            }
        } else {
            // Summary KPI Strip
            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val bestPt = summary.bestGroupPoint
                    KpiCard(
                        title = "Best Group PR",
                        value = bestPt?.let { "${TargetAnalyzer.formatDecimal(it.analysis.metrics.meanRadiusMoa)} MOA" } ?: "—",
                        sub = bestPt?.let { "${TargetAnalyzer.formatDecimal(it.analysis.metrics.extremeSpreadIn)}\" ES @ ${it.analysis.distanceYds}yd" } ?: "",
                        accent = RangeColors.SyncEmerald
                    )
                    KpiCard(
                        title = "Avg Mean Radius",
                        value = "${TargetAnalyzer.formatDecimal(summary.avgMeanRadiusMoa)} MOA",
                        sub = "${TargetAnalyzer.formatDecimal(summary.avgMeanRadiusIn)}\" avg MR",
                        accent = RangeColors.TacticalOrange
                    )
                    KpiCard(
                        title = "Avg Ring Score",
                        value = "${TargetAnalyzer.formatDecimal(summary.avgScorePercent, 1)}%",
                        sub = "${summary.targetCount} targets • ${summary.totalShots} shots",
                        accent = RangeColors.SkyInfo
                    )
                }
            }

            // Chart 1: Accuracy Over Time Line Chart
            item {
                AccuracyTrendChartCard(
                    points = filteredPoints,
                    metricMode = metricMode,
                    selectedIndex = selectedPointIdx,
                    onSelectIndex = { selectedPointIdx = it },
                    onInspectPoint = { inspectingPoint = it }
                )
            }

            // Chart 2: Composite POI Bullseye Scatter Plot
            item {
                CompositePoiBullseyeCard(
                    points = filteredPoints,
                    avgPoiXIn = summary.avgPoiXIn,
                    avgPoiYIn = summary.avgPoiYIn,
                    avgPoiXMoa = summary.avgPoiXMoa,
                    avgPoiYMoa = summary.avgPoiYMoa,
                    opticClickMoa = selectedFirearmClickMoa
                )
            }

            // Chronological Analyzed Targets List
            item {
                Text(
                    text = "Analyzed Targets (${filteredPoints.size})",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            items(filteredPoints.reversed(), key = { "${it.sessionId}-${it.photo.photoId}" }) { pt ->
                val m = pt.analysis.metrics
                Card(
                    modifier = Modifier.fillMaxWidth().clickable { inspectingPoint = pt },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${pt.sessionDate} • ${pt.firearmName} • ${pt.analysis.distanceYds} yds",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = RangeColors.SyncEmerald.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = "${TargetAnalyzer.formatDecimal(m.ringScorePercent, 1)}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = RangeColors.SyncEmerald,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = "Mean Radius: ${TargetAnalyzer.formatDecimal(m.meanRadiusMoa)} MOA (${TargetAnalyzer.formatDecimal(m.meanRadiusIn)}\")  •  Extreme Spread: ${TargetAnalyzer.formatDecimal(m.extremeSpreadMoa)} MOA (${TargetAnalyzer.formatDecimal(m.extremeSpreadIn)}\")  •  ${m.shotCount} shots",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "POI: ${TargetAnalyzer.formatPoiSummary(m)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = TargetAnalyzer.formatOpticClicks(m),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        pt.photo.caption?.let { cap ->
                            Text(cap, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    inspectingPoint?.let { pt ->
        TargetAnalyzerDialog(
            photo = pt.photo,
            firearms = state.firearms,
            readOnly = true,
            onDismiss = { inspectingPoint = null },
            onSave = { inspectingPoint = null }
        )
    }
}

@Composable
private fun KpiCard(title: String, value: String, sub: String, accent: Color) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = accent)
            if (sub.isNotBlank()) {
                Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AccuracyTrendChartCard(
    points: List<AnalyzedTargetPoint>,
    metricMode: ChartMetricMode,
    selectedIndex: Int?,
    onSelectIndex: (Int) -> Unit,
    onInspectPoint: (AnalyzedTargetPoint) -> Unit
) {
    val primaryValues = points.map { pt ->
        when (metricMode) {
            ChartMetricMode.MOA -> pt.analysis.metrics.meanRadiusMoa
            ChartMetricMode.INCHES -> pt.analysis.metrics.meanRadiusIn
            ChartMetricMode.SCORE -> pt.analysis.metrics.ringScorePercent
        }
    }
    val secondaryValues = points.map { pt ->
        when (metricMode) {
            ChartMetricMode.MOA -> pt.analysis.metrics.extremeSpreadMoa
            ChartMetricMode.INCHES -> pt.analysis.metrics.extremeSpreadIn
            ChartMetricMode.SCORE -> null
        }
    }

    val maxVal = if (metricMode == ChartMetricMode.SCORE) {
        100.0
    } else {
        val rawMax = max(
            primaryValues.maxOrNull() ?: 1.0,
            secondaryValues.filterNotNull().maxOrNull() ?: 1.0
        )
        max(1.0, rawMax * 1.15)
    }
    val minVal = if (metricMode == ChartMetricMode.SCORE) {
        (primaryValues.minOrNull() ?: 50.0).coerceAtMost(60.0).coerceAtLeast(0.0)
    } else 0.0

    var chartSize by remember { mutableStateOf(IntSize(1, 1)) }
    val unitSuffix = when (metricMode) {
        ChartMetricMode.MOA -> " MOA"
        ChartMetricMode.INCHES -> "\""
        ChartMetricMode.SCORE -> "%"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Accuracy Over Time (${metricMode.label})", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = if (metricMode == ChartMetricMode.SCORE) "Higher is better" else "Lower is tighter",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Legend
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (metricMode == ChartMetricMode.SCORE) {
                    LegendDot(RangeColors.SyncEmerald, "Ring Score %")
                } else {
                    LegendDot(RangeColors.TacticalOrange, "Mean Radius (solid)")
                    LegendDot(RangeColors.SkyInfo, "Extreme Spread (dashed)")
                }
            }

            // Y-axis top / mid / bottom labels alongside Canvas
            Row(modifier = Modifier.fillMaxWidth().height(210.dp)) {
                Column(
                    modifier = Modifier.width(54.dp).fillMaxSize().padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    val midVal = (maxVal + minVal) / 2.0
                    Text("${TargetAnalyzer.formatDecimal(maxVal, 1)}$unitSuffix", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${TargetAnalyzer.formatDecimal(midVal, 1)}$unitSuffix", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${TargetAnalyzer.formatDecimal(minVal, 1)}$unitSuffix", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Spacer(Modifier.width(8.dp))

                val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .onSizeChanged { chartSize = it }
                        .pointerInput(points) {
                            detectTapGestures { tap ->
                                val padX = 18f
                                val usableW = (chartSize.width - padX * 2).coerceAtLeast(1f)
                                var bestIdx = 0
                                var bestDist = Float.MAX_VALUE
                                points.indices.forEach { i ->
                                    val x = if (points.size == 1) padX + usableW / 2f else padX + usableW * (i.toFloat() / (points.size - 1))
                                    val d = abs(tap.x - x)
                                    if (d < bestDist) { bestDist = d; bestIdx = i }
                                }
                                onSelectIndex(bestIdx)
                            }
                        }
                ) {
                    val padX = 18f
                    val padY = 14f
                    val usableW = (size.width - padX * 2).coerceAtLeast(1f)
                    val usableH = (size.height - padY * 2).coerceAtLeast(1f)
                    val range = (maxVal - minVal).coerceAtLeast(0.01)

                    fun pointOffset(index: Int, value: Double): Offset {
                        val x = if (points.size == 1) padX + usableW / 2f
                        else padX + usableW * (index.toFloat() / (points.size - 1))
                        val normY = ((value - minVal) / range).toFloat().coerceIn(0f, 1f)
                        val y = padY + usableH * (1f - normY)
                        return Offset(x, y)
                    }

                    // Horizontal gridlines
                    listOf(0f, 0.5f, 1f).forEach { frac ->
                        val gy = padY + usableH * frac
                        drawLine(gridColor, Offset(padX, gy), Offset(size.width - padX, gy), strokeWidth = 1.2f)
                    }

                    // Secondary line (Extreme Spread dashed)
                    if (metricMode != ChartMetricMode.SCORE && points.size >= 2) {
                        val esPath = Path()
                        secondaryValues.forEachIndexed { i, v ->
                            val o = pointOffset(i, v ?: 0.0)
                            if (i == 0) esPath.moveTo(o.x, o.y) else esPath.lineTo(o.x, o.y)
                        }
                        drawPath(
                            path = esPath,
                            color = RangeColors.SkyInfo,
                            style = Stroke(
                                width = 2.6f,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f))
                            )
                        )
                    }

                    // Primary line (Mean Radius or Score % solid)
                    val primaryColor = if (metricMode == ChartMetricMode.SCORE) RangeColors.SyncEmerald else RangeColors.TacticalOrange
                    if (points.size >= 2) {
                        val mrPath = Path()
                        primaryValues.forEachIndexed { i, v ->
                            val o = pointOffset(i, v)
                            if (i == 0) mrPath.moveTo(o.x, o.y) else mrPath.lineTo(o.x, o.y)
                        }
                        drawPath(
                            path = mrPath,
                            color = primaryColor,
                            style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }

                    // Data dots
                    points.indices.forEach { i ->
                        val isSel = selectedIndex == i
                        secondaryValues[i]?.let { es ->
                            val o2 = pointOffset(i, es)
                            drawCircle(RangeColors.SkyInfo, radius = if (isSel) 6.5f else 4.5f, center = o2)
                        }
                        val o1 = pointOffset(i, primaryValues[i])
                        drawCircle(primaryColor, radius = if (isSel) 8f else 5.5f, center = o1)
                        if (isSel) {
                            drawCircle(Color.White, radius = 9.5f, center = o1, style = Stroke(width = 2f))
                        }
                    }
                }
            }

            // Date axis endpoints
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 62.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(points.first().sessionDate, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (points.size > 2) {
                    Text(points[points.size / 2].sessionDate, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (points.size > 1) {
                    Text(points.last().sessionDate, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Selected point inspector banner
            val activePt = selectedIndex?.let { points.getOrNull(it) } ?: points.last()
            val am = activePt.analysis.metrics
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "${activePt.sessionDate} • ${activePt.firearmName} @ ${activePt.analysis.distanceYds} yds",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = "MR: ${TargetAnalyzer.formatDecimal(am.meanRadiusMoa)} MOA (${TargetAnalyzer.formatDecimal(am.meanRadiusIn)}\") • ES: ${TargetAnalyzer.formatDecimal(am.extremeSpreadMoa)} MOA (${TargetAnalyzer.formatDecimal(am.extremeSpreadIn)}\") • Score: ${TargetAnalyzer.formatDecimal(am.ringScorePercent, 1)}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { onInspectPoint(activePt) }) {
                        Text("Inspect")
                    }
                }
            }
        }
    }
}

@Composable
private fun CompositePoiBullseyeCard(
    points: List<AnalyzedTargetPoint>,
    avgPoiXIn: Double,
    avgPoiYIn: Double,
    avgPoiXMoa: Double,
    avgPoiYMoa: Double,
    opticClickMoa: Double
) {
    val compositeMetrics = remember(avgPoiXIn, avgPoiYIn, avgPoiXMoa, avgPoiYMoa, opticClickMoa) {
        val safeClick = opticClickMoa.coerceIn(0.05, 4.0)
        TargetMetrics(
            poiOffsetXIn = avgPoiXIn,
            poiOffsetYIn = avgPoiYIn,
            poiOffsetXMoa = avgPoiXMoa,
            poiOffsetYMoa = avgPoiYMoa,
            opticClickMoa = safeClick,
            elevationClicks = (-avgPoiYMoa / safeClick).roundToInt(),
            windageClicks = (-avgPoiXMoa / safeClick).roundToInt()
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Composite POI Diagnostic (12\" Splatterburst Scale)", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Plots each analyzed target's group center (MPI) relative to the red bullseye to spot systematic windage/elevation bias.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Canvas(
                    modifier = Modifier
                        .widthIn(max = 260.dp)
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF101112))
                ) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val outerR = size.minDimension * 0.44f // represents 6.0 inches radius (12" diameter)
                    val pxPerInch = outerR / 6.0f

                    // Black target disc + yellow outer rim
                    drawCircle(Color(0xFF16181A), radius = outerR, center = Offset(cx, cy))
                    drawCircle(Color(0xCCFFEB3B), radius = outerR, center = Offset(cx, cy), style = Stroke(width = 2.5f))
                    // 8-ring (4") and 9-ring (2")
                    drawCircle(Color(0x66FFEB3B), radius = 4f * pxPerInch, center = Offset(cx, cy), style = Stroke(width = 1.4f))
                    drawCircle(Color(0x66FFEB3B), radius = 2f * pxPerInch, center = Offset(cx, cy), style = Stroke(width = 1.4f))
                    // 2" diameter red bullseye (1" radius)
                    drawCircle(Color(0xFFD32F2F), radius = 1f * pxPerInch, center = Offset(cx, cy))
                    // Crosshairs
                    drawLine(Color(0x55FFEB3B), Offset(cx - outerR, cy), Offset(cx + outerR, cy), strokeWidth = 1.2f)
                    drawLine(Color(0x55FFEB3B), Offset(cx, cy - outerR), Offset(cx, cy + outerR), strokeWidth = 1.2f)

                    // Individual target MPI dots (newer = brighter)
                    val total = points.size.coerceAtLeast(1)
                    points.forEachIndexed { idx, pt ->
                        val alpha = 0.35f + 0.65f * ((idx + 1).toFloat() / total)
                        val px = cx + (pt.analysis.metrics.poiOffsetXIn.toFloat() * pxPerInch)
                        val py = cy - (pt.analysis.metrics.poiOffsetYIn.toFloat() * pxPerInch)
                        drawCircle(RangeColors.TacticalOrange.copy(alpha = alpha), radius = 6.5f, center = Offset(px, py))
                        drawCircle(Color.White.copy(alpha = alpha), radius = 6.5f, center = Offset(px, py), style = Stroke(width = 1.5f))
                    }

                    // Average POI crosshair in emerald
                    val avgX = cx + (avgPoiXIn.toFloat() * pxPerInch)
                    val avgY = cy - (avgPoiYIn.toFloat() * pxPerInch)
                    drawLine(RangeColors.SyncEmerald, Offset(cx, cy), Offset(avgX, avgY), strokeWidth = 2.5f)
                    drawLine(RangeColors.SyncEmerald, Offset(avgX - 9f, avgY), Offset(avgX + 9f, avgY), strokeWidth = 3f)
                    drawLine(RangeColors.SyncEmerald, Offset(avgX, avgY - 9f), Offset(avgX, avgY + 9f), strokeWidth = 3f)
                }
            }

            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Average POI Offset", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = TargetAnalyzer.formatPoiSummary(compositeMetrics),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                    Text("Suggested Zero Correction", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = TargetAnalyzer.formatOpticClicks(compositeMetrics),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
