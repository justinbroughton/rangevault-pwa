package com.rangevault.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rangevault.domain.ActivityCounts
import com.rangevault.domain.CleaningHealthStatus
import com.rangevault.domain.DryFireTimerEngine
import com.rangevault.domain.LocalMeasurementSystem
import com.rangevault.domain.PartnerShop
import com.rangevault.domain.PartnerShopCatalog
import com.rangevault.domain.RangeLocationUtils
import com.rangevault.domain.UnitFormatter
import com.rangevault.domain.RoundCountCalculator
import com.rangevault.domain.AmmoInventoryEngine
import com.rangevault.domain.SessionHistoryHelper
import com.rangevault.domain.SessionMonthGroup
import com.rangevault.domain.ShooterHandedness
import com.rangevault.domain.TargetAnalyzer
import com.rangevault.i18n.AppLocale
import com.rangevault.i18n.LocalAppLocale
import com.rangevault.i18n.localizedLabel
import com.rangevault.i18n.t
import com.rangevault.model.Firearm
import com.rangevault.model.PhotoUploadStatus
import com.rangevault.model.Session
import com.rangevault.model.SessionPhoto
import com.rangevault.model.SessionType
import com.rangevault.platform.PlatformBridge
import com.rangevault.state.RangeVaultUiState
import com.rangevault.ui.TestTags
import com.rangevault.ui.enableTestTagsAsResourceId
import com.rangevault.ui.components.AmmoRotationReminderCard
import com.rangevault.ui.components.GunsmithMilestoneCard
import com.rangevault.ui.components.LowAmmoReminderCard
import com.rangevault.ui.components.TargetAnalyzerDialog
import com.rangevault.ui.icons.RangeIcons
import com.rangevault.ui.theme.RangeColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    state: RangeVaultUiState,
    onSelectFirearmFilter: (String?) -> Unit,
    onSessionClick: (Session) -> Unit,
    onEditSession: (Session) -> Unit,
    onFinishActiveVisit: (String) -> Unit = {},
    onQuickLogCleaning: (Firearm) -> Unit,
    onOpenDryFireTimer: () -> Unit = {},
    onOpenSessionsLog: () -> Unit = {},
    onOpenCsvImport: () -> Unit = {},
    onOpenFirearmMaintenance: (String) -> Unit = {},
    onOpenAmmoRestock: (String) -> Unit = {},
    onDismissAmmoAlert: (String) -> Unit = {},
    onDismissAmmoRotationAlert: (String, String) -> Unit = { _, _ -> },
    onOpenExternalUrl: (String) -> Unit = { PlatformBridge.openExternalUrl(it) },
    onDismissMilestones: (List<String>) -> Unit = {}
) {
    val activeFirearms = state.firearms.filter { it.isActive }
    val preferredShop = state.partnerPreference.preferredShop
    val milestoneAlerts = remember(
        state.firearms,
        state.partnerPreference.dismissedMilestones,
        preferredShop,
        state.dismissedMilestoneThisSession
    ) {
        if (preferredShop == null || state.dismissedMilestoneThisSession) emptyList()
        else PartnerShopCatalog.activeMilestones(state.firearms, state.partnerPreference.dismissedMilestones)
    }
    var showAllFirearms by remember { mutableStateOf(false) }

    val recentSessions = remember(state.sessions) {
        state.sessions.take(3)
    }
    val visibleFirearms = if (showAllFirearms || activeFirearms.size <= 4) {
        activeFirearms
    } else {
        activeFirearms.take(4)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Active Auto-Timed Range Visit Banner
        state.activeVisitSession?.let { activeVisit ->
            item(key = "active-visit-${activeVisit.id}") {
                ActiveRangeVisitBanner(
                    session = activeVisit,
                    onAddDetails = { onEditSession(activeVisit) },
                    onStopClock = { onFinishActiveVisit(activeVisit.id) }
                )
            }
        }

        // High-Mileage Gunsmithing Milestone Card (combined when multiple firearms qualify)
        if (preferredShop != null && milestoneAlerts.isNotEmpty()) {
            item(key = "milestone-${milestoneAlerts.joinToString(",") { it.key }}") {
                GunsmithMilestoneCard(
                    alerts = milestoneAlerts,
                    shop = preferredShop,
                    onContactShop = {
                        val target = preferredShop.website ?: preferredShop.effectiveMapsUrl() ?: preferredShop.telUrl()
                        if (target != null) onOpenExternalUrl(target)
                    },
                    onLogService = { gun -> onOpenFirearmMaintenance(gun.id) },
                    onDismissAll = { onDismissMilestones(milestoneAlerts.map { it.key }) }
                )
            }
        }

        // Low-Stock Ammo Reminder Card
        state.ammoBuckets.firstOrNull { it.shouldShowHomeAlert }?.let { lowBucket ->
            item(key = "low-ammo-${lowBucket.id}") {
                LowAmmoReminderCard(
                    bucket = lowBucket,
                    onRestock = { onOpenAmmoRestock(lowBucket.id) },
                    onDismiss = { onDismissAmmoAlert(lowBucket.id) }
                )
            }
        }

        // Aging / Rotation Ammo Reminder Card (e.g., Defense batches older than 12 months)
        val todayIso = PlatformBridge.todayIsoDate()
        state.ammoBuckets.firstNotNullOfOrNull { AmmoInventoryEngine.shouldShowRotationHomeAlert(it, todayIso) }?.let { due ->
            item(key = "rotate-ammo-${due.bucket.id}-${due.purchase.id}") {
                AmmoRotationReminderCard(
                    due = due,
                    onRestock = { onOpenAmmoRestock(due.bucket.id) },
                    onDismiss = { onDismissAmmoRotationAlert(due.bucket.id, due.purchase.id) }
                )
            }
        }

        // Activity & Progress Rollups
        item {
            ActivityRollupsCard(
                rolling30 = state.rollups.rolling30Days,
                ytd = state.rollups.yearToDate
            )
        }

        // Quick-Launch Dry-Fire Par Timer Bar
        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = RangeColors.SkyInfo.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, RangeColors.SkyInfo.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenDryFireTimer)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = RangeIcons.Timer,
                            contentDescription = null,
                            tint = RangeColors.SkyInfo,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = t("dryfire.dry_fire_par_timer_2"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = RangeColors.SkyInfo
                            )
                            Text(
                                text = t("dash.mic_click_stop_par_beep_logs_to_home"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenDryFireTimer,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag(TestTags.DASH_DRY_FIRE_TIMER_BTN)
                    ) {
                        Text(t("dash.open"), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // Recent Sessions Preview (latest 3) right below Dry-Fire Par Timer
        item(key = "recent-sessions-header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = t("dash.recent_sessions"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                TextButton(
                    onClick = onOpenSessionsLog,
                    modifier = Modifier.testTag(TestTags.DASH_SEE_ALL_SESSIONS_BTN)
                ) {
                    Text(
                        text = if (state.sessions.isNotEmpty()) {
                            t("dash.see_all", state.sessions.size)
                        } else {
                            t("dash.open_log")
                        },
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        if (recentSessions.isEmpty()) {
            item(key = "recent-sessions-empty") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = t("dash.no_sessions_logged_yet_tap_log_session"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = onOpenCsvImport,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag(TestTags.DASH_IMPORT_CSV_BTN)
                        ) {
                            Icon(RangeIcons.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = t("dash.have_a_spreadsheet_import_csv"),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        } else {
            items(recentSessions, key = { "recent-${it.id}" }) { session ->
                SessionListCard(
                    session = session,
                    ammoBuckets = state.ammoBuckets,
                    ranges = state.ranges,
                    onClick = { onSessionClick(session) }
                )
            }
        }

        // Per-Firearm Summary Cards Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = t("dash.active_firearms", activeFirearms.size),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                val totalLifetime = state.firearms.sumOf { it.lifetimeRounds }
                Text(
                    text = t("dash.total_lifetime_rds", formatNumber(totalLifetime)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (activeFirearms.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Text(
                        text = t("dash.no_active_firearms_yet_add_your_firear"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(visibleFirearms, key = { it.id }) { firearm ->
                FirearmSummaryCard(
                    firearm = firearm,
                    preferredShop = preferredShop,
                    isSelectedFilter = state.selectedFirearmFilterId == firearm.id,
                    onClick = {
                        onSelectFirearmFilter(if (state.selectedFirearmFilterId == firearm.id) null else firearm.id)
                    },
                    onQuickClean = { onQuickLogCleaning(firearm) },
                    onOpenExternalUrl = onOpenExternalUrl
                )
            }
            if (activeFirearms.size > 4) {
                item(key = "toggle-all-firearms") {
                    TextButton(
                        onClick = { showAllFirearms = !showAllFirearms },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (showAllFirearms) {
                                t("dash.show_fewer_firearms")
                            } else {
                                t("dash.show_all_active_firearms_more", activeFirearms.size, activeFirearms.size - 4)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ActiveRangeVisitBanner(
    session: Session,
    onAddDetails: () -> Unit,
    onStopClock: () -> Unit
) {
    var elapsedMinutes by remember(session.id, session.startedAt) {
        mutableStateOf(RangeLocationUtils.computeElapsedMinutes(session.startedAt, PlatformBridge.nowIsoTimestamp()))
    }
    LaunchedEffect(session.id, session.startedAt) {
        while (true) {
            elapsedMinutes = RangeLocationUtils.computeElapsedMinutes(session.startedAt, PlatformBridge.nowIsoTimestamp())
            delay(15_000L)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = RangeIcons.MapPin,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = t("dash.live_range_visit"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = session.location ?: t("dash.shooting_range"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Text(
                        text = "${elapsedMinutes} min",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            Text(
                text = t("dash.clock_started_on_arrival_and_stops_aut"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onAddDetails,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(t("dash.add_details_photos"), fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onStopClock,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(t("dash.stop_clock"))
                }
            }
        }
    }
}

@Composable
private fun ActivityRollupsCard(
    rolling30: ActivityCounts,
    ytd: ActivityCounts
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = t("dash.activity_progress_rollups"),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                RollupColumn(title = t("dash.rolling_30_days"), counts = rolling30, modifier = Modifier.weight(1f))
                RollupColumn(title = t("dash.year_to_date"), counts = ytd, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun RollupColumn(
    title: String,
    counts: ActivityCounts,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = t("dash.rds", formatNumber(counts.totalRounds)),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(t("dash.live", counts.liveFire), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(t("dash.dry", counts.dryFire), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(t("dash.class", counts.classes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(t("dash.match", counts.matches), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (counts.totalSpend > 0.0) {
                Text(
                    text = t("dash.spend", com.rangevault.domain.AmmoInventoryEngine.formatMoney(counts.totalSpend)),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = RangeColors.SyncEmerald
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FirearmSummaryCard(
    firearm: Firearm,
    preferredShop: PartnerShop? = null,
    isSelectedFilter: Boolean,
    onClick: () -> Unit,
    onQuickClean: () -> Unit,
    onOpenExternalUrl: (String) -> Unit = {}
) {
    val health = RoundCountCalculator.cleaningHealth(firearm)
    val healthColor = when (health.status) {
        CleaningHealthStatus.DUE -> RangeColors.AlertCrimson
        CleaningHealthStatus.WARNING -> RangeColors.TacticalAmber
        CleaningHealthStatus.OK -> RangeColors.SyncEmerald
    }
    val borderColor = if (isSelectedFilter) {
        MaterialTheme.colorScheme.primary
    } else if (!firearm.isBorrowedOrRented && health.status == CleaningHealthStatus.DUE) {
        RangeColors.AlertCrimson.copy(alpha = 0.6f)
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
    }

    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(if (isSelectedFilter) 2.dp else 1.dp, borderColor)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = firearm.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = firearm.caliber,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (firearm.isDefault && firearm.isActive) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                            ) {
                                Text(
                                    text = t("dash.default"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (firearm.isBorrowedOrRented) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = RangeColors.SkyInfo.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, RangeColors.SkyInfo.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = t("dash.rented_borrowed"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = RangeColors.SkyInfo,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    val subtitle = listOfNotNull(firearm.manufacturer, firearm.model)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = formatNumber(firearm.lifetimeRounds),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (firearm.isBorrowedOrRented) {
                            t("dash.rounds_fired")
                        } else {
                            t("dash.lifetime_rds")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!firearm.isBorrowedOrRented) {
                // Active Gear Chips
                val gearChips = firearm.attachmentsConfig.activeChips()
                if (gearChips.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        gearChips.forEach { (k, v) ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
                            ) {
                                Text(
                                    text = "$k: $v",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                // Cleaning Health Bar
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (health.status != CleaningHealthStatus.OK) {
                                Icon(
                                    imageVector = RangeIcons.Warning,
                                    contentDescription = t("dash.cleaning_alert"),
                                    tint = healthColor,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            val statusTag = when (health.status) {
                                CleaningHealthStatus.DUE -> t("dash.cleaning_due", health.percent)
                                CleaningHealthStatus.WARNING -> t("dash.clean_soon", health.percent)
                                CleaningHealthStatus.OK -> t("dash.cleaning_health")
                            }
                            Text(
                                text = statusTag,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (health.status == CleaningHealthStatus.OK) MaterialTheme.colorScheme.onSurfaceVariant else healthColor
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = t("dash.rds_2", health.roundsSinceCleaning, health.cleaningIntervalRounds),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = healthColor
                            )
                            if (health.status != CleaningHealthStatus.OK) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = healthColor.copy(alpha = 0.16f),
                                    modifier = Modifier.clickable(onClick = onQuickClean)
                                ) {
                                    Text(
                                        text = t("dash.log_clean"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = healthColor,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                    LinearProgressIndicator(
                        progress = { health.progress },
                        modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                        color = healthColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                    if (health.status == CleaningHealthStatus.DUE && preferredShop != null) {
                        val shopTarget = preferredShop.website ?: preferredShop.effectiveMapsUrl() ?: preferredShop.telUrl()
                        if (shopTarget != null) {
                            Text(
                                text = t("dash.need_a_deep_clean", preferredShop.name),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .clickable { onOpenExternalUrl(shopTarget) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SessionListCard(
    session: Session,
    ammoBuckets: List<com.rangevault.model.AmmoBucket> = emptyList(),
    ranges: List<com.rangevault.model.RangeLocation> = emptyList(),
    onClick: () -> Unit
) {
    val locale = LocalAppLocale.current
    val badgeColor = sessionTypeColor(session.sessionType)
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeColor.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = session.sessionType.localizedLabel(locale),
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = session.sessionDate,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = if (session.sessionType == SessionType.DRY_FIRE) {
                        "${session.durationMinutes ?: 0} min"
                    } else {
                        t("dash.rds", session.totalRounds)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            val placeLine = listOfNotNull(session.location, session.instructorOrOrg)
                .filter { it.isNotBlank() }
                .joinToString(" • ")
            if (placeLine.isNotBlank()) {
                Text(
                    text = placeLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Pistols + Drills summary
            val gunsText = session.firearmEntries.joinToString("  •  ") { e ->
                if (session.sessionType == SessionType.DRY_FIRE) e.firearmNameSnapshot
                else "${e.firearmNameSnapshot} (${e.roundsFired})"
            }
            if (gunsText.isNotBlank()) {
                Text(
                    text = gunsText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            val drillCount = session.firearmEntries.sumOf { it.drills.size }
            val photoCount = session.photos.size
            val bucketsById = remember(ammoBuckets) { ammoBuckets.associateBy { it.id } }
            val rangesById = remember(ranges) { ranges.associateBy { it.id } }
            val rangesByName = remember(ranges) { ranges.associateBy { it.name.trim().lowercase() } }
            val totalCost = RoundCountCalculator.sessionTotalCost(session, bucketsById, rangesById, rangesByName)?.takeIf { it > 0.0 }
            if (drillCount > 0 || photoCount > 0 || totalCost != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (drillCount > 0) {
                        Text(
                            text = if (drillCount == 1) t("dash.drill_one", drillCount) else t("dash.drill_many", drillCount),
                            style = MaterialTheme.typography.labelSmall,
                            color = RangeColors.SkyInfo
                        )
                    }
                    if (photoCount > 0) {
                        val pending = session.photos.count {
                            it.uploadStatus != PhotoUploadStatus.UPLOADED &&
                                it.thumbnailDataUrl.isNullOrBlank() &&
                                !it.hasPhotoBlob
                        }
                        val photoLabel = if (pending > 0) {
                            if (photoCount == 1) t("dash.photo_queued_one", photoCount, pending)
                            else t("dash.photo_queued_many", photoCount, pending)
                        } else {
                            if (photoCount == 1) t("dash.photo_one", photoCount)
                            else t("dash.photo_many", photoCount)
                        }
                        Text(
                            text = photoLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (pending > 0) RangeColors.TacticalAmber else RangeColors.SyncEmerald
                        )
                    }
                    if (totalCost != null) {
                        Text(
                            text = com.rangevault.domain.AmmoInventoryEngine.formatMoney(totalCost),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = RangeColors.SyncEmerald
                        )
                    }
                }
            }

            session.notes?.takeIf { it.isNotBlank() }?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun SessionDetailDialog(
    session: Session,
    firearms: List<Firearm>,
    ammoBuckets: List<com.rangevault.model.AmmoBucket> = emptyList(),
    ranges: List<com.rangevault.model.RangeLocation> = emptyList(),
    handedness: ShooterHandedness = ShooterHandedness.RIGHT,
    onSelectHandedness: (ShooterHandedness) -> Unit = {},
    onLoadPhotoBlob: (photoId: String, onLoaded: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val locale = LocalAppLocale.current
    var inspectingPhoto by remember { mutableStateOf<SessionPhoto?>(null) }

    AlertDialog(
        modifier = Modifier.enableTestTagsAsResourceId(),
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${session.sessionType.localizedLabel(locale)} • ${session.sessionDate}")
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val unitSystem = LocalMeasurementSystem.current
                val meta = listOfNotNull(
                    session.location,
                    session.instructorOrOrg,
                    session.durationMinutes?.let { "$it min" }
                ).joinToString(" • ")
                if (meta.isNotBlank()) {
                    Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                val detailBucketsById = remember(ammoBuckets) { ammoBuckets.associateBy { it.id } }
                val detailRangesById = remember(ranges) { ranges.associateBy { it.id } }
                val detailRangesByName = remember(ranges) { ranges.associateBy { it.name.trim().lowercase() } }
                val detailRangeCost = RoundCountCalculator.sessionRangeCost(session, detailRangesById, detailRangesByName)
                val detailAmmoCost = RoundCountCalculator.sessionAmmoCost(session, detailBucketsById)
                val detailTotalCost = RoundCountCalculator.sessionTotalCost(session, detailBucketsById, detailRangesById, detailRangesByName)
                if (detailTotalCost != null && detailTotalCost > 0.0) {
                    val costParts = buildList {
                        detailRangeCost?.takeIf { it > 0.0 }?.let {
                            add(t("session.cost_range_part", com.rangevault.domain.AmmoInventoryEngine.formatMoney(it)))
                        }
                        detailAmmoCost?.takeIf { it > 0.0 }?.let {
                            add(t("session.cost_ammo_part", com.rangevault.domain.AmmoInventoryEngine.formatMoney(it)))
                        }
                    }.joinToString(" • ")
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = RangeColors.SyncEmerald.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, RangeColors.SyncEmerald.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (costParts.isNotBlank()) costParts else t("session.cost_label"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Text(
                                text = t("session.cost_total", com.rangevault.domain.AmmoInventoryEngine.formatMoney(detailTotalCost)),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = RangeColors.SyncEmerald
                            )
                        }
                    }
                }

                HorizontalDivider()

                session.firearmEntries.forEach { entry ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = entry.firearmNameSnapshot,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            if (session.sessionType != SessionType.DRY_FIRE) {
                                Text(
                                    text = t("dash.rds", entry.roundsFired),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        val ammo = listOfNotNull(
                            entry.ammoGrain?.let { "${it}gr" },
                            entry.ammoType,
                            entry.ammoBrand
                        ).joinToString(" ")
                        if (ammo.isNotBlank()) {
                            Text(t("dash.ammo", ammo), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        entry.drills.forEach { drill ->
                            val metrics = listOfNotNull(
                                drill.distanceYds?.let { UnitFormatter.formatDistance(it.toDouble(), unitSystem) },
                                drill.parTimeSec?.let { "Par ${it}s" },
                                drill.firstShotSec?.let { t("dash.1st_s", it) },
                                drill.bestTimeSec?.let { t("analytics.best_s", it) }
                            ).joinToString(" • ")
                            Text(
                                text = "• ${DryFireTimerEngine.localizedDrillName(drill.name, LocalAppLocale.current)}" + (if (metrics.isNotBlank()) " ($metrics)" else "") +
                                    (drill.scoreOrNotes?.let { " — $it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                if (session.photos.isNotEmpty()) {
                    HorizontalDivider()
                    Text(t("dash.analyzed_targets_photos", session.photos.size), style = MaterialTheme.typography.labelLarge)
                    session.photos.forEach { photo ->
                        val analysis = photo.analysis
                        val resolvedGunName = (photo.firearmId ?: session.firearmIds.firstOrNull())?.let { id ->
                            firearms.firstOrNull { it.id == id }?.name
                                ?: session.firearmEntries.firstOrNull { it.firearmId == id }?.firearmNameSnapshot
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth().clickable { inspectingPhoto = photo }
                        ) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        if (!resolvedGunName.isNullOrBlank()) {
                                            Surface(
                                                shape = RoundedCornerShape(5.dp),
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                            ) {
                                                Text(
                                                    text = resolvedGunName,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = listOfNotNull(
                                                photo.distanceYds?.let { UnitFormatter.formatDistance(it.toDouble(), unitSystem) },
                                                photo.caption ?: analysis?.preset?.localizedLabel(locale) ?: t("dash.target_photo")
                                            ).joinToString(" — "),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Text(
                                        text = t("analytics.inspect"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                if (analysis != null && analysis.metrics.shotCount > 0) {
                                    val m = analysis.metrics
                                    Text(
                                        text = "${m.shotCount} • MR ${UnitFormatter.formatAngle(m.meanRadiusMoa, unitSystem)} • ES ${UnitFormatter.formatGroupSize(m.extremeSpreadIn, unitSystem)} • ${TargetAnalyzer.formatDecimal(m.ringScorePercent, 1)}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = RangeColors.SyncEmerald
                                    )
                                }
                            }
                        }
                    }
                }

                session.notes?.takeIf { it.isNotBlank() }?.let { notes ->
                    HorizontalDivider()
                    Text(t("dash.takeaways_notes"), style = MaterialTheme.typography.labelLarge)
                    Text(notes, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onEdit,
                modifier = Modifier.testTag(TestTags.SESSION_DETAIL_EDIT_BTN)
            ) {
                Icon(RangeIcons.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(t("dash.edit"))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag(TestTags.SESSION_DETAIL_DELETE_BTN)
                ) {
                    Text(t("dash.delete"))
                }
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag(TestTags.SESSION_DETAIL_CLOSE_BTN)
                ) {
                    Text(t("dryfire.close"))
                }
            }
        }
    )

    inspectingPhoto?.let { photo ->
        TargetAnalyzerDialog(
            photo = photo,
            firearms = firearms,
            readOnly = true,
            handedness = handedness,
            onSelectHandedness = onSelectHandedness,
            onLoadPhotoBlob = onLoadPhotoBlob,
            onDismiss = { inspectingPhoto = null },
            onSave = { inspectingPhoto = null }
        )
    }
}

@Composable
internal fun MonthSectionHeader(
    group: SessionMonthGroup,
    isCollapsed: Boolean,
    locale: AppLocale,
    onToggle: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .testTag(TestTags.dashMonthHeader(group.monthKey))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = SessionHistoryHelper.localizedMonthYear(group.year, group.month, locale),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val metricPart = when {
                    group.totalRounds > 0 -> "${formatNumber(group.totalRounds)} ${t("common.rds_short")}"
                    group.totalDryFireMinutes > 0 -> "${group.totalDryFireMinutes} min"
                    else -> ""
                }
                val countLabel = if (group.sessions.size == 1) {
                    t("dash.1_session")
                } else {
                    t("dash.sessions", group.sessions.size)
                }
                Text(
                    text = if (metricPart.isNotEmpty()) "$countLabel • $metricPart" else countLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    imageVector = if (isCollapsed) RangeIcons.ChevronDown else RangeIcons.ChevronUp,
                    contentDescription = if (isCollapsed) t("dash.expand") else t("dash.collapse"),
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

fun sessionTypeColor(type: SessionType): Color = when (type) {
    SessionType.LIVE_FIRE -> RangeColors.TacticalOrange
    SessionType.DRY_FIRE -> RangeColors.SkyInfo
    SessionType.CLASS -> RangeColors.TacticalAmber
    SessionType.MATCH -> RangeColors.PurpleMatch
}

fun formatNumber(value: Int): String {
    val s = value.toString()
    if (s.length <= 3) return s
    val sb = StringBuilder()
    var count = 0
    for (i in s.length - 1 downTo 0) {
        sb.append(s[i])
        count++
        if (count % 3 == 0 && i != 0 && s[i - 1] != '-') sb.append(',')
    }
    return sb.reverse().toString()
}
