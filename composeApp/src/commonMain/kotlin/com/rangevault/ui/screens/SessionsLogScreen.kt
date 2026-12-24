package com.rangevault.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rangevault.domain.SessionHistoryHelper
import com.rangevault.i18n.LocalIsSpanish
import com.rangevault.i18n.localizedLabel
import com.rangevault.i18n.tr
import com.rangevault.model.Session
import com.rangevault.model.SessionType
import com.rangevault.state.RangeVaultUiState
import com.rangevault.ui.TestTags
import com.rangevault.ui.icons.RangeIcons
import com.rangevault.ui.theme.RangeColors

@Composable
fun SessionsLogScreen(
    state: RangeVaultUiState,
    onSelectFirearmFilter: (String?) -> Unit,
    onSelectSessionTypeFilter: (SessionType?) -> Unit,
    onSessionClick: (Session) -> Unit,
    onEditSession: (Session) -> Unit,
    onFinishActiveVisit: (String) -> Unit = {},
    onLoadFullHistory: () -> Unit = {},
    onOpenCsvImport: () -> Unit = {}
) {
    val activeFirearms = state.firearms.filter { it.isActive }
    val isEs = LocalIsSpanish.current
    val focusManager = LocalFocusManager.current

    var selectedYear by remember { mutableStateOf<Int?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var visibleLimit by remember { mutableStateOf(30) }
    var collapsedMonths by remember { mutableStateOf<Set<String>>(emptySet()) }

    val distinctYears = remember(state.sessions) {
        SessionHistoryHelper.extractDistinctYears(state.sessions)
    }
    val yearCounts = remember(state.sessions) {
        state.sessions.mapNotNull { SessionHistoryHelper.parseYear(it.sessionDate) }
            .groupingBy { it }
            .eachCount()
    }
    LaunchedEffect(distinctYears) {
        if (selectedYear != null && selectedYear !in distinctYears) {
            selectedYear = null
        }
    }
    LaunchedEffect(state.selectedFirearmFilterId, state.selectedSessionTypeFilter, selectedYear, searchQuery) {
        visibleLimit = 30
    }

    val filteredSessions = remember(
        state.sessions,
        state.selectedFirearmFilterId,
        state.selectedSessionTypeFilter,
        selectedYear,
        searchQuery
    ) {
        SessionHistoryHelper.filterSessions(
            sessions = state.sessions,
            firearmId = state.selectedFirearmFilterId,
            sessionType = state.selectedSessionTypeFilter,
            year = selectedYear,
            searchQuery = searchQuery
        )
    }
    val hasActiveFilters = state.selectedFirearmFilterId != null ||
        state.selectedSessionTypeFilter != null ||
        selectedYear != null ||
        searchQuery.isNotBlank()
    val filteredSummary = remember(filteredSessions) {
        SessionHistoryHelper.summarizeSessions(filteredSessions)
    }
    val pagedSessions = remember(filteredSessions, visibleLimit) {
        filteredSessions.take(visibleLimit)
    }
    val monthGroups = remember(pagedSessions) {
        SessionHistoryHelper.groupByMonth(pagedSessions)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        state.activeVisitSession?.let { activeVisit ->
            item(key = "log-active-visit-${activeVisit.id}") {
                ActiveRangeVisitBanner(
                    session = activeVisit,
                    onAddDetails = { onEditSession(activeVisit) },
                    onStopClock = { onFinishActiveVisit(activeVisit.id) }
                )
            }
        }

        // Sessions Header, Search, Year, Type & Firearm Filters
        item(key = "sessions-filter-bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("Sessions (${filteredSessions.size})", "Sesiones (${filteredSessions.size})"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.testTag(TestTags.DASH_SESSIONS_HEADER)
                )
                if (hasActiveFilters) {
                    TextButton(
                        onClick = {
                            selectedYear = null
                            searchQuery = ""
                            onSelectFirearmFilter(null)
                            onSelectSessionTypeFilter(null)
                        }
                    ) {
                        Text(tr("Clear Filters", "Limpiar filtros"))
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Instant Search Bar (notes, range, firearm, ammo, drills)
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        tr(
                            "Search notes, range, ammo, drill...",
                            "Buscar notas, campo, munición, ejercicio..."
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = RangeIcons.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.testTag(TestTags.DASH_SEARCH_CLEAR_BTN)
                        ) {
                            Icon(
                                imageVector = RangeIcons.Close,
                                contentDescription = tr("Clear search", "Limpiar búsqueda"),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag(TestTags.DASH_SEARCH_INPUT)
            )

            // Year Filter Chips (shown whenever sessions span 2+ years)
            if (distinctYears.size >= 2) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedYear == null,
                        onClick = { selectedYear = null },
                        label = { Text(tr("All", "Todos")) },
                        modifier = Modifier.testTag(TestTags.DASH_YEAR_ALL)
                    )
                    distinctYears.forEach { yr ->
                        val count = yearCounts[yr] ?: 0
                        FilterChip(
                            selected = selectedYear == yr,
                            onClick = { selectedYear = if (selectedYear == yr) null else yr },
                            label = { Text("$yr ($count)") },
                            modifier = Modifier.testTag(TestTags.dashYearChip(yr))
                        )
                    }
                }
            }

            // Session Type Filter Chips
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = state.selectedSessionTypeFilter == null && state.selectedFirearmFilterId == null,
                    onClick = {
                        onSelectSessionTypeFilter(null)
                        onSelectFirearmFilter(null)
                    },
                    label = { Text(tr("All", "Todas")) }
                )
                SessionType.entries.forEach { type ->
                    FilterChip(
                        selected = state.selectedSessionTypeFilter == type,
                        onClick = {
                            onSelectSessionTypeFilter(if (state.selectedSessionTypeFilter == type) null else type)
                        },
                        label = { Text(type.localizedLabel(isEs)) }
                    )
                }
            }

            // Firearm Filter Chips
            if (activeFirearms.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("Firearm:", "Arma:"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    activeFirearms.forEach { gun ->
                        val isSelected = state.selectedFirearmFilterId == gun.id
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectFirearmFilter(if (isSelected) null else gun.id) },
                            label = { Text(gun.name, maxLines = 1) }
                        )
                    }
                }
            }

            // If filtered to an archived/inactive firearm not shown in the active chips row
            val filteredFirearmId = state.selectedFirearmFilterId
            if (filteredFirearmId != null && activeFirearms.none { it.id == filteredFirearmId }) {
                val gunName = state.firearms.find { it.id == filteredFirearmId }?.name
                    ?: tr("Selected Firearm", "Arma seleccionada")
                Row(
                    modifier = Modifier.padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = tr("Filtered by firearm: $gunName", "Filtrado por arma: $gunName"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    TextButton(onClick = { onSelectFirearmFilter(null) }) {
                        Text(tr("Clear", "Limpiar"))
                    }
                }
            }

            // Compact Filtered / Selected-Year Rollup Summary Strip
            if (hasActiveFilters && filteredSessions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                val scopePrefix = selectedYear?.toString() ?: tr("Filtered", "Filtrado")
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth().testTag(TestTags.DASH_FILTER_SUMMARY)
                ) {
                    Text(
                        text = tr(
                            "$scopePrefix • ${filteredSummary.sessionCount} sessions • ${formatNumber(filteredSummary.totalRounds)} rds • ${filteredSummary.totalDryFireMinutes} dry-fire min",
                            "$scopePrefix • ${filteredSummary.sessionCount} sesiones • ${formatNumber(filteredSummary.totalRounds)} disp. • ${filteredSummary.totalDryFireMinutes} min seco"
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Windowed Sync Archive Banner (shown when older sessions exist beyond the initial 150-session window)
            if (state.hasMoreHistory) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = RangeColors.SkyInfo.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, RangeColors.SkyInfo.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr(
                                "Showing newest ${state.sessions.size} sessions",
                                "Mostrando las ${state.sessions.size} sesiones más recientes"
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = onLoadFullHistory,
                            enabled = !state.isLoadingFullHistory,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag(TestTags.DASH_LOAD_FULL_HISTORY_BTN)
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

        if (filteredSessions.isEmpty()) {
            item(key = "sessions-empty") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    if (state.sessions.isEmpty()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = tr(
                                    "No sessions logged yet. Tap + Log Session to record your visit, or import an existing CSV spreadsheet.",
                                    "Aún no hay sesiones registradas. Toca + Registrar para guardar tu visita, o importa tu archivo CSV."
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
                                    text = tr("Import CSV", "Importar CSV"),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    } else {
                        Text(
                            text = tr(
                                "No sessions match the current filter. Tap + Log Session to record your visit.",
                                "Ninguna sesión coincide con el filtro. Toca + Registrar para guardar tu visita."
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
        } else {
            monthGroups.forEach { group ->
                val isCollapsed = group.monthKey in collapsedMonths
                item(key = "month-hdr-${group.monthKey}") {
                    MonthSectionHeader(
                        group = group,
                        isCollapsed = isCollapsed,
                        isEs = isEs,
                        onToggle = {
                            collapsedMonths = if (isCollapsed) {
                                collapsedMonths - group.monthKey
                            } else {
                                collapsedMonths + group.monthKey
                            }
                        }
                    )
                }
                if (!isCollapsed) {
                    items(group.sessions, key = { it.id }) { session ->
                        SessionListCard(session = session, onClick = { onSessionClick(session) })
                    }
                }
            }

            if (filteredSessions.size > visibleLimit) {
                val remaining = filteredSessions.size - visibleLimit
                val step = remaining.coerceAtMost(30)
                item(key = "sessions-load-more") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { visibleLimit += 30 },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).testTag(TestTags.DASH_LOAD_MORE_BTN)
                        ) {
                            Text(
                                tr(
                                    "Load $step more ($remaining remaining)",
                                    "Cargar $step más ($remaining restantes)"
                                ),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        TextButton(
                            onClick = { visibleLimit = filteredSessions.size },
                            modifier = Modifier.testTag(TestTags.DASH_SHOW_ALL_BTN)
                        ) {
                            Text(tr("Show All", "Ver todas"))
                        }
                    }
                }
            }
        }
    }
}
