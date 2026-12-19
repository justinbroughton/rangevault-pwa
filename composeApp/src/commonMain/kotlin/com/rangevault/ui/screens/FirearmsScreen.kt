package com.rangevault.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rangevault.domain.CleaningHealthStatus
import com.rangevault.domain.FirearmCatalog
import com.rangevault.domain.RoundCountCalculator
import com.rangevault.i18n.LocalIsSpanish
import com.rangevault.i18n.localizedLabel
import com.rangevault.i18n.tr
import com.rangevault.model.AttachmentsConfig
import com.rangevault.model.Firearm
import com.rangevault.model.MaintenanceLog
import com.rangevault.model.ServiceType
import com.rangevault.platform.PlatformBridge
import com.rangevault.state.RangeVaultUiState
import com.rangevault.ui.TestTags
import com.rangevault.ui.enableTestTagsAsResourceId
import com.rangevault.ui.components.CoachArrowDirection
import com.rangevault.ui.components.CoachmarkBubble
import com.rangevault.ui.components.DryFireSafetyCheckDialog
import com.rangevault.ui.components.TriggerCalibrationDialog
import com.rangevault.ui.icons.RangeIcons
import com.rangevault.ui.theme.RangeColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FirearmsScreen(
    state: RangeVaultUiState,
    onSaveFirearm: (Firearm) -> Unit,
    onSetDefaultFirearm: (String) -> Unit,
    onLogMaintenance: (MaintenanceLog) -> Unit
) {
    var showRetired by remember { mutableStateOf(false) }
    var editingFirearm by remember { mutableStateOf<Firearm?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var maintenanceDrawerFirearm by remember { mutableStateOf<Firearm?>(null) }
    var pendingCalibrateFirearm by remember { mutableStateOf<Firearm?>(null) }
    var calibratingFirearm by remember { mutableStateOf<Firearm?>(null) }

    val displayed = state.firearms.filter { showRetired || it.isActive }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = tr("Firearms & Gear", "Armas y equipo"),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = tr(
                            "${state.firearms.count { it.isActive }} active • ${state.firearms.count { !it.isActive }} retired",
                            "${state.firearms.count { it.isActive }} activas • ${state.firearms.count { !it.isActive }} retiradas"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = { showAddDialog = true },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.testTag(TestTags.FIREARM_ADD_BTN)
                ) {
                    Icon(RangeIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(tr("Add Firearm", "Agregar arma"), maxLines = 1, softWrap = false)
                }
            }
        }

        if (state.hasLoadedInitialData && state.firearms.isEmpty()) {
            item {
                CoachmarkBubble(
                    title = tr("Add Your First Firearm", "Agrega tu primera arma"),
                    body = tr(
                        "Tap Add Firearm above to choose from common manufacturers & models, enter a custom one, or mark a rented/borrowed firearm.",
                        "Toca Agregar arma arriba para elegir marca y modelo, ingresar una personalizada o marcar una rentada/prestada."
                    ),
                    arrowDirection = CoachArrowDirection.UP,
                    arrowBias = 0.82f,
                    primaryActionLabel = tr("Add Firearm", "Agregar arma"),
                    onPrimaryAction = { showAddDialog = true },
                    dismissLabel = null,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Switch(checked = showRetired, onCheckedChange = { showRetired = it })
                Text(tr("Show retired firearms", "Mostrar armas retiradas"), style = MaterialTheme.typography.bodyMedium)
            }
        }

        items(displayed, key = { it.id }) { firearm ->
            val health = RoundCountCalculator.cleaningHealth(firearm)
            val healthColor = when (health.status) {
                CleaningHealthStatus.DUE -> RangeColors.AlertCrimson
                CleaningHealthStatus.WARNING -> RangeColors.TacticalAmber
                CleaningHealthStatus.OK -> RangeColors.SyncEmerald
            }
            val logs = state.maintenanceLogs.filter { it.firearmId == firearm.id }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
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
                                Text(firearm.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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
                                if (firearm.dryFireClickProfile != null && firearm.isActive) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = RangeColors.SyncEmerald.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, RangeColors.SyncEmerald.copy(alpha = 0.55f))
                                    ) {
                                        Text(
                                            text = tr("✓ CLICK CALIBRATED", "✓ CLIC CALIBRADO"),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = RangeColors.SyncEmerald,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (!firearm.isActive) {
                                    Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                        Text(tr("RETIRED", "RETIRADA"), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                    }
                                }
                            }
                            val meta = listOfNotNull(firearm.manufacturer, firearm.model, firearm.caliber)
                                .filter { it.isNotBlank() }
                                .joinToString(" • ")
                            Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = tr("${formatNumber(firearm.lifetimeRounds)} rds", "${formatNumber(firearm.lifetimeRounds)} disp."),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = if (firearm.isBorrowedOrRented) {
                                    tr("Rounds fired", "Disparos hechos")
                                } else {
                                    tr("Baseline: ${formatNumber(firearm.baselineRounds)}", "Iniciales: ${formatNumber(firearm.baselineRounds)}")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (!firearm.isBorrowedOrRented) {
                        // Attachments & Carry Setup
                        val chips = firearm.attachmentsConfig.activeChips()
                        if (chips.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                chips.forEach { (k, v) ->
                                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                        Text(
                                            text = "$k: $v",
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Cleaning bar
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(tr("Since Cleaning", "Desde limpieza"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = tr(
                                        "${health.roundsSinceCleaning} / ${health.cleaningIntervalRounds} rds (${health.percent}%)",
                                        "${health.roundsSinceCleaning} / ${health.cleaningIntervalRounds} disp. (${health.percent}%)"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = healthColor
                                )
                            }
                            LinearProgressIndicator(
                                progress = { health.progress },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                color = healthColor,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!firearm.isBorrowedOrRented) {
                            OutlinedButton(
                                onClick = { maintenanceDrawerFirearm = firearm },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(TestTags.firearmMaintButton(firearm.name)),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Icon(RangeIcons.Wrench, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = tr("Maintenance (${logs.size})", "Servicio (${logs.size})"),
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { editingFirearm = firearm },
                            modifier = if (firearm.isBorrowedOrRented) Modifier.fillMaxWidth() else Modifier,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(RangeIcons.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = tr("Edit Firearm", "Editar arma"),
                                fontSize = 13.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (firearm.isActive) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { pendingCalibrateFirearm = firearm },
                                modifier = Modifier.testTag(TestTags.firearmCalibrateButton(firearm.name)),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(RangeIcons.Mic, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (firearm.dryFireClickProfile != null) {
                                        tr("Re-calibrate Click", "Recalibrar clic")
                                    } else {
                                        tr("Calibrate Click", "Calibrar clic")
                                    },
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!firearm.isDefault) {
                                TextButton(
                                    onClick = { onSetDefaultFirearm(firearm.id) },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag(TestTags.firearmSetDefaultButton(firearm.name))
                                ) {
                                    Icon(RangeIcons.Target, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = tr("Set Default", "Principal"),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        FirearmEditorDialog(
            initial = null,
            onDismiss = { showAddDialog = false },
            onSave = {
                onSaveFirearm(it)
                showAddDialog = false
            }
        )
    }

    editingFirearm?.let { gun ->
        FirearmEditorDialog(
            initial = gun,
            onDismiss = { editingFirearm = null },
            onSave = {
                onSaveFirearm(it)
                editingFirearm = null
            }
        )
    }

    maintenanceDrawerFirearm?.let { gun ->
        val liveGun = state.firearms.find { it.id == gun.id } ?: gun
        val gunLogs = state.maintenanceLogs.filter { it.firearmId == liveGun.id }
        MaintenanceDrawerDialog(
            firearm = liveGun,
            logs = gunLogs,
            onDismiss = { maintenanceDrawerFirearm = null },
            onLogService = onLogMaintenance
        )
    }

    pendingCalibrateFirearm?.let { gun ->
        DryFireSafetyCheckDialog(
            onConfirm = {
                val target = gun
                pendingCalibrateFirearm = null
                calibratingFirearm = target
            },
            onCancel = { pendingCalibrateFirearm = null }
        )
    }

    calibratingFirearm?.let { gun ->
        val liveGun = state.firearms.find { it.id == gun.id } ?: gun
        val savedSens = remember {
            PlatformBridge.getLocalStringPref(com.rangevault.domain.PREF_DRY_FIRE_SENSITIVITY, "0.65")
                .toFloatOrNull() ?: 0.65f
        }
        TriggerCalibrationDialog(
            firearm = liveGun,
            sensitivity = savedSens.coerceIn(0f, 1f),
            onSaveProfile = { profile ->
                onSaveFirearm(liveGun.copy(dryFireClickProfile = profile))
                calibratingFirearm = null
            },
            onDismiss = { calibratingFirearm = null }
        )
    }
}

@Composable
private fun FirearmEditorDialog(
    initial: Firearm?,
    onDismiss: () -> Unit,
    onSave: (Firearm) -> Unit
) {
    val initialMfgMatch = remember(initial) { FirearmCatalog.findManufacturerMatch(initial?.manufacturer) }
    val initialIsCustomMfg = remember(initial) {
        initial != null && !initial.manufacturer.isNullOrBlank() && initialMfgMatch == null
    }
    var selectedMfgChoice by remember {
        mutableStateOf(
            when {
                initialMfgMatch != null -> initialMfgMatch
                initialIsCustomMfg -> FirearmCatalog.OTHER_OPTION
                else -> ""
            }
        )
    }
    var customManufacturer by remember {
        mutableStateOf(if (initialIsCustomMfg) initial?.manufacturer.orEmpty() else "")
    }

    val initialModelMatch = remember(initial, initialMfgMatch) {
        if (initialMfgMatch != null) FirearmCatalog.findModelMatch(initialMfgMatch, initial?.model) else null
    }
    val initialIsCustomModel = remember(initial, initialMfgMatch, initialModelMatch) {
        initial != null && !initial.model.isNullOrBlank() && initialModelMatch == null
    }
    var selectedModelChoice by remember {
        mutableStateOf(
            when {
                initialModelMatch != null -> initialModelMatch.model
                initialIsCustomModel -> FirearmCatalog.OTHER_OPTION
                else -> ""
            }
        )
    }
    var customModel by remember {
        mutableStateOf(if (initialIsCustomModel) initial?.model.orEmpty() else "")
    }

    var nickname by remember { mutableStateOf(initial?.name.orEmpty()) }
    var nicknameManuallyEdited by remember { mutableStateOf(initial != null) }

    var caliber by remember { mutableStateOf(initial?.caliber ?: "9mm") }
    var caliberManuallyEdited by remember { mutableStateOf(initial != null) }

    var isBorrowedOrRented by remember { mutableStateOf(initial?.isBorrowedOrRented ?: false) }
    var baselineText by remember { mutableStateOf((initial?.baselineRounds ?: 0).toString()) }
    var intervalText by remember { mutableStateOf((initial?.cleaningIntervalRounds ?: 500).toString()) }
    var isActive by remember { mutableStateOf(initial?.isActive ?: true) }
    var isDefault by remember { mutableStateOf(initial?.isDefault ?: false) }

    var light by remember { mutableStateOf(initial?.attachmentsConfig?.light.orEmpty()) }
    var holster by remember { mutableStateOf(initial?.attachmentsConfig?.holster.orEmpty()) }
    var carryPosition by remember { mutableStateOf(initial?.attachmentsConfig?.carryPosition.orEmpty()) }

    var mfgMenuOpen by remember { mutableStateOf(false) }
    var modelMenuOpen by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val isCustomMfg = selectedMfgChoice == FirearmCatalog.OTHER_OPTION
    val resolvedManufacturer = if (isCustomMfg) customManufacturer.trim() else selectedMfgChoice.trim()
    val availableModels = remember(selectedMfgChoice) {
        if (isCustomMfg || selectedMfgChoice.isBlank()) emptyList()
        else FirearmCatalog.modelsForManufacturer(selectedMfgChoice)
    }
    val isCustomModel = isCustomMfg || selectedModelChoice == FirearmCatalog.OTHER_OPTION || (selectedMfgChoice.isNotBlank() && availableModels.isEmpty())
    val resolvedModel = if (isCustomModel) customModel.trim() else selectedModelChoice.trim()
    val defaultNick = FirearmCatalog.defaultNickname(resolvedManufacturer, resolvedModel)

    fun syncAutoNickname(nextMfg: String, nextModel: String) {
        if (!nicknameManuallyEdited) {
            nickname = FirearmCatalog.defaultNickname(nextMfg, nextModel)
        }
    }

    val parsedBaseline = if (isBorrowedOrRented) (initial?.baselineRounds ?: 0) else (baselineText.toIntOrNull() ?: 0)
    val baselineDelta = if (initial != null && !isBorrowedOrRented) {
        RoundCountCalculator.calculateBaselineDelta(initial.baselineRounds, parsedBaseline)
    } else 0

    val isEs = LocalIsSpanish.current
    val otherLabel = tr("Other / Custom...", "Otro / Personalizado...")

    AlertDialog(
        modifier = Modifier.enableTestTagsAsResourceId(),
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (initial == null) tr("Add Firearm", "Agregar arma")
                else tr("Edit ${initial.name}", "Editar ${initial.name}")
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                // 1. Manufacturer Dropdown (+ Other / Custom)
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { mfgMenuOpen = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr("Manufacturer", "Marca / Fabricante"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = when {
                                        selectedMfgChoice == FirearmCatalog.OTHER_OPTION -> otherLabel
                                        selectedMfgChoice.isBlank() -> tr("Select Manufacturer...", "Seleccionar marca...")
                                        else -> selectedMfgChoice
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (selectedMfgChoice.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Icon(RangeIcons.ChevronDown, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                    DropdownMenu(
                        expanded = mfgMenuOpen,
                        onDismissRequest = { mfgMenuOpen = false },
                        modifier = Modifier.heightIn(max = 320.dp)
                    ) {
                        DropdownMenuItem(
                            text = { Text(otherLabel, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary) },
                            onClick = {
                                selectedMfgChoice = FirearmCatalog.OTHER_OPTION
                                selectedModelChoice = FirearmCatalog.OTHER_OPTION
                                mfgMenuOpen = false
                                syncAutoNickname(customManufacturer, customModel)
                            }
                        )
                        HorizontalDivider()
                        FirearmCatalog.manufacturerNames.forEach { mfg ->
                            DropdownMenuItem(
                                text = { Text(mfg) },
                                onClick = {
                                    val changed = selectedMfgChoice != mfg
                                    selectedMfgChoice = mfg
                                    if (changed) {
                                        selectedModelChoice = ""
                                        customModel = ""
                                    }
                                    mfgMenuOpen = false
                                    syncAutoNickname(mfg, if (changed) "" else resolvedModel)
                                }
                            )
                        }
                    }
                }

                if (isCustomMfg) {
                    OutlinedTextField(
                        value = customManufacturer,
                        onValueChange = {
                            customManufacturer = it
                            syncAutoNickname(it, resolvedModel)
                        },
                        label = { Text(tr("Custom Manufacturer", "Marca personalizada")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // 2. Model Dropdown (when catalog Manufacturer selected) or Custom Model input
                if (!isCustomMfg && availableModels.isNotEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { modelMenuOpen = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tr("Model", "Modelo"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = when {
                                            selectedModelChoice == FirearmCatalog.OTHER_OPTION -> otherLabel
                                            selectedModelChoice.isBlank() -> tr("Select Model...", "Seleccionar modelo...")
                                            else -> selectedModelChoice
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (selectedModelChoice.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Icon(RangeIcons.ChevronDown, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                        DropdownMenu(
                            expanded = modelMenuOpen,
                            onDismissRequest = { modelMenuOpen = false },
                            modifier = Modifier.heightIn(max = 320.dp)
                        ) {
                            DropdownMenuItem(
                                text = { Text(otherLabel, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary) },
                                onClick = {
                                    selectedModelChoice = FirearmCatalog.OTHER_OPTION
                                    modelMenuOpen = false
                                    syncAutoNickname(resolvedManufacturer, customModel)
                                }
                            )
                            HorizontalDivider()
                            availableModels.forEach { opt ->
                                DropdownMenuItem(
                                    text = { Text("${opt.model} (${opt.defaultCaliber})") },
                                    onClick = {
                                        selectedModelChoice = opt.model
                                        if (!caliberManuallyEdited) {
                                            caliber = opt.defaultCaliber
                                        }
                                        modelMenuOpen = false
                                        syncAutoNickname(resolvedManufacturer, opt.model)
                                    }
                                )
                            }
                        }
                    }
                }

                if (isCustomModel) {
                    OutlinedTextField(
                        value = customModel,
                        onValueChange = {
                            customModel = it
                            syncAutoNickname(resolvedManufacturer, it)
                        },
                        label = { Text(if (isCustomMfg) tr("Model", "Modelo") else tr("Custom Model", "Modelo personalizado")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // 3. Nickname (below Manufacturer & Model, defaults to "<Manufacturer> <Model>")
                val focusManager = LocalFocusManager.current
                OutlinedTextField(
                    value = nickname,
                    onValueChange = {
                        nickname = it
                        nicknameManuallyEdited = it.isNotBlank() && it.trim() != defaultNick
                    },
                    label = { Text(tr("Nickname", "Apodo / Nombre")) },
                    placeholder = { Text(defaultNick.ifBlank { tr("e.g., Justin's Staccato", "ej. Staccato de Justin") }) },
                    supportingText = if (defaultNick.isNotBlank() && nickname.isBlank()) {
                        { Text(tr("Defaults to \"$defaultNick\"", "Por defecto: \"$defaultNick\"")) }
                    } else null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    modifier = Modifier.fillMaxWidth().testTag(TestTags.FIREARM_NICKNAME_INPUT)
                )

                // 4. Caliber (+ Clean Interval when owned)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = caliber,
                        onValueChange = {
                            caliber = it
                            caliberManuallyEdited = true
                        },
                        label = { Text(tr("Caliber", "Calibre")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        modifier = Modifier.weight(1f).testTag(TestTags.FIREARM_CALIBER_INPUT)
                    )
                    if (!isBorrowedOrRented) {
                        OutlinedTextField(
                            value = intervalText,
                            onValueChange = { intervalText = it.filter(Char::isDigit) },
                            label = { Text(tr("Clean Interval", "Intervalo limpieza")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // 5. Rented / Borrowed Toggle
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isBorrowedOrRented) RangeColors.SkyInfo.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(
                        1.dp,
                        if (isBorrowedOrRented) RangeColors.SkyInfo.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Switch(
                            checked = isBorrowedOrRented,
                            onCheckedChange = { isBorrowedOrRented = it },
                            modifier = Modifier.testTag(TestTags.FIREARM_BORROWED_SWITCH)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Rented / Borrowed Firearm", "Arma rentada / prestada"),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = tr(
                                    "Tracks rounds you fire without cleaning alerts, maintenance logs, baseline rounds, or carry gear.",
                                    "Cuenta tus disparos sin alertas de limpieza, historial de mantenimiento, conteo inicial ni accesorios."
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (!isBorrowedOrRented) {
                    OutlinedTextField(
                        value = baselineText,
                        onValueChange = { baselineText = it.filter(Char::isDigit) },
                        label = { Text(tr("Baseline Rounds (prior to app)", "Disparos iniciales (antes de la app)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (initial != null && baselineDelta != 0) {
                        val sign = if (baselineDelta > 0) "+" else ""
                        Text(
                            text = tr(
                                "Lifetime rounds will adjust by $sign$baselineDelta (to ${(initial.lifetimeRounds + baselineDelta).coerceAtLeast(0)}).",
                                "Los disparos totales se ajustarán en $sign$baselineDelta (a ${(initial.lifetimeRounds + baselineDelta).coerceAtLeast(0)})."
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    HorizontalDivider()
                    Text(tr("Attachments & Carry Setup", "Accesorios y porte"), style = MaterialTheme.typography.labelLarge)
                    OutlinedTextField(value = light, onValueChange = { light = it }, label = { Text(tr("Weapon Light", "Linterna táctica")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = holster, onValueChange = { holster = it }, label = { Text(tr("Holster", "Funda")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = carryPosition, onValueChange = { carryPosition = it }, label = { Text(tr("Carry Position (e.g., AIWB, OWB)", "Posición de porte (ej. AIWB, OWB)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Switch(
                        checked = isActive,
                        onCheckedChange = {
                            isActive = it
                            if (!it) isDefault = false
                        }
                    )
                    Text(
                        if (isActive) tr("Active (shown in quick-entry pickers)", "Activa (visible al registrar sesiones)")
                        else tr("Retired (hidden from quick-entry)", "Retirada (oculta del registro rápido)")
                    )
                }

                if (isActive) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Switch(
                            checked = isDefault,
                            onCheckedChange = { isDefault = it },
                            modifier = Modifier.testTag(TestTags.FIREARM_DEFAULT_SWITCH)
                        )
                        Text(tr("Default firearm when logging new sessions", "Arma principal al registrar nuevas sesiones"))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                modifier = Modifier.testTag(TestTags.FIREARM_SAVE_BTN),
                onClick = {
                val finalNickname = nickname.trim().ifBlank { defaultNick }
                if (finalNickname.isBlank()) {
                    error = tr(
                        isEs,
                        "Select a Manufacturer & Model or enter a Nickname.",
                        "Selecciona marca y modelo o escribe un apodo."
                    )
                    return@Button
                }
                onSave(
                    (initial ?: Firearm()).copy(
                        name = finalNickname,
                        manufacturer = resolvedManufacturer.takeIf { it.isNotEmpty() },
                        model = resolvedModel.takeIf { it.isNotEmpty() },
                        caliber = caliber.trim().ifEmpty { "9mm" },
                        baselineRounds = parsedBaseline.coerceAtLeast(0),
                        cleaningIntervalRounds = (intervalText.toIntOrNull() ?: 500).coerceAtLeast(1),
                        attachmentsConfig = if (isBorrowedOrRented) {
                            AttachmentsConfig()
                        } else {
                            AttachmentsConfig(
                                light = light.trim(),
                                holster = holster.trim(),
                                carryPosition = carryPosition.trim()
                            )
                        },
                        isActive = isActive,
                        isDefault = isDefault && isActive,
                        isBorrowedOrRented = isBorrowedOrRented
                    )
                )
            }) {
                Text(tr("Save Firearm", "Guardar arma"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(TestTags.FIREARM_CANCEL_BTN)
            ) { Text(tr("Cancel", "Cancelar")) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MaintenanceDrawerDialog(
    firearm: Firearm,
    logs: List<MaintenanceLog>,
    onDismiss: () -> Unit,
    onLogService: (MaintenanceLog) -> Unit
) {
    val isEs = LocalIsSpanish.current
    var serviceType by remember { mutableStateOf(ServiceType.CLEANING) }
    var serviceDate by remember { mutableStateOf(PlatformBridge.todayIsoDate()) }
    var productsUsed by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        modifier = Modifier.enableTestTagsAsResourceId(),
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(tr("Maintenance — ${firearm.name}", "Mantenimiento — ${firearm.name}"))
                Text(
                    text = tr(
                        "Lifetime: ${formatNumber(firearm.lifetimeRounds)} rds • Since clean: ${firearm.roundsSinceCleaning} rds",
                        "Totales: ${formatNumber(firearm.lifetimeRounds)} disp. • Desde limpieza: ${firearm.roundsSinceCleaning} disp."
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(tr("Log Cleaning / Service", "Registrar limpieza / servicio"), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ServiceType.entries.filter { it != ServiceType.OPTIC_BATTERY }.forEach { st ->
                        FilterChip(
                            selected = serviceType == st,
                            onClick = { serviceType = st },
                            label = { Text(st.localizedLabel(isEs), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                OutlinedTextField(
                    value = serviceDate,
                    onValueChange = { serviceDate = it },
                    label = { Text(tr("Service Date (YYYY-MM-DD)", "Fecha de servicio (AAAA-MM-DD)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                val maintFocusManager = LocalFocusManager.current
                OutlinedTextField(
                    value = productsUsed,
                    onValueChange = { productsUsed = it },
                    label = { Text(tr("Products Used (e.g. Slip 2000 725 + EWL)", "Productos usados (ej. Slip 2000)")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { maintFocusManager.clearFocus() }),
                    modifier = Modifier.fillMaxWidth().testTag(TestTags.FIREARM_MAINT_PRODUCTS_INPUT)
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(tr("Wear notes, spring swap, etc.", "Notas de desgaste, cambio de resorte, etc.")) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag(TestTags.FIREARM_MAINT_NOTES_INPUT)
                )
                if (serviceType == ServiceType.CLEANING) {
                    Text(
                        text = tr(
                            "Logging a Cleaning resets rounds since cleaning to 0.",
                            "Registrar una limpieza reinicia el contador de limpieza a 0."
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = RangeColors.SyncEmerald
                    )
                }
                Button(
                    onClick = {
                        onLogService(
                            MaintenanceLog(
                                firearmId = firearm.id,
                                firearmNameSnapshot = firearm.name,
                                serviceDate = serviceDate.trim().ifEmpty { PlatformBridge.todayIsoDate() },
                                serviceType = serviceType,
                                roundCountAtService = firearm.lifetimeRounds,
                                productsUsed = productsUsed.trim().takeIf { it.isNotEmpty() },
                                notes = notes.trim().takeIf { it.isNotEmpty() }
                            )
                        )
                        productsUsed = ""
                        notes = ""
                    },
                    modifier = Modifier.fillMaxWidth().testTag(TestTags.FIREARM_MAINT_RECORD_BTN),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(tr("Record ${serviceType.label}", "Registrar ${serviceType.localizedLabel(true)}"))
                }

                HorizontalDivider()
                Text(tr("Service History (${logs.size})", "Historial de servicio (${logs.size})"), style = MaterialTheme.typography.titleSmall)
                if (logs.isEmpty()) {
                    Text(
                        text = tr("No maintenance logs recorded yet.", "Aún no hay registros de mantenimiento."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    logs.forEach { log ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(log.serviceType.localizedLabel(isEs), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        tr("${log.serviceDate} • ${formatNumber(log.roundCountAtService)} rds", "${log.serviceDate} • ${formatNumber(log.roundCountAtService)} disp."),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                log.productsUsed?.let {
                                    Text(tr("Products: $it", "Productos: $it"), style = MaterialTheme.typography.bodySmall)
                                }
                                log.notes?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(TestTags.FIREARM_MAINT_DONE_BTN)
            ) { Text(tr("Done", "Listo")) }
        }
    )
}
