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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rangevault.domain.RangeLocationUtils
import com.rangevault.domain.RangePresetCatalog
import com.rangevault.i18n.LocalIsSpanish
import com.rangevault.i18n.tr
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
                    Text(tr("Ranges & Locations", "Campos y ubicaciones"), style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = tr(
                            "${shootingRanges.size} shooting ${if (shootingRanges.size == 1) "range" else "ranges"} • Home dry-fire location",
                            "${shootingRanges.size} ${if (shootingRanges.size == 1) "campo de tiro" else "campos de tiro"} • Casa para tiro en seco"
                        ),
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
                        Text(tr("Add Range", "Agregar campo"), maxLines = 1, softWrap = false)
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
                            text = if (state.nearbyRangesLoading) tr("Searching...", "Buscando...") else tr("Nearby (50 mi)", "Cerca (50 mi)"),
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
                                !geo.supported -> tr("Automatic Range Visit Timing (Mobile App)", "Registro automático de visitas (App móvil)")
                                geo.isFullyReady -> tr("Automatic Range Tracking Active", "Rastreo automático activo")
                                else -> tr("Enable Automatic Range Tracking", "Activar rastreo automático")
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = accent
                        )
                        if (geo.supported && geo.isFullyReady) {
                            Text(
                                text = tr("${geo.activeGeofenceCount} monitored", "${geo.activeGeofenceCount} activos"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = accent
                            )
                        }
                    }
                    Text(
                        text = when {
                            !geo.supported ->
                                tr(
                                    "Ranges added here sync straight to your Android and iOS apps. On mobile, arriving within a range's geofence radius for 3 minutes starts the visit clock automatically and leaving stops it.",
                                    "Los campos agregados aquí se sincronizan con Android y iOS. En el teléfono, permanecer dentro del radio del campo por 3 minutos inicia el reloj automáticamente y al salir se detiene."
                                )
                            geo.isFullyReady && readyCount == 0 ->
                                tr(
                                    "Background location is enabled. Add a map address or GPS coordinates to a range below to start arrival/departure tracking.",
                                    "La ubicación en segundo plano está activa. Agrega una dirección o GPS a un campo abajo para iniciar el rastreo automático."
                                )
                            geo.isFullyReady ->
                                tr(
                                    "Arriving within a tracked range's geofence radius for 3 minutes automatically starts a live session with your default firearm (0 rds), and leaving stops the clock. Adjust each range's radius individually below.",
                                    "Al permanecer dentro del radio de un campo por 3 minutos se inicia una sesión con tu arma principal (0 disp.) y al salir se detiene el reloj. Ajusta el radio de cada campo abajo."
                                )
                            geo.hasForegroundPermission && !geo.hasBackgroundPermission ->
                                tr(
                                    "Almost ready — tap below and choose 'Always' / 'Allow all the time' so RangeVault can start & stop the clock when the app is closed.",
                                    "Casi listo — toca abajo y elige 'Siempre' / 'Permitir todo el tiempo' para iniciar y detener el reloj con la app cerrada."
                                )
                            else ->
                                tr(
                                    "Grant background location permission so RangeVault automatically starts your range clock after 3 minutes within a tracked range's geofence and stops it when you leave.",
                                    "Otorga permiso de ubicación para que RangeVault inicie el reloj tras 3 minutos dentro del radio del campo y lo detenga al salir."
                                )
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
                                tr("Unlock Automatic Range Tracking (Pro)", "Desbloquear rastreo automático (Pro)"),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else if (geo.supported && !geo.isFullyReady) {
                        Button(
                            onClick = onRequestGeofencePermissions,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                if (geo.hasForegroundPermission) tr("Allow Background Location", "Permitir ubicación siempre")
                                else tr("Enable Auto-Tracking", "Activar ubicación"),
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
                    title = if (hasFg) tr("Allow Background Location", "Permitir ubicación siempre") else tr("Enable Location Services", "Activar servicios de ubicación"),
                    body = if (hasFg) {
                        tr(
                            "Tap Allow Background Location above and choose Always / Allow all the time so RangeVault can find ranges within 50 miles and auto-time visits when the app is closed.",
                            "Toca Permitir ubicación siempre arriba y elige Siempre para encontrar campos de tiro en un radio de 50 millas y registrar visitas automáticamente."
                        )
                    } else {
                        tr(
                            "Tap Enable Auto-Tracking above to turn on Location Services. Once enabled, we'll find shooting ranges within 50 miles for you to add.",
                            "Toca Activar ubicación arriba para encender los servicios de ubicación. Al activarlos, buscaremos campos de tiro a menos de 50 millas."
                        )
                    },
                    arrowDirection = CoachArrowDirection.UP,
                    arrowBias = 0.22f,
                    accentColor = RangeColors.TacticalAmber,
                    primaryActionLabel = if (hasFg) tr("Allow Background", "Permitir siempre") else tr("Enable", "Activar"),
                    onPrimaryAction = onRequestGeofencePermissions,
                    dismissLabel = tr("Dismiss", "Descartar"),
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
                                text = tr("Home", "Casa"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = RangeColors.SkyInfo.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, RangeColors.SkyInfo.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = tr("DRY FIRE", "TIRO EN SECO"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = RangeColors.SkyInfo,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        TextButton(onClick = { editingRange = homeRange }) {
                            Text(tr("Edit Notes", "Editar notas"))
                        }
                    }

                    Text(
                        text = tr(
                            "All Dry Fire sessions are automatically locked to Home and never prompt for a shooting range. Home is never geofence-tracked.",
                            "Todas las sesiones de tiro en seco se guardan automáticamente en Casa y nunca activan rastreo GPS."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = tr(
                            "${dryFireSessions.size} dry-fire ${if (dryFireSessions.size == 1) "session" else "sessions"}" +
                                if (dryFireMinutes > 0) " • $dryFireMinutes min total" else "",
                            "${dryFireSessions.size} ${if (dryFireSessions.size == 1) "sesión" else "sesiones"} de tiro en seco" +
                                if (dryFireMinutes > 0) " • $dryFireMinutes min en total" else ""
                        ),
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
                        Text(tr("No Shooting Ranges Added Yet", "Aún no hay campos de tiro"), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = tr(
                                "Tap Add Range to name your range, look up its address & map coordinates, and enable auto-timed visits.",
                                "Toca Agregar campo o Cerca (50 mi) para guardar tus campos de tiro y activar el registro automático al llegar."
                            ),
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
                                                text = tr("LIVE NOW", "EN VIVO"),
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
                                        text = tr(
                                            "No address set — tap Edit to look up on Google Maps & enable auto-tracking",
                                            "Sin dirección — toca Editar para buscar en mapas y activar el rastreo automático"
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = RangeColors.TacticalAmber
                                    )
                                }
                                if (range.hasCoordinates) {
                                    val coordText = "${RangeLocationUtils.formatCoord(range.latitude!!)}, ${RangeLocationUtils.formatCoord(range.longitude!!)}"
                                    Text(
                                        text = tr("GPS: $coordText • ${range.radiusFeet} ft radius", "GPS: $coordText • radio de ${range.radiusFeet} ft"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = tr(
                                        "${visits.size} ${if (visits.size == 1) "visit" else "visits"}",
                                        "${visits.size} ${if (visits.size == 1) "visita" else "visitas"}"
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = tr("${formatNumber(totalRounds)} rds", "${formatNumber(totalRounds)} disp."),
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
                                    tr("Auto-track visits (${range.radiusFeet} ft)", "Registrar visitas auto. (${range.radiusFeet} ft)")
                                } else {
                                    tr("Add map coordinates to auto-track", "Agrega GPS para rastreo automático")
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
                                Text(tr("Edit", "Editar"), maxLines = 1, softWrap = false)
                            }
                            IconButton(onClick = { deletingRange = range }) {
                                Icon(RangeIcons.Delete, contentDescription = tr("Delete range", "Eliminar campo"), tint = MaterialTheme.colorScheme.error)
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
            title = { Text(tr("Remove ${target.name}?", "¿Eliminar ${target.name}?")) },
            text = {
                Text(
                    tr(
                        "This removes the saved range and stops auto-tracking for it. Your past logged sessions will stay intact.",
                        "Esto elimina el campo guardado y detiene su rastreo automático. Tus sesiones anteriores se conservan."
                    )
                )
            },
            confirmButton = {
                Button(onClick = {
                    onDeleteRange(target.id)
                    deletingRange = null
                }) {
                    Text(tr("Remove", "Eliminar"))
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingRange = null }) { Text(tr("Cancel", "Cancelar")) }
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
    val isEs = LocalIsSpanish.current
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
        modifier = Modifier.enableTestTagsAsResourceId(),
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    isHome -> tr("Edit Home Location", "Editar ubicación de Casa")
                    initial == null -> tr("Add Shooting Range", "Agregar campo de tiro")
                    else -> tr("Edit ${initial.name}", "Editar ${initial.name}")
                }
            )
        },
        text = {
            val focusManager = LocalFocusManager.current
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
                        label = { Text(tr("Range Name *", "Nombre del campo *")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        modifier = Modifier.fillMaxWidth().testTag(TestTags.RANGE_NAME_INPUT)
                    )

                    HorizontalDivider()
                    Text(tr("Look Up Address & Map Pin", "Buscar dirección y ubicación GPS"), style = MaterialTheme.typography.labelLarge)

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
                            label = { Text(tr("Search name or street address", "Buscar nombre o dirección")) },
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
                                                errorMessage = tr(
                                                    isEs,
                                                    "No address matches found. Try entering the street address or paste a Google Maps link below.",
                                                    "No se encontraron coincidencias. Intenta escribir la dirección o pega un enlace de Google Maps abajo."
                                                )
                                            }
                                        } else {
                                            // Automatic fallback to Street Address field if name lookup missed
                                            onSearchAddress(
                                                fallbackAddr,
                                                { addrResults ->
                                                    searching = false
                                                    searchResults = addrResults
                                                    if (addrResults.isEmpty()) {
                                                        errorMessage = tr(
                                                            isEs,
                                                            "No matches found for \"$primaryQ\" or \"$fallbackAddr\". Try Open Google Maps and paste the link below.",
                                                            "Sin resultados para \"$primaryQ\" ni \"$fallbackAddr\". Abre Google Maps y pega el enlace abajo."
                                                        )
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
                            Text(if (searching) "..." else tr("Find", "Buscar"))
                        }
                    }

                    if (searchResults.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(tr("Tap a match to set address & GPS:", "Toca un resultado para asignar dirección y GPS:"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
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
                                            statusMessage = tr(isEs, "Location set from search result.", "Ubicación asignada desde la búsqueda.")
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
                            Text(tr("Open Google Maps", "Abrir Google Maps"), style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = {
                                errorMessage = null
                                statusMessage = null
                                onGetCurrentGps(
                                    { lat, lng ->
                                        latText = RangeLocationUtils.formatCoord(lat)
                                        lngText = RangeLocationUtils.formatCoord(lng)
                                        statusMessage = tr(isEs, "Captured current GPS coordinates.", "Coordenadas GPS actuales capturadas.")
                                    },
                                    { err -> errorMessage = err }
                                )
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(tr("Use Current GPS", "Usar GPS actual"), style = MaterialTheme.typography.labelMedium)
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
                                statusMessage = tr(isEs, "Extracted GPS coordinates from Google Maps link!", "Coordenadas GPS extraídas del enlace.")
                                errorMessage = null
                            }
                        },
                        label = { Text(tr("Paste Google Maps URL or lat, lng", "Pegar URL de Google Maps o lat, lng")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text(tr("Street Address", "Dirección")) },
                        singleLine = false,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = latText,
                            onValueChange = { latText = it.filter { c -> c.isDigit() || c == '.' || c == '-' } },
                            label = { Text(tr("Latitude", "Latitud")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = lngText,
                            onValueChange = { lngText = it.filter { c -> c.isDigit() || c == '.' || c == '-' } },
                            label = { Text(tr("Longitude", "Longitud")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SelectOrCustomDropdownField(
                            value = radiusText,
                            onValueChange = { radiusText = it },
                            label = tr("Radius (ft)", "Radio (ft)"),
                            options = RangePresetCatalog.GEOFENCE_RADII_FT.map { it.toString() },
                            digitsOnly = true,
                            allowCustom = false,
                            optionLabel = { "$it ft" },
                            modifier = Modifier.width(142.dp)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Switch(checked = autoTrack, onCheckedChange = { autoTrack = it })
                            Text(tr("Auto-track visits", "Rastrear visitas"), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                } else {
                    Text(
                        text = tr(
                            "Home is reserved for Dry Fire sessions and is never geofence-tracked.",
                            "Casa está reservada para sesiones de tiro en seco y nunca activa rastreo GPS."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(tr("Notes (bay distances, hours, membership)", "Notas (distancias, horarios, membresía)")) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag(TestTags.RANGE_NOTES_INPUT)
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !savingWithGeocode,
                modifier = Modifier.testTag(TestTags.RANGE_SAVE_BTN),
                onClick = {
                    if (!isHome && name.isBlank()) {
                        errorMessage = tr(isEs, "Range name is required.", "El nombre del campo es obligatorio.")
                        return@Button
                    }
                    val lat = latText.toDoubleOrNull()?.takeIf { it in -90.0..90.0 }
                    val lng = lngText.toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
                    if ((latText.isNotBlank() || lngText.isNotBlank()) && (lat == null || lng == null)) {
                        errorMessage = tr(
                            isEs,
                            "Enter valid latitude (-90..90) and longitude (-180..180), or leave both blank.",
                            "Ingresa una latitud (-90..90) y longitud (-180..180) válidas, o déjalas vacías."
                        )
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
                Text(if (savingWithGeocode) tr("Locating...", "Ubicando...") else tr("Save Range", "Guardar campo"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(TestTags.RANGE_CANCEL_BTN)
            ) { Text(tr("Cancel", "Cancelar")) }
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
                        text = tr("Shooting Ranges Within 50 Miles", "Campos de tiro a menos de 50 millas"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text(tr("Close", "Cerrar"))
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
                            text = tr("Finding shooting ranges near your current location...", "Buscando campos de tiro cerca de tu ubicación..."),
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
                            Text(tr("Retry", "Reintentar"))
                        }
                        OutlinedButton(onClick = onAddManually, shape = RoundedCornerShape(10.dp)) {
                            Text(tr("Add Manually", "Agregar manualmente"))
                        }
                    }
                }

                results.isEmpty() -> {
                    Text(
                        text = tr(
                            "No new shooting ranges were found within 50 miles of your current location. You can still add your local range manually by name or Google Maps link.",
                            "No se encontraron nuevos campos de tiro a menos de 50 millas. Aún puedes agregar tu campo manualmente por nombre o enlace de Google Maps."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(onClick = onAddManually, shape = RoundedCornerShape(10.dp)) {
                            Text(tr("Add Manually", "Agregar manualmente"))
                        }
                        OutlinedButton(onClick = onRetry, shape = RoundedCornerShape(10.dp)) {
                            Text(tr("Search Again", "Buscar de nuevo"))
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
                            text = tr(
                                "Check the ranges you shoot at (${results.size} found):",
                                "Marca los campos donde disparas (${results.size} encontrados):"
                            ),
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
                                    text = if (allSelected) tr("Clear All", "Quitar todos") else tr("Select All", "Seleccionar todos"),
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
                                text = if (count > 0) tr("Add Selected ($count)", "Agregar ($count)") else tr("Add Selected Ranges", "Agregar seleccionados"),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(onClick = onAddManually, shape = RoundedCornerShape(10.dp)) {
                            Text(tr("Add Manually", "Agregar manualmente"))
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
