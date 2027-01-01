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
import com.rangevault.domain.DryFireTimerEngine
import com.rangevault.domain.RangeLocationUtils
import com.rangevault.domain.LocalMeasurementSystem
import com.rangevault.domain.RangePresetCatalog
import com.rangevault.domain.UnitFormatter
import com.rangevault.domain.SessionFirearmSelectionHelper
import com.rangevault.domain.ShooterHandedness
import com.rangevault.domain.TargetAnalyzer
import com.rangevault.i18n.LocalAppLocale
import com.rangevault.i18n.localizedLabel
import com.rangevault.i18n.t
import com.rangevault.i18n.L10n
import com.rangevault.i18n.AppLocale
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
    val locale = LocalAppLocale.current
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
    var rangeFeeText by remember(sessionKey) {
        val initialFee = when {
            editingSession != null -> editingSession.rangeFeeSnapshot
            else -> {
                val initRange = selectedRangeId?.let { id -> savedShootingRanges.firstOrNull { it.id == id } }
                    ?: savedShootingRanges.firstOrNull { it.name.equals(location.trim(), ignoreCase = true) }
                initRange?.visitFee
            }
        }
        mutableStateOf(
            initialFee?.takeIf { it >= 0.0 }?.let { v ->
                if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()
            }.orEmpty()
        )
    }
    var rangeFeeCustom by remember(sessionKey) { mutableStateOf(editingSession?.rangeFeeCustom ?: false) }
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
        val existingEntryByGun = editingSession?.firearmEntries.orEmpty().associateBy { it.firearmId }
        val bucketsById = state.ammoBuckets.associateBy { it.id }
        val syncedEntries = entries.map { e ->
            if (isDry || e.ammoBucketId.isNullOrBlank()) {
                e.copy(ammoDeductedRounds = 0, ammoCprSnapshot = null)
            } else {
                val prev = existingEntryByGun[e.firearmId]
                val keptSnapshot = if (prev != null && prev.ammoBucketId == e.ammoBucketId && prev.ammoCprSnapshot != null) {
                    prev.ammoCprSnapshot
                } else {
                    bucketsById[e.ammoBucketId]?.weightedAvgCpr ?: e.ammoCprSnapshot
                }
                e.copy(
                    ammoDeductedRounds = e.roundsFired.coerceAtLeast(0),
                    ammoCprSnapshot = keptSnapshot
                )
            }
        }
        val parsedFee = if (isDry) null else rangeFeeText.trim().toDoubleOrNull()?.takeIf { it >= 0.0 && it <= 100_000.0 }
        val built = Session(
            id = draftSessionId,
            sessionDate = sessionDate.trim(),
            sessionType = sessionType,
            rangeId = resolvedRangeId,
            location = if (isDry) RangeLocation.HOME_RANGE_NAME else location.trim().takeIf { it.isNotEmpty() },
            instructorOrOrg = instructorOrOrg.trim().takeIf { it.isNotEmpty() },
            durationMinutes = durationText.trim().toIntOrNull()?.coerceAtLeast(0),
            totalRounds = totalRounds,
            firearmIds = syncedEntries.map { it.firearmId }.distinct(),
            firearmEntries = syncedEntries,
            photos = photos.toList(),
            notes = notes.trim().takeIf { it.isNotEmpty() },
            importHash = editingSession?.importHash,
            startedAt = editingSession?.startedAt,
            endedAt = editingSession?.endedAt,
            isActiveVisit = if (isDry) false else (editingSession?.isActiveVisit ?: false),
            autoLogged = editingSession?.autoLogged ?: false,
            needsReview = false,
            rangeFeeSnapshot = parsedFee,
            rangeFeeCustom = if (isDry) false else rangeFeeCustom,
            createdAt = editingSession?.createdAt
        )
        onSave(built)
    }

    fun attemptSave() {
        if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(sessionDate.trim())) {
            validationError = L10n.str(locale, "session.date_must_be_formatted_as_yyyy_mm_dd")
            return
        }
        if (entries.isEmpty()) {
            validationError = L10n.str(locale, "session.add_at_least_one_firearm_to_this_sessi")
            return
        }
        if (SessionFirearmSelectionHelper.hasDuplicateFirearms(entries)) {
            validationError = L10n.str(locale, "session.each_firearm_can_only_be_added_once_pe")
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
                        Icon(RangeIcons.Close, contentDescription = t("dryfire.close"))
                    }
                    Column {
                        Text(
                            text = when {
                                editingSession == null -> t("session.log_session")
                                editingSession.needsReview && !editingSession.isActiveVisit -> t("session.fill_in_past_visit")
                                editingSession.isActiveVisit -> t("session.live_range_visit")
                                else -> t("session.edit_session")
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (sessionType == SessionType.DRY_FIRE) {
                                t("session.dry_fire_0_live_rds")
                            } else {
                                t("session.total_rounds", totalRounds)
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
                    Text(t("session.save"), fontWeight = FontWeight.Bold)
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
                                    text = t("session.live_range_visit_in_progress"),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = t("session.elapsed_min_stops_automatically_when_y", RangeLocationUtils.computeElapsedMinutes(editingSession.startedAt, PlatformBridge.nowIsoTimestamp())),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            TextButton(onClick = { onFinishActiveVisit(editingSession.id) }) {
                                Text(t("dash.stop_clock"), fontWeight = FontWeight.Bold)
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
                    Text(t("session.session_type"), style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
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
                                label = { Text(type.localizedLabel(locale), maxLines = 1, softWrap = false) },
                                modifier = Modifier.testTag(typeTag)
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
                                label = t("session.date"),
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
                                            text = t("session.location_home"),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = RangeColors.SkyInfo
                                        )
                                        Text(
                                            text = t("session.dry_fire_is_always_recorded_at_home"),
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
                                    text = t("session.open_dry_fire_par_timer_mic_click_stop"),
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        } else {
                            if (savedShootingRanges.isNotEmpty()) {
                                Text(
                                    text = t("session.saved_ranges"),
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
                                                if (!rangeFeeCustom) {
                                                    rangeFeeText = r.visitFee?.takeIf { it >= 0.0 }?.let { v ->
                                                        if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()
                                                    }.orEmpty()
                                                }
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
                                label = { Text(t("session.shooting_range_location")) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            // Optional Range Fee override + Live Session Cost preview
                            val selectedRangeObj = selectedRangeId?.let { id -> savedShootingRanges.firstOrNull { it.id == id } }
                                ?: savedShootingRanges.firstOrNull { it.name.equals(location.trim(), ignoreCase = true) }
                            val defaultRangeFee = selectedRangeObj?.visitFee
                            val previewRangeFee = rangeFeeText.trim().toDoubleOrNull()?.takeIf { it >= 0.0 && it <= 100_000.0 }
                            val bucketsById = remember(state.ammoBuckets) { state.ammoBuckets.associateBy { it.id } }
                            val existingByGun = remember(editingSession) { editingSession?.firearmEntries.orEmpty().associateBy { it.firearmId } }
                            val previewAmmoCost = run {
                                var sum = 0.0
                                var hasAny = false
                                entries.forEach { e ->
                                    if (!e.ammoBucketId.isNullOrBlank() && e.roundsFired > 0) {
                                        val prev = existingByGun[e.firearmId]
                                        val cpr = if (prev != null && prev.ammoBucketId == e.ammoBucketId && prev.ammoCprSnapshot != null) {
                                            prev.ammoCprSnapshot
                                        } else {
                                            bucketsById[e.ammoBucketId]?.weightedAvgCpr ?: e.ammoCprSnapshot
                                        }
                                        if (cpr != null && cpr >= 0.0) {
                                            sum += e.roundsFired * cpr
                                            hasAny = true
                                        }
                                    }
                                }
                                if (hasAny) sum else null
                            }
                            val previewTotalCost = if (previewRangeFee == null && previewAmmoCost == null) null
                            else (previewRangeFee ?: 0.0) + (previewAmmoCost ?: 0.0)

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    OutlinedTextField(
                                        value = rangeFeeText,
                                        onValueChange = { raw ->
                                            rangeFeeText = raw.filter { ch -> ch.isDigit() || ch == '.' }.take(9)
                                            rangeFeeCustom = true
                                        },
                                        label = { Text(t("session.range_fee_label")) },
                                        placeholder = { Text(t("session.range_fee_placeholder")) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.weight(1f).testTag(TestTags.SESSION_RANGE_FEE_INPUT)
                                    )
                                    if (rangeFeeCustom && defaultRangeFee != null) {
                                        TextButton(
                                            onClick = {
                                                rangeFeeCustom = false
                                                rangeFeeText = if (defaultRangeFee == defaultRangeFee.toLong().toDouble()) {
                                                    defaultRangeFee.toLong().toString()
                                                } else {
                                                    defaultRangeFee.toString()
                                                }
                                            }
                                        ) {
                                            Text(t("session.range_fee_reset"))
                                        }
                                    }
                                }
                                if (previewTotalCost != null && previewTotalCost > 0.0) {
                                    val parts = buildList {
                                        previewRangeFee?.takeIf { it > 0.0 }?.let {
                                            add(t("session.cost_range_part", com.rangevault.domain.AmmoInventoryEngine.formatMoney(it)))
                                        }
                                        previewAmmoCost?.takeIf { it > 0.0 }?.let {
                                            add(t("session.cost_ammo_part", com.rangevault.domain.AmmoInventoryEngine.formatMoney(it)))
                                        }
                                    }.joinToString(" + ")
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
                                                text = if (parts.isNotBlank()) parts else t("session.cost_label"),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                                            )
                                            Text(
                                                text = t("session.cost_total", com.rangevault.domain.AmmoInventoryEngine.formatMoney(previewTotalCost)),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = RangeColors.SyncEmerald
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (sessionType == SessionType.CLASS || sessionType == SessionType.MATCH || instructorOrOrg.isNotBlank()) {
                            OutlinedTextField(
                                value = instructorOrOrg,
                                onValueChange = { instructorOrOrg = it },
                                label = { Text(t("session.instructor_training_org_match_club")) },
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
                        text = t("session.firearms_used", entries.size),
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
                    ammoBuckets = state.ammoBuckets,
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
                                    Text(t("dfreport.cancel"), color = statusColor, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                IconButton(
                                    onClick = onDismissPhotoStatus,
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = RangeIcons.Close,
                                        contentDescription = t("session.dismiss_message"),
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
                                text = t("session.unassigned_target_photos", unassignedPhotos.size),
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
                    label = { Text(t("session.takeaways_grip_trigger_notes_malfuncti")) },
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
                        Text(t("session.delete_session_recalculate_rounds"))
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
            title = { Text(t("session.save_session_before_closing")) },
            text = {
                Text(
                    t("session.you_have_unsaved_data_in_this_session")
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
                    Text(t("session.save"), fontWeight = FontWeight.Bold)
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
                        Text(t("dryfire.discard"))
                    }
                    TextButton(
                        modifier = Modifier.testTag(TestTags.SESSION_UNSAVED_KEEP_BTN),
                        onClick = { showUnsavedCloseConfirm = false }
                    ) {
                        Text(t("session.keep_editing"))
                    }
                }
            }
        )
    }

    if (showZeroRoundsConfirm) {
        AlertDialog(
            onDismissRequest = { showZeroRoundsConfirm = false },
            title = { Text(t("session.save_with_0_rounds")) },
            text = {
                Text(
                    t("session.this_auto_timed_live_fire_visit_still")
                )
            },
            confirmButton = {
                Button(onClick = { showZeroRoundsConfirm = false }) {
                    Text(t("session.enter_rounds"))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showZeroRoundsConfirm = false
                    buildAndCommitSession()
                }) {
                    Text(t("session.save_anyway"))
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
            val toastMsg = if (addedMinutes == 1) {
                L10n.str(locale, "vm.dry_fire_added_one", addedMinutes)
            } else {
                L10n.str(locale, "vm.dry_fire_added_many", addedMinutes)
            }
            onShowUndoToast(toastMsg, L10n.str(locale, "vm.undo")) {
                durationText = prevDuration
            }
        }

        DryFireTimerDialog(
            firearms = state.firearms,
            initialFirearmId = entries.firstOrNull()?.firearmId,
            saveButtonLabel = t("session.add_drill_to_this_session"),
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
            Text(t("firearms.add_firearm"))
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismiss,
            modifier = Modifier.enableTestTagsAsResourceId()
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        t("session.new_rented_borrowed_firearm"),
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
                        t("session.new_owned_firearm"),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                },
                onClick = onAddNewOwned,
                modifier = Modifier.testTag(TestTags.SESSION_ADD_OWNED_FIREARM_BTN)
            )
            if (firearms.isNotEmpty()) {
                HorizontalDivider()
                val defaultSuffix = t("session.default")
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
                            t("session.all_active_firearms_added"),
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
    ammoBuckets: List<com.rangevault.model.AmmoBucket> = emptyList(),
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
    val unitSystem = LocalMeasurementSystem.current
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
                                        t("session.new_rented_borrowed_firearm"),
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
                                        t("session.new_owned_firearm"),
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
                                val defaultSuffix = t("session.default")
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
                                text = t("dash.default"),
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
                            Text(t("session.set_default"), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                if (canRemove) {
                    IconButton(onClick = onRemove) {
                        Icon(RangeIcons.Close, contentDescription = t("session.remove_firearm"))
                    }
                }
            }

            if (!isDryFire) {
                // Round Count Quick-Chips (+50 .. +250) + direct input
                Text(t("session.rounds_fired"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        label = { Text(t("session.rounds")) },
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
                        Text(t("session.reset"))
                    }
                }

                // Deduct from matching Ammo Stock bucket chips
                val matchingBuckets = remember(ammoBuckets, firearmCaliber) {
                    val cal = firearmCaliber?.trim().orEmpty()
                    if (cal.isEmpty()) emptyList()
                    else ammoBuckets.filter { com.rangevault.domain.AmmoInventoryEngine.caliberMatches(cal, it.caliber) }
                }
                if (matchingBuckets.isNotEmpty()) {
                    Text(
                        t("ammo.session_deduct_title"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        matchingBuckets.forEach { bucket ->
                            val selected = entry.ammoBucketId == bucket.id
                            val catLabel = t(bucket.category.labelKey)
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    onChange(
                                        entry.copy(
                                            ammoBucketId = bucket.id,
                                            ammoDeductedRounds = entry.roundsFired.coerceAtLeast(0)
                                        )
                                    )
                                },
                                label = { Text("$catLabel (${bucket.roundsRemaining})", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag(TestTags.ammoSessionChip(bucket.id))
                            )
                        }
                        FilterChip(
                            selected = entry.ammoBucketId.isNullOrBlank(),
                            onClick = { onChange(entry.copy(ammoBucketId = null, ammoDeductedRounds = 0)) },
                            label = { Text(t("ammo.session_dont_deduct"), style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag(TestTags.AMMO_SESSION_NONE_CHIP)
                        )
                    }
                    val selectedBucket = matchingBuckets.firstOrNull { it.id == entry.ammoBucketId }
                    if (selectedBucket != null && entry.roundsFired > 0) {
                        val after = (selectedBucket.roundsRemaining - entry.roundsFired).coerceAtLeast(0)
                        val costStr = selectedBucket.weightedAvgCpr?.let {
                            " • " + t("ammo.session_est_cost", com.rangevault.domain.AmmoInventoryEngine.formatMoney(it * entry.roundsFired))
                        }.orEmpty()
                        Text(
                            text = t("ammo.session_preview", selectedBucket.roundsRemaining, after) + costStr,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (after <= selectedBucket.lowStockThreshold) RangeColors.TacticalAmber else RangeColors.SkyInfo
                        )
                    }
                }

                // Ammo Preset Chips
                Text(t("session.ammo_load"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        label = t("session.grain"),
                        options = grainOptions,
                        digitsOnly = true,
                        optionLabel = { "$it gr" },
                        allowClear = true,
                        clearLabel = t("combo.none"),
                        modifier = Modifier.weight(1f)
                    )
                    SelectOrCustomDropdownField(
                        value = entry.ammoType.orEmpty(),
                        onValueChange = { onChange(entry.copy(ammoType = it)) },
                        label = t("session.type"),
                        options = ammoTypeOptions,
                        allowClear = true,
                        clearLabel = t("combo.none"),
                        modifier = Modifier.weight(1.15f)
                    )
                }
                ComboDropdownField(
                    value = entry.ammoBrand.orEmpty(),
                    onValueChange = { onChange(entry.copy(ammoBrand = it)) },
                    label = t("session.brand"),
                    options = brandOptions,
                    allowClear = true,
                    clearLabel = t("firearms.none"),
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
                    Text(t("session.drills", entry.drills.size))
                }
                TextButton(onClick = {
                    drillsExpanded = true
                    onChange(entry.copy(drills = entry.drills + DrillEntry(name = "")))
                }) {
                    Icon(RangeIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(t("session.add_drill"))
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
                                    label = { Text(t("dryfire.drill_name")) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = {
                                    val updated = entry.drills.toMutableList().apply { removeAt(dIdx) }
                                    onChange(entry.copy(drills = updated))
                                }) {
                                    Icon(RangeIcons.Delete, contentDescription = t("session.remove_drill"), tint = MaterialTheme.colorScheme.error)
                                }
                            }

                            if (autocomplete.drillNames.isNotEmpty() && drill.name.isBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    autocomplete.drillNames.take(5).forEach { suggestion ->
                                        val displayLabel = DryFireTimerEngine.localizedDrillName(suggestion, LocalAppLocale.current)
                                        AssistChip(
                                            onClick = {
                                                val updated = entry.drills.toMutableList()
                                                updated[dIdx] = drill.copy(name = displayLabel)
                                                onChange(entry.copy(drills = updated))
                                            },
                                            label = { Text(displayLabel, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }
                            }

                            val drillDistanceOptions = remember(autocomplete.targetDistancesYds, unitSystem) {
                                RangePresetCatalog.mergeNumericHistoryWithPresets(
                                    history = autocomplete.targetDistancesYds.map { UnitFormatter.yardsToDisplayInt(it.toDouble(), unitSystem) },
                                    presets = UnitFormatter.distancePresetsForSystem(unitSystem)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ComboDropdownField(
                                    value = drill.distanceYds?.let { UnitFormatter.formatDistanceNumber(it.toDouble(), unitSystem) }.orEmpty(),
                                    onValueChange = { v ->
                                        val updated = entry.drills.toMutableList()
                                        val yds = UnitFormatter.parseDistanceToYards(v, unitSystem)?.let { kotlin.math.round(it).toInt() }
                                        updated[dIdx] = drill.copy(distanceYds = yds)
                                        onChange(entry.copy(drills = updated))
                                    },
                                    label = UnitFormatter.distanceUnitShort(unitSystem),
                                    options = drillDistanceOptions,
                                    digitsOnly = true,
                                    optionLabel = { "$it ${UnitFormatter.distanceUnitShort(unitSystem)}" },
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
                                    label = { Text(t("session.1st_s")) },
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
                                    label = { Text(t("session.best_s")) },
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
                                label = { Text(t("session.score_group_size_notes")) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Per-Firearm Target Photos & Accuracy
            if (!isDryFire || attachedPhotos.isNotEmpty()) {
                val distanceOptions = remember(autocomplete.targetDistancesYds, unitSystem) {
                    RangePresetCatalog.mergeNumericHistoryWithPresets(
                        history = autocomplete.targetDistancesYds.map { UnitFormatter.yardsToDisplayInt(it.toDouble(), unitSystem) },
                        presets = UnitFormatter.distancePresetsForSystem(unitSystem)
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = t("session.target_photos", attachedPhotos.size),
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
                        label = UnitFormatter.distanceUnitShort(unitSystem),
                        options = distanceOptions,
                        digitsOnly = true,
                        optionLabel = { "$it ${UnitFormatter.distanceUnitShort(unitSystem)}" },
                        modifier = Modifier.width(108.dp)
                    )
                    OutlinedTextField(
                        value = photoCaptionDraft,
                        onValueChange = { photoCaptionDraft = it },
                        label = { Text(t("session.caption_optional")) },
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
                                t("session.of_free_target_analyses_remaining_upgr", remainingFreeTargets, freeTargetLimit)
                            } else {
                                t("session.all_free_target_analyses_used_tap_belo", freeTargetLimit)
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
                                UnitFormatter.parseDistanceToYards(photoDistanceDraft, unitSystem)?.let { kotlin.math.round(it).toInt() },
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
                            t("session.attach_analyze_target_photo"),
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
                                        UnitFormatter.parseDistanceToYards(photoDistanceDraft, unitSystem)?.let { kotlin.math.round(it).toInt() },
                                        photoCaptionDraft.takeIf { it.isNotBlank() }
                                    ) { photoCaptionDraft = "" }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                if (photoPickerBusy) t("session.cancel_picker") else "Google Photos",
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
                                    UnitFormatter.parseDistanceToYards(photoDistanceDraft, unitSystem)?.let { kotlin.math.round(it).toInt() },
                                    photoCaptionDraft.takeIf { it.isNotBlank() }
                                ) { photoCaptionDraft = "" }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .let { if (isPrimaryPhotoTarget) it.testTag(TestTags.SESSION_PASTE_PHOTO_BTN) else it },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(t("session.paste_image"), maxLines = 1, softWrap = false)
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
    val locale = LocalAppLocale.current
    val unitSystem = LocalMeasurementSystem.current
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
                                        text = (firearmName ?: t("session.assign")) + if (reassignTargets.size > 1) " ▾" else "",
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
                                photo.distanceYds?.let { UnitFormatter.formatDistance(it.toDouble(), unitSystem) },
                                photo.caption ?: analysis?.preset?.localizedLabel(locale) ?: t("session.target_photo", fallbackIndex + 1)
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
                            text = "${m.shotCount} • MR ${UnitFormatter.formatAngle(m.meanRadiusMoa, unitSystem)} • ES ${UnitFormatter.formatGroupSize(m.extremeSpreadIn, unitSystem)} • ${TargetAnalyzer.formatDecimal(m.ringScorePercent, 1)}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Text(
                            text = t("session.tap_analyze_to_mark_shots_calculate_mo"),
                            style = MaterialTheme.typography.labelSmall,
                            color = RangeColors.TacticalAmber
                        )
                    }
                }
                TextButton(onClick = onAnalyze) {
                    Text(t("session.analyze"))
                }
                IconButton(onClick = onDelete) {
                    Icon(RangeIcons.Delete, contentDescription = t("session.remove_photo"), tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
