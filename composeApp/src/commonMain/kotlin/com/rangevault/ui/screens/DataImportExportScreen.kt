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
import com.rangevault.domain.PaywallTrigger
import com.rangevault.domain.ProFeatureGate
import com.rangevault.domain.ShooterHandedness
import com.rangevault.i18n.AppLanguage
import com.rangevault.i18n.HandednessSelectorRow
import com.rangevault.i18n.LanguageSelectorRow
import com.rangevault.i18n.LocalIsSpanish
import com.rangevault.i18n.localizedLabel
import com.rangevault.i18n.tr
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
    val isEs = LocalIsSpanish.current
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
                            contentDescription = tr("Back", "Volver")
                        )
                    }
                    Column {
                        Text(
                            text = tr("Settings & Data", "Ajustes y datos"),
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
                        text = tr("Done", "Listo"),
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
                        Text(tr("RangeVault Pro", "RangeVault Pro"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isPro) RangeColors.SyncEmerald.copy(alpha = 0.16f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = if (isPro) {
                                    ProFeatureGate.effectivePlanBadge(pro, isEs) ?: tr("PRO ACTIVE", "PRO ACTIVO")
                                } else {
                                    tr("FREE PLAN", "PLAN GRATIS")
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
                            tr(
                                "Unlimited Target Photo Analysis, Live & Dry-Fire Analytics, and Automatic Range Tracking are unlocked.",
                                "Análisis ilimitado de blancos, gráficas de tiro real y en seco y rastreo automático de campos están activos."
                            )
                        } else {
                            tr(
                                "Upgrade to unlock unlimited Target Photo Analysis, Live & Dry-Fire Analytics, and Automatic Range Tracking. 14-day free trial on Annual Pro.",
                                "Pasa a Pro para análisis ilimitados de blancos, gráficas completas y rastreo automático de campos. Prueba de 14 días en Pro Anual."
                            )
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
                                if (isPro) tr("View Pro Plans", "Ver planes Pro") else tr("Upgrade to Pro", "Pasar a Pro"),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(onClick = onRestorePurchases, shape = RoundedCornerShape(10.dp)) {
                            Text(tr("Restore Purchases", "Restaurar compras"))
                        }
                        if (pro.hasActiveSubscription) {
                            TextButton(onClick = onManageSubscriptions) {
                                Text(tr("Manage Subscription", "Administrar suscripción"))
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
                        text = tr("Partner Shop & Preferred Gunsmith", "Tienda socia y armería preferida"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = tr(
                            "Have a partner shop card? Enter the code below for your free Pro bonus and optional preferred gunsmith access. Your firearm list is never shared.",
                            "¿Tienes una tarjeta de tienda socia? Ingresa el código para tu bono Pro gratis y acceso opcional a armería. Tu lista de armas nunca se comparte."
                        ),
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
                                    if (activeShop != null) tr("Switch Partner Code", "Cambiar código de tienda")
                                    else tr("Partner Code", "Código de tienda")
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
                                if (state.isLookingUpPartnerCode) tr("...", "...") else tr("Apply", "Aplicar"),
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
                                text = tr("Dark Mode", "Modo oscuro"),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (state.isDarkMode) {
                                    tr("OLED dark theme active", "Tema oscuro OLED activo")
                                } else {
                                    tr("Light theme active", "Tema claro activo")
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

        // Language / Idioma Preference Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(tr("Language / Idioma", "Idioma / Language"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = tr(
                            "Auto follows your device's system language, or choose English / Español manually.",
                            "Auto sigue el idioma de tu dispositivo, o elige English / Español manualmente."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LanguageSelectorRow(
                        selected = state.appLanguage,
                        onSelect = onSelectLanguage
                    )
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
                    Text(tr("Shooter Handedness", "Mano dominante del tirador"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = tr(
                            "Tailors Point-of-Impact (POI) diagnostic coaching in Target Analyzer and Analytics (e.g., low-left for right-handed vs. low-right for left-handed shooters).",
                            "Adapta el diagnóstico del punto de impacto (POI) en el analizador de blancos y gráficas (ej. abajo-izquierda para diestros vs. abajo-derecha para zurdos)."
                        ),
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
                    Text(tr("Full Export & Backup Archive", "Exportación y respaldo completo"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = tr(
                            "Export all ${state.sessions.size} sessions as a flattened spreadsheet CSV or download a complete JSON Firestore snapshot (firearms, sessions, maintenance logs).",
                            "Exporta tus ${state.sessions.size} sesiones como hoja CSV o descarga un respaldo JSON completo (armas, sesiones y mantenimiento)."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onExportSessionsCsv, shape = RoundedCornerShape(10.dp)) {
                            Icon(RangeIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Export Sessions CSV", "Exportar sesiones CSV"))
                        }
                        OutlinedButton(onClick = onExportJsonBackup, shape = RoundedCornerShape(10.dp)) {
                            Icon(RangeIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Export JSON Backup", "Exportar respaldo JSON"))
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
                    Text(tr("Bulk CSV Importer", "Importador masivo CSV"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = tr(
                            "Consecutive rows sharing (date, session_type, location) are grouped into a single multi-firearm / multi-drill session and deduplicated deterministically via SHA-256 importHash.",
                            "Las filas consecutivas con la misma fecha, tipo y campo se agrupan en una sola sesión y se evita importar duplicados."
                        ),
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
                            Text(tr("Select CSV File", "Elegir archivo CSV"))
                        }
                        OutlinedButton(onClick = onDownloadTemplate, shape = RoundedCornerShape(10.dp)) {
                            Icon(RangeIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Download CSV Template", "Descargar plantilla CSV"))
                        }
                        TextButton(onClick = {
                            val sample = CsvEngine.generateTemplateCsv()
                            pasteText = sample
                            onLoadCsvText("sample-template.csv", sample)
                        }) {
                            Text(tr("Load Sample CSV", "Cargar CSV de ejemplo"))
                        }
                    }

                    OutlinedTextField(
                        value = pasteText,
                        onValueChange = { pasteText = it },
                        label = { Text(tr("Or paste CSV content here", "O pega el contenido CSV aquí")) },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onLoadCsvText(importState.filename ?: "pasted.csv", pasteText) },
                            enabled = pasteText.isNotBlank()
                        ) {
                            Text(tr("Parse & Preview CSV", "Analizar y previsualizar"))
                        }
                        if (importState.filename != null) {
                            Text(
                                text = tr("Loaded: ${importState.filename}", "Cargado: ${importState.filename}"),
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
                            text = tr(
                                "Interactive Column Mapper (${table.headers.size} columns • ${table.rows.size} rows)",
                                "Mapeo de columnas (${table.headers.size} columnas • ${table.rows.size} filas)"
                            ),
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
                        Text(tr("Import Validation Preview", "Vista previa de importación"), style = MaterialTheme.typography.titleMedium)

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetricBadge(tr("New Sessions", "Nuevas sesiones"), preview.newSessionCount.toString(), RangeColors.SyncEmerald)
                            MetricBadge(tr("Duplicates Skipped", "Duplicados"), preview.duplicateCount.toString(), RangeColors.TacticalAmber)
                            MetricBadge(tr("Total New Rounds", "Nuevos disparos"), formatNumber(preview.totalNewRounds), MaterialTheme.colorScheme.primary)
                            if (preview.rowErrors.isNotEmpty()) {
                                MetricBadge(tr("Row Errors", "Errores"), preview.rowErrors.size.toString(), RangeColors.AlertCrimson)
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
                                        tr(
                                            "Auto-create missing firearm profiles (${preview.missingFirearms.size})",
                                            "Crear automáticamente armas faltantes (${preview.missingFirearms.size})"
                                        ),
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        text = preview.missingFirearms.joinToString(", ") { "${it.name} (${it.totalRounds} ${tr(isEs, "rds", "disp.")})" },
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
                                    text = tr(
                                        "Commit $eligibleCount Sessions (${chunks.size} Firestore ${if (chunks.size == 1) "Batch" else "Batches"})",
                                        "Importar $eligibleCount sesiones (${chunks.size} ${if (chunks.size == 1) "lote" else "lotes"})"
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
                                text = "${s.sessionDate} • ${s.sessionType.localizedLabel(isEs)} • ${s.totalRounds} ${tr("rds", "disp.")}",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (item.isDuplicate) RangeColors.TacticalAmber.copy(alpha = 0.18f) else RangeColors.SyncEmerald.copy(alpha = 0.18f)
                            ) {
                                Text(
                                    text = if (item.isDuplicate) tr("DUPLICATE (SKIP)", "DUPLICADO (OMITIR)") else tr("READY", "LISTO"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (item.isDuplicate) RangeColors.TacticalAmber else RangeColors.SyncEmerald,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        val firearmsSummary = if (s.firearmEntries.isEmpty()) {
                            tr("No firearm specified", "Sin arma especificada")
                        } else {
                            s.firearmEntries.joinToString(" + ") { "${it.firearmNameSnapshot} (${it.roundsFired} ${tr(isEs, "rds", "disp.")}, ${it.drills.size} ${tr(isEs, "drills", "ej.")})" }
                        }
                        Text(
                            text = tr(
                                "Rows ${item.sourceRowNumbers.joinToString(", ")} • ${s.location ?: "No location"} • $firearmsSummary",
                                "Filas ${item.sourceRowNumbers.joinToString(", ")} • ${s.location ?: "Sin ubicación"} • $firearmsSummary"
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
                    Text(tr("Account, Privacy & Support", "Cuenta, privacidad y soporte"), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = tr(
                            "RangeVault stores your logbook under your private account with zero ads or tracking. Export your data or permanently delete your account at any time.",
                            "RangeVault guarda tu bitácora en tu cuenta privada sin anuncios ni rastreo. Exporta tus datos o elimina tu cuenta permanentemente cuando quieras."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onOpenUrl("https://range-vault.web.app/privacy") },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag(TestTags.DATA_PRIVACY_BTN)
                        ) {
                            Text(tr("Privacy Policy", "Política de privacidad"))
                        }
                        OutlinedButton(
                            onClick = { onOpenUrl("https://range-vault.web.app/terms") },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(tr("Terms of Use", "Términos de uso"))
                        }
                        OutlinedButton(
                            onClick = { onOpenUrl("https://range-vault.web.app/support") },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag(TestTags.DATA_SUPPORT_BTN)
                        ) {
                            Text(tr("Support & FAQ", "Soporte y ayuda"))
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
                            Text(tr("Deleting Account...", "Eliminando cuenta..."))
                        } else {
                            Icon(RangeIcons.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (canDeleteAccount) {
                                    tr("Delete Account & All Data", "Eliminar cuenta y todos los datos")
                                } else {
                                    tr("Delete Account (Sign in required)", "Eliminar cuenta (Requiere iniciar sesión)")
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
                                text = if (isDev) "Developer Tools" else tr("Demo Testing Tools", "Herramientas de demostración"),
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
                                tr(
                                    "Seed 200 multi-year sessions locally in Demo Mode to test year filters, month grouping, search, and multi-year analytics.",
                                    "Genera 200 sesiones de varios años en modo demo para probar filtros por año, agrupación mensual, búsqueda y analíticas."
                                )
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
                                    tr(
                                        "Seed 200 Multi-Year Sessions",
                                        "Generar 200 sesiones (4 años)"
                                    )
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
                                Text(tr("Demo Partner Card (E2 Gun Vault)", "Demo tarjeta E2 Gun Vault"))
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
                                    text = tr("Preview Free Tier (Test Paywall)", "Vista previa gratis (Probar Paywall)"),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = tr(
                                        "Temporarily hides Pro so you can test the 3-target limit, Analytics lock, Auto-Tracking gate & Paywall.",
                                        "Oculta Pro temporalmente para probar el límite de 3 blancos, gráficas bloqueadas y Paywall."
                                    ),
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
                    }
                }
            }
        }
        }
    }

    if (showDeleteAccountDialog) {
        val requiredWord = tr("DELETE", "ELIMINAR")
        val wordMatches = deleteConfirmText.trim().equals(requiredWord, ignoreCase = true) ||
            deleteConfirmText.trim().equals("DELETE", ignoreCase = true)
        AlertDialog(
            modifier = Modifier.enableTestTagsAsResourceId(),
            onDismissRequest = { if (!state.isDeletingAccount) showDeleteAccountDialog = false },
            title = {
                Text(
                    text = tr("Delete Account & All Data?", "¿Eliminar cuenta y todos los datos?"),
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = tr(
                            "This permanently deletes your RangeVault login and ALL cloud firearms, ranges, sessions, maintenance logs, and target analyses. This action cannot be undone. Export a JSON/CSV backup first if you want a copy.",
                            "Esto eliminará permanentemente tu acceso a RangeVault y TODAS tus armas, campos, sesiones, registros de mantenimiento y análisis de blancos. Esta acción no se puede deshacer. Exporta un respaldo JSON/CSV primero si deseas conservar una copia."
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = deleteConfirmChecked,
                            onCheckedChange = { deleteConfirmChecked = it },
                            modifier = Modifier.testTag(TestTags.DELETE_CONFIRM_CHECKBOX)
                        )
                        Text(
                            text = tr(
                                "I understand all my data will be permanently erased.",
                                "Entiendo que todos mis datos serán borrados permanentemente."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = deleteConfirmText,
                        onValueChange = { deleteConfirmText = it },
                        label = { Text(tr("Type $requiredWord to confirm", "Escribe $requiredWord para confirmar")) },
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
                    Text(tr("Permanently Delete", "Eliminar definitivamente"), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteAccountDialog = false },
                    modifier = Modifier.testTag(TestTags.DELETE_CANCEL_BTN)
                ) {
                    Text(tr("Cancel", "Cancelar"))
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
