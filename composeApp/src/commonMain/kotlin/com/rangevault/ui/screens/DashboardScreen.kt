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
import com.rangevault.domain.PartnerShop
import com.rangevault.domain.PartnerShopCatalog
import com.rangevault.domain.RangeLocationUtils
import com.rangevault.domain.RoundCountCalculator
import com.rangevault.domain.SessionHistoryHelper
import com.rangevault.domain.SessionMonthGroup
import com.rangevault.domain.ShooterHandedness
import com.rangevault.domain.TargetAnalyzer
import com.rangevault.i18n.LocalIsSpanish
import com.rangevault.i18n.localizedLabel
import com.rangevault.i18n.tr
import com.rangevault.model.Firearm
import com.rangevault.model.PhotoUploadStatus
import com.rangevault.model.Session
import com.rangevault.model.SessionPhoto
import com.rangevault.model.SessionType
import com.rangevault.platform.PlatformBridge
import com.rangevault.state.RangeVaultUiState
import com.rangevault.ui.TestTags
import com.rangevault.ui.enableTestTagsAsResourceId
import com.rangevault.ui.components.GunsmithMilestoneCard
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
                                text = tr("Dry-Fire Par Timer", "Temporizador de tiro en seco"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = RangeColors.SkyInfo
                            )
                            Text(
                                text = tr("Mic click stop • Par beep • Logs to Home", "Detección de clic • Tiempo Par • Guarda en Casa"),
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
                        Text(tr("Open", "Abrir"), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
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
                    text = tr("Recent Sessions", "Sesiones recientes"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                TextButton(
                    onClick = onOpenSessionsLog,
                    modifier = Modifier.testTag(TestTags.DASH_SEE_ALL_SESSIONS_BTN)
                ) {
                    Text(
                        text = if (state.sessions.isNotEmpty()) {
                            tr("See All (${state.sessions.size}) →", "Ver todas (${state.sessions.size}) →")
                        } else {
                            tr("Open Log →", "Ver registro →")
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
                            text = tr(
                                "No sessions logged yet. Tap + Log Session to record your visit.",
                                "Aún no hay sesiones registradas. Toca + Registrar para guardar tu visita."
                            ),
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
                                text = tr("Have a spreadsheet? Import CSV", "¿Tienes una hoja de cálculo? Importar CSV"),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        } else {
            items(recentSessions, key = { "recent-${it.id}" }) { session ->
                SessionListCard(session = session, onClick = { onSessionClick(session) })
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
                    text = tr("Active Firearms (${activeFirearms.size})", "Armas activas (${activeFirearms.size})"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                val totalLifetime = state.firearms.sumOf { it.lifetimeRounds }
                Text(
                    text = tr(
                        "${formatNumber(totalLifetime)} total lifetime rds",
                        "${formatNumber(totalLifetime)} disparos totales"
                    ),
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
                        text = tr(
                            "No active firearms yet. Add your firearms in the Firearms tab or import a CSV.",
                            "Aún no tienes armas activas. Agrega tus armas en la pestaña Armas o importa un CSV."
                        ),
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
                                tr("Show fewer firearms", "Mostrar menos armas")
                            } else {
                                tr(
                                    "Show all ${activeFirearms.size} active firearms (+${activeFirearms.size - 4} more)",
                                    "Mostrar todas las ${activeFirearms.size} armas activas (+${activeFirearms.size - 4} más)"
                                )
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
                            text = tr("LIVE RANGE VISIT", "VISITA ACTIVA AL CAMPO"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = session.location ?: tr("Shooting Range", "Campo de tiro"),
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
                text = tr(
                    "Clock started on arrival and stops automatically when you leave the range geofence. Tap below to add rounds, ammo, or target photos.",
                    "El reloj inició al llegar y se detiene automáticamente al salir del radio del campo. Toca abajo para agregar disparos, munición o fotos."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onAddDetails,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(tr("Add Details / Photos", "Agregar detalles / fotos"), fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onStopClock,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(tr("Stop Clock", "Detener"))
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
                text = tr("Activity & Progress Rollups", "Resumen de actividad y progreso"),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                RollupColumn(title = tr("Rolling 30 Days", "Últimos 30 días"), counts = rolling30, modifier = Modifier.weight(1f))
                RollupColumn(title = tr("Year-to-Date", "Este año"), counts = ytd, modifier = Modifier.weight(1f))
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
                text = tr("${formatNumber(counts.totalRounds)} rds", "${formatNumber(counts.totalRounds)} disp."),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(tr("Live: ${counts.liveFire}", "Real: ${counts.liveFire}"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(tr("Dry: ${counts.dryFire}", "Seco: ${counts.dryFire}"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(tr("Class: ${counts.classes}", "Clase: ${counts.classes}"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(tr("Match: ${counts.matches}", "Comp: ${counts.matches}"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                    text = tr("DEFAULT", "PRINCIPAL"),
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
                                    text = tr("RENTED / BORROWED", "RENTADA / PRESTADA"),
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
                            tr("rounds fired", "disparos")
                        } else {
                            tr("lifetime rds", "disp. totales")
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
                                    contentDescription = "Cleaning alert",
                                    tint = healthColor,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            val statusTag = when (health.status) {
                                CleaningHealthStatus.DUE -> tr("Cleaning Due (${health.percent}%)", "Requiere limpieza (${health.percent}%)")
                                CleaningHealthStatus.WARNING -> tr("Clean Soon (${health.percent}%)", "Limpiar pronto (${health.percent}%)")
                                CleaningHealthStatus.OK -> tr("Cleaning Health", "Estado de limpieza")
                            }
                            Text(
                                text = statusTag,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (health.status == CleaningHealthStatus.OK) MaterialTheme.colorScheme.onSurfaceVariant else healthColor
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = tr("${health.roundsSinceCleaning} / ${health.cleaningIntervalRounds} rds", "${health.roundsSinceCleaning} / ${health.cleaningIntervalRounds} disp."),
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
                                        text = tr("Log Clean", "Limpiada"),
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
                                text = tr(
                                    "Need a deep clean? → ${preferredShop.name}",
                                    "¿Necesitas limpieza profunda? → ${preferredShop.name}"
                                ),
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
    onClick: () -> Unit
) {
    val isEs = LocalIsSpanish.current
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
                            text = session.sessionType.localizedLabel(isEs),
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
                        tr("${session.totalRounds} rds", "${session.totalRounds} disp.")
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
            if (drillCount > 0 || photoCount > 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (drillCount > 0) {
                        Text(
                            text = tr(
                                "$drillCount ${if (drillCount == 1) "drill" else "drills"}",
                                "$drillCount ${if (drillCount == 1) "ejercicio" else "ejercicios"}"
                            ),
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
                        val photoLabel = tr(
                            if (pending > 0) "$photoCount target ${if (photoCount == 1) "photo" else "photos"} ($pending queued)" else "$photoCount target ${if (photoCount == 1) "photo" else "photos"}",
                            if (pending > 0) "$photoCount ${if (photoCount == 1) "foto de blanco" else "fotos de blancos"} ($pending en cola)" else "$photoCount ${if (photoCount == 1) "foto de blanco" else "fotos de blancos"}"
                        )
                        Text(
                            text = photoLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (pending > 0) RangeColors.TacticalAmber else RangeColors.SyncEmerald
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
    handedness: ShooterHandedness = ShooterHandedness.RIGHT,
    onSelectHandedness: (ShooterHandedness) -> Unit = {},
    onLoadPhotoBlob: (photoId: String, onLoaded: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val isEs = LocalIsSpanish.current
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
                Text("${session.sessionType.localizedLabel(isEs)} • ${session.sessionDate}")
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val meta = listOfNotNull(
                    session.location,
                    session.instructorOrOrg,
                    session.durationMinutes?.let { "$it min" }
                ).joinToString(" • ")
                if (meta.isNotBlank()) {
                    Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                    text = tr("${entry.roundsFired} rds", "${entry.roundsFired} disp."),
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
                            Text(tr("Ammo: $ammo", "Munición: $ammo"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        entry.drills.forEach { drill ->
                            val metrics = listOfNotNull(
                                drill.distanceYds?.let { "${it}yd" },
                                drill.parTimeSec?.let { "Par ${it}s" },
                                drill.firstShotSec?.let { tr("1st ${it}s", "1.º ${it}s") },
                                drill.bestTimeSec?.let { tr("Best ${it}s", "Mejor ${it}s") }
                            ).joinToString(" • ")
                            Text(
                                text = "• ${drill.name}" + (if (metrics.isNotBlank()) " ($metrics)" else "") +
                                    (drill.scoreOrNotes?.let { " — $it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                if (session.photos.isNotEmpty()) {
                    HorizontalDivider()
                    Text(tr("Analyzed Targets & Photos (${session.photos.size})", "Blancos analizados y fotos (${session.photos.size})"), style = MaterialTheme.typography.labelLarge)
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
                                                photo.distanceYds?.let { "${it} yds" },
                                                photo.caption ?: analysis?.preset?.localizedLabel(isEs) ?: tr("Target photo", "Foto de blanco")
                                            ).joinToString(" — "),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Text(
                                        text = tr("Inspect", "Ver"),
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
                                        text = tr(
                                            "${m.shotCount} shots • ${TargetAnalyzer.formatDecimal(m.meanRadiusMoa)} MOA MR • ${TargetAnalyzer.formatDecimal(m.extremeSpreadIn)}\" ES • ${TargetAnalyzer.formatDecimal(m.ringScorePercent, 1)}%",
                                            "${m.shotCount} tiros • ${TargetAnalyzer.formatDecimal(m.meanRadiusMoa)} MOA RM • ${TargetAnalyzer.formatDecimal(m.extremeSpreadIn)}\" DM • ${TargetAnalyzer.formatDecimal(m.ringScorePercent, 1)}%"
                                        ),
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
                    Text(tr("Takeaways & Notes", "Aprendizajes y notas"), style = MaterialTheme.typography.labelLarge)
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
                Text(tr("Edit", "Editar"))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag(TestTags.SESSION_DETAIL_DELETE_BTN)
                ) {
                    Text(tr("Delete", "Eliminar"))
                }
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag(TestTags.SESSION_DETAIL_CLOSE_BTN)
                ) {
                    Text(tr("Close", "Cerrar"))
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
    isEs: Boolean,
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
                text = SessionHistoryHelper.localizedMonthYear(group.year, group.month, isEs),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val metricPart = when {
                    group.totalRounds > 0 -> "${formatNumber(group.totalRounds)} rds"
                    group.totalDryFireMinutes > 0 -> "${group.totalDryFireMinutes} min"
                    else -> ""
                }
                val countLabel = if (group.sessions.size == 1) {
                    tr("1 session", "1 sesión")
                } else {
                    tr("${group.sessions.size} sessions", "${group.sessions.size} sesiones")
                }
                Text(
                    text = if (metricPart.isNotEmpty()) "$countLabel • $metricPart" else countLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    imageVector = if (isCollapsed) RangeIcons.ChevronDown else RangeIcons.ChevronUp,
                    contentDescription = if (isCollapsed) tr("Expand", "Expandir") else tr("Collapse", "Contraer"),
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
