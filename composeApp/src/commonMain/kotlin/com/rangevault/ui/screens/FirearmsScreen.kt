package com.rangevault.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rangevault.domain.CleaningHealthStatus
import com.rangevault.domain.RoundCountCalculator
import com.rangevault.model.AttachmentsConfig
import com.rangevault.model.Firearm
import com.rangevault.model.MaintenanceLog
import com.rangevault.model.ServiceType
import com.rangevault.platform.PlatformBridge
import com.rangevault.state.RangeVaultUiState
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
                Column {
                    Text("Firearms & Gear", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "${state.firearms.count { it.isActive }} active • ${state.firearms.count { !it.isActive }} retired",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(onClick = { showAddDialog = true }, shape = RoundedCornerShape(10.dp)) {
                    Icon(RangeIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Pistol")
                }
            }
        }

        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Switch(checked = showRetired, onCheckedChange = { showRetired = it })
                Text("Show retired firearms", style = MaterialTheme.typography.bodyMedium)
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
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(firearm.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                if (firearm.isDefault && firearm.isActive) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
                                    ) {
                                        Text(
                                            text = "DEFAULT",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (!firearm.isActive) {
                                    Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                        Text("RETIRED", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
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
                                text = "${formatNumber(firearm.lifetimeRounds)} rds",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Baseline: ${formatNumber(firearm.baselineRounds)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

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
                            Text("Since Cleaning", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = "${health.roundsSinceCleaning} / ${health.cleaningIntervalRounds} rds (${health.percent}%)",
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { maintenanceDrawerFirearm = firearm },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(RangeIcons.Wrench, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Maintenance (${logs.size})")
                        }
                        OutlinedButton(
                            onClick = { editingFirearm = firearm },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(RangeIcons.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Edit Gear")
                        }
                    }

                    if (firearm.isActive && !firearm.isDefault) {
                        TextButton(
                            onClick = { onSetDefaultFirearm(firearm.id) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Icon(RangeIcons.Target, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Set as Default Pistol for New Sessions", style = MaterialTheme.typography.labelMedium)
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
        // Always grab latest live snapshot of firearm so lifetimeRounds / roundsSinceCleaning refresh immediately
        val liveGun = state.firearms.find { it.id == gun.id } ?: gun
        val gunLogs = state.maintenanceLogs.filter { it.firearmId == liveGun.id }
        MaintenanceDrawerDialog(
            firearm = liveGun,
            logs = gunLogs,
            onDismiss = { maintenanceDrawerFirearm = null },
            onLogService = onLogMaintenance
        )
    }
}

@Composable
private fun FirearmEditorDialog(
    initial: Firearm?,
    onDismiss: () -> Unit,
    onSave: (Firearm) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var manufacturer by remember { mutableStateOf(initial?.manufacturer.orEmpty()) }
    var model by remember { mutableStateOf(initial?.model.orEmpty()) }
    var caliber by remember { mutableStateOf(initial?.caliber ?: "9mm") }
    var baselineText by remember { mutableStateOf((initial?.baselineRounds ?: 0).toString()) }
    var intervalText by remember { mutableStateOf((initial?.cleaningIntervalRounds ?: 500).toString()) }
    var isActive by remember { mutableStateOf(initial?.isActive ?: true) }
    var isDefault by remember { mutableStateOf(initial?.isDefault ?: false) }

    var optic by remember { mutableStateOf(initial?.attachmentsConfig?.optic.orEmpty()) }
    var opticClickText by remember { mutableStateOf((initial?.attachmentsConfig?.opticClickMoa ?: 1.0).toString()) }
    var light by remember { mutableStateOf(initial?.attachmentsConfig?.light.orEmpty()) }
    var holster by remember { mutableStateOf(initial?.attachmentsConfig?.holster.orEmpty()) }
    var carryPosition by remember { mutableStateOf(initial?.attachmentsConfig?.carryPosition.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }

    val parsedBaseline = baselineText.toIntOrNull() ?: 0
    val baselineDelta = if (initial != null) RoundCountCalculator.calculateBaselineDelta(initial.baselineRounds, parsedBaseline) else 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Firearm Profile" else "Edit ${initial.name}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Pistol Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = manufacturer,
                        onValueChange = { manufacturer = it },
                        label = { Text("Manufacturer") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        label = { Text("Model") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = caliber,
                        onValueChange = { caliber = it },
                        label = { Text("Caliber") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = intervalText,
                        onValueChange = { intervalText = it.filter(Char::isDigit) },
                        label = { Text("Clean Interval") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = baselineText,
                    onValueChange = { baselineText = it.filter(Char::isDigit) },
                    label = { Text("Baseline Rounds (prior to app)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (initial != null && baselineDelta != 0) {
                    val sign = if (baselineDelta > 0) "+" else ""
                    Text(
                        text = "Lifetime rounds will adjust by $sign$baselineDelta (to ${(initial.lifetimeRounds + baselineDelta).coerceAtLeast(0)}).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                HorizontalDivider()
                Text("Attachments & Carry Setup", style = MaterialTheme.typography.labelLarge)
                OutlinedTextField(value = optic, onValueChange = { optic = it }, label = { Text("Optic") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = opticClickText,
                    onValueChange = { opticClickText = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text("Optic Click Value (MOA/click, e.g. 1.0 or 0.5)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(value = light, onValueChange = { light = it }, label = { Text("Weapon Light") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = holster, onValueChange = { holster = it }, label = { Text("Holster") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = carryPosition, onValueChange = { carryPosition = it }, label = { Text("Carry Position (e.g., AIWB, OWB)") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Switch(
                        checked = isActive,
                        onCheckedChange = {
                            isActive = it
                            if (!it) isDefault = false
                        }
                    )
                    Text(if (isActive) "Active (shown in quick-entry pickers)" else "Retired (hidden from quick-entry)")
                }

                if (isActive) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Switch(checked = isDefault, onCheckedChange = { isDefault = it })
                        Text("Default pistol when logging new sessions")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (name.isBlank()) {
                    error = "Firearm name is required."
                    return@Button
                }
                onSave(
                    (initial ?: Firearm()).copy(
                        name = name.trim(),
                        manufacturer = manufacturer.trim().takeIf { it.isNotEmpty() },
                        model = model.trim().takeIf { it.isNotEmpty() },
                        caliber = caliber.trim().ifEmpty { "9mm" },
                        baselineRounds = parsedBaseline.coerceAtLeast(0),
                        cleaningIntervalRounds = (intervalText.toIntOrNull() ?: 500).coerceAtLeast(1),
                        attachmentsConfig = AttachmentsConfig(
                            optic = optic.trim(),
                            light = light.trim(),
                            holster = holster.trim(),
                            carryPosition = carryPosition.trim(),
                            opticClickMoa = (opticClickText.toDoubleOrNull() ?: 1.0).coerceIn(0.05, 4.0)
                        ),
                        isActive = isActive,
                        isDefault = isDefault && isActive
                    )
                )
            }) {
                Text("Save Firearm")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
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
    var serviceType by remember { mutableStateOf(ServiceType.CLEANING) }
    var serviceDate by remember { mutableStateOf(PlatformBridge.todayIsoDate()) }
    var productsUsed by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Maintenance — ${firearm.name}")
                Text(
                    text = "Lifetime: ${formatNumber(firearm.lifetimeRounds)} rds • Since clean: ${firearm.roundsSinceCleaning} rds",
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
                Text("Log Cleaning / Service", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ServiceType.entries.forEach { st ->
                        FilterChip(
                            selected = serviceType == st,
                            onClick = { serviceType = st },
                            label = { Text(st.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                OutlinedTextField(
                    value = serviceDate,
                    onValueChange = { serviceDate = it },
                    label = { Text("Service Date (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = productsUsed,
                    onValueChange = { productsUsed = it },
                    label = { Text("Products Used (e.g. Slip 2000 725 + EWL)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Wear notes, spring swap, battery, etc.") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                if (serviceType == ServiceType.CLEANING) {
                    Text(
                        text = "Logging a Cleaning resets roundsSinceCleaning to 0.",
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
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Record ${serviceType.label}")
                }

                HorizontalDivider()
                Text("Service History (${logs.size})", style = MaterialTheme.typography.titleSmall)
                if (logs.isEmpty()) {
                    Text("No service logs recorded yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    logs.forEach { log ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${log.serviceType.label} • ${log.serviceDate}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                                    Text("@ ${formatNumber(log.roundCountAtService)} rds", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                log.productsUsed?.let {
                                    Text("Products: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                log.notes?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            OutlinedButton(onClick = onDismiss) { Text("Done") }
        }
    )
}
