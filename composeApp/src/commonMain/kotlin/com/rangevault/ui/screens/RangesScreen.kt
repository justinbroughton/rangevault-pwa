package com.rangevault.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rangevault.domain.ActiveUnitSystem
import com.rangevault.domain.LocalMeasurementSystem
import com.rangevault.domain.RangeLocationUtils
import com.rangevault.domain.RangePresetCatalog
import com.rangevault.domain.UnitFormatter
import kotlin.math.abs
import com.rangevault.i18n.LocalAppLocale
import com.rangevault.i18n.t
import com.rangevault.i18n.L10n
import com.rangevault.i18n.AppLocale
import com.rangevault.model.RangeLocation
import com.rangevault.model.SessionType
import com.rangevault.platform.RangeSearchResult
import com.rangevault.state.RangeVaultUiState
import com.rangevault.ui.TestTags
import com.rangevault.ui.enableTestTagsAsResourceId
import com.rangevault.ui.components.CoachArrowDirection
import com.rangevault.ui.components.CoachmarkBubble
import com.rangevault.ui.components.SelectOrCustomDropdownField
import com.rangevault.ui.icons.RangeIcons
import com.rangevault.ui.theme.RangeColors
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RangesScreen(
    state: RangeVaultUiState,
    onSaveRange: (RangeLocation) -> Unit,
    onSaveMultipleRanges: (List<RangeLocation>) -> Unit,
    onDeleteRange: (String) -> Unit,
    onRequestGeofencePermissions: () -> Unit,
    onDismissLocationPrompt: (dontAskAgain: Boolean) -> Unit,
    onDiscoverNearbyRanges: () -> Unit,
    onDismissNearbyRanges: () -> Unit,
    onSearchAddress: (query: String, onResults: (List<RangeSearchResult>) -> Unit, onError: (String) -> Unit) -> Unit,
    onGetCurrentGps: (onLocation: (Double, Double) -> Unit, onError: (String) -> Unit) -> Unit,
    onOpenMaps: (String) -> Unit,
    onRequestUpgrade: () -> Unit = {}
) {
    val unitSystem = LocalMeasurementSystem.current
    var showAddDialog by remember { mutableStateOf(false) }
    var editingRange by remember { mutableStateOf<RangeLocation?>(null) }
    var deletingRange by remember { mutableStateOf<RangeLocation?>(null) }
    var dontAskLocationChecked by remember { mutableStateOf(false) }

    val homeRange = state.ranges.firstOrNull { it.isHome || it.id == RangeLocation.HOME_RANGE_ID }
        ?: RangeLocation.defaultHome()
    val shootingRanges = state.shootingRanges

    val dryFireSessions = state.sessions.filter { it.sessionType == SessionType.DRY_FIRE }
    val dryFireMinutes = dryFireSessions.sumOf { it.durationMinutes ?: 0 }

    // Auto-discover shooting ranges within 50 miles once full background ("Always") location is granted
    // and the user has no shooting ranges saved yet.
    LaunchedEffect(
        state.hasLoadedInitialData,
        state.geofenceStatus.isFullyReady,
        shootingRanges.isEmpty()
    ) {
        if (
            state.hasLoadedInitialData &&
            state.geofenceStatus.isFullyReady &&
            shootingRanges.isEmpty() &&
            !state.nearbyRangesDismissed &&
            !state.nearbyRangesVisible &&
            !state.nearbyRangesLoading
        ) {
            onDiscoverNearbyRanges()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(t("ranges.ranges_locations"), style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = if (shootingRanges.size == 1) {
                            t("ranges.subtitle_one", shootingRanges.size)
                        } else {
                            t("ranges.subtitle_many", shootingRanges.size)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { showAddDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag(TestTags.RANGE_ADD_BTN)
                    ) {
                        Icon(RangeIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(t("ranges.add_range"), maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = onDiscoverNearbyRanges,
                        enabled = !state.nearbyRangesLoading,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(RangeIcons.MapPin, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (state.nearbyRangesLoading) t("ranges.searching") else t("ranges.nearby_btn_fmt", UnitFormatter.formatNearbyDistance(50.0, unitSystem, 0)),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // Background Geofence Status Card
        item {
            val geo = state.geofenceStatus
            val readyCount = shootingRanges.count { it.autoTrackEnabled && it.hasCoordinates }
            val accent = when {
                !geo.supported -> RangeColors.SkyInfo
                geo.isFullyReady -> RangeColors.SyncEmerald
                else -> RangeColors.TacticalAmber
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = 0.12f)),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when {
                                !geo.supported -> t("ranges.automatic_range_visit_timing_mobile_ap")
                                geo.isFullyReady -> t("ranges.automatic_range_tracking_active")
                                else -> t("ranges.enable_automatic_range_tracking")
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = accent
                        )
                        if (geo.supported && geo.isFullyReady) {
                            Text(
                                text = t("ranges.monitored", geo.activeGeofenceCount),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = accent
                            )
                        }
                    }
                    Text(
                        text = when {
                            !geo.supported ->
                                t("ranges.ranges_added_here_sync_straight_to_you")
                            geo.isFullyReady && readyCount == 0 ->
                                t("ranges.background_location_is_enabled_add_a_m")
                            geo.isFullyReady ->
                                t("ranges.arriving_within_a_tracked_range_s_geof")
                            geo.hasForegroundPermission && !geo.hasBackgroundPermission ->
                                t("ranges.almost_ready_tap_below_and_choose_alwa")
                            else ->
                                t("ranges.grant_background_location_permission_s")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!state.proState.canUseAutoGeofencing) {
                        Button(
                            onClick = onRequestUpgrade,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag(TestTags.RANGES_PRO_AUTOTRACK_BTN)
                        ) {
                            Text(
                                t("ranges.unlock_automatic_range_tracking_pro"),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else if (geo.supported && !geo.isFullyReady) {
                        Button(
                            onClick = onRequestGeofencePermissions,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                if (geo.hasForegroundPermission) t("ranges.allow_background_location")
                                else t("ranges.enable_auto_tracking"),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Onboarding Coachmark pointing at the Enable Location button (only for Pro auto-tracking users)
        if (
            state.proState.canUseAutoGeofencing &&
            state.geofenceStatus.supported &&
            !state.geofenceStatus.isFullyReady &&
            !state.dontAskLocationPrompt &&
            !state.dismissedLocationPromptThisSession
        ) {
            item {
                val hasFg = state.geofenceStatus.hasForegroundPermission
                CoachmarkBubble(
                    title = if (hasFg) t("ranges.allow_background_location") else t("ranges.enable_location_services"),
                    body = if (hasFg) {
                        t("ranges.tap_allow_background_location_above_an")
                    } else {
                        t("ranges.tap_enable_auto_tracking_above_to_turn")
                    },
                    arrowDirection = CoachArrowDirection.UP,
                    arrowBias = 0.22f,
                    accentColor = RangeColors.TacticalAmber,
                    primaryActionLabel = if (hasFg) t("ranges.allow_background") else t("ranges.enable"),
                    onPrimaryAction = onRequestGeofencePermissions,
                    dismissLabel = t("partner.dismiss"),
                    onDismiss = { onDismissLocationPrompt(dontAskLocationChecked) },
                    showDontAskAgain = true,
                    dontAskAgainChecked = dontAskLocationChecked,
                    onDontAskAgainChanged = { dontAskLocationChecked = it },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Nearby Shooting Ranges (50-mile discovery card with multi-select checkboxes)
        if (state.nearbyRangesVisible || state.nearbyRangesLoading || state.nearbyRangesError != null) {
            item {
                NearbyRangesDiscoveryCard(
                    results = state.nearbyRanges,
                    isLoading = state.nearbyRangesLoading,
                    error = state.nearbyRangesError,
                    onAddSelected = onSaveMultipleRanges,
                    onRetry = onDiscoverNearbyRanges,
                    onAddManually = { showAddDialog = true },
                    onDismiss = onDismissNearbyRanges
                )
            }
        }

        // Pinned Special Home Location Card (Dry Fire Only)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, RangeColors.SkyInfo.copy(alpha = 0.55f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = RangeIcons.Home,
                                    contentDescription = null,
                                    tint = RangeColors.SkyInfo,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = t("ranges.home"),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = RangeColors.SkyInfo.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, RangeColors.SkyInfo.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = t("ranges.dry_fire"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = RangeColors.SkyInfo,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        TextButton(
                            onClick = { editingRange = homeRange },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(t("ranges.edit_notes"), maxLines = 1, softWrap = false)
                        }
                    }

                    Text(
                        text = t("ranges.all_dry_fire_sessions_are_automaticall"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = buildString {
                            append(
                                if (dryFireSessions.size == 1) t("ranges.home_stats_one", dryFireSessions.size)
                                else t("ranges.home_stats_many", dryFireSessions.size)
                            )
                            if (dryFireMinutes > 0) append(t("ranges.home_stats_min", dryFireMinutes))
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = RangeColors.SkyInfo,
                        fontWeight = FontWeight.SemiBold
                    )
                    homeRange.notes?.takeIf { it.isNotBlank() }?.let { note ->
                        val displayNote = if (note.trim().equals("Default location for all dry-fire practice sessions.", ignoreCase = true)) {
                            t("ranges.home_default_note")
                        } else {
                            note
                        }
                        Text(displayNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Shooting Ranges Section
        if (shootingRanges.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(t("ranges.no_shooting_ranges_added_yet"), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = t("ranges.tap_add_range_to_name_your_range_look"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(shootingRanges, key = { it.id }) { range ->
                val visits = state.sessions.filter { s ->
                    RangeLocationUtils.sessionMatchesRange(s, range)
                }
                val totalRounds = visits.sumOf { it.totalRounds }
                val activeHere = state.activeVisitSession?.let {
                    RangeLocationUtils.sessionMatchesRange(it, range)
                } == true

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        width = if (activeHere) 1.5.dp else 1.dp,
                        color = if (activeHere) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(range.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    if (activeHere) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                        ) {
                                            Text(
                                                text = t("ranges.live_now"),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                if (!range.address.isNullOrBlank()) {
                                    Text(
                                        text = range.address,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Text(
                                        text = t("ranges.no_address_set_tap_edit_to_look_up_on"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = RangeColors.TacticalAmber
                                    )
                                }
                                if (range.hasCoordinates) {
                                    val coordText = "${RangeLocationUtils.formatCoord(range.latitude!!)}, ${RangeLocationUtils.formatCoord(range.longitude!!)}"
                                    Text(
                                        text = t("ranges.gps_radius_fmt", coordText, UnitFormatter.formatGeofenceRadius(range.radiusFeet, unitSystem)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                range.visitFee?.takeIf { it > 0.0 }?.let { fee ->
                                    Text(
                                        text = t("ranges.visit_fee_badge", com.rangevault.domain.AmmoInventoryEngine.formatMoney(fee)),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = RangeColors.SyncEmerald
                                    )
                                }
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = if (visits.size == 1) {
                                        t("ranges.visit_one", visits.size)
                                    } else {
                                        t("ranges.visit_many", visits.size)
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = t("dash.rds", formatNumber(totalRounds)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Auto-track toggle row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (range.hasCoordinates) {
                                    "${t("ranges.auto_track_visits")} (${UnitFormatter.formatGeofenceRadius(range.radiusFeet, unitSystem)})"
                                } else {
                                    t("ranges.add_map_coordinates_to_auto_track")
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (range.hasCoordinates) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Switch(
                                checked = range.autoTrackEnabled && range.hasCoordinates,
                                enabled = range.hasCoordinates,
                                onCheckedChange = { enabled ->
                                    onSaveRange(range.copy(autoTrackEnabled = enabled))
                                }
                            )
                        }

                        range.notes?.takeIf { it.isNotBlank() }?.let { note ->
                            Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val url = range.mapsUrl?.takeIf { it.isNotBlank() }
                                        ?: RangeLocationUtils.buildGoogleMapsUrl(
                                            name = range.name,
                                            address = range.address,
                                            latitude = range.latitude,
                                            longitude = range.longitude
                                        )
                                    onOpenMaps(url)
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Icon(RangeIcons.MapPin, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Google Maps", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = { editingRange = range },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(RangeIcons.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(t("dash.edit"), maxLines = 1, softWrap = false)
                            }
                            IconButton(onClick = { deletingRange = range }) {
                                Icon(RangeIcons.Delete, contentDescription = t("ranges.delete_range"), tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        RangeEditorDialog(
            initial = null,
            onDismiss = { showAddDialog = false },
            onSave = {
                onSaveRange(it)
                showAddDialog = false
            },
            onSearchAddress = onSearchAddress,
            onGetCurrentGps = onGetCurrentGps,
            onOpenMaps = onOpenMaps
        )
    }

    editingRange?.let { target ->
        RangeEditorDialog(
            initial = target,
            onDismiss = { editingRange = null },
            onSave = {
                onSaveRange(it)
                editingRange = null
            },
            onSearchAddress = onSearchAddress,
            onGetCurrentGps = onGetCurrentGps,
            onOpenMaps = onOpenMaps
        )
    }

    deletingRange?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingRange = null },
            title = { Text(t("ranges.remove", target.name)) },
            text = {
                Text(
                    t("ranges.this_removes_the_saved_range_and_stops")
                )
            },
            confirmButton = {
                Button(onClick = {
                    onDeleteRange(target.id)
                    deletingRange = null
                }) {
                    Text(t("ranges.remove_2"))
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingRange = null }) { Text(t("dfreport.cancel")) }
            }
        )
    }
}

@Composable
private fun RangeEditorDialog(
    initial: RangeLocation?,
    onDismiss: () -> Unit,
    onSave: (RangeLocation) -> Unit,
    onSearchAddress: (query: String, onResults: (List<RangeSearchResult>) -> Unit, onError: (String) -> Unit) -> Unit,
    onGetCurrentGps: (onLocation: (Double, Double) -> Unit, onError: (String) -> Unit) -> Unit,
    onOpenMaps: (String) -> Unit,
    onRequestUpgrade: () -> Unit = {}
) {
    val locale = LocalAppLocale.current
    val isHome = initial?.isHome == true || initial?.id == RangeLocation.HOME_RANGE_ID
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var address by remember { mutableStateOf(initial?.address.orEmpty()) }
    var latText by remember { mutableStateOf(initial?.latitude?.let { RangeLocationUtils.formatCoord(it) }.orEmpty()) }
    var lngText by remember { mutableStateOf(initial?.longitude?.let { RangeLocationUtils.formatCoord(it) }.orEmpty()) }
    val unitSystem = LocalMeasurementSystem.current
    val radiusPresets = remember(unitSystem) { UnitFormatter.geofenceRadiiForSystem(unitSystem) }
    val initialRadiusDisplay = remember(initial?.radiusFeet, unitSystem) {
        if (initial == null) {
            if (unitSystem == ActiveUnitSystem.METRIC) 150 else RangeLocation.DEFAULT_RADIUS_FEET
        } else {
            val raw = UnitFormatter.geofenceFeetToDisplay(initial.radiusFeet, unitSystem)
            if (unitSystem == ActiveUnitSystem.METRIC) {
                radiusPresets.firstOrNull { abs(it - raw) <= 3 } ?: raw
            } else {
                raw
            }
        }
    }
    val radiusOptions = remember(radiusPresets, initialRadiusDisplay) {
        (radiusPresets + initialRadiusDisplay).distinct().sorted().map { it.toString() }
    }
    var radiusText by remember(initialRadiusDisplay) { mutableStateOf(initialRadiusDisplay.toString()) }
    var autoTrack by remember { mutableStateOf(initial?.autoTrackEnabled ?: true) }
    var visitFeeText by remember {
        mutableStateOf(
            initial?.visitFee?.takeIf { it >= 0.0 }?.let { v ->
                if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()
            }.orEmpty()
        )
    }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }

    var searchQuery by remember { mutableStateOf(initial?.address?.ifBlank { null } ?: initial?.name.orEmpty()) }
    var searchQueryEditedManually by remember { mutableStateOf(!initial?.address.isNullOrBlank()) }
    var searchResults by remember { mutableStateOf<List<RangeSearchResult>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var savingWithGeocode by remember { mutableStateOf(false) }
    var mapsPasteText by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun finishSave(resolvedLat: Double?, resolvedLng: Double?, resolvedAddr: String?) {
        val resolvedName = if (isHome) RangeLocation.HOME_RANGE_NAME else name.trim()
        val cleanAddr = resolvedAddr?.trim()?.takeIf { it.isNotEmpty() }
        onSave(
            (initial ?: RangeLocation()).copy(
                id = if (isHome) RangeLocation.HOME_RANGE_ID else (initial?.id.orEmpty()),
                name = resolvedName,
                address = if (isHome) null else cleanAddr,
                latitude = if (isHome) null else resolvedLat,
                longitude = if (isHome) null else resolvedLng,
                radiusFeet = UnitFormatter.geofenceDisplayToFeet(
                    radiusText.toIntOrNull() ?: initialRadiusDisplay,
                    unitSystem
                ).coerceIn(100, 5000),
                mapsUrl = if (isHome) null else RangeLocationUtils.buildGoogleMapsUrl(resolvedName, cleanAddr, resolvedLat, resolvedLng),
                isHome = isHome,
                autoTrackEnabled = if (isHome) false else autoTrack,
                visitFee = if (isHome) null else visitFeeText.trim().toDoubleOrNull()?.takeIf { it >= 0.0 && it <= 10_000.0 },
                notes = notes.trim().takeIf { it.isNotEmpty() }
            )
        )
    }

    AlertDialog(
        modifier = Modifier.enableTestTagsAsResourceId(),
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    isHome -> t("ranges.edit_home_location")
                    initial == null -> t("ranges.add_shooting_range")
                    else -> t("firearms.edit", initial.name)
                }
            )
        },
        text = {
            val focusManager = LocalFocusManager.current
            val dialogScrollState = rememberScrollState()
            val coroutineScope = rememberCoroutineScope()
            Column(
                modifier = Modifier.verticalScroll(dialogScrollState),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                errorMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                statusMessage?.let {
                    Text(it, color = RangeColors.SyncEmerald, style = MaterialTheme.typography.bodySmall)
                }

                if (!isHome) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            if (!searchQueryEditedManually) {
                                searchQuery = it
                            }
                        },
                        label = { Text(t("ranges.range_name")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        modifier = Modifier.fillMaxWidth().testTag(TestTags.RANGE_NAME_INPUT)
                    )

                    HorizontalDivider()
                    Text(t("ranges.look_up_address_map_pin"), style = MaterialTheme.typography.labelLarge)

                    // Built-in Free Address Lookup
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = {
                                searchQuery = it
                                searchQueryEditedManually = it.isNotBlank() && it != name
                            },
                            label = { Text(t("ranges.search_name_or_street_address")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            enabled = !searching && (searchQuery.isNotBlank() || address.isNotBlank() || name.isNotBlank()),
                            onClick = {
                                val primaryQ = searchQuery.trim().ifBlank { address.trim() }.ifBlank { name.trim() }
                                val fallbackAddr = address.trim().takeIf { it.isNotEmpty() && !it.equals(primaryQ, ignoreCase = true) }
                                searching = true
                                errorMessage = null
                                statusMessage = null
                                onSearchAddress(
                                    primaryQ,
                                    { results ->
                                        if (results.isNotEmpty() || fallbackAddr == null) {
                                            searching = false
                                            searchResults = results
                                            if (results.isEmpty()) {
                                                errorMessage = L10n.str(locale, "ranges.no_address_matches_found_try_entering")
                                            }
                                        } else {
                                            // Automatic fallback to Street Address field if name lookup missed
                                            onSearchAddress(
                                                fallbackAddr,
                                                { addrResults ->
                                                    searching = false
                                                    searchResults = addrResults
                                                    if (addrResults.isEmpty()) {
                                                        errorMessage = L10n.str(locale, "ranges.no_matches_found_for_or_try_open_googl", primaryQ, fallbackAddr)
                                                    }
                                                },
                                                { err ->
                                                    searching = false
                                                    errorMessage = err
                                                }
                                            )
                                        }
                                    },
                                    { err ->
                                        searching = false
                                        errorMessage = err
                                    }
                                )
                            },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(if (searching) "..." else t("ranges.find"))
                        }
                    }

                    if (searchResults.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(t("ranges.tap_a_match_to_set_address_gps"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            searchResults.forEach { hit ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (name.isBlank()) name = hit.displayName
                                            address = hit.address
                                            latText = RangeLocationUtils.formatCoord(hit.latitude)
                                            lngText = RangeLocationUtils.formatCoord(hit.longitude)
                                            searchResults = emptyList()
                                            statusMessage = L10n.str(locale, "ranges.location_set_from_search_result")
                                            errorMessage = null
                                        }
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(hit.displayName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                        Text(hit.address, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }

                    // Google Maps lookup + Current GPS shortcuts
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val query = listOfNotNull(
                                    name.trim().takeIf { it.isNotEmpty() },
                                    address.trim().takeIf { it.isNotEmpty() }
                                ).joinToString(", ").ifBlank { searchQuery.ifBlank { "shooting range" } }
                                onOpenMaps(RangeLocationUtils.buildGoogleMapsLookupUrl(query))
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(t("ranges.open_google_maps"), style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = {
                                errorMessage = null
                                statusMessage = null
                                onGetCurrentGps(
                                    { lat, lng ->
                                        latText = RangeLocationUtils.formatCoord(lat)
                                        lngText = RangeLocationUtils.formatCoord(lng)
                                        statusMessage = L10n.str(locale, "ranges.captured_current_gps_coordinates")
                                    },
                                    { err -> errorMessage = err }
                                )
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(t("ranges.use_current_gps"), style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    // Paste Google Maps URL or Lat, Lng directly
                    OutlinedTextField(
                        value = mapsPasteText,
                        onValueChange = { text ->
                            mapsPasteText = text
                            val parsed = RangeLocationUtils.parseCoordinatesFromInput(text)
                            if (parsed != null) {
                                latText = RangeLocationUtils.formatCoord(parsed.first)
                                lngText = RangeLocationUtils.formatCoord(parsed.second)
                                statusMessage = L10n.str(locale, "ranges.extracted_gps_coordinates_from_google")
                                errorMessage = null
                            }
                        },
                        label = { Text(t("ranges.paste_google_maps_url_or_lat_lng")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text(t("ranges.street_address")) },
                        singleLine = false,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = latText,
                            onValueChange = { latText = it.filter { c -> c.isDigit() || c == '.' || c == '-' } },
                            label = { Text(t("ranges.latitude")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = lngText,
                            onValueChange = { lngText = it.filter { c -> c.isDigit() || c == '.' || c == '-' } },
                            label = { Text(t("ranges.longitude")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SelectOrCustomDropdownField(
                            value = radiusText,
                            onValueChange = { radiusText = it },
                            label = "${t("ranges.radius_label")} (${UnitFormatter.geofenceUnitShort(unitSystem)})",
                            options = radiusOptions,
                            digitsOnly = true,
                            allowCustom = false,
                            optionLabel = { "$it ${UnitFormatter.geofenceUnitShort(unitSystem)}" },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = t("ranges.auto_track_visits"),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Switch(checked = autoTrack, onCheckedChange = { autoTrack = it })
                        }
                        OutlinedTextField(
                            value = visitFeeText,
                            onValueChange = { raw ->
                                visitFeeText = raw.filter { ch -> ch.isDigit() || ch == '.' }.take(9)
                            },
                            label = { Text(t("ranges.visit_fee_label")) },
                            placeholder = { Text(t("ranges.visit_fee_placeholder")) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth().testTag(TestTags.RANGE_FEE_INPUT)
                        )
                    }
                } else {
                    Text(
                        text = t("ranges.home_is_reserved_for_dry_fire_sessions"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(t("ranges.notes_bay_distances_hours_membership")) },
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focusState ->
                            if (focusState.isFocused) {
                                coroutineScope.launch {
                                    delay(250)
                                    dialogScrollState.animateScrollTo(dialogScrollState.maxValue)
                                }
                            }
                        }
                        .testTag(TestTags.RANGE_NOTES_INPUT)
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !savingWithGeocode,
                modifier = Modifier.testTag(TestTags.RANGE_SAVE_BTN),
                onClick = {
                    if (!isHome && name.isBlank()) {
                        errorMessage = L10n.str(locale, "ranges.range_name_is_required")
                        return@Button
                    }
                    val lat = latText.toDoubleOrNull()?.takeIf { it in -90.0..90.0 }
                    val lng = lngText.toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
                    if ((latText.isNotBlank() || lngText.isNotBlank()) && (lat == null || lng == null)) {
                        errorMessage = L10n.str(locale, "ranges.enter_valid_latitude_90_90_and_longitu")
                        return@Button
                    }
                    // If user typed a street address without manually clicking Find, auto-resolve GPS coordinates before saving
                    val typedAddr = address.trim()
                    if (!isHome && lat == null && lng == null && typedAddr.isNotEmpty()) {
                        savingWithGeocode = true
                        onSearchAddress(
                            typedAddr,
                            { hits ->
                                savingWithGeocode = false
                                val best = hits.firstOrNull()
                                finishSave(best?.latitude, best?.longitude, typedAddr)
                            },
                            { _ ->
                                savingWithGeocode = false
                                finishSave(null, null, typedAddr)
                            }
                        )
                        return@Button
                    }
                    finishSave(lat, lng, address)
                }
            ) {
                Text(if (savingWithGeocode) t("ranges.locating") else t("ranges.save_range"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(TestTags.RANGE_CANCEL_BTN)
            ) { Text(t("dfreport.cancel")) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NearbyRangesDiscoveryCard(
    results: List<RangeSearchResult>,
    isLoading: Boolean,
    error: String?,
    onAddSelected: (List<RangeLocation>) -> Unit,
    onRetry: () -> Unit,
    onAddManually: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedKeys by remember(results) { mutableStateOf(setOf<String>()) }

    fun keyFor(r: RangeSearchResult): String = "${r.displayName}|${r.latitude}|${r.longitude}"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = RangeIcons.MapPin,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    val unitSystem = LocalMeasurementSystem.current
                    Text(
                        text = if (unitSystem == ActiveUnitSystem.METRIC) {
                            t("ranges.nearby_btn_fmt", UnitFormatter.formatNearbyDistance(50.0, unitSystem, 0))
                        } else {
                            t("ranges.shooting_ranges_within_50_miles")
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text(t("dryfire.close"))
                }
            }

            when {
                isLoading -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp
                        )
                        Text(
                            text = t("ranges.finding_shooting_ranges_near_your_curr"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                error != null -> {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = RangeColors.AlertCrimson
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(onClick = onRetry, shape = RoundedCornerShape(10.dp)) {
                            Text(t("ranges.retry"))
                        }
                        OutlinedButton(onClick = onAddManually, shape = RoundedCornerShape(10.dp)) {
                            Text(t("ranges.add_manually"))
                        }
                    }
                }

                results.isEmpty() -> {
                    val unitSystem = LocalMeasurementSystem.current
                    Text(
                        text = t(
                            "ranges.no_ranges_nearby",
                            UnitFormatter.formatNearbyDistance(50.0, unitSystem, 0)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(onClick = onAddManually, shape = RoundedCornerShape(10.dp)) {
                            Text(t("ranges.add_manually"))
                        }
                        OutlinedButton(onClick = onRetry, shape = RoundedCornerShape(10.dp)) {
                            Text(t("ranges.search_again"))
                        }
                    }
                }

                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = t("ranges.check_the_ranges_you_shoot_at_found", results.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (results.size > 1) {
                            val allSelected = selectedKeys.size == results.size
                            TextButton(
                                onClick = {
                                    selectedKeys = if (allSelected) emptySet() else results.map(::keyFor).toSet()
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (allSelected) t("ranges.clear_all") else t("ranges.select_all"),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        results.forEachIndexed { idx, result ->
                            val key = keyFor(result)
                            val checked = key in selectedKeys
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedKeys = if (checked) selectedKeys - key else selectedKeys + key
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        selectedKeys = if (isChecked) selectedKeys + key else selectedKeys - key
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = result.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (result.address.isNotBlank()) {
                                        Text(
                                            text = result.address,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                result.distanceMiles?.let { dist ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            text = UnitFormatter.formatNearbyDistance(dist, LocalMeasurementSystem.current),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                            if (idx < results.lastIndex) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                            }
                        }
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            enabled = selectedKeys.isNotEmpty(),
                            onClick = {
                                val chosen = results
                                    .filter { keyFor(it) in selectedKeys }
                                    .map { r ->
                                        RangeLocation(
                                            name = r.displayName.trim(),
                                            address = r.address.trim().ifBlank { null },
                                            latitude = r.latitude,
                                            longitude = r.longitude,
                                            mapsUrl = RangeLocationUtils.buildGoogleMapsUrl(
                                                r.displayName,
                                                r.address,
                                                r.latitude,
                                                r.longitude
                                            ),
                                            radiusFeet = RangeLocation.DEFAULT_RADIUS_FEET,
                                            autoTrackEnabled = true,
                                            isHome = false
                                        )
                                    }
                                onAddSelected(chosen)
                            },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            val count = selectedKeys.size
                            Text(
                                text = if (count > 0) t("ranges.add_selected", count) else t("ranges.add_selected_ranges"),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(onClick = onAddManually, shape = RoundedCornerShape(10.dp)) {
                            Text(t("ranges.add_manually"))
                        }
                    }
                }
            }
        }
    }
}

private fun formatDistanceMiles(miles: Double): String {
    val tenths = (miles * 10.0).roundToInt().coerceAtLeast(1)
    val whole = tenths / 10
    val frac = tenths % 10
    return "$whole.$frac mi"
}
