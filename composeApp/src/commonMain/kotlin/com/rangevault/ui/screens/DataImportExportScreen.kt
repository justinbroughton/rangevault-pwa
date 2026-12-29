package com.rangevault.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rangevault.csv.CsvEngine
import com.rangevault.csv.CsvTargetField
import com.rangevault.domain.ActiveUnitSystem
import com.rangevault.domain.MeasurementSystem
import com.rangevault.domain.PaywallTrigger
import com.rangevault.domain.ProFeatureGate
import com.rangevault.domain.ShooterHandedness
import com.rangevault.i18n.AppLanguage
import com.rangevault.i18n.AppLocale
import com.rangevault.i18n.HandednessSelectorRow
import com.rangevault.i18n.L10n
import com.rangevault.i18n.LocalAppLocale
import com.rangevault.i18n.localizedLabel
import com.rangevault.i18n.t
import com.rangevault.platform.PlatformBridge
import com.rangevault.state.RangeVaultUiState
import com.rangevault.ui.TestTags
import com.rangevault.ui.components.PreferredShopCard
import com.rangevault.ui.enableTestTagsAsResourceId
import com.rangevault.ui.icons.RangeIcons
import com.rangevault.ui.theme.RangeColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DataImportExportScreen(
    state: RangeVaultUiState,
    onClose: () -> Unit = {},
    focusCsvImport: Boolean = false,
    onConsumedFocusCsvImport: () -> Unit = {},
    onDownloadTemplate: () -> Unit,
    onPickCsvFile: () -> Unit,
    onLoadCsvText: (String?, String) -> Unit,
    onUpdateColumnMapping: (Int, CsvTargetField) -> Unit,
    onToggleCreateMissingFirearms: (Boolean) -> Unit,
    onCommitImport: () -> Unit,
    onExportSessionsCsv: () -> Unit,
    onExportJsonBackup: () -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit = {},
    onSelectMeasurementSystem: (MeasurementSystem) -> Unit = {},
    onSelectHandedness: (ShooterHandedness) -> Unit = {},
    onToggleDarkMode: () -> Unit = {},
    onDeleteAccount: () -> Unit = {},
    onOpenUrl: (String) -> Unit = { PlatformBridge.openExternalUrl(it) },
    onOpenPaywall: (PaywallTrigger) -> Unit = {},
    onRestorePurchases: () -> Unit = {},
    onManageSubscriptions: () -> Unit = {},
    onToggleSimulateFreeTier: (Boolean) -> Unit = {},
    onLaunchEmptySandbox: () -> Unit = {},
    onLaunchSampleSandbox: () -> Unit = {},
    onSeedMultiYearSessions: () -> Unit = {},
    onResetSandbox: () -> Unit = {},
    onExitSandbox: () -> Unit = {},
    onResetOnboardingTips: () -> Unit = {},
    onApplyPartnerCode: (String) -> Unit = {},
    onClearPartnerCodeError: () -> Unit = {},
    onRemovePreferredShop: () -> Unit = {},
    onDemoPartnerCard: () -> Unit = {}
) {
    val locale = LocalAppLocale.current
    val importState = state.csvImport
    var pasteText by remember(importState.rawText) { mutableStateOf(importState.rawText) }
    var partnerCodeDraft by remember { mutableStateOf("") }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var deleteConfirmChecked by remember { mutableStateOf(false) }
    var deleteConfirmText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(focusCsvImport) {
        if (focusCsvImport) {
            listState.scrollToItem(index = 6)
            onConsumedFocusCsvImport()
        }
    }

    LaunchedEffect(state.partnerCodeAppliedCount) {
        if (state.partnerCodeAppliedCount > 0) {
            partnerCodeDraft = ""
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag(TestTags.SETTINGS_CLOSE_BTN)
                    ) {
                        Icon(
                            imageVector = RangeIcons.ArrowBack,
                            contentDescription = t("settings.back")
                        )
                    }
                    Column {
                        Text(
                            text = t("app.settings_data"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        state.user?.maskedEmail?.let { masked ->
                            Text(
                                text = masked,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                TextButton(onClick = onClose) {
                    Text(
                        text = t("dfreport.done"),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {

        // RangeVault Pro Subscription Status Card
        item {
            val pro = state.proState
            val isPro = pro.isPro
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    1.2.dp,
                    if (isPro) RangeColors.SyncEmerald.copy(alpha = 0.55f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                )
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(t("settings.rangevault_pro"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isPro) RangeColors.SyncEmerald.copy(alpha = 0.16f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = if (isPro) {
                                    ProFeatureGate.effectivePlanBadge(pro, locale) ?: t("settings.pro_active")
                                } else {
                                    t("settings.free_plan")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isPro) RangeColors.SyncEmerald else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Text(
                        text = if (isPro) {
                            t("settings.unlimited_target_photo_analysis_live_d")
                        } else {
                            t("settings.upgrade_to_unlock_unlimited_target_pho")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onOpenPaywall(PaywallTrigger.UPGRADE_BUTTON) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag(TestTags.DATA_VIEW_PRO_BTN)
                        ) {
                            Text(
                                if (isPro) t("settings.view_pro_plans") else t("settings.upgrade_to_pro"),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(onClick = onRestorePurchases, shape = RoundedCornerShape(10.dp)) {
                            Text(t("paywall.restore_purchases"))
                        }
                        if (pro.hasActiveSubscription) {
                            TextButton(onClick = onManageSubscriptions) {
                                Text(t("settings.manage_subscription"))
                            }
                        }
                    }
                }
            }
        }

        // Partner Shop & Preferred Gunsmith Card
        item {
            val partnerPref = state.partnerPreference
            val activeShop = partnerPref.preferredShop
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = t("settings.partner_shop_preferred_gunsmith"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = t("settings.have_a_partner_shop_card_enter_the_cod"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (activeShop != null) {
                        PreferredShopCard(
                            shop = activeShop,
                            compact = false,
                            cardTestTag = TestTags.PARTNER_PREFERRED_SHOP_CARD,
                            onOpenUrl = onOpenUrl,
                            onRemove = onRemovePreferredShop
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = partnerCodeDraft,
                            onValueChange = {
                                partnerCodeDraft = it.uppercase()
                                if (state.partnerCodeError != null) onClearPartnerCodeError()
                            },
                            label = {
                                Text(
                                    if (activeShop != null) t("settings.switch_partner_code")
                                    else t("settings.partner_code")
                                )
                            },
                            placeholder = if (activeShop == null) ({ Text("E2VAULT") }) else null,
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag(TestTags.PARTNER_CODE_INPUT)
                        )
                        Button(
                            onClick = { onApplyPartnerCode(partnerCodeDraft) },
                            enabled = !state.isLookingUpPartnerCode,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag(TestTags.PARTNER_CODE_APPLY_BTN)
                        ) {
                            Text(
                                if (state.isLookingUpPartnerCode) t("settings.label") else t("settings.apply"),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    state.partnerCodeError?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        // Appearance (Dark / Light Mode) Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (state.isDarkMode) RangeIcons.Moon else RangeIcons.Sun,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = t("settings.dark_mode"),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (state.isDarkMode) {
                                    t("settings.oled_dark_theme_active")
                                } else {
                                    t("settings.light_theme_active")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = state.isDarkMode,
                        onCheckedChange = { onToggleDarkMode() },
                        modifier = Modifier.testTag(TestTags.TOP_THEME_BTN)
                    )
                }
            }
        }

        // Measurement Units Preference Card (Auto / Imperial / Metric)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(t("units.title"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = t("units.subtitle"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MeasurementSystem.entries.forEach { system ->
                            val isSelected = state.measurementSystem == system
                            val tag = when (system) {
                                MeasurementSystem.AUTO -> TestTags.UNITS_AUTO
                                MeasurementSystem.IMPERIAL -> TestTags.UNITS_IMPERIAL
                                MeasurementSystem.METRIC -> TestTags.UNITS_METRIC
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                ),
                                modifier = Modifier.testTag(tag).clickable { onSelectMeasurementSystem(system) }
                            ) {
                                Text(
                                    text = system.localizedLabel(locale),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Shooter Handedness Preference Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(t("settings.shooter_handedness"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = t("settings.tailors_point_of_impact_poi_diagnostic"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HandednessSelectorRow(
                        selected = state.shooterHandedness,
                        onSelect = onSelectHandedness
                    )
                }
            }
        }

        // Export Panel
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(t("settings.full_export_backup_archive"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = t("settings.export_all_sessions_as_a_flattened_spr", state.sessions.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onExportSessionsCsv, shape = RoundedCornerShape(10.dp)) {
                            Icon(RangeIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(t("settings.export_sessions_csv"))
                        }
                        OutlinedButton(onClick = onExportJsonBackup, shape = RoundedCornerShape(10.dp)) {
                            Icon(RangeIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(t("settings.export_json_backup"))
                        }
                    }
                }
            }
        }

        // Bulk CSV Import Step 1
        item(key = "csv-import-card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(t("settings.bulk_csv_importer"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = t("settings.consecutive_rows_sharing_date_session"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onPickCsvFile,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag(TestTags.DATA_CSV_SELECT_BTN)
                        ) {
                            Icon(RangeIcons.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(t("settings.select_csv_file"))
                        }
                        OutlinedButton(onClick = onDownloadTemplate, shape = RoundedCornerShape(10.dp)) {
                            Icon(RangeIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(t("settings.download_csv_template"))
                        }
                        TextButton(onClick = {
                            val sample = CsvEngine.generateTemplateCsv()
                            pasteText = sample
                            onLoadCsvText("sample-template.csv", sample)
                        }) {
                            Text(t("settings.load_sample_csv"))
                        }
                    }

                    OutlinedTextField(
                        value = pasteText,
                        onValueChange = { pasteText = it },
                        label = { Text(t("settings.or_paste_csv_content_here")) },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onLoadCsvText(importState.filename ?: "pasted.csv", pasteText) },
                            enabled = pasteText.isNotBlank()
                        ) {
                            Text(t("settings.parse_preview_csv"))
                        }
                        if (importState.filename != null) {
                            Text(
                                text = t("settings.loaded", importState.filename),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                    }

                    importState.lastImportSummary?.let { summary ->
                        Surface(
                            color = RangeColors.SyncEmerald.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = summary,
                                color = RangeColors.SyncEmerald,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }

        // Step 2: Interactive Column Mapper
        importState.parsedTable?.let { table ->
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = t("settings.interactive_column_mapper_columns_rows", table.headers.size, table.rows.size),
                            style = MaterialTheme.typography.titleMedium
                        )
                        table.headers.forEachIndexed { colIdx, headerName ->
                            val currentTarget = importState.columnMapping[colIdx] ?: CsvTargetField.IGNORE
                            val sampleVal = table.rows.firstOrNull()?.getOrNull(colIdx).orEmpty()
                            ColumnMappingRow(
                                headerName = headerName,
                                sampleValue = sampleVal,
                                selected = currentTarget,
                                onSelect = { onUpdateColumnMapping(colIdx, it) }
                            )
                        }
                    }
                }
            }
        }

        // Step 3: Preview, Missing Firearms Toggle & Batch Commit
        importState.preview?.let { preview ->
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(t("settings.import_validation_preview"), style = MaterialTheme.typography.titleMedium)

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetricBadge(t("settings.new_sessions"), preview.newSessionCount.toString(), RangeColors.SyncEmerald)
                            MetricBadge(t("settings.duplicates_skipped"), preview.duplicateCount.toString(), RangeColors.TacticalAmber)
                            MetricBadge(t("settings.total_new_rounds"), formatNumber(preview.totalNewRounds), MaterialTheme.colorScheme.primary)
                            if (preview.rowErrors.isNotEmpty()) {
                                MetricBadge(t("settings.row_errors"), preview.rowErrors.size.toString(), RangeColors.AlertCrimson)
                            }
                        }

                        if (preview.missingFirearms.isNotEmpty()) {
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        t("settings.auto_create_missing_firearm_profiles", preview.missingFirearms.size),
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        text = preview.missingFirearms.joinToString(", ") { "${it.name} (${it.totalRounds} ${L10n.str(locale, "common.rds_short")})" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = importState.createMissingFirearms,
                                    onCheckedChange = onToggleCreateMissingFirearms
                                )
                            }
                        }

                        if (preview.rowErrors.isNotEmpty()) {
                            Surface(
                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    preview.rowErrors.take(5).forEach { err ->
                                        Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }

                        val chunks = CsvEngine.buildWriteBatchChunks(preview, importState.createMissingFirearms)
                        val eligibleCount = chunks.sumOf { it.sessionsToCreate.size }
                        Button(
                            onClick = onCommitImport,
                            enabled = eligibleCount > 0 && !importState.isCommitting,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (importState.isCommitting) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Text(
                                    text = t(
                                        "settings.commit_sessions_fmt",
                                        eligibleCount,
                                        chunks.size,
                                        if (chunks.size == 1) t("common.batch_one") else t("common.batch_many")
                                    ),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            items(preview.sessions) { item ->
                val s = item.session
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        1.dp,
                        if (item.isDuplicate) RangeColors.TacticalAmber.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                    )
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${s.sessionDate} • ${s.sessionType.localizedLabel(locale)} • ${s.totalRounds} ${t("common.rds_short")}",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (item.isDuplicate) RangeColors.TacticalAmber.copy(alpha = 0.18f) else RangeColors.SyncEmerald.copy(alpha = 0.18f)
                            ) {
                                Text(
                                    text = if (item.isDuplicate) t("settings.duplicate_skip") else t("settings.ready"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (item.isDuplicate) RangeColors.TacticalAmber else RangeColors.SyncEmerald,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        val firearmsSummary = if (s.firearmEntries.isEmpty()) {
                            t("settings.no_firearm_specified")
                        } else {
                            s.firearmEntries.joinToString(" + ") { "${it.firearmNameSnapshot} (${it.roundsFired} ${L10n.str(locale, "common.rds_short")}, ${it.drills.size} ${L10n.str(locale, "common.drills_short")})" }
                        }
                        Text(
                            text = t(
                                "settings.import_row_summary",
                                item.sourceRowNumbers.joinToString(", "),
                                s.location ?: t("common.no_location"),
                                firearmsSummary
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        item.warnings.forEach { w ->
                            Text(w, style = MaterialTheme.typography.labelSmall, color = RangeColors.TacticalAmber)
                        }
                    }
                }
            }
        }

        // Account, Privacy & Support Card
        item {
            val canDeleteAccount = state.user != null && !state.user.isDemoMode && !state.isSandboxMode
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(t("settings.account_privacy_support"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = t("settings.rangevault_stores_your_logbook_under_y"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onOpenUrl("https://range-vault.web.app/privacy") },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag(TestTags.DATA_PRIVACY_BTN)
                        ) {
                            Text(t("auth.privacy_policy"))
                        }
                        OutlinedButton(
                            onClick = { onOpenUrl("https://range-vault.web.app/terms") },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(t("paywall.terms_of_use"))
                        }
                        OutlinedButton(
                            onClick = { onOpenUrl("https://range-vault.web.app/support") },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag(TestTags.DATA_SUPPORT_BTN)
                        ) {
                            Text(t("settings.support_faq"))
                        }
                    }

                    HorizontalDivider()

                    OutlinedButton(
                        onClick = {
                            deleteConfirmChecked = false
                            deleteConfirmText = ""
                            showDeleteAccountDialog = true
                        },
                        enabled = canDeleteAccount && !state.isDeletingAccount,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag(TestTags.DATA_DELETE_ACCOUNT_BTN),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (canDeleteAccount) MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                        )
                    ) {
                        if (state.isDeletingAccount) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(t("settings.deleting_account"))
                        } else {
                            Icon(RangeIcons.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (canDeleteAccount) {
                                    t("settings.delete_account_all_data")
                                } else {
                                    t("settings.delete_account_sign_in_required")
                                },
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // Developer & Demo-Mode Testing Tools (never shown to regular live users)
        if (state.user?.isDeveloper == true || state.user?.isDemoMode == true) {
            item {
                val isDev = state.user?.isDeveloper == true
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = RangeColors.TacticalAmber.copy(alpha = 0.08f)),
                    border = BorderStroke(1.dp, RangeColors.TacticalAmber.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (isDev) "Developer Tools" else t("settings.demo_testing_tools"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = RangeColors.TacticalAmber
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = RangeColors.TacticalAmber.copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, RangeColors.TacticalAmber.copy(alpha = 0.55f))
                            ) {
                                Text(
                                    text = if (isDev) "DEV ONLY" else "LOCAL DEMO",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = RangeColors.TacticalAmber,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Text(
                            text = if (state.isSandboxMode) {
                                "You are currently in a temporary local Sandbox. All firearms, ranges, and sessions added here live only in memory and are permanently discarded when you exit."
                            } else if (isDev) {
                                "Test onboarding, 50-mile range discovery, or 200 multi-year sessions in an isolated local Sandbox without touching your live Firestore data."
                            } else {
                                t("settings.seed_200_multi_year_sessions_locally_i")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isDev) {
                                if (state.isSandboxMode) {
                                    Button(
                                        onClick = onExitSandbox,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.testTag(TestTags.DATA_EXIT_SANDBOX_BTN)
                                    ) {
                                        Text("Exit Sandbox (Discard & Return)", fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(onClick = onResetSandbox, shape = RoundedCornerShape(10.dp)) {
                                        Text("Reset Sandbox to Empty")
                                    }
                                } else {
                                    Button(onClick = onLaunchEmptySandbox, shape = RoundedCornerShape(10.dp)) {
                                        Text("Launch New-User Sandbox (Empty)", fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(onClick = onLaunchSampleSandbox, shape = RoundedCornerShape(10.dp)) {
                                        Text("Launch Sample-Data Sandbox")
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = onSeedMultiYearSessions,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag(TestTags.DATA_SEED_200_SESSIONS_BTN)
                            ) {
                                Text(
                                    t("settings.seed_200_multi_year_sessions")
                                )
                            }
                            if (isDev) {
                                OutlinedButton(onClick = onResetOnboardingTips, shape = RoundedCornerShape(10.dp)) {
                                    Text("Reset Onboarding Prompts")
                                }
                            }
                            OutlinedButton(
                                onClick = onDemoPartnerCard,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag(TestTags.DATA_DEMO_PARTNER_BTN)
                            ) {
                                Text(t("settings.demo_partner_card_e2_gun_vault"))
                            }
                        }

                        HorizontalDivider(color = RangeColors.TacticalAmber.copy(alpha = 0.25f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = t("settings.preview_free_tier_test_paywall"),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = t("settings.temporarily_hides_pro_so_you_can_test"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            androidx.compose.material3.Switch(
                                checked = state.proState.simulateFreeTier,
                                onCheckedChange = onToggleSimulateFreeTier,
                                modifier = Modifier.testTag(TestTags.DATA_SIMULATE_FREE_SWITCH)
                            )
                        }

                        HorizontalDivider(color = RangeColors.TacticalAmber.copy(alpha = 0.25f))
                        var devLangMenuOpen by remember { mutableStateOf(false) }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = t("dev.language_override"),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = t("dev.language_override_sub"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Box {
                                val currentLabel = if (state.appLanguage == AppLanguage.AUTO) {
                                    t("dev.language_auto", state.activeLocale.nativeName)
                                } else {
                                    val loc = state.appLanguage.locale ?: state.activeLocale
                                    "${loc.nativeName} (${loc.code})"
                                }
                                OutlinedButton(
                                    onClick = { devLangMenuOpen = true },
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.testTag(TestTags.DEV_LANGUAGE_DROPDOWN)
                                ) {
                                    Text(
                                        text = currentLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Icon(RangeIcons.ChevronDown, contentDescription = null, modifier = Modifier.size(14.dp))
                                }
                                DropdownMenu(
                                    expanded = devLangMenuOpen,
                                    onDismissRequest = { devLangMenuOpen = false },
                                    modifier = Modifier.enableTestTagsAsResourceId()
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(t("dev.language_auto", AppLocale.fromDeviceCode(state.deviceLanguageCode).nativeName)) },
                                        modifier = Modifier.testTag(TestTags.devLanguageOption("auto")),
                                        onClick = {
                                            onSelectLanguage(AppLanguage.AUTO)
                                            devLangMenuOpen = false
                                        }
                                    )
                                    AppLocale.entries.forEach { loc ->
                                        DropdownMenuItem(
                                            text = { Text("${loc.nativeName} (${loc.code})") },
                                            modifier = Modifier.testTag(TestTags.devLanguageOption(loc.code)),
                                            onClick = {
                                                onSelectLanguage(AppLanguage.fromLocale(loc))
                                                devLangMenuOpen = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }

    if (showDeleteAccountDialog) {
        val requiredWord = t("settings.delete")
        val wordMatches = deleteConfirmText.trim().equals(requiredWord, ignoreCase = true) ||
            deleteConfirmText.trim().equals("DELETE", ignoreCase = true)
        AlertDialog(
            modifier = Modifier.enableTestTagsAsResourceId(),
            onDismissRequest = { if (!state.isDeletingAccount) showDeleteAccountDialog = false },
            title = {
                Text(
                    text = t("settings.delete_account_all_data_2"),
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = t("settings.this_permanently_deletes_your_rangevau"),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = deleteConfirmChecked,
                            onCheckedChange = { deleteConfirmChecked = it },
                            modifier = Modifier.testTag(TestTags.DELETE_CONFIRM_CHECKBOX)
                        )
                        Text(
                            text = t("settings.i_understand_all_my_data_will_be_perma"),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = deleteConfirmText,
                        onValueChange = { deleteConfirmText = it },
                        label = { Text(t("settings.type_to_confirm", requiredWord)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag(TestTags.DELETE_CONFIRM_INPUT)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAccountDialog = false
                        onDeleteAccount()
                    },
                    enabled = deleteConfirmChecked && wordMatches && !state.isDeletingAccount,
                    modifier = Modifier.testTag(TestTags.DELETE_CONFIRM_BTN),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(t("settings.permanently_delete"), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteAccountDialog = false },
                    modifier = Modifier.testTag(TestTags.DELETE_CANCEL_BTN)
                ) {
                    Text(t("dfreport.cancel"))
                }
            }
        )
    }
}

@Composable
private fun ColumnMappingRow(
    headerName: String,
    sampleValue: String,
    selected: CsvTargetField,
    onSelect: (CsvTargetField) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(headerName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            if (sampleValue.isNotBlank()) {
                Text(
                    text = "e.g. $sampleValue",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
        Box {
            OutlinedButton(onClick = { expanded = true }, shape = RoundedCornerShape(8.dp)) {
                Text(selected.label, style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.width(4.dp))
                Icon(RangeIcons.ChevronDown, contentDescription = null, modifier = Modifier.size(14.dp))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                CsvTargetField.entries.forEach { field ->
                    DropdownMenuItem(
                        text = { Text(field.label) },
                        onClick = {
                            onSelect(field)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricBadge(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = color)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
