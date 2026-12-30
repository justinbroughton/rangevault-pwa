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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.rangevault.domain.ActiveUnitSystem
import com.rangevault.domain.AnalyticsChartBucket
import com.rangevault.domain.AnalyzedTargetPoint
import com.rangevault.domain.DryFireAnalyticsHelper
import com.rangevault.domain.DryFireChartBucket
import com.rangevault.domain.DryFireStringPoint
import com.rangevault.domain.DryFireTimerEngine
import com.rangevault.domain.LocalMeasurementSystem
import com.rangevault.domain.SessionHistoryHelper
import com.rangevault.domain.ShooterHandedness
import com.rangevault.domain.TargetAnalyzer
import com.rangevault.domain.UnitFormatter
import com.rangevault.i18n.AppLocale
import com.rangevault.i18n.HandednessSelectorRow
import com.rangevault.i18n.L10n
import com.rangevault.i18n.LocalAppLocale
import com.rangevault.i18n.localizedLabel
import com.rangevault.i18n.t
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

    fun localizedLabel(locale: AppLocale, unitSystem: ActiveUnitSystem): String = when (this) {
        MOA -> UnitFormatter.angleUnitLabel(unitSystem)
        INCHES -> if (unitSystem == ActiveUnitSystem.METRIC) "cm" else L10n.str(locale, "analytics.inches")
        SCORE -> L10n.str(locale, "analytics.ring_score")
    }
}

private enum class TimeWindow(val days: Int?) {
    D30(30),
    D90(90),
    YTD(-1),
    ALL(null);

    fun localizedLabel(locale: AppLocale): String = when (this) {
        D30 -> "30D"
        D90 -> "90D"
        YTD -> L10n.str(locale, "analytics.ytd")
        ALL -> L10n.str(locale, "analytics.all")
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
    val locale = LocalAppLocale.current
    val unitSystem = LocalMeasurementSystem.current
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
    val dryFireChartBuckets = remember(filteredDryFirePoints, dfUseMonthlyBuckets, locale) {
        DryFireAnalyticsHelper.buildChartBuckets(
            points = filteredDryFirePoints,
            bucketMonthly = dfUseMonthlyBuckets,
            locale = locale
        )
    }
    val pagedDryFireStrings = remember(filteredDryFirePoints, dfVisibleLimit) {
        filteredDryFirePoints.reversed().take(dfVisibleLimit)
    }

    val autoBucketMonthly = filteredPoints.size > 40
    val useMonthlyBuckets = bucketModeOverride ?: autoBucketMonthly
    val chartBuckets = remember(filteredPoints, useMonthlyBuckets, locale) {
        SessionHistoryHelper.buildAnalyticsChartBuckets(
            points = filteredPoints,
            bucketMonthly = useMonthlyBuckets,
            locale = locale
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
                        t("analytics.accuracy_target_analytics")
                    } else {
                        t("analytics.dry_fire_speed_consistency")
                    },
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.testTag(TestTags.ANALYTICS_HEADER)
                )
                Text(
                    text = if (activeSection == AnalyticsSection.TARGETS) {
                        t("analytics.track_moa_mean_radius_extreme_spread_s")
                    } else {
                        t("analytics.track_best_average_rep_times_par_time")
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
                                text = t("analytics.unlock_target_dry_fire_analytics"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = t("analytics.see_moa_mean_radius_ring_score_trends"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = t("analytics.your_logbook_currently_has_analyzed_ta", allPoints.size, allDryFirePoints.size),
                                style = MaterialTheme.typography.labelMedium,
                                color = RangeColors.SkyInfo,
                                fontWeight = FontWeight.SemiBold
                            )
                            Button(
                                onClick = onRequestUpgrade,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().testTag(TestTags.ANALYTICS_UNLOCK_PRO_BTN)
                            ) {
                                Text(t("analytics.unlock_full_analytics_with_pro"), fontWeight = FontWeight.Bold)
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
                                    text = t("analytics.target_accuracy"),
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
                                    text = t("analytics.dry_fire"),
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
                                    label = { Text(t("analytics.all_types")) },
                                    modifier = Modifier.testTag(TestTags.ANALYTICS_TYPE_ALL)
                                )
                                distinctFirearmTypes.forEach { fType ->
                                    FilterChip(
                                        selected = selectedFirearmType == fType,
                                        onClick = {
                                            selectedFirearmType = if (selectedFirearmType == fType) null else fType
                                            dfSelectedPointIdx = null
                                        },
                                        label = { Text(fType.localizedLabel(locale)) },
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
                                label = { Text(t("analytics.all_firearms")) },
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
                                    label = { Text(t("analytics.all_drills")) }
                                )
                                dfDistinctDrills.forEach { drill ->
                                    FilterChip(
                                        selected = dfSelectedDrill.equals(drill, ignoreCase = true),
                                        onClick = {
                                            dfSelectedDrill = if (dfSelectedDrill.equals(drill, ignoreCase = true)) null else drill
                                            dfSelectedPointIdx = null
                                        },
                                        label = { Text(DryFireTimerEngine.localizedDrillName(drill, locale)) },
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
                                    label = { Text(tw.localizedLabel(locale)) }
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
                                    label = { Text(t("analytics.all_years")) }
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
                                    text = t("analytics.showing_newest_sessions", state.sessions.size),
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
                                            t("analytics.loading")
                                        } else {
                                            t("analytics.load_full_history")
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
                                text = t("analytics.no_timed_dry_fire_strings_yet"),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = t("analytics.open_the_dry_fire_par_timer_run_a_stri"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(onClick = onOpenDryFireTimer, shape = RoundedCornerShape(10.dp)) {
                                Icon(RangeIcons.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(t("analytics.open_dry_fire_par_timer"), fontWeight = FontWeight.Bold)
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
                            title = t("analytics.best_time_pr"),
                            value = dryFireSummary.bestTimeSec?.let { "${DryFireTimerEngine.formatSeconds(it)}s" } ?: "—",
                            sub = t("analytics.fastest_rep"),
                            accent = RangeColors.SyncEmerald
                        )
                        KpiCard(
                            title = t("analytics.avg_rep_time"),
                            value = dryFireSummary.averageTimeSec?.let { "${DryFireTimerEngine.formatSeconds(it)}s" } ?: "—",
                            sub = t("analytics.reps", dryFireSummary.totalReps),
                            accent = RangeColors.SkyInfo
                        )
                        val underParPct = dryFireSummary.underParPercent
                        if (underParPct != null) {
                            KpiCard(
                                title = t("analytics.under_par_rate"),
                                value = "${TargetAnalyzer.formatDecimal(underParPct, 0)}%",
                                sub = t("analytics.reps", "${dryFireSummary.underParCount}/${dryFireSummary.parTrackedReps}"),
                                accent = RangeColors.TacticalOrange
                            )
                        } else {
                            KpiCard(
                                title = t("analytics.saved_strings"),
                                value = dryFireSummary.stringCount.toString(),
                                sub = t("analytics.total_reps", dryFireSummary.totalReps),
                                accent = RangeColors.TacticalOrange
                            )
                        }
                        val timeValue = if (dryFireSummary.totalMinutes >= 120) {
                            "${TargetAnalyzer.formatDecimal(dryFireSummary.totalMinutes / 60.0, 1)}h"
                        } else {
                            "${dryFireSummary.totalMinutes}m"
                        }
                        KpiCard(
                            title = t("analytics.dry_fire_time"),
                            value = timeValue,
                            sub = t("analytics.strings", dryFireSummary.stringCount),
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
                        text = t("analytics.recorded_dry_fire_strings", filteredDryFirePoints.size),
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
                                        text = "${pt.sessionDate} • ${DryFireTimerEngine.localizedDrillName(pt.drillName, locale)}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${pt.firearmName} • ${t("analytics.reps", pt.repCount)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = t("analytics.best_s", DryFireTimerEngine.formatSeconds(pt.bestTimeSec)),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = RangeColors.SyncEmerald
                                    )
                                    Text(
                                        text = t("analytics.avg_s", DryFireTimerEngine.formatSeconds(pt.avgTimeSec)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = RangeColors.SkyInfo
                                    )
                                }
                            }
                            if (pt.parTimeSec != null && pt.underParCount != null) {
                                val hitColor = if (pt.underParCount == pt.repCount) RangeColors.SyncEmerald else RangeColors.TacticalAmber
                                Text(
                                    text = t("analytics.par_s_under_par", DryFireTimerEngine.formatSeconds(pt.parTimeSec), pt.underParCount, pt.repCount),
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
                                t("analytics.load_more_strings_remaining", step, remaining),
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
                                label = { Text(t("analytics.all_types")) },
                                modifier = Modifier.testTag(TestTags.ANALYTICS_TYPE_ALL)
                            )
                            distinctFirearmTypes.forEach { fType ->
                                FilterChip(
                                    selected = selectedFirearmType == fType,
                                    onClick = {
                                        selectedFirearmType = if (selectedFirearmType == fType) null else fType
                                        selectedPointIdx = null
                                    },
                                    label = { Text(fType.localizedLabel(locale)) },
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
                            label = { Text(t("analytics.all_firearms")) },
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
                            label = {
                                Text(
                                    text = "${t("analytics.all")} ${UnitFormatter.distanceUnitShort(unitSystem)}",
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        )
                        distinctDistances.forEach { yds ->
                            FilterChip(
                                selected = selectedDistanceYds == yds,
                                onClick = {
                                    selectedDistanceYds = if (selectedDistanceYds == yds) null else yds
                                    selectedPointIdx = null
                                },
                                label = { Text(UnitFormatter.formatDistance(yds.toDouble(), unitSystem)) }
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        TimeWindow.entries.forEach { tw ->
                            FilterChip(
                                selected = selectedYear == null && timeWindow == tw,
                                onClick = { selectedYear = null; timeWindow = tw; selectedPointIdx = null },
                                label = { Text(tw.localizedLabel(locale)) }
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
                                label = { Text(t("analytics.all_years")) }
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

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ChartMetricMode.entries.forEach { mode ->
                            val chipTag = when (mode) {
                                ChartMetricMode.MOA -> TestTags.ANALYTICS_METRIC_MOA
                                ChartMetricMode.INCHES -> TestTags.ANALYTICS_METRIC_INCHES
                                ChartMetricMode.SCORE -> TestTags.ANALYTICS_METRIC_SCORE
                            }
                            FilterChip(
                                selected = metricMode == mode,
                                onClick = { metricMode = mode },
                                label = {
                                    Text(
                                        text = mode.localizedLabel(locale, unitSystem),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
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
                                text = t("analytics.showing_newest_sessions", state.sessions.size),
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
                                        t("analytics.loading")
                                    } else {
                                        t("analytics.load_full_history")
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
                        Text(t("analytics.no_analyzed_targets_yet_for_this_filte"), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = t("analytics.tap_log_session_or_edit_any_past_range"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = onOpenNewSession, shape = RoundedCornerShape(10.dp)) {
                            Icon(RangeIcons.Camera, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(t("analytics.log_session_with_target_photo"))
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
                        title = t("analytics.best_group_pr"),
                        value = bestPt?.let { UnitFormatter.formatAngle(it.analysis.metrics.meanRadiusMoa, unitSystem) } ?: "—",
                        sub = bestPt?.let {
                            "${UnitFormatter.formatGroupSize(it.analysis.metrics.extremeSpreadIn, unitSystem)} ${t("common.es_short")} @ ${UnitFormatter.formatDistance(it.analysis.distanceYds.toDouble(), unitSystem)}"
                        } ?: "",
                        accent = RangeColors.SyncEmerald
                    )
                    KpiCard(
                        title = t("analytics.avg_mean_radius"),
                        value = UnitFormatter.formatAngle(summary.avgMeanRadiusMoa, unitSystem),
                        sub = "${UnitFormatter.formatGroupSize(summary.avgMeanRadiusIn, unitSystem)} ${t("common.avg_mr_short")}",
                        accent = RangeColors.TacticalOrange
                    )
                    KpiCard(
                        title = t("analytics.avg_ring_score"),
                        value = "${TargetAnalyzer.formatDecimal(summary.avgScorePercent, 1)}%",
                        sub = if (summary.targetCount == 1) {
                            t("analytics.targets_shots_one", summary.targetCount, summary.totalShots)
                        } else {
                            t("analytics.targets_shots", summary.targetCount, summary.totalShots)
                        },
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
                                text = t("analytics.by_firearm_comparison"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = t("analytics.tap_any_firearm_to_filter_analytics_to"),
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
                                                            text = row.firearmType.localizedLabel(locale),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = if (row.summary.targetCount == 1) {
                                                    t(
                                                        "analytics.firearm_row_stats_one",
                                                        row.summary.targetCount,
                                                        UnitFormatter.formatAngle(row.summary.avgMeanRadiusMoa, unitSystem),
                                                        UnitFormatter.formatGroupSize(row.summary.avgExtremeSpreadIn, unitSystem)
                                                    )
                                                } else {
                                                    t(
                                                        "analytics.firearm_row_stats_many",
                                                        row.summary.targetCount,
                                                        UnitFormatter.formatAngle(row.summary.avgMeanRadiusMoa, unitSystem),
                                                        UnitFormatter.formatGroupSize(row.summary.avgExtremeSpreadIn, unitSystem)
                                                    )
                                                },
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
                                            t("partner.show_fewer")
                                        } else {
                                            t("partner.show_all", firearmBreakdowns.size)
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
                    text = t("analytics.analyzed_targets", filteredPoints.size),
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
                                text = "${pt.sessionDate} • ${pt.firearmName} • ${UnitFormatter.formatDistance(pt.analysis.distanceYds.toDouble(), unitSystem)}",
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
                            text = "MR ${UnitFormatter.formatAngle(m.meanRadiusMoa, unitSystem)} (${UnitFormatter.formatGroupSize(m.meanRadiusIn, unitSystem)}) • ES ${UnitFormatter.formatAngle(m.extremeSpreadMoa, unitSystem)} (${UnitFormatter.formatGroupSize(m.extremeSpreadIn, unitSystem)}) • ${m.shotCount} shots",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "POI: ${TargetAnalyzer.formatPoiSummary(m, locale, unitSystem)}",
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
                            t("analytics.load_more_targets_remaining", step, remaining),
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
    val unitSystem = LocalMeasurementSystem.current
    val primaryValues = buckets.map { b ->
        when (metricMode) {
            ChartMetricMode.MOA -> UnitFormatter.angleValue(b.avgMeanRadiusMoa, unitSystem)
            ChartMetricMode.INCHES -> UnitFormatter.groupSizeValue(b.avgMeanRadiusIn, unitSystem)
            ChartMetricMode.SCORE -> b.avgRingScorePercent
        }
    }
    val secondaryValues = buckets.map { b ->
        when (metricMode) {
            ChartMetricMode.MOA -> UnitFormatter.angleValue(b.avgExtremeSpreadMoa, unitSystem)
            ChartMetricMode.INCHES -> UnitFormatter.groupSizeValue(b.avgExtremeSpreadIn, unitSystem)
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
        ChartMetricMode.MOA -> " ${UnitFormatter.angleUnitLabel(unitSystem)}"
        ChartMetricMode.INCHES -> if (unitSystem == ActiveUnitSystem.METRIC) " cm" else "\""
        ChartMetricMode.SCORE -> "%"
    }

    Card(
        modifier = Modifier.fillMaxWidth().testTag(TestTags.ANALYTICS_POI_CARD),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val locale = LocalAppLocale.current
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    t("analytics.accuracy_over_time_fmt", metricMode.localizedLabel(locale, unitSystem)),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (metricMode == ChartMetricMode.SCORE) t("analytics.higher_is_better") else t("analytics.lower_is_tighter"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Legend + optional Monthly Avg / Raw toggle when many targets exist
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (metricMode == ChartMetricMode.SCORE) {
                        LegendDot(RangeColors.SyncEmerald, t("analytics.ring_score"))
                    } else {
                        LegendDot(RangeColors.TacticalOrange, t("analytics.mean_radius_solid"))
                        LegendDot(RangeColors.SkyInfo, t("analytics.extreme_spread_dashed"))
                    }
                }
                if (showBucketToggle) {
                    FilterChip(
                        selected = isMonthlyBucketed,
                        onClick = onToggleBucketMode,
                        label = {
                            Text(
                                if (isMonthlyBucketed) {
                                    t("analytics.monthly_avg", buckets.size)
                                } else {
                                    t("analytics.all_points", totalRawPoints)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier.testTag(TestTags.ANALYTICS_BUCKET_TOGGLE)
                    )
                }
            }

            // Y-axis top / mid / bottom labels alongside Canvas
            Row(modifier = Modifier.fillMaxWidth().height(210.dp)) {
                Column(
                    modifier = Modifier.width(68.dp).fillMaxSize().padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End
                ) {
                    val midVal = (maxVal + minVal) / 2.0
                    Text("${TargetAnalyzer.formatDecimal(maxVal, 1)}$unitSuffix", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                    Text("${TargetAnalyzer.formatDecimal(midVal, 1)}$unitSuffix", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                    Text("${TargetAnalyzer.formatDecimal(minVal, 1)}$unitSuffix", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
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
                                "${activeBucket.label} • ${activeBucket.pointCount} ${t("common.targets_avg")}"
                            } else {
                                "${activePt.sessionDate} • ${activePt.firearmName} @ ${UnitFormatter.formatDistance(activePt.analysis.distanceYds.toDouble(), unitSystem)}"
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = "MR: ${UnitFormatter.formatAngle(activeBucket.avgMeanRadiusMoa, unitSystem)} (${UnitFormatter.formatGroupSize(activeBucket.avgMeanRadiusIn, unitSystem)}) • ES: ${UnitFormatter.formatAngle(activeBucket.avgExtremeSpreadMoa, unitSystem)} (${UnitFormatter.formatGroupSize(activeBucket.avgExtremeSpreadIn, unitSystem)}) • Score: ${TargetAnalyzer.formatDecimal(activeBucket.avgRingScorePercent, 1)}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { onInspectPoint(activePt) }) {
                        Text(t("analytics.inspect"))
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
    val locale = LocalAppLocale.current
    val unitSystem = LocalMeasurementSystem.current
    val compositeMetrics = remember(avgPoiXIn, avgPoiYIn, avgPoiXMoa, avgPoiYMoa) {
        TargetMetrics(
            poiOffsetXIn = avgPoiXIn,
            poiOffsetYIn = avgPoiYIn,
            poiOffsetXMoa = avgPoiXMoa,
            poiOffsetYMoa = avgPoiYMoa
        )
    }
    val coaching = remember(compositeMetrics, handedness, locale) {
        TargetAnalyzer.diagnosePoiCoaching(compositeMetrics, handedness, locale)
    }

    Card(
        modifier = Modifier.fillMaxWidth().testTag(TestTags.ANALYTICS_POI_CARD),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(t("analytics.composite_poi_diagnostic_12_splatterbu"), style = MaterialTheme.typography.titleMedium)
            Text(
                text = t("analytics.plots_each_analyzed_target_s_group_cen"),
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
                        Text(t("analytics.average_poi_offset"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = TargetAnalyzer.formatPoiSummary(compositeMetrics, locale, unitSystem),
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
                    t("analytics.rep_time_trend_seconds"),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = t("analytics.lower_is_faster"),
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
                    LegendDot(RangeColors.SyncEmerald, t("analytics.best_rep_solid"))
                    LegendDot(RangeColors.SkyInfo, t("analytics.avg_rep_dashed"))
                }
                if (showBucketToggle) {
                    FilterChip(
                        selected = isMonthlyBucketed,
                        onClick = onToggleBucketMode,
                        label = {
                            Text(
                                if (isMonthlyBucketed) {
                                    t("analytics.monthly_avg", buckets.size)
                                } else {
                                    t("analytics.all_strings", totalRawPoints)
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
                                t("analytics.strings_2", selBucket.fullDateLabel, selBucket.pointCount)
                            } else {
                                "${selBucket.fullDateLabel} • ${DryFireTimerEngine.localizedDrillName(selBucket.representative.drillName, LocalAppLocale.current)} (${selBucket.representative.firearmName})"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = t("analytics.best_s_avg_s", DryFireTimerEngine.formatSeconds(selBucket.bestTimeSec), DryFireTimerEngine.formatSeconds(selBucket.avgTimeSec)) + (selBucket.parTimeSec?.let { " • Par ${DryFireTimerEngine.formatSeconds(it)}s" } ?: ""),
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
