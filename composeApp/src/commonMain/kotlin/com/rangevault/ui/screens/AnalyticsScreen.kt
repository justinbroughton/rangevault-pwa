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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.rangevault.domain.AnalyticsChartBucket
import com.rangevault.domain.AnalyzedTargetPoint
import com.rangevault.domain.DryFireAnalyticsHelper
import com.rangevault.domain.DryFireChartBucket
import com.rangevault.domain.DryFireStringPoint
import com.rangevault.domain.DryFireTimerEngine
import com.rangevault.domain.SessionHistoryHelper
import com.rangevault.domain.ShooterHandedness
import com.rangevault.domain.TargetAnalyzer
import com.rangevault.i18n.HandednessSelectorRow
import com.rangevault.i18n.LocalIsSpanish
import com.rangevault.i18n.localizedLabel
import com.rangevault.i18n.tr
import com.rangevault.model.FirearmType
import com.rangevault.model.TargetMetrics
import com.rangevault.platform.PlatformBridge
import com.rangevault.state.RangeVaultUiState
import com.rangevault.ui.TestTags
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

private enum class AnalyticsSection {
    TARGETS,
    DRY_FIRE
}

private enum class ChartMetricMode {
    MOA,
    INCHES,
    SCORE;

    fun localizedLabel(isEs: Boolean): String = when (this) {
        MOA -> "MOA"
        INCHES -> tr(isEs, "Inches", "Pulgadas")
        SCORE -> tr(isEs, "Ring Score %", "Puntaje %")
    }
}

private enum class TimeWindow(val days: Int?) {
    D30(30),
    D90(90),
    YTD(-1),
    ALL(null);

    fun localizedLabel(isEs: Boolean): String = when (this) {
        D30 -> "30D"
        D90 -> "90D"
        YTD -> tr(isEs, "YTD", "Año")
        ALL -> tr(isEs, "All", "Todo")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalyticsScreen(
    state: RangeVaultUiState,
    onOpenNewSession: () -> Unit,
    onOpenDryFireTimer: () -> Unit = {},
    onSelectHandedness: (ShooterHandedness) -> Unit = {},
    onLoadFullHistory: () -> Unit = {},
    onLoadPhotoBlob: (photoId: String, onLoaded: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
    onRequestUpgrade: () -> Unit = {}
) {
    val isEs = LocalIsSpanish.current
    var activeSection by remember { mutableStateOf(AnalyticsSection.TARGETS) }

    val allPoints = remember(state.sessions, state.firearms) {
        TargetAnalyzer.extractAnalyticsPoints(state.sessions, state.firearms)
    }
    val allDryFirePoints = remember(state.sessions, state.firearms) {
        DryFireAnalyticsHelper.extractDryFirePoints(state.sessions, state.firearms)
    }

    var selectedFirearmType by remember { mutableStateOf<FirearmType?>(null) }
    var selectedFirearmId by remember { mutableStateOf<String?>(null) }
    var selectedDistanceYds by remember { mutableStateOf<Int?>(null) }
    var metricMode by remember { mutableStateOf(ChartMetricMode.MOA) }
    var timeWindow by remember { mutableStateOf(TimeWindow.ALL) }
    var selectedYear by remember { mutableStateOf<Int?>(null) }
    var bucketModeOverride by remember { mutableStateOf<Boolean?>(null) }
    var visibleTargetLimit by remember { mutableStateOf(25) }
    var selectedPointIdx by remember { mutableStateOf<Int?>(null) }
    var inspectingPoint by remember { mutableStateOf<AnalyzedTargetPoint?>(null) }

    // Dry-Fire Analytics filter & chart state (firearm type & firearm stay synced across both tabs)
    var dfSelectedDrill by remember { mutableStateOf<String?>(null) }
    var dfTimeWindow by remember { mutableStateOf(TimeWindow.ALL) }
    var dfSelectedYear by remember { mutableStateOf<Int?>(null) }
    var dfBucketModeOverride by remember { mutableStateOf<Boolean?>(null) }
    var dfVisibleLimit by remember { mutableStateOf(25) }
    var dfSelectedPointIdx by remember { mutableStateOf<Int?>(null) }
    var dfExpandedStringId by remember { mutableStateOf<String?>(null) }

    val distinctFirearmTypes = remember(state.firearms, allPoints, allDryFirePoints) {
        buildSet {
            state.firearms.forEach { add(it.firearmType) }
            allPoints.forEach { add(it.firearmType) }
            allDryFirePoints.forEach { add(it.firearmType) }
        }.sortedBy { it.ordinal }
    }
    val firearmsForType = remember(state.firearms, selectedFirearmType) {
        if (selectedFirearmType == null) state.firearms
        else state.firearms.filter { it.firearmType == selectedFirearmType }
    }
    LaunchedEffect(selectedFirearmType, state.firearms) {
        if (selectedFirearmType != null && selectedFirearmId != null) {
            val match = state.firearms.firstOrNull { it.id == selectedFirearmId }
            if (match == null || match.firearmType != selectedFirearmType) {
                selectedFirearmId = null
            }
        }
    }

    val distinctDistances = remember(allPoints, selectedFirearmType, selectedFirearmId) {
        allPoints
            .filter { pt ->
                (selectedFirearmType == null || pt.firearmType == selectedFirearmType) &&
                    (selectedFirearmId == null || pt.firearmId == selectedFirearmId)
            }
            .map { it.analysis.distanceYds }
            .distinct()
            .sorted()
    }
    LaunchedEffect(distinctDistances) {
        if (selectedDistanceYds != null && selectedDistanceYds !in distinctDistances) {
            selectedDistanceYds = null
        }
    }
    val distinctYears = remember(allPoints) {
        SessionHistoryHelper.extractDistinctAnalyticsYears(allPoints)
    }
    val dfDistinctDrills = remember(allDryFirePoints) {
        DryFireAnalyticsHelper.extractDistinctDrills(allDryFirePoints)
    }
    val dfDistinctYears = remember(allDryFirePoints) {
        DryFireAnalyticsHelper.extractDistinctYears(allDryFirePoints)
    }
    LaunchedEffect(distinctYears) {
        if (selectedYear != null && selectedYear !in distinctYears) {
            selectedYear = null
        }
    }
    LaunchedEffect(dfDistinctYears) {
        if (dfSelectedYear != null && dfSelectedYear !in dfDistinctYears) {
            dfSelectedYear = null
        }
    }
    LaunchedEffect(dfDistinctDrills) {
        if (dfSelectedDrill != null && dfDistinctDrills.none { it.equals(dfSelectedDrill, ignoreCase = true) }) {
            dfSelectedDrill = null
        }
    }
    LaunchedEffect(selectedFirearmType, selectedFirearmId, selectedDistanceYds, timeWindow, selectedYear) {
        visibleTargetLimit = 25
        selectedPointIdx = null
        bucketModeOverride = null
    }
    LaunchedEffect(selectedFirearmType, selectedFirearmId, dfSelectedDrill, dfTimeWindow, dfSelectedYear) {
        dfVisibleLimit = 25
        dfSelectedPointIdx = null
        dfBucketModeOverride = null
    }

    val filteredPointsByGunAndDate = remember(allPoints, selectedFirearmType, selectedFirearmId, timeWindow, selectedYear) {
        val today = runCatching { LocalDate.parse(PlatformBridge.todayIsoDate()) }.getOrNull()
        allPoints.filter { pt ->
            val okType = selectedFirearmType == null || pt.firearmType == selectedFirearmType
            val okGun = selectedFirearmId == null || pt.firearmId == selectedFirearmId
            val okDate = if (selectedYear != null) {
                SessionHistoryHelper.parseYear(pt.sessionDate) == selectedYear
            } else if (today == null || timeWindow == TimeWindow.ALL) {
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
            okType && okGun && okDate
        }
    }
    val filteredPoints = remember(filteredPointsByGunAndDate, selectedDistanceYds) {
        if (selectedDistanceYds == null) filteredPointsByGunAndDate
        else filteredPointsByGunAndDate.filter { it.analysis.distanceYds == selectedDistanceYds }
    }
    val firearmBreakdowns = remember(filteredPoints) {
        TargetAnalyzer.summarizeByFirearm(filteredPoints)
    }

    val filteredDryFirePoints = remember(allDryFirePoints, selectedFirearmType, selectedFirearmId, dfSelectedDrill, dfTimeWindow, dfSelectedYear) {
        DryFireAnalyticsHelper.filterPoints(
            points = allDryFirePoints,
            firearmId = selectedFirearmId,
            firearmType = selectedFirearmType,
            drillName = dfSelectedDrill,
            year = dfSelectedYear,
            daysWindow = dfTimeWindow.days,
            todayIso = PlatformBridge.todayIsoDate()
        )
    }
    val filteredDryFireMinutes = remember(state.sessions, state.firearms, selectedFirearmType, selectedFirearmId, dfTimeWindow, dfSelectedYear) {
        DryFireAnalyticsHelper.computeDryFireMinutes(
            sessions = state.sessions,
            firearmId = selectedFirearmId,
            firearmType = selectedFirearmType,
            firearms = state.firearms,
            year = dfSelectedYear,
            daysWindow = dfTimeWindow.days,
            todayIso = PlatformBridge.todayIsoDate()
        )
    }
    val dryFireSummary = remember(filteredDryFirePoints, filteredDryFireMinutes) {
        DryFireAnalyticsHelper.summarize(filteredDryFirePoints, filteredDryFireMinutes)
    }
    val dfAutoBucketMonthly = filteredDryFirePoints.size > 40
    val dfUseMonthlyBuckets = dfBucketModeOverride ?: dfAutoBucketMonthly
    val dryFireChartBuckets = remember(filteredDryFirePoints, dfUseMonthlyBuckets, isEs) {
        DryFireAnalyticsHelper.buildChartBuckets(
            points = filteredDryFirePoints,
            bucketMonthly = dfUseMonthlyBuckets,
            isEs = isEs
        )
    }
    val pagedDryFireStrings = remember(filteredDryFirePoints, dfVisibleLimit) {
        filteredDryFirePoints.reversed().take(dfVisibleLimit)
    }

    val autoBucketMonthly = filteredPoints.size > 40
    val useMonthlyBuckets = bucketModeOverride ?: autoBucketMonthly
    val chartBuckets = remember(filteredPoints, useMonthlyBuckets, isEs) {
        SessionHistoryHelper.buildAnalyticsChartBuckets(
            points = filteredPoints,
            bucketMonthly = useMonthlyBuckets,
            isEs = isEs
        )
    }
    val pagedTargets = remember(filteredPoints, visibleTargetLimit) {
        filteredPoints.reversed().take(visibleTargetLimit)
    }

    val summary = remember(filteredPoints) { TargetAnalyzer.summarizePoints(filteredPoints) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (activeSection == AnalyticsSection.TARGETS) {
                        tr("Accuracy & Target Analytics", "Precisión y gráficas de blancos")
                    } else {
                        tr("Dry-Fire Speed & Consistency", "Velocidad y constancia en tiro en seco")
                    },
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.testTag(TestTags.ANALYTICS_HEADER)
                )
                Text(
                    text = if (activeSection == AnalyticsSection.TARGETS) {
                        tr(
                            "Track MOA, Mean Radius, Extreme Spread, Splatterburst & bullseye ring scores, and POI drift over time.",
                            "Mide MOA, radio medio, dispersión máxima, puntaje de anillos y desviación del punto de impacto (POI) en el tiempo."
                        )
                    } else {
                        tr(
                            "Track Best & Average rep times, par-time hit rate, and drill progression over time.",
                            "Mide tus mejores y promedios de tiempo por repetición, aciertos bajo tiempo Par y progreso por ejercicio."
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!state.proState.canUseAnalytics) {
                    // Pro Upgrade Lock Card for Free Tier
                    Card(
                        modifier = Modifier.fillMaxWidth().testTag(TestTags.ANALYTICS_PRO_LOCK_CARD),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                ) {
                                    Text(
                                        text = "RANGEVAULT PRO",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            Text(
                                text = tr("Unlock Target & Dry-Fire Analytics", "Desbloquea gráficas de blancos y tiro en seco"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = tr(
                                    "See MOA, Mean Radius, Ring Score % trends, Composite POI coaching (Right/Left-handed), and Dry-Fire speed progression across your entire history.",
                                    "Consulta gráficas de MOA, radio medio, puntaje, diagnóstico compuesto de POI y evolución de velocidad en tiro en seco."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = tr(
                                    "Your logbook currently has ${allPoints.size} analyzed targets and ${allDryFirePoints.size} timed dry-fire strings ready to chart.",
                                    "Tu bitácora ya tiene ${allPoints.size} blancos analizados y ${allDryFirePoints.size} series de tiro en seco listos para graficar."
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = RangeColors.SkyInfo,
                                fontWeight = FontWeight.SemiBold
                            )
                            Button(
                                onClick = onRequestUpgrade,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().testTag(TestTags.ANALYTICS_UNLOCK_PRO_BTN)
                            ) {
                                Text(tr("Unlock Full Analytics with Pro", "Desbloquear analíticas con Pro"), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                // Top Segmented Switch: Target Accuracy | Dry Fire
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val targetsSelected = activeSection == AnalyticsSection.TARGETS
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (targetsSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { activeSection = AnalyticsSection.TARGETS }
                                .testTag(TestTags.ANALYTICS_MODE_TARGETS)
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tr("Target Accuracy", "Precisión"),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (targetsSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        val drySelected = activeSection == AnalyticsSection.DRY_FIRE
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (drySelected) RangeColors.SkyInfo else Color.Transparent,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { activeSection = AnalyticsSection.DRY_FIRE }
                                .testTag(TestTags.ANALYTICS_MODE_DRY_FIRE)
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tr("Dry Fire", "Tiro en seco"),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (drySelected) Color(0xFF0A1016) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                }
            }
        }

        if (!state.proState.canUseAnalytics) {
            // Free tier sees the Pro lock preview card above
        } else if (activeSection == AnalyticsSection.DRY_FIRE) {
            // Dry-Fire Filter Bar
            item(key = "df-filters") {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Firearm Type chips (shown when 2+ types exist)
                        if (distinctFirearmTypes.size >= 2) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = selectedFirearmType == null,
                                    onClick = { selectedFirearmType = null; selectedFirearmId = null; dfSelectedPointIdx = null },
                                    label = { Text(tr("All Types", "Todos")) },
                                    modifier = Modifier.testTag(TestTags.ANALYTICS_TYPE_ALL)
                                )
                                distinctFirearmTypes.forEach { fType ->
                                    FilterChip(
                                        selected = selectedFirearmType == fType,
                                        onClick = {
                                            selectedFirearmType = if (selectedFirearmType == fType) null else fType
                                            dfSelectedPointIdx = null
                                        },
                                        label = { Text(fType.localizedLabel(isEs)) },
                                        modifier = Modifier.testTag(TestTags.analyticsTypeChip(fType.name))
                                    )
                                }
                            }
                        }

                        // Firearm chips (synced across Target Accuracy & Dry Fire)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = selectedFirearmId == null,
                                onClick = { selectedFirearmId = null; dfSelectedPointIdx = null },
                                label = { Text(tr("All Firearms", "Todas las armas")) },
                                modifier = Modifier.testTag(TestTags.ANALYTICS_FIREARM_ALL)
                            )
                            firearmsForType.forEach { gun ->
                                FilterChip(
                                    selected = selectedFirearmId == gun.id,
                                    onClick = {
                                        selectedFirearmId = if (selectedFirearmId == gun.id) null else gun.id
                                        dfSelectedPointIdx = null
                                    },
                                    label = { Text(gun.name) },
                                    modifier = Modifier.testTag(TestTags.analyticsFirearmChip(gun.id))
                                )
                            }
                        }

                        // Drill chips
                        if (dfDistinctDrills.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = dfSelectedDrill == null,
                                    onClick = { dfSelectedDrill = null; dfSelectedPointIdx = null },
                                    label = { Text(tr("All Drills", "Todos los ejercicios")) }
                                )
                                dfDistinctDrills.forEach { drill ->
                                    FilterChip(
                                        selected = dfSelectedDrill.equals(drill, ignoreCase = true),
                                        onClick = {
                                            dfSelectedDrill = if (dfSelectedDrill.equals(drill, ignoreCase = true)) null else drill
                                            dfSelectedPointIdx = null
                                        },
                                        label = { Text(drill) },
                                        modifier = Modifier.testTag(TestTags.analyticsDryFireDrillChip(drill))
                                    )
                                }
                            }
                        }

                        // Time window chips
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TimeWindow.entries.forEach { tw ->
                                FilterChip(
                                    selected = dfSelectedYear == null && dfTimeWindow == tw,
                                    onClick = { dfSelectedYear = null; dfTimeWindow = tw; dfSelectedPointIdx = null },
                                    label = { Text(tw.localizedLabel(isEs)) }
                                )
                            }
                        }

                        // Year chips (when dry-fire spans 2+ years)
                        if (dfDistinctYears.size >= 2) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilterChip(
                                    selected = dfSelectedYear == null,
                                    onClick = { dfSelectedYear = null; dfSelectedPointIdx = null },
                                    label = { Text(tr("All Years", "Todos")) }
                                )
                                dfDistinctYears.forEach { yr ->
                                    FilterChip(
                                        selected = dfSelectedYear == yr,
                                        onClick = {
                                            dfSelectedYear = if (dfSelectedYear == yr) null else yr
                                            dfSelectedPointIdx = null
                                        },
                                        label = { Text(yr.toString()) },
                                        modifier = Modifier.testTag(TestTags.analyticsYearChip(yr))
                                    )
                                }
                            }
                        }

                        if (state.hasMoreHistory) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tr(
                                        "Showing newest ${state.sessions.size} sessions",
                                        "Mostrando las ${state.sessions.size} sesiones más recientes"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = RangeColors.SkyInfo,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                OutlinedButton(
                                    onClick = onLoadFullHistory,
                                    enabled = !state.isLoadingFullHistory,
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag(TestTags.ANALYTICS_LOAD_FULL_HISTORY_BTN)
                                ) {
                                    Text(
                                        text = if (state.isLoadingFullHistory) {
                                            tr("Loading...", "Cargando...")
                                        } else {
                                            tr("Load Full History", "Cargar historial")
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (filteredDryFirePoints.isEmpty()) {
                item(key = "df-empty") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = tr("No Timed Dry-Fire Strings Yet", "Aún no hay series de tiro en seco registradas"),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = tr(
                                    "Open the Dry-Fire Par Timer, run a string, tap Save String to keep your best strings, and watch your Best & Average times improve over time.",
                                    "Abre el temporizador de tiro en seco, realiza una serie, toca Guardar serie y sigue la evolución de tus tiempos en el tiempo."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(onClick = onOpenDryFireTimer, shape = RoundedCornerShape(10.dp)) {
                                Icon(RangeIcons.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(tr("Open Dry-Fire Par Timer", "Abrir temporizador"), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                // Dry-Fire KPI Strip
                item(key = "df-kpi-strip") {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().testTag(TestTags.ANALYTICS_DRY_FIRE_KPI_STRIP),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        KpiCard(
                            title = tr("Best Time PR", "Mejor tiempo PR"),
                            value = dryFireSummary.bestTimeSec?.let { "${DryFireTimerEngine.formatSeconds(it)}s" } ?: "—",
                            sub = tr("fastest rep", "rep. más rápida"),
                            accent = RangeColors.SyncEmerald
                        )
                        KpiCard(
                            title = tr("Avg Rep Time", "Tiempo promedio"),
                            value = dryFireSummary.averageTimeSec?.let { "${DryFireTimerEngine.formatSeconds(it)}s" } ?: "—",
                            sub = tr("${dryFireSummary.totalReps} reps", "${dryFireSummary.totalReps} reps"),
                            accent = RangeColors.SkyInfo
                        )
                        val underParPct = dryFireSummary.underParPercent
                        if (underParPct != null) {
                            KpiCard(
                                title = tr("Under Par Rate", "Bajo tiempo Par"),
                                value = "${TargetAnalyzer.formatDecimal(underParPct, 0)}%",
                                sub = "${dryFireSummary.underParCount}/${dryFireSummary.parTrackedReps} reps",
                                accent = RangeColors.TacticalOrange
                            )
                        } else {
                            KpiCard(
                                title = tr("Saved Strings", "Series guardadas"),
                                value = dryFireSummary.stringCount.toString(),
                                sub = tr("${dryFireSummary.totalReps} total reps", "${dryFireSummary.totalReps} reps totales"),
                                accent = RangeColors.TacticalOrange
                            )
                        }
                        val timeValue = if (dryFireSummary.totalMinutes >= 120) {
                            "${TargetAnalyzer.formatDecimal(dryFireSummary.totalMinutes / 60.0, 1)}h"
                        } else {
                            "${dryFireSummary.totalMinutes}m"
                        }
                        KpiCard(
                            title = tr("Dry-Fire Time", "Tiempo en seco"),
                            value = timeValue,
                            sub = tr("${dryFireSummary.stringCount} strings", "${dryFireSummary.stringCount} series"),
                            accent = RangeColors.PurpleMatch
                        )
                    }
                }

                // Dry-Fire Best & Average Speed Trend Chart
                item(key = "df-speed-chart") {
                    DryFireSpeedTrendChartCard(
                        buckets = dryFireChartBuckets,
                        totalRawPoints = filteredDryFirePoints.size,
                        isMonthlyBucketed = dfUseMonthlyBuckets,
                        showBucketToggle = dfAutoBucketMonthly,
                        onToggleBucketMode = {
                            dfBucketModeOverride = !dfUseMonthlyBuckets
                            dfSelectedPointIdx = null
                        },
                        selectedIndex = dfSelectedPointIdx,
                        onSelectIndex = { dfSelectedPointIdx = it }
                    )
                }

                // Recent Timed Dry-Fire Strings List
                item(key = "df-list-header") {
                    Text(
                        text = tr(
                            "Recorded Dry-Fire Strings (${filteredDryFirePoints.size})",
                            "Series de tiro en seco (${filteredDryFirePoints.size})"
                        ),
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                items(pagedDryFireStrings, key = { it.id }) { pt ->
                    val expanded = dfExpandedStringId == pt.id
                    val isFirstString = pagedDryFireStrings.firstOrNull()?.id == pt.id
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isFirstString) Modifier.testTag(TestTags.ANALYTICS_DRY_FIRE_FIRST_STRING_CARD)
                                else Modifier
                            )
                            .clickable { dfExpandedStringId = if (expanded) null else pt.id },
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
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${pt.sessionDate} • ${pt.drillName}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${pt.firearmName} • ${pt.repCount} reps",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = tr(
                                            "Best ${DryFireTimerEngine.formatSeconds(pt.bestTimeSec)}s",
                                            "Mejor ${DryFireTimerEngine.formatSeconds(pt.bestTimeSec)}s"
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = RangeColors.SyncEmerald
                                    )
                                    Text(
                                        text = tr(
                                            "Avg ${DryFireTimerEngine.formatSeconds(pt.avgTimeSec)}s",
                                            "Prom. ${DryFireTimerEngine.formatSeconds(pt.avgTimeSec)}s"
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = RangeColors.SkyInfo
                                    )
                                }
                            }
                            if (pt.parTimeSec != null && pt.underParCount != null) {
                                val hitColor = if (pt.underParCount == pt.repCount) RangeColors.SyncEmerald else RangeColors.TacticalAmber
                                Text(
                                    text = tr(
                                        "Par ${DryFireTimerEngine.formatSeconds(pt.parTimeSec)}s • ${pt.underParCount}/${pt.repCount} under par",
                                        "Par ${DryFireTimerEngine.formatSeconds(pt.parTimeSec)}s • ${pt.underParCount}/${pt.repCount} bajo par"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = hitColor,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (expanded && pt.repTimesSec.isNotEmpty()) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                                FlowRow(
                                    modifier = Modifier.testTag(TestTags.ANALYTICS_DRY_FIRE_EXPANDED_REPS),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    pt.repTimesSec.forEachIndexed { idx, sec ->
                                        val under = pt.parTimeSec?.let { sec <= it + 0.005 }
                                        val chipColor = when (under) {
                                            true -> RangeColors.SyncEmerald
                                            false -> RangeColors.TacticalAmber
                                            null -> RangeColors.SkyInfo
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = chipColor.copy(alpha = 0.14f),
                                            border = BorderStroke(1.dp, chipColor.copy(alpha = 0.4f))
                                        ) {
                                            Text(
                                                text = "#${idx + 1} ${DryFireTimerEngine.formatSeconds(sec)}s" + if (under == true) " ✓" else "",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = chipColor,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (filteredDryFirePoints.size > dfVisibleLimit) {
                    val remaining = filteredDryFirePoints.size - dfVisibleLimit
                    val step = remaining.coerceAtMost(25)
                    item(key = "df-load-more") {
                        OutlinedButton(
                            onClick = { dfVisibleLimit += 25 },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().testTag(TestTags.ANALYTICS_DRY_FIRE_LOAD_MORE_BTN)
                        ) {
                            Text(
                                tr(
                                    "Load $step more strings ($remaining remaining)",
                                    "Cargar $step series más ($remaining restantes)"
                                ),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        } else {
            // Target Accuracy Filter Bar (existing)
        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Firearm Type chips (shown when 2+ types exist)
                    if (distinctFirearmTypes.size >= 2) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = selectedFirearmType == null,
                                onClick = { selectedFirearmType = null; selectedFirearmId = null; selectedPointIdx = null },
                                label = { Text(tr("All Types", "Todos")) },
                                modifier = Modifier.testTag(TestTags.ANALYTICS_TYPE_ALL)
                            )
                            distinctFirearmTypes.forEach { fType ->
                                FilterChip(
                                    selected = selectedFirearmType == fType,
                                    onClick = {
                                        selectedFirearmType = if (selectedFirearmType == fType) null else fType
                                        selectedPointIdx = null
                                    },
                                    label = { Text(fType.localizedLabel(isEs)) },
                                    modifier = Modifier.testTag(TestTags.analyticsTypeChip(fType.name))
                                )
                            }
                        }
                    }

                    // Firearm chips (synced across Target Accuracy & Dry Fire)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = selectedFirearmId == null,
                            onClick = { selectedFirearmId = null; selectedPointIdx = null },
                            label = { Text(tr("All Firearms", "Todas las armas")) },
                            modifier = Modifier.testTag(TestTags.ANALYTICS_FIREARM_ALL)
                        )
                        firearmsForType.forEach { gun ->
                            FilterChip(
                                selected = selectedFirearmId == gun.id,
                                onClick = {
                                    selectedFirearmId = if (selectedFirearmId == gun.id) null else gun.id
                                    selectedPointIdx = null
                                },
                                label = { Text(gun.name) },
                                modifier = Modifier.testTag(TestTags.analyticsFirearmChip(gun.id))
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
                            label = { Text(tr("All Yds", "Todas yds")) }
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
                                selected = selectedYear == null && timeWindow == tw,
                                onClick = { selectedYear = null; timeWindow = tw; selectedPointIdx = null },
                                label = { Text(tw.localizedLabel(isEs)) }
                            )
                        }
                    }

                    // Dedicated Year Filter Chips row (when analyzed targets span 2+ years)
                    if (distinctYears.size >= 2) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = selectedYear == null,
                                onClick = { selectedYear = null; selectedPointIdx = null },
                                label = { Text(tr("All Years", "Todos")) }
                            )
                            distinctYears.forEach { yr ->
                                FilterChip(
                                    selected = selectedYear == yr,
                                    onClick = {
                                        selectedYear = if (selectedYear == yr) null else yr
                                        selectedPointIdx = null
                                    },
                                    label = { Text(yr.toString()) },
                                    modifier = Modifier.testTag(TestTags.analyticsYearChip(yr))
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ChartMetricMode.entries.forEach { mode ->
                            val chipTag = when (mode) {
                                ChartMetricMode.MOA -> TestTags.ANALYTICS_METRIC_MOA
                                ChartMetricMode.INCHES -> TestTags.ANALYTICS_METRIC_INCHES
                                ChartMetricMode.SCORE -> TestTags.ANALYTICS_METRIC_SCORE
                            }
                            FilterChip(
                                selected = metricMode == mode,
                                onClick = { metricMode = mode },
                                label = { Text(mode.localizedLabel(isEs)) },
                                modifier = Modifier.testTag(chipTag)
                            )
                        }
                    }

                    if (state.hasMoreHistory) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr(
                                    "Showing newest ${state.sessions.size} sessions",
                                    "Mostrando las ${state.sessions.size} sesiones más recientes"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = RangeColors.SkyInfo,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = onLoadFullHistory,
                                enabled = !state.isLoadingFullHistory,
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag(TestTags.ANALYTICS_LOAD_FULL_HISTORY_BTN)
                            ) {
                                Text(
                                    text = if (state.isLoadingFullHistory) {
                                        tr("Loading...", "Cargando...")
                                    } else {
                                        tr("Load Full History", "Cargar historial")
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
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
                        Text(tr("No analyzed targets yet for this filter", "Aún no hay blancos analizados para este filtro"), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = tr(
                                "Tap + Log Session (or edit any past range visit) and use \"Attach & Analyze Target Photo\" to score a target and chart your accuracy over time.",
                                "Toca + Registrar (o edita una visita anterior) y usa \"Adjuntar y analizar blanco\" para medir tus agrupaciones y ver tu progreso."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = onOpenNewSession, shape = RoundedCornerShape(10.dp)) {
                            Icon(RangeIcons.Camera, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Log Session with Target Photo", "Registrar sesión con foto de blanco"))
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
                    modifier = Modifier.fillMaxWidth().testTag(TestTags.ANALYTICS_KPI_STRIP)
                ) {
                    val bestPt = summary.bestGroupPoint
                    KpiCard(
                        title = tr("Best Group PR", "Mejor agrupación"),
                        value = bestPt?.let { "${TargetAnalyzer.formatDecimal(it.analysis.metrics.meanRadiusMoa)} MOA" } ?: "—",
                        sub = bestPt?.let { "${TargetAnalyzer.formatDecimal(it.analysis.metrics.extremeSpreadIn)}\" ${tr(isEs, "ES", "DM")} @ ${it.analysis.distanceYds}yd" } ?: "",
                        accent = RangeColors.SyncEmerald
                    )
                    KpiCard(
                        title = tr("Avg Mean Radius", "Radio medio prom."),
                        value = "${TargetAnalyzer.formatDecimal(summary.avgMeanRadiusMoa)} MOA",
                        sub = "${TargetAnalyzer.formatDecimal(summary.avgMeanRadiusIn)}\" ${tr(isEs, "avg MR", "RM prom.")}",
                        accent = RangeColors.TacticalOrange
                    )
                    KpiCard(
                        title = tr("Avg Ring Score", "Puntaje prom."),
                        value = "${TargetAnalyzer.formatDecimal(summary.avgScorePercent, 1)}%",
                        sub = tr("${summary.targetCount} targets • ${summary.totalShots} shots", "${summary.targetCount} blancos • ${summary.totalShots} tiros"),
                        accent = RangeColors.SkyInfo
                    )
                }
            }

            if (selectedFirearmId == null && firearmBreakdowns.size >= 2) {
                item(key = "by-firearm-comparison") {
                    var showAllBreakdowns by remember(firearmBreakdowns.size) { mutableStateOf(false) }
                    val visibleBreakdowns = if (showAllBreakdowns || firearmBreakdowns.size <= 4) {
                        firearmBreakdowns
                    } else {
                        firearmBreakdowns.take(4)
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth().testTag(TestTags.ANALYTICS_BY_FIREARM_CARD),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = tr("By Firearm Comparison", "Comparación por arma"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = tr("Tap any firearm to filter analytics to that gun.", "Toca cualquier arma para filtrar sus analíticas."),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            visibleBreakdowns.forEach { row ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = row.firearmId != null) {
                                            selectedFirearmId = row.firearmId
                                            selectedPointIdx = null
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = row.firearmName,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                if (distinctFirearmTypes.size >= 2 || row.firearmType != FirearmType.PISTOL) {
                                                    Surface(
                                                        shape = RoundedCornerShape(5.dp),
                                                        color = MaterialTheme.colorScheme.secondaryContainer
                                                    ) {
                                                        Text(
                                                            text = row.firearmType.localizedLabel(isEs),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = tr(
                                                    "${row.summary.targetCount} target${if (row.summary.targetCount == 1) "" else "s"} • MR ${TargetAnalyzer.formatDecimal(row.summary.avgMeanRadiusMoa)} MOA • ES ${TargetAnalyzer.formatDecimal(row.summary.avgExtremeSpreadIn)}\"",
                                                    "${row.summary.targetCount} blanco${if (row.summary.targetCount == 1) "" else "s"} • RM ${TargetAnalyzer.formatDecimal(row.summary.avgMeanRadiusMoa)} MOA • DM ${TargetAnalyzer.formatDecimal(row.summary.avgExtremeSpreadIn)}\""
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            if (row.summary.avgScorePercent > 0.0) {
                                                Text(
                                                    text = "${TargetAnalyzer.formatDecimal(row.summary.avgScorePercent, 1)}%",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (firearmBreakdowns.size > 4) {
                                TextButton(
                                    onClick = { showAllBreakdowns = !showAllBreakdowns },
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (showAllBreakdowns) {
                                            tr("Show fewer", "Ver menos")
                                        } else {
                                            tr("Show all (${firearmBreakdowns.size})", "Ver todas (${firearmBreakdowns.size})")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Chart 1: Accuracy Over Time Line Chart
            item {
                AccuracyTrendChartCard(
                    buckets = chartBuckets,
                    totalRawPoints = filteredPoints.size,
                    isMonthlyBucketed = useMonthlyBuckets,
                    showBucketToggle = filteredPoints.size > 15,
                    onToggleBucketMode = {
                        bucketModeOverride = !useMonthlyBuckets
                        selectedPointIdx = null
                    },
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
                    handedness = state.shooterHandedness,
                    onSelectHandedness = onSelectHandedness
                )
            }

            // Chronological Analyzed Targets List
            item {
                Text(
                    text = tr("Analyzed Targets (${filteredPoints.size})", "Blancos analizados (${filteredPoints.size})"),
                    style = MaterialTheme.typography.titleMedium
                )
            }

            items(pagedTargets, key = { "${it.sessionId}-${it.photo.photoId}" }) { pt ->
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${pt.sessionDate} • ${pt.firearmName} • ${pt.analysis.distanceYds} yds",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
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
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = tr(
                                "Mean Radius: ${TargetAnalyzer.formatDecimal(m.meanRadiusMoa)} MOA (${TargetAnalyzer.formatDecimal(m.meanRadiusIn)}\")  •  Extreme Spread: ${TargetAnalyzer.formatDecimal(m.extremeSpreadMoa)} MOA (${TargetAnalyzer.formatDecimal(m.extremeSpreadIn)}\")  •  ${m.shotCount} shots",
                                "Radio medio: ${TargetAnalyzer.formatDecimal(m.meanRadiusMoa)} MOA (${TargetAnalyzer.formatDecimal(m.meanRadiusIn)}\")  •  Dispersión máx.: ${TargetAnalyzer.formatDecimal(m.extremeSpreadMoa)} MOA (${TargetAnalyzer.formatDecimal(m.extremeSpreadIn)}\")  •  ${m.shotCount} tiros"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "POI: ${TargetAnalyzer.formatPoiSummary(m, isEs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        pt.photo.caption?.let { cap ->
                            Text(cap, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            if (filteredPoints.size > visibleTargetLimit) {
                val remaining = filteredPoints.size - visibleTargetLimit
                val step = remaining.coerceAtMost(25)
                item(key = "analytics-load-more") {
                    OutlinedButton(
                        onClick = { visibleTargetLimit += 25 },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().testTag(TestTags.ANALYTICS_LOAD_MORE_BTN)
                    ) {
                        Text(
                            tr(
                                "Load $step more targets ($remaining remaining)",
                                "Cargar $step blancos más ($remaining restantes)"
                            ),
                            fontWeight = FontWeight.SemiBold
                        )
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
            handedness = state.shooterHandedness,
            onSelectHandedness = onSelectHandedness,
            onLoadPhotoBlob = onLoadPhotoBlob,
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
    buckets: List<AnalyticsChartBucket>,
    totalRawPoints: Int,
    isMonthlyBucketed: Boolean,
    showBucketToggle: Boolean,
    onToggleBucketMode: () -> Unit,
    metricMode: ChartMetricMode,
    selectedIndex: Int?,
    onSelectIndex: (Int) -> Unit,
    onInspectPoint: (AnalyzedTargetPoint) -> Unit
) {
    val primaryValues = buckets.map { b ->
        when (metricMode) {
            ChartMetricMode.MOA -> b.avgMeanRadiusMoa
            ChartMetricMode.INCHES -> b.avgMeanRadiusIn
            ChartMetricMode.SCORE -> b.avgRingScorePercent
        }
    }
    val secondaryValues = buckets.map { b ->
        when (metricMode) {
            ChartMetricMode.MOA -> b.avgExtremeSpreadMoa
            ChartMetricMode.INCHES -> b.avgExtremeSpreadIn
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
        modifier = Modifier.fillMaxWidth().testTag(TestTags.ANALYTICS_POI_CARD),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val isEs = LocalIsSpanish.current
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    tr("Accuracy Over Time (${metricMode.localizedLabel(false)})", "Precisión en el tiempo (${metricMode.localizedLabel(true)})"),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (metricMode == ChartMetricMode.SCORE) tr("Higher is better", "Mayor es mejor") else tr("Lower is tighter", "Menor es mejor"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Legend + optional Monthly Avg / Raw toggle when many targets exist
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (metricMode == ChartMetricMode.SCORE) {
                        LegendDot(RangeColors.SyncEmerald, tr("Ring Score %", "Puntaje %"))
                    } else {
                        LegendDot(RangeColors.TacticalOrange, tr("Mean Radius (solid)", "Radio medio (sólida)"))
                        LegendDot(RangeColors.SkyInfo, tr("Extreme Spread (dashed)", "Dispersión máx. (punteada)"))
                    }
                }
                if (showBucketToggle) {
                    FilterChip(
                        selected = isMonthlyBucketed,
                        onClick = onToggleBucketMode,
                        label = {
                            Text(
                                if (isMonthlyBucketed) {
                                    tr("Monthly Avg (${buckets.size})", "Prom. mensual (${buckets.size})")
                                } else {
                                    tr("All Points ($totalRawPoints)", "Todos ($totalRawPoints)")
                                },
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier.testTag(TestTags.ANALYTICS_BUCKET_TOGGLE)
                    )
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
                        .pointerInput(buckets) {
                            detectTapGestures { tap ->
                                val padX = 18f
                                val usableW = (chartSize.width - padX * 2).coerceAtLeast(1f)
                                var bestIdx = 0
                                var bestDist = Float.MAX_VALUE
                                buckets.indices.forEach { i ->
                                    val x = if (buckets.size == 1) padX + usableW / 2f else padX + usableW * (i.toFloat() / (buckets.size - 1))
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
                        val x = if (buckets.size == 1) padX + usableW / 2f
                        else padX + usableW * (index.toFloat() / (buckets.size - 1))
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
                    if (metricMode != ChartMetricMode.SCORE && buckets.size >= 2) {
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
                    if (buckets.size >= 2) {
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
                    val dense = buckets.size > 30
                    buckets.indices.forEach { i ->
                        val isSel = selectedIndex == i
                        secondaryValues[i]?.let { es ->
                            val o2 = pointOffset(i, es)
                            drawCircle(RangeColors.SkyInfo, radius = if (isSel) 6.5f else if (dense) 3f else 4.5f, center = o2)
                        }
                        val o1 = pointOffset(i, primaryValues[i])
                        drawCircle(primaryColor, radius = if (isSel) 8f else if (dense) 3.8f else 5.5f, center = o1)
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
                Text(buckets.first().shortLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (buckets.size > 2) {
                    Text(buckets[buckets.size / 2].shortLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (buckets.size > 1) {
                    Text(buckets.last().shortLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Selected bucket / point inspector banner
            val activeBucket = selectedIndex?.let { buckets.getOrNull(it) } ?: buckets.last()
            val activePt = activeBucket.representativePoint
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
                            text = if (activeBucket.pointCount > 1) {
                                "${activeBucket.label} • ${activeBucket.pointCount} ${tr("targets avg", "blancos prom.")}"
                            } else {
                                "${activePt.sessionDate} • ${activePt.firearmName} @ ${activePt.analysis.distanceYds} yds"
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = "MR: ${TargetAnalyzer.formatDecimal(activeBucket.avgMeanRadiusMoa)} MOA (${TargetAnalyzer.formatDecimal(activeBucket.avgMeanRadiusIn)}\") • ES: ${TargetAnalyzer.formatDecimal(activeBucket.avgExtremeSpreadMoa)} MOA (${TargetAnalyzer.formatDecimal(activeBucket.avgExtremeSpreadIn)}\") • Score: ${TargetAnalyzer.formatDecimal(activeBucket.avgRingScorePercent, 1)}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { onInspectPoint(activePt) }) {
                        Text(tr("Inspect", "Ver"))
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
    handedness: ShooterHandedness = ShooterHandedness.RIGHT,
    onSelectHandedness: (ShooterHandedness) -> Unit = {}
) {
    val isEs = LocalIsSpanish.current
    val compositeMetrics = remember(avgPoiXIn, avgPoiYIn, avgPoiXMoa, avgPoiYMoa) {
        TargetMetrics(
            poiOffsetXIn = avgPoiXIn,
            poiOffsetYIn = avgPoiYIn,
            poiOffsetXMoa = avgPoiXMoa,
            poiOffsetYMoa = avgPoiYMoa
        )
    }
    val coaching = remember(compositeMetrics, handedness, isEs) {
        TargetAnalyzer.diagnosePoiCoaching(compositeMetrics, handedness, isEs)
    }

    Card(
        modifier = Modifier.fillMaxWidth().testTag(TestTags.ANALYTICS_POI_CARD),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("Composite POI Diagnostic (12\" Splatterburst Scale)", "Diagnóstico compuesto de POI (Escala 12\")"), style = MaterialTheme.typography.titleMedium)
            Text(
                text = tr(
                    "Plots each analyzed target's group center (MPI) relative to the red bullseye to spot systematic windage/elevation bias.",
                    "Muestra el centro de agrupación (MPI) de cada blanco respecto al centro para detectar tendencias de deriva o elevación."
                ),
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
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tr("Average POI Offset", "Desviación promedio del POI"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = TargetAnalyzer.formatPoiSummary(compositeMetrics, isEs),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    HandednessSelectorRow(
                        selected = handedness,
                        onSelect = onSelectHandedness,
                        compact = true
                    )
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

@Composable
private fun DryFireSpeedTrendChartCard(
    buckets: List<DryFireChartBucket>,
    totalRawPoints: Int,
    isMonthlyBucketed: Boolean,
    showBucketToggle: Boolean,
    onToggleBucketMode: () -> Unit,
    selectedIndex: Int?,
    onSelectIndex: (Int) -> Unit
) {
    val bestValues = buckets.map { it.bestTimeSec }
    val avgValues = buckets.map { it.avgTimeSec }
    val rawMax = max(bestValues.maxOrNull() ?: 1.0, avgValues.maxOrNull() ?: 1.0)
    val maxVal = max(0.5, rawMax * 1.15)
    val minVal = 0.0
    var chartSize by remember { mutableStateOf(IntSize(1, 1)) }

    Card(
        modifier = Modifier.fillMaxWidth().testTag(TestTags.ANALYTICS_DRY_FIRE_CHART),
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
                Text(
                    tr("Rep Time Trend (seconds)", "Tendencia de tiempo (segundos)"),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = tr("Lower is faster", "Menor es más rápido"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    LegendDot(RangeColors.SyncEmerald, tr("Best Rep (solid)", "Mejor (sólida)"))
                    LegendDot(RangeColors.SkyInfo, tr("Avg Rep (dashed)", "Prom. (punteada)"))
                }
                if (showBucketToggle) {
                    FilterChip(
                        selected = isMonthlyBucketed,
                        onClick = onToggleBucketMode,
                        label = {
                            Text(
                                if (isMonthlyBucketed) {
                                    tr("Monthly Avg (${buckets.size})", "Prom. mensual (${buckets.size})")
                                } else {
                                    tr("All Strings ($totalRawPoints)", "Todas ($totalRawPoints)")
                                },
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier.testTag(TestTags.ANALYTICS_DRY_FIRE_BUCKET_TOGGLE)
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth().height(210.dp)) {
                Column(
                    modifier = Modifier.width(50.dp).fillMaxSize().padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    val midVal = (maxVal + minVal) / 2.0
                    Text("${DryFireTimerEngine.formatSeconds(maxVal)}s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${DryFireTimerEngine.formatSeconds(midVal)}s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${DryFireTimerEngine.formatSeconds(minVal)}s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Spacer(Modifier.width(8.dp))

                val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .onSizeChanged { chartSize = it }
                        .pointerInput(buckets) {
                            detectTapGestures { tap ->
                                val padX = 18f
                                val usableW = (chartSize.width - padX * 2).coerceAtLeast(1f)
                                var bestIdx = 0
                                var bestDist = Float.MAX_VALUE
                                buckets.indices.forEach { i ->
                                    val x = if (buckets.size == 1) padX + usableW / 2f else padX + usableW * (i.toFloat() / (buckets.size - 1))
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
                        val x = if (buckets.size == 1) padX + usableW / 2f
                        else padX + usableW * (index.toFloat() / (buckets.size - 1))
                        val normY = ((value - minVal) / range).toFloat().coerceIn(0f, 1f)
                        val y = padY + usableH * (1f - normY)
                        return Offset(x, y)
                    }

                    // Horizontal gridlines
                    listOf(0f, 0.5f, 1f).forEach { frac ->
                        val gy = padY + usableH * frac
                        drawLine(gridColor, Offset(padX, gy), Offset(size.width - padX, gy), strokeWidth = 1.2f)
                    }

                    // Average Rep Time line (SkyInfo dashed)
                    if (buckets.size >= 2) {
                        val avgPath = Path()
                        avgValues.forEachIndexed { i, v ->
                            val o = pointOffset(i, v)
                            if (i == 0) avgPath.moveTo(o.x, o.y) else avgPath.lineTo(o.x, o.y)
                        }
                        drawPath(
                            path = avgPath,
                            color = RangeColors.SkyInfo,
                            style = Stroke(
                                width = 2.6f,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f))
                            )
                        )
                    }

                    // Best Rep Time line (SyncEmerald solid)
                    if (buckets.size >= 2) {
                        val bestPath = Path()
                        bestValues.forEachIndexed { i, v ->
                            val o = pointOffset(i, v)
                            if (i == 0) bestPath.moveTo(o.x, o.y) else bestPath.lineTo(o.x, o.y)
                        }
                        drawPath(
                            path = bestPath,
                            color = RangeColors.SyncEmerald,
                            style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }

                    // Data point nodes
                    buckets.indices.forEach { i ->
                        val isSel = selectedIndex == i
                        val oAvg = pointOffset(i, avgValues[i])
                        drawCircle(RangeColors.SkyInfo, radius = if (isSel) 6f else 3.5f, center = oAvg)
                        val oBest = pointOffset(i, bestValues[i])
                        drawCircle(RangeColors.SyncEmerald, radius = if (isSel) 7.5f else 4.5f, center = oBest)
                        if (isSel) {
                            drawCircle(Color.White, radius = 3.2f, center = oBest)
                        }
                    }
                }
            }

            // X-axis endpoints
            if (buckets.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 58.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(buckets.first().label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (buckets.size > 2) {
                        Text(buckets[buckets.size / 2].label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (buckets.size > 1) {
                        Text(buckets.last().label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            // Interactive callout on tap
            val selBucket = selectedIndex?.let { buckets.getOrNull(it) }
            if (selBucket != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = RangeColors.SkyInfo.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, RangeColors.SkyInfo.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (selBucket.pointCount > 1) {
                                tr(
                                    "${selBucket.fullDateLabel} • ${selBucket.pointCount} strings",
                                    "${selBucket.fullDateLabel} • ${selBucket.pointCount} series"
                                )
                            } else {
                                "${selBucket.fullDateLabel} • ${selBucket.representative.drillName} (${selBucket.representative.firearmName})"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = tr(
                                "Best ${DryFireTimerEngine.formatSeconds(selBucket.bestTimeSec)}s • Avg ${DryFireTimerEngine.formatSeconds(selBucket.avgTimeSec)}s",
                                "Mejor ${DryFireTimerEngine.formatSeconds(selBucket.bestTimeSec)}s • Prom. ${DryFireTimerEngine.formatSeconds(selBucket.avgTimeSec)}s"
                            ) + (selBucket.parTimeSec?.let { " • Par ${DryFireTimerEngine.formatSeconds(it)}s" } ?: ""),
                            style = MaterialTheme.typography.labelSmall,
                            color = RangeColors.SyncEmerald
                        )
                    }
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
