package com.rangevault.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rangevault.domain.RangeLocationUtils
import com.rangevault.domain.RangePresetCatalog
import com.rangevault.domain.SessionFirearmSelectionHelper
import com.rangevault.domain.ShooterHandedness
import com.rangevault.domain.TargetAnalyzer
import com.rangevault.i18n.LocalIsSpanish
import com.rangevault.i18n.localizedLabel
import com.rangevault.i18n.tr
import com.rangevault.model.DrillEntry
import com.rangevault.model.Firearm
import com.rangevault.model.FirearmEntry
import com.rangevault.model.PhotoUploadStatus
import com.rangevault.model.RangeLocation
import com.rangevault.model.Session
import com.rangevault.model.SessionPhoto
import com.rangevault.model.SessionType
import com.rangevault.platform.PlatformBridge
import com.rangevault.state.RangeVaultUiState
import com.rangevault.ui.TestTags
import com.rangevault.ui.enableTestTagsAsResourceId
import com.rangevault.ui.components.DryFireTimerDialog
import com.rangevault.ui.components.ComboDropdownField
import com.rangevault.ui.components.IsoDatePickerField
import com.rangevault.ui.components.SelectOrCustomDropdownField
import com.rangevault.ui.components.TargetAnalyzerDialog
import com.rangevault.ui.icons.RangeIcons
import com.rangevault.ui.theme.RangeColors

private val ROUND_QUICK_CHIPS = listOf(50, 100, 150, 200, 250)

private data class DraftSessionSnapshot(
    val sessionType: SessionType,
    val sessionDate: String,
    val location: String,
    val instructorOrOrg: String,
    val durationText: String,
    val notes: String,
    val entries: List<FirearmEntry>,
    val photos: List<SessionPhoto>
)

private data class InlineFirearmRequest(
    val replaceEntryIndex: Int?,
    val borrowedOrRented: Boolean
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SessionLoggerScreen(
    state: RangeVaultUiState,
    editingSession: Session?,
    onCancel: () -> Unit,
    onSave: (Session) -> Unit,
    onDelete: (String) -> Unit,
    onCapturePhoto: (sessionId: String, firearmId: String?, distanceYds: Int?, caption: String?, onAdded: (SessionPhoto, Boolean, Boolean) -> Unit) -> Unit,
    onPickGooglePhotos: (sessionId: String, firearmId: String?, distanceYds: Int?, caption: String?, onAdded: (SessionPhoto, Boolean, Boolean) -> Unit) -> Unit,
    onPasteClipboardPhoto: (sessionId: String, firearmId: String?, distanceYds: Int?, caption: String?, onAdded: (SessionPhoto, Boolean, Boolean) -> Unit) -> Unit,
    onDismissPhotoStatus: () -> Unit = {},
    onCancelGooglePhotos: () -> Unit = {},
    onSetDefaultFirearm: (String) -> Unit = {},
    onSaveFirearm: (Firearm) -> Unit = {},
    onCreateFirearm: (Firearm, (Firearm) -> Unit) -> Unit = { f, cb -> onSaveFirearm(f); cb(f) },
    onFinishActiveVisit: (String) -> Unit = {},
    onSelectHandedness: (ShooterHandedness) -> Unit = {},
    onLoadPhotoBlob: (photoId: String, onLoaded: (String?) -> Unit) -> Unit = { _, cb -> cb(null) },
    onRequestUpgrade: () -> Unit = {},
    onShowUndoToast: (message: String, undoLabel: String, onUndo: () -> Unit) -> Unit = { _, _, _ -> }
) {
    val isEs = LocalIsSpanish.current
    val activeFirearms = remember(state.firearms) { state.firearms.filter { it.isActive } }
    val savedShootingRanges = remember(state.ranges) {
        state.ranges.filterNot { it.isHome || it.id == RangeLocation.HOME_RANGE_ID }
    }
    // Key draft form state strictly on editingSession?.id so background Firestore updates
    // (such as departure geofence updating durationMinutes/endedAt) NEVER wipe unsaved edits!
    val sessionKey = editingSession?.id
    val draftSessionId = remember(sessionKey) {
        editingSession?.id?.takeIf { it.isNotBlank() } ?: "sess-${PlatformBridge.generateUuid().take(12)}"
    }

    var sessionType by remember(sessionKey) { mutableStateOf(editingSession?.sessionType ?: SessionType.LIVE_FIRE) }
    var sessionDate by remember(sessionKey) { mutableStateOf(editingSession?.sessionDate ?: PlatformBridge.todayIsoDate()) }
    var selectedRangeId by remember(sessionKey) {
        mutableStateOf(
            if (editingSession?.sessionType == SessionType.DRY_FIRE) {
                RangeLocation.HOME_RANGE_ID
            } else {
                editingSession?.rangeId
                    ?: editingSession?.location?.let { loc ->
                        savedShootingRanges.firstOrNull { it.name.equals(loc.trim(), ignoreCase = true) }?.id
                    }
                    ?: state.autocomplete.mostRecentLocation?.let { recent ->
                        savedShootingRanges.firstOrNull { it.name.equals(recent.trim(), ignoreCase = true) }?.id
                    }
            }
        )
    }
    var location by remember(sessionKey) {
        val initialLoc = when {
            editingSession?.sessionType == SessionType.DRY_FIRE -> RangeLocation.HOME_RANGE_NAME
            editingSession != null -> editingSession.location.orEmpty()
            else -> state.autocomplete.mostRecentLocation
                ?.takeIf { !RangeLocationUtils.isHomeName(it) }
                ?: savedShootingRanges.firstOrNull()?.name.orEmpty()
        }
        mutableStateOf(initialLoc)
    }
    var instructorOrOrg by remember(sessionKey) { mutableStateOf(editingSession?.instructorOrOrg.orEmpty()) }
    var durationText by remember(sessionKey) { mutableStateOf(editingSession?.durationMinutes?.toString().orEmpty()) }
    var notes by remember(sessionKey) { mutableStateOf(editingSession?.notes.orEmpty()) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var showZeroRoundsConfirm by remember { mutableStateOf(false) }
    var showUnsavedCloseConfirm by remember { mutableStateOf(false) }

    // Safely sync auto-calculated duration when departure stops the clock while editor is open
    LaunchedEffect(sessionKey, editingSession?.durationMinutes) {
        val autoDuration = editingSession?.durationMinutes
        if (autoDuration != null && durationText.isBlank()) {
            durationText = autoDuration.toString()
        }
    }

    val entries = remember(sessionKey) {
        mutableStateListOf<FirearmEntry>().apply {
            if (editingSession != null && editingSession.firearmEntries.isNotEmpty()) {
                addAll(editingSession.firearmEntries)
            } else if (activeFirearms.isNotEmpty()) {
                val defaultGun = activeFirearms.firstOrNull { it.isDefault } ?: activeFirearms.first()
                val defaultRounds = if (editingSession?.autoLogged == true || editingSession?.needsReview == true) 0 else 100
                add(
                    FirearmEntry(
                        firearmId = defaultGun.id,
                        firearmNameSnapshot = defaultGun.name,
                        roundsFired = defaultRounds,
                        ammoGrain = 124,
                        ammoType = "FMJ"
                    )
                )
            }
        }
    }

    val photos = remember(sessionKey) {
        mutableStateListOf<SessionPhoto>().apply {
            if (editingSession != null) addAll(editingSession.photos)
        }
    }

    var showAddPistolMenu by remember { mutableStateOf(false) }
    var inlineFirearmRequest by remember { mutableStateOf<InlineFirearmRequest?>(null) }
    var analyzingPhotoIndex by remember { mutableStateOf<Int?>(null) }
    var analyzingAutoHint by remember { mutableStateOf(false) }
    var analyzingRaggedHint by remember { mutableStateOf(false) }
    var showDryFireTimer by remember { mutableStateOf(false) }

    val initialSnapshot = remember(sessionKey) {
        DraftSessionSnapshot(
            sessionType = sessionType,
            sessionDate = sessionDate,
            location = location,
            instructorOrOrg = instructorOrOrg,
            durationText = durationText,
            notes = notes,
            entries = entries.toList(),
            photos = photos.toList()
        )
    }

    val hasUnsavedChanges = sessionType != initialSnapshot.sessionType ||
        sessionDate != initialSnapshot.sessionDate ||
        location != initialSnapshot.location ||
        instructorOrOrg != initialSnapshot.instructorOrOrg ||
        durationText != initialSnapshot.durationText ||
        notes != initialSnapshot.notes ||
        entries.toList() != initialSnapshot.entries ||
        photos.toList() != initialSnapshot.photos

    val totalRounds = if (sessionType == SessionType.DRY_FIRE) 0 else entries.sumOf { it.roundsFired.coerceAtLeast(0) }

    fun buildAndCommitSession() {
        val isDry = sessionType == SessionType.DRY_FIRE
        val resolvedRangeId = if (isDry) {
            RangeLocation.HOME_RANGE_ID
        } else {
            selectedRangeId ?: savedShootingRanges.firstOrNull {
                it.name.equals(location.trim(), ignoreCase = true)
            }?.id
        }
        val built = Session(
            id = draftSessionId,
            sessionDate = sessionDate.trim(),
            sessionType = sessionType,
            rangeId = resolvedRangeId,
            location = if (isDry) RangeLocation.HOME_RANGE_NAME else location.trim().takeIf { it.isNotEmpty() },
            instructorOrOrg = instructorOrOrg.trim().takeIf { it.isNotEmpty() },
            durationMinutes = durationText.trim().toIntOrNull()?.coerceAtLeast(0),
            totalRounds = totalRounds,
            firearmIds = entries.map { it.firearmId }.distinct(),
            firearmEntries = entries.toList(),
            photos = photos.toList(),
            notes = notes.trim().takeIf { it.isNotEmpty() },
            importHash = editingSession?.importHash,
            startedAt = editingSession?.startedAt,
            endedAt = editingSession?.endedAt,
            isActiveVisit = if (isDry) false else (editingSession?.isActiveVisit ?: false),
            autoLogged = editingSession?.autoLogged ?: false,
            needsReview = false,
            createdAt = editingSession?.createdAt
        )
        onSave(built)
    }

    fun attemptSave() {
        if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(sessionDate.trim())) {
            validationError = tr(isEs, "Date must be formatted as YYYY-MM-DD.", "La fecha debe tener formato AAAA-MM-DD.")
            return
        }
        if (entries.isEmpty()) {
            validationError = tr(isEs, "Add at least one firearm to this session.", "Agrega al menos un arma a esta sesión.")
            return
        }
        if (SessionFirearmSelectionHelper.hasDuplicateFirearms(entries)) {
            validationError = tr(
                isEs,
                "Each firearm can only be added once per session. Remove duplicate entries.",
                "Cada arma solo se puede agregar una vez por sesión. Elimina las entradas duplicadas."
            )
            return
        }
        validationError = null
        val isAutoLiveWithZero = sessionType == SessionType.LIVE_FIRE &&
            totalRounds == 0 &&
            (editingSession?.autoLogged == true || editingSession?.needsReview == true)
        if (isAutoLiveWithZero) {
            showZeroRoundsConfirm = true
            return
        }
        buildAndCommitSession()
    }

    val focusManager = LocalFocusManager.current

    Column(modifier = Modifier.fillMaxSize()) {
        // Header bar (tapping non-button header area dismisses the soft keyboard on iOS/Android)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { focusManager.clearFocus() }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(
                        modifier = Modifier.testTag(TestTags.SESSION_CLOSE_BTN),
                        onClick = {
                            if (hasUnsavedChanges) {
                                showUnsavedCloseConfirm = true
                            } else {
                                onCancel()
                            }
                        }
                    ) {
                        Icon(RangeIcons.Close, contentDescription = tr("Close", "Cerrar"))
                    }
                    Column {
                        Text(
                            text = when {
                                editingSession == null -> tr("Log Session", "Registrar sesión")
                                editingSession.needsReview && !editingSession.isActiveVisit -> tr("Fill In Past Visit", "Completar visita")
                                editingSession.isActiveVisit -> tr("Live Range Visit", "Visita activa al campo")
                                else -> tr("Edit Session", "Editar sesión")
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (sessionType == SessionType.DRY_FIRE) {
                                tr("Dry Fire (0 live rds)", "Tiro en seco (0 disp. reales)")
                            } else {
                                tr("$totalRounds total rounds", "$totalRounds disparos totales")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Button(
                    onClick = { attemptSave() },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag(TestTags.SESSION_SAVE_BTN)
                ) {
                    Icon(RangeIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("Save", "Guardar"), fontWeight = FontWeight.Bold)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (editingSession?.isActiveVisit == true) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr("Live Range Visit In Progress", "Visita activa en curso"),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = tr(
                                        "Elapsed: ${RangeLocationUtils.computeElapsedMinutes(editingSession.startedAt, PlatformBridge.nowIsoTimestamp())} min • Stops automatically when you leave the range.",
                                        "Transcurrido: ${RangeLocationUtils.computeElapsedMinutes(editingSession.startedAt, PlatformBridge.nowIsoTimestamp())} min • Se detiene al salir del campo."
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            TextButton(onClick = { onFinishActiveVisit(editingSession.id) }) {
                                Text(tr("Stop Clock", "Detener"), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            validationError?.let { err ->
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(err, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            // 1-Tap Session Type Segmented Buttons
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Session Type", "Tipo de sesión"), style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SessionType.entries.forEach { type ->
                            val selected = sessionType == type
                            val typeTag = when (type) {
                                SessionType.LIVE_FIRE -> TestTags.SESSION_TYPE_LIVE_FIRE
                                SessionType.DRY_FIRE -> TestTags.SESSION_TYPE_DRY_FIRE
                                SessionType.CLASS -> TestTags.SESSION_TYPE_CLASS
                                SessionType.MATCH -> TestTags.SESSION_TYPE_MATCH
                            }
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val prevType = sessionType
                                    sessionType = type
                                    if (type == SessionType.DRY_FIRE) {
                                        selectedRangeId = RangeLocation.HOME_RANGE_ID
                                        location = RangeLocation.HOME_RANGE_NAME
                                    } else if (prevType == SessionType.DRY_FIRE || RangeLocationUtils.isHomeName(location)) {
                                        val fallbackRange = state.autocomplete.mostRecentLocation
                                            ?.takeIf { !RangeLocationUtils.isHomeName(it) }
                                            ?: savedShootingRanges.firstOrNull()?.name.orEmpty()
                                        location = fallbackRange
                                        selectedRangeId = savedShootingRanges.firstOrNull {
                                            it.name.equals(fallbackRange, ignoreCase = true)
                                        }?.id
                                    }
                                },
                                label = { Text(type.localizedLabel(isEs), maxLines = 1) },
                                modifier = Modifier.weight(1f).testTag(typeTag)
                            )
                        }
                    }
                }
            }

            // Date, Duration, Location & Instructor
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            IsoDatePickerField(
                                value = sessionDate,
                                onValueChange = { sessionDate = it },
                                label = tr("Date", "Fecha"),
                                modifier = Modifier.weight(1.3f),
                                fieldTestTag = TestTags.SESSION_DATE_INPUT
                            )
                            OutlinedTextField(
                                value = durationText,
                                onValueChange = { durationText = it.filter(Char::isDigit) },
                                label = { Text("Min") },
                                singleLine = true,
                                modifier = Modifier.weight(0.7f).testTag(TestTags.SESSION_DURATION_INPUT)
                            )
                        }

                        if (sessionType == SessionType.DRY_FIRE) {
                            // Dry fire is always locked to the special Home location and never offers shooting ranges
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = RangeColors.SkyInfo.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, RangeColors.SkyInfo.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = RangeIcons.Home,
                                        contentDescription = null,
                                        tint = RangeColors.SkyInfo,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text(
                                            text = tr("Location: Home", "Ubicación: Casa"),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = RangeColors.SkyInfo
                                        )
                                        Text(
                                            text = tr("Dry fire is always recorded at Home.", "El tiro en seco siempre se registra en Casa."),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = { showDryFireTimer = true },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().testTag(TestTags.SESSION_DRY_FIRE_TIMER_BTN)
                            ) {
                                Icon(RangeIcons.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = tr("Open Dry-Fire Par Timer (Mic Click Stop)", "Abrir temporizador de tiro en seco (Mic)"),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        } else {
                            if (savedShootingRanges.isNotEmpty()) {
                                Text(
                                    text = tr("Saved Ranges", "Campos guardados"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    savedShootingRanges.forEach { r ->
                                        val isPicked = selectedRangeId == r.id ||
                                            location.trim().equals(r.name.trim(), ignoreCase = true)
                                        FilterChip(
                                            selected = isPicked,
                                            onClick = {
                                                selectedRangeId = r.id
                                                location = r.name
                                            },
                                            label = { Text(r.name, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = location,
                                onValueChange = { typed ->
                                    location = typed
                                    selectedRangeId = savedShootingRanges.firstOrNull {
                                        it.name.equals(typed.trim(), ignoreCase = true)
                                    }?.id
                                },
                                label = { Text(tr("Shooting Range / Location", "Campo de tiro / Ubicación")) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (sessionType == SessionType.CLASS || sessionType == SessionType.MATCH || instructorOrOrg.isNotBlank()) {
                            OutlinedTextField(
                                value = instructorOrOrg,
                                onValueChange = { instructorOrOrg = it },
                                label = { Text(tr("Instructor / Training Org / Match Club", "Instructor / Escuela / Club")) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (state.autocomplete.instructors.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    state.autocomplete.instructors.take(5).forEach { inst ->
                                        AssistChip(
                                            onClick = { instructorOrOrg = inst },
                                            label = { Text(inst, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Multi-Pistol Entry Cards Header
            item {
                val availableToAdd = SessionFirearmSelectionHelper.availableToAdd(activeFirearms, entries)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("Firearms Used (${entries.size})", "Armas usadas (${entries.size})"),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.testTag(TestTags.SESSION_FIREARMS_HEADER)
                    )
                    BoxDropdownAddPistol(
                        expanded = showAddPistolMenu,
                        onExpand = { showAddPistolMenu = true },
                        onDismiss = { showAddPistolMenu = false },
                        firearms = availableToAdd,
                        hasAnyActiveFirearms = activeFirearms.isNotEmpty(),
                        onSelect = { firearm ->
                            if (entries.none { it.firearmId == firearm.id }) {
                                entries.add(
                                    FirearmEntry(
                                        firearmId = firearm.id,
                                        firearmNameSnapshot = firearm.name,
                                        roundsFired = if (sessionType == SessionType.DRY_FIRE) 0 else 100,
                                        ammoGrain = RangePresetCatalog.ammoGrainsForCaliber(firearm.caliber).firstOrNull() ?: 124,
                                        ammoType = "FMJ"
                                    )
                                )
                            }
                            showAddPistolMenu = false
                        },
                        onAddNewRented = {
                            showAddPistolMenu = false
                            inlineFirearmRequest = InlineFirearmRequest(replaceEntryIndex = null, borrowedOrRented = true)
                        },
                        onAddNewOwned = {
                            showAddPistolMenu = false
                            inlineFirearmRequest = InlineFirearmRequest(replaceEntryIndex = null, borrowedOrRented = false)
                        }
                    )
                }
            }

            // Individual Pistol Entry Cards
            itemsIndexed(entries) { idx, entry ->
                val matchedGun = state.firearms.firstOrNull { it.id == entry.firearmId }
                val customGrainsForCaliber = remember(state.sessions, state.firearms, matchedGun?.caliber) {
                    val targetCal = matchedGun?.caliber?.trim()
                    if (targetCal.isNullOrEmpty()) {
                        state.autocomplete.ammoGrains
                    } else {
                        val matchingGunIds = state.firearms
                            .filter { it.caliber.trim().equals(targetCal, ignoreCase = true) }
                            .mapTo(HashSet()) { it.id }
                        state.sessions.flatMap { s ->
                            s.firearmEntries
                                .filter { it.firearmId in matchingGunIds }
                                .mapNotNull { it.ammoGrain?.takeIf { g -> g > 0 } }
                        }.distinct()
                    }
                }
                val switchCandidates = SessionFirearmSelectionHelper.switchableForEntry(activeFirearms, entries, idx)
                val otherUsedFirearmIds = entries.filterIndexed { i, _ -> i != idx }.mapTo(HashSet()) { it.firearmId }
                val cardPhotos = photos.withIndex().filter { (_, p) ->
                    p.firearmId == entry.firearmId || (p.firearmId == null && entries.size == 1 && idx == 0)
                }.map { it.index to it.value }
                val reassignTargets = entries.mapNotNull { e ->
                    state.firearms.firstOrNull { it.id == e.firearmId }
                }.distinctBy { it.id }.let { entryGuns ->
                    if (entryGuns.size >= 2) entryGuns else activeFirearms
                }
                PistolEntryEditorCard(
                    entry = entry,
                    firearmCaliber = matchedGun?.caliber,
                    customGrainsForCaliber = customGrainsForCaliber,
                    isDryFire = sessionType == SessionType.DRY_FIRE,
                    canRemove = entries.size > 1,
                    isDefaultFirearm = matchedGun?.isDefault == true && matchedGun.isActive,
                    canSetDefault = matchedGun?.isActive == true && !matchedGun.isDefault,
                    switchCandidates = switchCandidates,
                    autocomplete = state.autocomplete,
                    isPrimaryPhotoTarget = idx == 0,
                    attachedPhotos = cardPhotos,
                    reassignTargets = reassignTargets,
                    showGooglePhotos = state.isFirebaseConfigured && state.user?.isDemoMode != true,
                    photoPickerBusy = state.photoPickerBusy,
                    isPro = state.proState.isPro,
                    canAnalyzeNewTarget = state.proState.canAnalyzeNewTarget,
                    remainingFreeTargets = state.proState.remainingFreeTargets,
                    freeTargetLimit = state.proState.freeTargetLimit,
                    onRequestUpgrade = onRequestUpgrade,
                    onCapturePhoto = { dist, cap, clearCap ->
                        onCapturePhoto(draftSessionId, entry.firearmId, dist, cap) { added, autoCal, ragged ->
                            photos.add(added.copy(firearmId = entry.firearmId))
                            clearCap()
                            analyzingAutoHint = autoCal
                            analyzingRaggedHint = ragged
                            analyzingPhotoIndex = photos.lastIndex
                        }
                    },
                    onPickGooglePhotos = { dist, cap, clearCap ->
                        onPickGooglePhotos(draftSessionId, entry.firearmId, dist, cap) { added, autoCal, ragged ->
                            photos.add(added.copy(firearmId = entry.firearmId))
                            clearCap()
                            analyzingAutoHint = autoCal
                            analyzingRaggedHint = ragged
                            analyzingPhotoIndex = photos.lastIndex
                        }
                    },
                    onCancelGooglePhotos = onCancelGooglePhotos,
                    onPastePhoto = { dist, cap, clearCap ->
                        onPasteClipboardPhoto(draftSessionId, entry.firearmId, dist, cap) { added, autoCal, ragged ->
                            photos.add(added.copy(firearmId = entry.firearmId))
                            clearCap()
                            analyzingAutoHint = autoCal
                            analyzingRaggedHint = ragged
                            analyzingPhotoIndex = photos.lastIndex
                        }
                    },
                    onAnalyzePhoto = { pIdx ->
                        analyzingAutoHint = false
                        analyzingRaggedHint = false
                        analyzingPhotoIndex = pIdx
                    },
                    onReassignPhoto = { pIdx, newFirearmId ->
                        if (pIdx in photos.indices) {
                            photos[pIdx] = photos[pIdx].copy(firearmId = newFirearmId)
                        }
                    },
                    onDeletePhoto = { pIdx ->
                        if (pIdx in photos.indices) {
                            PlatformBridge.deletePendingPhoto(photos[pIdx].photoId)
                            photos.removeAt(pIdx)
                        }
                    },
                    onChange = { updated ->
                        val oldId = entry.firearmId
                        if (updated.firearmId == oldId || updated.firearmId !in otherUsedFirearmIds) {
                            entries[idx] = updated
                            if (updated.firearmId != oldId && oldId !in otherUsedFirearmIds) {
                                for (pIdx in photos.indices) {
                                    if (photos[pIdx].firearmId == oldId) {
                                        photos[pIdx] = photos[pIdx].copy(firearmId = updated.firearmId)
                                    }
                                }
                            }
                        }
                    },
                    onSetDefault = { onSetDefaultFirearm(entry.firearmId) },
                    onRemove = { entries.removeAt(idx) },
                    onCreateAndSwitchFirearm = { borrowedOrRented ->
                        inlineFirearmRequest = InlineFirearmRequest(
                            replaceEntryIndex = idx,
                            borrowedOrRented = borrowedOrRented
                        )
                    }
                )
            }

            // Shared photo status banner (visible once when picker / clipboard reports feedback)
            state.photoStatusMessage?.let { statusMsg ->
                item {
                    val statusColor = when {
                        state.photoStatusIsError -> MaterialTheme.colorScheme.error
                        state.photoPickerBusy -> MaterialTheme.colorScheme.primary
                        else -> RangeColors.TacticalAmber
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = statusColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = statusMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = statusColor,
                                modifier = Modifier.weight(1f)
                            )
                            if (state.photoPickerBusy) {
                                TextButton(onClick = onCancelGooglePhotos) {
                                    Text(tr("Cancel", "Cancelar"), color = statusColor, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                IconButton(
                                    onClick = onDismissPhotoStatus,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = RangeIcons.Close,
                                        contentDescription = tr("Dismiss message", "Cerrar mensaje"),
                                        tint = statusColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Fallback card for legacy unassigned photos or photos whose firearm was removed from this session
            val unassignedPhotos = photos.withIndex().filter { (_, p) ->
                val fId = p.firearmId
                if (fId == null) entries.size > 1 else entries.none { it.firearmId == fId }
            }.map { it.index to it.value }
            if (unassignedPhotos.isNotEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, RangeColors.TacticalAmber.copy(alpha = 0.5f))
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = tr(
                                    "Unassigned Target Photos (${unassignedPhotos.size})",
                                    "Fotos de blancos sin asignar (${unassignedPhotos.size})"
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                color = RangeColors.TacticalAmber
                            )
                            unassignedPhotos.forEach { (pIdx, photo) ->
                                val reassignTargets = entries.mapNotNull { e ->
                                    state.firearms.firstOrNull { it.id == e.firearmId }
                                }.distinctBy { it.id }
                                SessionPhotoRow(
                                    photo = photo,
                                    fallbackIndex = pIdx,
                                    firearmName = photo.firearmId?.let { id ->
                                        state.firearms.firstOrNull { it.id == id }?.name
                                    },
                                    reassignTargets = reassignTargets,
                                    onReassign = { newId ->
                                        if (pIdx in photos.indices) {
                                            photos[pIdx] = photos[pIdx].copy(firearmId = newId)
                                        }
                                    },
                                    onAnalyze = {
                                        analyzingAutoHint = false
                                        analyzingRaggedHint = false
                                        analyzingPhotoIndex = pIdx
                                    },
                                    onDelete = {
                                        if (pIdx in photos.indices) {
                                            PlatformBridge.deletePendingPhoto(photos[pIdx].photoId)
                                            photos.removeAt(pIdx)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Takeaways & Notes
            item {
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(tr("Takeaways, Grip/Trigger Notes, Malfunctions", "Notas, agarre/gatillo, fallas o aprendizajes")) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag(TestTags.SESSION_NOTES_INPUT)
                )
            }

            // Delete button when editing existing session
            if (editingSession != null) {
                item {
                    OutlinedButton(
                        onClick = { onDelete(editingSession.id) },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth().testTag(TestTags.SESSION_DELETE_BTN)
                    ) {
                        Icon(RangeIcons.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Delete Session & Recalculate Rounds", "Eliminar sesión y recalcular disparos"))
                    }
                }
            }

            item { Spacer(Modifier.height(32.dp)) }
        }
    }

    if (showUnsavedCloseConfirm) {
        AlertDialog(
            modifier = Modifier.enableTestTagsAsResourceId(),
            onDismissRequest = { showUnsavedCloseConfirm = false },
            title = { Text(tr("Save Session Before Closing?", "¿Guardar sesión antes de cerrar?")) },
            text = {
                Text(
                    tr(
                        "You have unsaved data in this session. Would you like to save it before closing?",
                        "Tienes datos sin guardar en esta sesión. ¿Deseas guardarlos antes de cerrar?"
                    )
                )
            },
            confirmButton = {
                Button(
                    modifier = Modifier.testTag(TestTags.SESSION_UNSAVED_SAVE_BTN),
                    onClick = {
                        showUnsavedCloseConfirm = false
                        attemptSave()
                    }
                ) {
                    Text(tr("Save", "Guardar"), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        modifier = Modifier.testTag(TestTags.SESSION_UNSAVED_DISCARD_BTN),
                        onClick = {
                            showUnsavedCloseConfirm = false
                            onCancel()
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text(tr("Discard", "Descartar"))
                    }
                    TextButton(
                        modifier = Modifier.testTag(TestTags.SESSION_UNSAVED_KEEP_BTN),
                        onClick = { showUnsavedCloseConfirm = false }
                    ) {
                        Text(tr("Keep Editing", "Seguir"))
                    }
                }
            }
        )
    }

    if (showZeroRoundsConfirm) {
        AlertDialog(
            onDismissRequest = { showZeroRoundsConfirm = false },
            title = { Text(tr("Save with 0 Rounds?", "¿Guardar con 0 disparos?")) },
            text = {
                Text(
                    tr(
                        "This auto-timed Live Fire visit still has 0 rounds logged. Tap 'Enter Rounds' to record how many rounds you shot, or 'Save Anyway' to save with 0 rounds.",
                        "Esta visita automática aún tiene 0 disparos. Toca 'Ingresar disparos' para agregar cuántos tiraste, o 'Guardar así' para dejarla en 0."
                    )
                )
            },
            confirmButton = {
                Button(onClick = { showZeroRoundsConfirm = false }) {
                    Text(tr("Enter Rounds", "Ingresar disparos"))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showZeroRoundsConfirm = false
                    buildAndCommitSession()
                }) {
                    Text(tr("Save Anyway", "Guardar así"))
                }
            }
        )
    }

    val openIdx = analyzingPhotoIndex
    if (openIdx != null && openIdx in photos.indices) {
        TargetAnalyzerDialog(
            photo = photos[openIdx],
            firearms = state.firearms,
            customDistancesYds = state.autocomplete.targetDistancesYds,
            autoCalibratedHint = analyzingAutoHint,
            raggedClusterHint = analyzingRaggedHint,
            readOnly = false,
            handedness = state.shooterHandedness,
            onSelectHandedness = onSelectHandedness,
            onLoadPhotoBlob = onLoadPhotoBlob,
            onDismiss = { analyzingPhotoIndex = null },
            onSave = { updated ->
                photos[openIdx] = updated
                analyzingPhotoIndex = null
            }
        )
    }

    if (showDryFireTimer) {
        fun applyDryFireElapsedMinutes(addedMinutes: Int) {
            if (addedMinutes <= 0) return
            val prevDuration = durationText
            val currentMin = prevDuration.trim().toIntOrNull()?.coerceAtLeast(0) ?: 0
            durationText = (currentMin + addedMinutes).toString()
            val toastMsg = tr(
                isEs,
                "Added dry fire time $addedMinutes ${if (addedMinutes == 1) "minute" else "minutes"} to session",
                "Se agregó tiempo de tiro en seco: $addedMinutes ${if (addedMinutes == 1) "minuto" else "minutos"} a la sesión"
            )
            onShowUndoToast(toastMsg, tr(isEs, "Undo", "Deshacer")) {
                durationText = prevDuration
            }
        }

        DryFireTimerDialog(
            firearms = state.firearms,
            initialFirearmId = entries.firstOrNull()?.firearmId,
            saveButtonLabel = tr("Add Drill to This Session", "Agregar ejercicio a esta sesión"),
            dryFireModelBetaEnabled = state.user?.dryFireModelBeta == true,
            isSignedInForCloudReport = state.user?.let { !it.isDemoMode } == true,
            onDismiss = { elapsedMinutes, _ ->
                showDryFireTimer = false
                applyDryFireElapsedMinutes(elapsedMinutes)
            },
            onSaveResult = { res ->
                for (str in res.strings) {
                    val drill = com.rangevault.domain.DryFireAnalyticsHelper.buildDrillEntry(
                        drillName = str.drillName,
                        repTimesSec = str.repTimesSec,
                        parTimeSec = str.parTimeSec,
                        notes = str.notes
                    )
                    val targetGunId = str.firearm?.id ?: entries.firstOrNull()?.firearmId
                    val existingIdx = entries.indexOfFirst { it.firearmId == targetGunId }
                    if (existingIdx >= 0) {
                        val cur = entries[existingIdx]
                        entries[existingIdx] = cur.copy(drills = cur.drills + drill)
                    } else if (str.firearm != null) {
                        entries.add(
                            FirearmEntry(
                                firearmId = str.firearm.id,
                                firearmNameSnapshot = str.firearm.name,
                                roundsFired = 0,
                                drills = listOf(drill)
                            )
                        )
                    }
                }
                showDryFireTimer = false
                applyDryFireElapsedMinutes(res.durationMinutes)
            },
            onSaveFirearm = onSaveFirearm
        )
    }

    inlineFirearmRequest?.let { req ->
        FirearmEditorDialog(
            initial = null,
            defaultBorrowedOrRented = req.borrowedOrRented,
            existingFirearms = state.firearms,
            onDismiss = { inlineFirearmRequest = null },
            onSave = { newFirearm ->
                val replaceIdx = req.replaceEntryIndex
                inlineFirearmRequest = null
                onCreateFirearm(newFirearm) { saved ->
                    if (replaceIdx != null && replaceIdx in entries.indices) {
                        val current = entries[replaceIdx]
                        entries[replaceIdx] = current.copy(
                            firearmId = saved.id,
                            firearmNameSnapshot = saved.name
                        )
                    } else if (entries.none { it.firearmId == saved.id }) {
                        entries.add(
                            FirearmEntry(
                                firearmId = saved.id,
                                firearmNameSnapshot = saved.name,
                                roundsFired = if (sessionType == SessionType.DRY_FIRE) 0 else 100,
                                ammoGrain = RangePresetCatalog.ammoGrainsForCaliber(saved.caliber).firstOrNull() ?: 124,
                                ammoType = "FMJ"
                            )
                        )
                    }
                }
            }
        )
    }
}

@Composable
private fun BoxDropdownAddPistol(
    expanded: Boolean,
    onExpand: () -> Unit,
    onDismiss: () -> Unit,
    firearms: List<Firearm>,
    hasAnyActiveFirearms: Boolean = firearms.isNotEmpty(),
    onSelect: (Firearm) -> Unit,
    onAddNewRented: () -> Unit = {},
    onAddNewOwned: () -> Unit = {}
) {
    androidx.compose.foundation.layout.Box {
        OutlinedButton(
            onClick = onExpand,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.testTag(TestTags.SESSION_ADD_FIREARM_BTN)
        ) {
            Icon(RangeIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(tr("Add Firearm", "Agregar arma"))
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismiss,
            modifier = Modifier.enableTestTagsAsResourceId()
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        tr("+ New Rented / Borrowed Firearm...", "+ Nueva arma rentada / prestada..."),
                        fontWeight = FontWeight.SemiBold,
                        color = RangeColors.SkyInfo
                    )
                },
                onClick = onAddNewRented,
                modifier = Modifier.testTag(TestTags.SESSION_ADD_RENTED_FIREARM_BTN)
            )
            DropdownMenuItem(
                text = {
                    Text(
                        tr("+ New Owned Firearm...", "+ Nueva arma propia..."),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                },
                onClick = onAddNewOwned,
                modifier = Modifier.testTag(TestTags.SESSION_ADD_OWNED_FIREARM_BTN)
            )
            if (firearms.isNotEmpty()) {
                HorizontalDivider()
                val defaultSuffix = tr(" • Default", " • Principal")
                firearms.forEach { gun ->
                    val defaultTag = if (gun.isDefault) defaultSuffix else ""
                    DropdownMenuItem(
                        text = { Text("${gun.name} (${gun.caliber})$defaultTag") },
                        onClick = { onSelect(gun) },
                        modifier = Modifier.testTag(TestTags.sessionAddFirearmOption(gun.name))
                    )
                }
            } else if (hasAnyActiveFirearms) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = {
                        Text(
                            tr("All active firearms added", "Todas las armas activas agregadas"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = {},
                    enabled = false
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PistolEntryEditorCard(
    entry: FirearmEntry,
    firearmCaliber: String? = null,
    customGrainsForCaliber: List<Int> = emptyList(),
    isDryFire: Boolean,
    canRemove: Boolean,
    isDefaultFirearm: Boolean,
    canSetDefault: Boolean,
    switchCandidates: List<Firearm>,
    autocomplete: com.rangevault.domain.AutocompleteMemory,
    isPrimaryPhotoTarget: Boolean = false,
    attachedPhotos: List<Pair<Int, SessionPhoto>> = emptyList(),
    reassignTargets: List<Firearm> = emptyList(),
    showGooglePhotos: Boolean = false,
    photoPickerBusy: Boolean = false,
    isPro: Boolean = true,
    canAnalyzeNewTarget: Boolean = true,
    remainingFreeTargets: Int = 3,
    freeTargetLimit: Int = 3,
    onRequestUpgrade: () -> Unit = {},
    onCapturePhoto: (distanceYds: Int?, caption: String?, clearCaption: () -> Unit) -> Unit = { _, _, _ -> },
    onPickGooglePhotos: (distanceYds: Int?, caption: String?, clearCaption: () -> Unit) -> Unit = { _, _, _ -> },
    onCancelGooglePhotos: () -> Unit = {},
    onPastePhoto: (distanceYds: Int?, caption: String?, clearCaption: () -> Unit) -> Unit = { _, _, _ -> },
    onAnalyzePhoto: (photoIndex: Int) -> Unit = {},
    onReassignPhoto: (photoIndex: Int, newFirearmId: String) -> Unit = { _, _ -> },
    onDeletePhoto: (photoIndex: Int) -> Unit = {},
    onChange: (FirearmEntry) -> Unit,
    onSetDefault: () -> Unit,
    onRemove: () -> Unit,
    onCreateAndSwitchFirearm: (borrowedOrRented: Boolean) -> Unit = {}
) {
    var drillsExpanded by remember { mutableStateOf(entry.drills.isNotEmpty()) }
    var switchMenuOpen by remember { mutableStateOf(false) }
    var photoDistanceDraft by remember(entry.firearmId) { mutableStateOf("25") }
    var photoCaptionDraft by remember(entry.firearmId) { mutableStateOf("") }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    androidx.compose.foundation.layout.Box {
                        TextButton(
                            onClick = { switchMenuOpen = true },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                            modifier = Modifier.testTag(TestTags.sessionEntrySwitchBtn(entry.firearmNameSnapshot))
                        ) {
                            Text(
                                text = "${entry.firearmNameSnapshot} ▾",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        DropdownMenu(
                            expanded = switchMenuOpen,
                            onDismissRequest = { switchMenuOpen = false },
                            modifier = Modifier.enableTestTagsAsResourceId()
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        tr("+ New Rented / Borrowed Firearm...", "+ Nueva arma rentada / prestada..."),
                                        fontWeight = FontWeight.SemiBold,
                                        color = RangeColors.SkyInfo
                                    )
                                },
                                onClick = {
                                    switchMenuOpen = false
                                    onCreateAndSwitchFirearm(true)
                                },
                                modifier = Modifier.testTag(TestTags.SESSION_ADD_RENTED_FIREARM_BTN)
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        tr("+ New Owned Firearm...", "+ Nueva arma propia..."),
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                },
                                onClick = {
                                    switchMenuOpen = false
                                    onCreateAndSwitchFirearm(false)
                                },
                                modifier = Modifier.testTag(TestTags.SESSION_ADD_OWNED_FIREARM_BTN)
                            )
                            if (switchCandidates.isNotEmpty()) {
                                HorizontalDivider()
                                val defaultSuffix = tr(" • Default", " • Principal")
                                switchCandidates.forEach { gun ->
                                    val defaultTag = if (gun.isDefault) defaultSuffix else ""
                                    DropdownMenuItem(
                                        text = { Text("${gun.name} (${gun.caliber})$defaultTag") },
                                        onClick = {
                                            onChange(
                                                entry.copy(
                                                    firearmId = gun.id,
                                                    firearmNameSnapshot = gun.name
                                                )
                                            )
                                            switchMenuOpen = false
                                        },
                                        modifier = Modifier.testTag(TestTags.sessionEntrySwitchOption(gun.name))
                                    )
                                }
                            }
                        }
                    }

                    if (isDefaultFirearm) {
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
                    } else if (canSetDefault) {
                        TextButton(
                            onClick = onSetDefault,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(tr("Set Default", "Hacer principal"), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                if (canRemove) {
                    IconButton(onClick = onRemove) {
                        Icon(RangeIcons.Close, contentDescription = tr("Remove firearm", "Quitar arma"))
                    }
                }
            }

            if (!isDryFire) {
                // Round Count Quick-Chips (+50 .. +250) + direct input
                Text(tr("Rounds Fired", "Disparos realizados"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ROUND_QUICK_CHIPS.forEach { step ->
                        AssistChip(
                            onClick = { onChange(entry.copy(roundsFired = entry.roundsFired + step)) },
                            label = { Text("+$step") },
                            modifier = if (step == 50) Modifier.testTag(TestTags.SESSION_ROUNDS_CHIP_50) else Modifier
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val roundsFocusManager = LocalFocusManager.current
                    OutlinedTextField(
                        value = if (entry.roundsFired == 0) "" else entry.roundsFired.toString(),
                        onValueChange = { v ->
                            onChange(entry.copy(roundsFired = v.filter(Char::isDigit).toIntOrNull() ?: 0))
                        },
                        label = { Text(tr("Rounds", "Disparos")) },
                        placeholder = { Text("0") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { roundsFocusManager.clearFocus() }),
                        modifier = Modifier.width(120.dp).testTag(TestTags.SESSION_ROUNDS_INPUT)
                    )
                    TextButton(onClick = { onChange(entry.copy(roundsFired = 0)) }) {
                        Text(tr("Reset", "Cero"))
                    }
                }

                // Ammo Preset Chips
                Text(tr("Ammo Load", "Munición"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    autocomplete.ammoPresets.forEach { preset ->
                        AssistChip(
                            onClick = {
                                onChange(
                                    entry.copy(
                                        ammoGrain = preset.grain ?: entry.ammoGrain,
                                        ammoType = preset.type ?: entry.ammoType,
                                        ammoBrand = preset.brand ?: entry.ammoBrand
                                    )
                                )
                            },
                            label = { Text(preset.label(), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                val grainOptions = remember(firearmCaliber, customGrainsForCaliber) {
                    RangePresetCatalog.mergeNumericHistoryWithPresets(
                        history = customGrainsForCaliber,
                        presets = RangePresetCatalog.ammoGrainsForCaliber(firearmCaliber)
                    )
                }
                val ammoTypeOptions = remember(autocomplete.ammoTypes) {
                    RangePresetCatalog.mergeHistoryWithPresets(
                        history = autocomplete.ammoTypes,
                        presets = RangePresetCatalog.AMMO_TYPES
                    )
                }
                val brandOptions = remember(autocomplete.ammoBrands) {
                    RangePresetCatalog.mergeHistoryWithPresets(
                        history = autocomplete.ammoBrands,
                        presets = RangePresetCatalog.COMMON_AMMO_BRANDS
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ComboDropdownField(
                        value = entry.ammoGrain?.toString().orEmpty(),
                        onValueChange = { v -> onChange(entry.copy(ammoGrain = v.toIntOrNull())) },
                        label = tr("Grain", "Granos"),
                        options = grainOptions,
                        digitsOnly = true,
                        optionLabel = { "$it gr" },
                        allowClear = true,
                        clearLabel = tr("None", "Ninguno"),
                        modifier = Modifier.weight(1f)
                    )
                    SelectOrCustomDropdownField(
                        value = entry.ammoType.orEmpty(),
                        onValueChange = { onChange(entry.copy(ammoType = it)) },
                        label = tr("Type", "Tipo"),
                        options = ammoTypeOptions,
                        allowClear = true,
                        clearLabel = tr("None", "Ninguno"),
                        modifier = Modifier.weight(1.15f)
                    )
                }
                ComboDropdownField(
                    value = entry.ammoBrand.orEmpty(),
                    onValueChange = { onChange(entry.copy(ammoBrand = it)) },
                    label = tr("Brand", "Marca"),
                    options = brandOptions,
                    allowClear = true,
                    clearLabel = tr("None", "Ninguna"),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Collapsible Drill Logger
            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { drillsExpanded = !drillsExpanded }) {
                    Icon(
                        imageVector = if (drillsExpanded) RangeIcons.ChevronUp else RangeIcons.ChevronDown,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(tr("Drills (${entry.drills.size})", "Ejercicios (${entry.drills.size})"))
                }
                TextButton(onClick = {
                    drillsExpanded = true
                    onChange(entry.copy(drills = entry.drills + DrillEntry(name = "")))
                }) {
                    Icon(RangeIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(tr("Add Drill", "Agregar ejercicio"))
                }
            }

            if (drillsExpanded) {
                entry.drills.forEachIndexed { dIdx, drill ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = drill.name,
                                    onValueChange = { v ->
                                        val updated = entry.drills.toMutableList()
                                        updated[dIdx] = drill.copy(name = v)
                                        onChange(entry.copy(drills = updated))
                                    },
                                    label = { Text(tr("Drill Name", "Nombre del ejercicio")) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = {
                                    val updated = entry.drills.toMutableList().apply { removeAt(dIdx) }
                                    onChange(entry.copy(drills = updated))
                                }) {
                                    Icon(RangeIcons.Delete, contentDescription = tr("Remove drill", "Quitar ejercicio"), tint = MaterialTheme.colorScheme.error)
                                }
                            }

                            if (autocomplete.drillNames.isNotEmpty() && drill.name.isBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    autocomplete.drillNames.take(5).forEach { suggestion ->
                                        AssistChip(
                                            onClick = {
                                                val updated = entry.drills.toMutableList()
                                                updated[dIdx] = drill.copy(name = suggestion)
                                                onChange(entry.copy(drills = updated))
                                            },
                                            label = { Text(suggestion, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                            }

                            val drillDistanceOptions = remember(autocomplete.targetDistancesYds) {
                                RangePresetCatalog.mergeNumericHistoryWithPresets(
                                    history = autocomplete.targetDistancesYds,
                                    presets = RangePresetCatalog.TARGET_DISTANCES_YDS
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ComboDropdownField(
                                    value = drill.distanceYds?.toString().orEmpty(),
                                    onValueChange = { v ->
                                        val updated = entry.drills.toMutableList()
                                        updated[dIdx] = drill.copy(distanceYds = v.toIntOrNull())
                                        onChange(entry.copy(drills = updated))
                                    },
                                    label = tr("Yds", "Yds"),
                                    options = drillDistanceOptions,
                                    digitsOnly = true,
                                    optionLabel = { "${it} yds" },
                                    modifier = Modifier.weight(1.15f)
                                )
                                OutlinedTextField(
                                    value = drill.parTimeSec?.toString().orEmpty(),
                                    onValueChange = { v ->
                                        val updated = entry.drills.toMutableList()
                                        updated[dIdx] = drill.copy(parTimeSec = v.toDoubleOrNull())
                                        onChange(entry.copy(drills = updated))
                                    },
                                    label = { Text("Par(s)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = drill.firstShotSec?.toString().orEmpty(),
                                    onValueChange = { v ->
                                        val updated = entry.drills.toMutableList()
                                        updated[dIdx] = drill.copy(firstShotSec = v.toDoubleOrNull())
                                        onChange(entry.copy(drills = updated))
                                    },
                                    label = { Text(tr("1st(s)", "1.º(s)")) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = drill.bestTimeSec?.toString().orEmpty(),
                                    onValueChange = { v ->
                                        val updated = entry.drills.toMutableList()
                                        updated[dIdx] = drill.copy(bestTimeSec = v.toDoubleOrNull())
                                        onChange(entry.copy(drills = updated))
                                    },
                                    label = { Text(tr("Best(s)", "Mej.(s)")) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            OutlinedTextField(
                                value = drill.scoreOrNotes.orEmpty(),
                                onValueChange = { v ->
                                    val updated = entry.drills.toMutableList()
                                    updated[dIdx] = drill.copy(scoreOrNotes = v)
                                    onChange(entry.copy(drills = updated))
                                },
                                label = { Text(tr("Score / Group Size / Notes", "Puntaje / Agrupación / Notas")) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Per-Firearm Target Photos & Accuracy
            if (!isDryFire || attachedPhotos.isNotEmpty()) {
                val distanceOptions = remember(autocomplete.targetDistancesYds) {
                    RangePresetCatalog.mergeNumericHistoryWithPresets(
                        history = autocomplete.targetDistancesYds,
                        presets = RangePresetCatalog.TARGET_DISTANCES_YDS
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr(
                            "Target Photos (${attachedPhotos.size})",
                            "Fotos de blancos (${attachedPhotos.size})"
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = entry.firearmNameSnapshot,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ComboDropdownField(
                        value = photoDistanceDraft,
                        onValueChange = { photoDistanceDraft = it },
                        label = tr("Yds", "Yds"),
                        options = distanceOptions,
                        digitsOnly = true,
                        optionLabel = { "${it} yds" },
                        modifier = Modifier.width(108.dp)
                    )
                    OutlinedTextField(
                        value = photoCaptionDraft,
                        onValueChange = { photoCaptionDraft = it },
                        label = { Text(tr("Caption (optional)", "Descripción (opcional)")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (!isPro && isPrimaryPhotoTarget) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (remainingFreeTargets > 0) RangeColors.SkyInfo.copy(alpha = 0.14f) else RangeColors.TacticalAmber.copy(alpha = 0.16f),
                        border = BorderStroke(
                            1.dp,
                            if (remainingFreeTargets > 0) RangeColors.SkyInfo.copy(alpha = 0.45f) else RangeColors.TacticalAmber.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.fillMaxWidth().testTag(TestTags.SESSION_FREE_TARGETS_BADGE)
                    ) {
                        Text(
                            text = if (remainingFreeTargets > 0) {
                                tr(
                                    "$remainingFreeTargets of $freeTargetLimit free target analyses remaining • Upgrade to Pro for unlimited",
                                    "Te quedan $remainingFreeTargets de $freeTargetLimit análisis gratis • Pasa a Pro para ilimitados"
                                )
                            } else {
                                tr(
                                    "All $freeTargetLimit free target analyses used • Tap below to unlock RangeVault Pro",
                                    "Usaste tus $freeTargetLimit análisis gratis • Toca abajo para desbloquear RangeVault Pro"
                                )
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (remainingFreeTargets > 0) RangeColors.SkyInfo else RangeColors.TacticalAmber,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(TestTags.sessionEntryAttachPhotoBtn(entry.firearmId))
                ) {
                    Button(
                        onClick = {
                            if (!canAnalyzeNewTarget) {
                                onRequestUpgrade()
                                return@Button
                            }
                            onCapturePhoto(
                                photoDistanceDraft.toIntOrNull(),
                                photoCaptionDraft.takeIf { it.isNotBlank() }
                            ) { photoCaptionDraft = "" }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .let { if (isPrimaryPhotoTarget) it.testTag(TestTags.SESSION_ATTACH_PHOTO_BTN) else it },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(RangeIcons.Camera, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            tr("Attach & Analyze Target Photo", "Adjuntar y analizar blanco"),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (showGooglePhotos) {
                        OutlinedButton(
                            onClick = {
                                if (!canAnalyzeNewTarget) {
                                    onRequestUpgrade()
                                    return@OutlinedButton
                                }
                                if (photoPickerBusy) {
                                    onCancelGooglePhotos()
                                } else {
                                    onPickGooglePhotos(
                                        photoDistanceDraft.toIntOrNull(),
                                        photoCaptionDraft.takeIf { it.isNotBlank() }
                                    ) { photoCaptionDraft = "" }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                if (photoPickerBusy) tr("Cancel Picker", "Cancelar") else "Google Photos",
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier
                            .weight(1f)
                            .testTag(TestTags.sessionEntryPastePhotoBtn(entry.firearmId))
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (!canAnalyzeNewTarget) {
                                    onRequestUpgrade()
                                    return@OutlinedButton
                                }
                                onPastePhoto(
                                    photoDistanceDraft.toIntOrNull(),
                                    photoCaptionDraft.takeIf { it.isNotBlank() }
                                ) { photoCaptionDraft = "" }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .let { if (isPrimaryPhotoTarget) it.testTag(TestTags.SESSION_PASTE_PHOTO_BTN) else it },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(tr("Paste Image", "Pegar imagen"), maxLines = 1, softWrap = false)
                        }
                    }
                }

                attachedPhotos.forEach { (pIdx, photo) ->
                    SessionPhotoRow(
                        photo = photo,
                        fallbackIndex = pIdx,
                        firearmName = entry.firearmNameSnapshot,
                        reassignTargets = reassignTargets,
                        onReassign = { newId -> onReassignPhoto(pIdx, newId) },
                        onAnalyze = { onAnalyzePhoto(pIdx) },
                        onDelete = { onDeletePhoto(pIdx) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SessionPhotoRow(
    photo: SessionPhoto,
    fallbackIndex: Int,
    firearmName: String?,
    reassignTargets: List<Firearm>,
    onReassign: (String) -> Unit,
    onAnalyze: () -> Unit,
    onDelete: () -> Unit
) {
    val isEs = LocalIsSpanish.current
    val analysis = photo.analysis
    var reassignMenuOpen by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!firearmName.isNullOrBlank() || reassignTargets.size > 1) {
                            androidx.compose.foundation.layout.Box {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                    modifier = Modifier.let {
                                        if (reassignTargets.size > 1) it.clickable { reassignMenuOpen = true } else it
                                    }
                                ) {
                                    Text(
                                        text = (firearmName ?: tr("Assign", "Asignar")) + if (reassignTargets.size > 1) " ▾" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                if (reassignTargets.size > 1) {
                                    DropdownMenu(
                                        expanded = reassignMenuOpen,
                                        onDismissRequest = { reassignMenuOpen = false }
                                    ) {
                                        reassignTargets.forEach { target ->
                                            DropdownMenuItem(
                                                text = { Text("${target.name} (${target.caliber})") },
                                                onClick = {
                                                    onReassign(target.id)
                                                    reassignMenuOpen = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Text(
                            text = listOfNotNull(
                                photo.distanceYds?.let { "${it} yds" },
                                photo.caption ?: analysis?.preset?.localizedLabel(isEs) ?: tr("Target photo #${fallbackIndex + 1}", "Foto de blanco #${fallbackIndex + 1}")
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (analysis != null && analysis.metrics.shotCount > 0) {
                        val m = analysis.metrics
                        Text(
                            text = tr(
                                "${m.shotCount} shots • ${TargetAnalyzer.formatDecimal(m.meanRadiusMoa)} MOA MR (${TargetAnalyzer.formatDecimal(m.extremeSpreadIn)}\" ES) • ${TargetAnalyzer.formatDecimal(m.ringScorePercent, 1)}%",
                                "${m.shotCount} tiros • ${TargetAnalyzer.formatDecimal(m.meanRadiusMoa)} MOA RM (${TargetAnalyzer.formatDecimal(m.extremeSpreadIn)}\" DM) • ${TargetAnalyzer.formatDecimal(m.ringScorePercent, 1)}%"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Text(
                            text = tr("Tap Analyze to mark shots & calculate MOA", "Toca Analizar para marcar tiros y calcular MOA"),
                            style = MaterialTheme.typography.labelSmall,
                            color = RangeColors.TacticalAmber
                        )
                    }
                }
                TextButton(onClick = onAnalyze) {
                    Text(tr("Analyze", "Analizar"))
                }
                IconButton(onClick = onDelete) {
                    Icon(RangeIcons.Delete, contentDescription = tr("Remove photo", "Quitar foto"), tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
