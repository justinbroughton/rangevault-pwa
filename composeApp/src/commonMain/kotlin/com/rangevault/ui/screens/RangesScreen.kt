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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rangevault.domain.RangeLocationUtils
import com.rangevault.model.RangeLocation
import com.rangevault.model.SessionType
import com.rangevault.platform.RangeSearchResult
import com.rangevault.state.RangeVaultUiState
import com.rangevault.ui.components.CoachArrowDirection
import com.rangevault.ui.components.CoachmarkBubble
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
    onOpenMaps: (String) -> Unit
) {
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
                    Text("Ranges & Locations", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "${shootingRanges.size} shooting ${if (shootingRanges.size == 1) "range" else "ranges"} • Home dry-fire location",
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
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(RangeIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Add Range", maxLines = 1, softWrap = false)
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
                            text = if (state.nearbyRangesLoading) "Searching..." else "Nearby (50 mi)",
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
                                !geo.supported -> "Automatic 500-ft Visit Timing (Mobile App)"
                                geo.isFullyReady -> "500-ft Auto-Tracking Active"
                                else -> "Enable 500-ft Auto-Tracking"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = accent
                        )
                        if (geo.supported && geo.isFullyReady) {
                            Text(
                                text = "${geo.activeGeofenceCount} monitored",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = accent
                            )
                        }
                    }
                    Text(
                        text = when {
                            !geo.supported ->
                                "Ranges added here sync straight to your Android and iOS apps. On mobile, arriving within 500 ft for 3 minutes starts the visit clock automatically and leaving stops it."
                            geo.isFullyReady && readyCount == 0 ->
                                "Background location is enabled. Add a map address or GPS coordinates to a range below to start 500-ft arrival/departure tracking."
                            geo.isFullyReady ->
                                "Arriving within 500 ft of a tracked range for 3 minutes automatically starts a live session with your default firearm (0 rds), and leaving stops the clock."
                            geo.hasForegroundPermission && !geo.hasBackgroundPermission ->
                                "Almost ready — tap below and choose 'Always' / 'Allow all the time' so RangeVault can start & stop the clock when the app is closed."
                            else ->
                                "Grant background location permission so RangeVault automatically starts your range clock after 3 minutes within 500 ft and stops it when you leave."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (geo.supported && !geo.isFullyReady) {
                        Button(
                            onClick = onRequestGeofencePermissions,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                if (geo.hasForegroundPermission) "Allow Background Location" else "Enable Auto-Tracking",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Onboarding Coachmark pointing at the Enable Location button
        if (
            state.geofenceStatus.supported &&
            !state.geofenceStatus.isFullyReady &&
            !state.dontAskLocationPrompt &&
            !state.dismissedLocationPromptThisSession
        ) {
            item {
                val hasFg = state.geofenceStatus.hasForegroundPermission
                CoachmarkBubble(
                    title = if (hasFg) "Allow Background Location" else "Enable Location Services",
                    body = if (hasFg) {
                        "Tap Allow Background Location above and choose Always / Allow all the time so RangeVault can find ranges within 50 miles and auto-time visits when the app is closed."
                    } else {
                        "Tap Enable Auto-Tracking above to turn on Location Services. Once enabled, we'll find shooting ranges within 50 miles for you to add."
                    },
                    arrowDirection = CoachArrowDirection.UP,
                    arrowBias = 0.22f,
                    accentColor = RangeColors.TacticalAmber,
                    primaryActionLabel = if (hasFg) "Allow Background" else "Enable",
                    onPrimaryAction = onRequestGeofencePermissions,
                    dismissLabel = "Dismiss",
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
                        verticalAlignment = Alignment.CenterVertically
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
                                text = homeRange.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = RangeColors.SkyInfo.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, RangeColors.SkyInfo.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = "DRY FIRE",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = RangeColors.SkyInfo,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        TextButton(onClick = { editingRange = homeRange }) {
                            Text("Edit Notes")
                        }
                    }

                    Text(
                        text = "All Dry Fire sessions are automatically locked to Home and never prompt for a shooting range. Home is never geofence-tracked.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${dryFireSessions.size} dry-fire ${if (dryFireSessions.size == 1) "session" else "sessions"}" +
                            if (dryFireMinutes > 0) " • $dryFireMinutes min total" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = RangeColors.SkyInfo,
                        fontWeight = FontWeight.SemiBold
                    )
                    homeRange.notes?.takeIf { it.isNotBlank() }?.let { note ->
                        Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        Text("No Shooting Ranges Added Yet", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Tap Add Range to name your range, look up its address & map coordinates, and enable 500-ft auto-timed visits.",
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
                                                text = "LIVE NOW",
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
                                        text = "No address set — tap Edit to look up on Google Maps & enable 500-ft auto-tracking",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = RangeColors.TacticalAmber
                                    )
                                }
                                if (range.hasCoordinates) {
                                    val coordText = "${RangeLocationUtils.formatCoord(range.latitude!!)}, ${RangeLocationUtils.formatCoord(range.longitude!!)}"
                                    Text(
                                        text = "GPS: $coordText • ${range.radiusFeet} ft radius",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "${visits.size} ${if (visits.size == 1) "visit" else "visits"}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "${formatNumber(totalRounds)} rds",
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
                                text = if (range.hasCoordinates) "Auto-track visits (${range.radiusFeet} ft)" else "Add map coordinates to auto-track",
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
                                Text("Edit", maxLines = 1, softWrap = false)
                            }
                            IconButton(onClick = { deletingRange = range }) {
                                Icon(RangeIcons.Delete, contentDescription = "Delete range", tint = MaterialTheme.colorScheme.error)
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
            title = { Text("Remove ${target.name}?") },
            text = {
                Text("This removes the saved range and stops auto-tracking for it. Your past logged sessions will stay intact.")
            },
            confirmButton = {
                Button(onClick = {
                    onDeleteRange(target.id)
                    deletingRange = null
                }) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingRange = null }) { Text("Cancel") }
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
    onOpenMaps: (String) -> Unit
) {
    val isHome = initial?.isHome == true || initial?.id == RangeLocation.HOME_RANGE_ID
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var address by remember { mutableStateOf(initial?.address.orEmpty()) }
    var latText by remember { mutableStateOf(initial?.latitude?.let { RangeLocationUtils.formatCoord(it) }.orEmpty()) }
    var lngText by remember { mutableStateOf(initial?.longitude?.let { RangeLocationUtils.formatCoord(it) }.orEmpty()) }
    var radiusText by remember { mutableStateOf((initial?.radiusFeet ?: RangeLocation.DEFAULT_RADIUS_FEET).toString()) }
    var autoTrack by remember { mutableStateOf(initial?.autoTrackEnabled ?: true) }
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
                radiusFeet = (radiusText.toIntOrNull() ?: RangeLocation.DEFAULT_RADIUS_FEET).coerceIn(100, 5000),
                mapsUrl = if (isHome) null else RangeLocationUtils.buildGoogleMapsUrl(resolvedName, cleanAddr, resolvedLat, resolvedLng),
                isHome = isHome,
                autoTrackEnabled = if (isHome) false else autoTrack,
                notes = notes.trim().takeIf { it.isNotEmpty() }
            )
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    isHome -> "Edit Home Location"
                    initial == null -> "Add Shooting Range"
                    else -> "Edit ${initial.name}"
                }
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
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
                        label = { Text("Range Name *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    HorizontalDivider()
                    Text("Look Up Address & Map Pin", style = MaterialTheme.typography.labelLarge)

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
                            label = { Text("Search name or street address") },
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
                                                errorMessage = "No address matches found. Try entering the street address or paste a Google Maps link below."
                                            }
                                        } else {
                                            // Automatic fallback to Street Address field if name lookup missed
                                            onSearchAddress(
                                                fallbackAddr,
                                                { addrResults ->
                                                    searching = false
                                                    searchResults = addrResults
                                                    if (addrResults.isEmpty()) {
                                                        errorMessage = "No matches found for \"$primaryQ\" or \"$fallbackAddr\". Try Open Google Maps and paste the link below."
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
                            Text(if (searching) "..." else "Find")
                        }
                    }

                    if (searchResults.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Tap a match to set address & GPS:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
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
                                            statusMessage = "Location set from search result."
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
                            Text("Open Google Maps", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = {
                                errorMessage = null
                                statusMessage = null
                                onGetCurrentGps(
                                    { lat, lng ->
                                        latText = RangeLocationUtils.formatCoord(lat)
                                        lngText = RangeLocationUtils.formatCoord(lng)
                                        statusMessage = "Captured current GPS coordinates."
                                    },
                                    { err -> errorMessage = err }
                                )
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Use Current GPS", style = MaterialTheme.typography.labelMedium)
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
                                statusMessage = "Extracted GPS coordinates from Google Maps link!"
                                errorMessage = null
                            }
                        },
                        label = { Text("Paste Google Maps URL or lat, lng") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text("Street Address") },
                        singleLine = false,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = latText,
                            onValueChange = { latText = it.filter { c -> c.isDigit() || c == '.' || c == '-' } },
                            label = { Text("Latitude") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = lngText,
                            onValueChange = { lngText = it.filter { c -> c.isDigit() || c == '.' || c == '-' } },
                            label = { Text("Longitude") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = radiusText,
                            onValueChange = { radiusText = it.filter(Char::isDigit) },
                            label = { Text("Radius (ft)") },
                            singleLine = true,
                            modifier = Modifier.width(120.dp)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Switch(checked = autoTrack, onCheckedChange = { autoTrack = it })
                            Text("Auto-track visits", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                } else {
                    Text(
                        text = "Home is reserved for Dry Fire sessions and is never geofence-tracked.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (bay distances, hours, membership)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !savingWithGeocode,
                onClick = {
                    if (!isHome && name.isBlank()) {
                        errorMessage = "Range name is required."
                        return@Button
                    }
                    val lat = latText.toDoubleOrNull()?.takeIf { it in -90.0..90.0 }
                    val lng = lngText.toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
                    if ((latText.isNotBlank() || lngText.isNotBlank()) && (lat == null || lng == null)) {
                        errorMessage = "Enter valid latitude (-90..90) and longitude (-180..180), or leave both blank."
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
                Text(if (savingWithGeocode) "Locating..." else "Save Range")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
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
                    Text(
                        text = "Shooting Ranges Within 50 Miles",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text("Close")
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
                            text = "Finding shooting ranges near your current location...",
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
                            Text("Retry")
                        }
                        OutlinedButton(onClick = onAddManually, shape = RoundedCornerShape(10.dp)) {
                            Text("Add Manually")
                        }
                    }
                }

                results.isEmpty() -> {
                    Text(
                        text = "No new shooting ranges were found within 50 miles of your current location. You can still add your local range manually by name or Google Maps link.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(onClick = onAddManually, shape = RoundedCornerShape(10.dp)) {
                            Text("Add Manually")
                        }
                        OutlinedButton(onClick = onRetry, shape = RoundedCornerShape(10.dp)) {
                            Text("Search Again")
                        }
                    }
                }

                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Check the ranges you shoot at (${results.size} found):",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (results.size > 1) {
                            val allSelected = selectedKeys.size == results.size
                            TextButton(
                                onClick = {
                                    selectedKeys = if (allSelected) emptySet() else results.map(::keyFor).toSet()
                                }
                            ) {
                                Text(if (allSelected) "Clear All" else "Select All")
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
                                            text = formatDistanceMiles(dist),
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
                                text = if (count > 0) "Add Selected ($count)" else "Add Selected Ranges",
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(onClick = onAddManually, shape = RoundedCornerShape(10.dp)) {
                            Text("Add Manually")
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
