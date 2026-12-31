package com.rangevault.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rangevault.domain.AmmoInventoryEngine
import com.rangevault.domain.AmmoLabelParser
import com.rangevault.domain.ParsedAmmoItem
import com.rangevault.i18n.LocalAppLocale
import com.rangevault.i18n.t
import com.rangevault.model.AmmoBucket
import com.rangevault.model.AmmoCategory
import com.rangevault.platform.PlatformBridge
import com.rangevault.ui.TestTags
import com.rangevault.ui.enableTestTagsAsResourceId
import com.rangevault.ui.icons.RangeIcons
import com.rangevault.ui.theme.RangeColors
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun ammoCategoryColor(cat: AmmoCategory): Color = when (cat) {
    AmmoCategory.PRACTICE -> RangeColors.SyncEmerald
    AmmoCategory.DEFENSE -> RangeColors.AlertCrimson
    AmmoCategory.SUBSONIC -> RangeColors.TacticalAmber
    AmmoCategory.MATCH -> RangeColors.PurpleMatch
    AmmoCategory.TARGET -> RangeColors.SkyInfo
    AmmoCategory.HUNTING -> RangeColors.TacticalOrange
}

@Composable
fun ammoBucketStatusColor(bucket: AmmoBucket): Color = when {
    bucket.lowStockThreshold > 0 && bucket.roundsRemaining <= (bucket.lowStockThreshold * 0.65).roundToInt() -> RangeColors.AlertCrimson
    bucket.isLowStock -> RangeColors.TacticalAmber
    else -> RangeColors.SyncEmerald
}

@Composable
fun AmmoBucketSegmentedToggle(
    showAmmo: Boolean,
    onSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(3.dp)) {
            listOf(false to t("ammo.tab_firearms"), true to t("ammo.tab_ammo")).forEach { (isAmmo, label) ->
                val selected = showAmmo == isAmmo
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = if (selected) RangeColors.TacticalOrange else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { onSelect(isAmmo) }
                        .testTag(if (isAmmo) TestTags.AMMO_MODE_AMMO else TestTags.AMMO_MODE_FIREARMS)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.ammoInventoryItems(
    buckets: List<AmmoBucket>,
    caliberFilter: String?,
    expandedBucketId: String?,
    onSelectCaliber: (String?) -> Unit,
    onToggleExpand: (String) -> Unit,
    onOpenAdd: (AmmoBucket?) -> Unit,
    onAdjust: (String, Int) -> Unit,
    onDelete: (String) -> Unit
) {
    item(key = "ammo-kpis") {
        val totalRounds = buckets.sumOf { it.roundsRemaining }
        val estValue = buckets.sumOf { (it.weightedAvgCpr ?: 0.0) * it.roundsRemaining }
        val lowCount = buckets.count { it.isLowStock }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AmmoKpiCard(
                label = t("ammo.kpi_rounds"),
                value = totalRounds.toString(),
                accent = RangeColors.SyncEmerald,
                modifier = Modifier.weight(1f)
            )
            AmmoKpiCard(
                label = t("ammo.kpi_value"),
                value = AmmoInventoryEngine.formatMoney(estValue),
                accent = RangeColors.SkyInfo,
                modifier = Modifier.weight(1f)
            )
            AmmoKpiCard(
                label = t("ammo.kpi_low"),
                value = lowCount.toString(),
                accent = if (lowCount > 0) RangeColors.TacticalAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }
    }

    val lowBuckets = buckets.filter { it.isLowStock }
    if (lowBuckets.isNotEmpty()) {
        val firstLow = lowBuckets.first()
        item(key = "ammo-low-banner") {
            val catLabel = t(firstLow.category.labelKey)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = RangeColors.TacticalAmber.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, RangeColors.TacticalAmber.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    ) {
                        Icon(RangeIcons.Warning, contentDescription = null, tint = RangeColors.TacticalAmber, modifier = Modifier.size(18.dp))
                        Text(
                            text = t("ammo.low_banner", "${firstLow.caliber} • $catLabel", firstLow.roundsRemaining),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = { onOpenAdd(firstLow) },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 32.dp).testTag(TestTags.AMMO_LOW_BANNER_RESTOCK)
                    ) {
                        Text(t("ammo.restock"), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    item(key = "ammo-filter-row") {
        val calibers = buckets.map { it.caliber }.distinct().sorted()
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = caliberFilter == null,
                onClick = { onSelectCaliber(null) },
                label = { Text(t("ammo.all_calibers")) },
                modifier = Modifier.testTag(TestTags.ammoCaliberChip("all"))
            )
            calibers.forEach { cal ->
                FilterChip(
                    selected = caliberFilter == cal,
                    onClick = { onSelectCaliber(if (caliberFilter == cal) null else cal) },
                    label = { Text(cal) },
                    modifier = Modifier.testTag(TestTags.ammoCaliberChip(cal))
                )
            }
        }
    }

    val visible = if (caliberFilter == null) buckets else buckets.filter { it.caliber == caliberFilter }
    if (visible.isEmpty()) {
        item(key = "ammo-empty") {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(t("ammo.empty_title"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        t("ammo.empty_body"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = { onOpenAdd(null) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Icon(RangeIcons.Camera, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(t("ammo.add_scan"))
                    }
                }
            }
        }
    } else {
        items(visible, key = { "ammo-${it.id}" }) { bucket ->
            AmmoBucketCard(
                bucket = bucket,
                expanded = expandedBucketId == bucket.id,
                onToggleExpand = { onToggleExpand(bucket.id) },
                onMinus50 = { onAdjust(bucket.id, -50) },
                onAdd = { onOpenAdd(bucket) },
                onDelete = { onDelete(bucket.id) }
            )
        }
    }
}

@Composable
private fun AmmoKpiCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AmmoBucketCard(
    bucket: AmmoBucket,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onMinus50: () -> Unit,
    onAdd: () -> Unit,
    onDelete: () -> Unit
) {
    val catLabel = t(bucket.category.labelKey)
    val catColor = ammoCategoryColor(bucket.category)
    val statusColor = ammoBucketStatusColor(bucket)
    val progressRef = max(bucket.lowStockThreshold * 2, max(bucket.roundsRemaining, 1)).toFloat()
    val progress = (bucket.roundsRemaining / progressRef).coerceIn(0.03f, 1f)

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth().testTag(TestTags.ammoBucketCard(bucket.id))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = bucket.caliber,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = catColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, catColor.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = catLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = catColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    val subtitle = buildList {
                        bucket.weightedAvgCpr?.let { add(t("ammo.avg_cpr", AmmoInventoryEngine.formatMoney(it))) }
                        bucket.purchases.firstOrNull()?.note?.let { add(it) }
                    }.joinToString(" • ")
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = bucket.roundsRemaining.toString(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                    Text(
                        text = t("ammo.rds_left"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LinearProgressIndicator(
                progress = { if (bucket.roundsRemaining == 0) 0f else progress },
                color = statusColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp))
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onToggleExpand,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    modifier = Modifier.testTag(TestTags.ammoBucketHistoryToggle(bucket.id))
                ) {
                    Icon(
                        imageVector = if (expanded) RangeIcons.ChevronUp else RangeIcons.ChevronDown,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(t("ammo.history_count", bucket.purchases.size), style = MaterialTheme.typography.labelMedium)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = onMinus50,
                        enabled = bucket.roundsRemaining > 0,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 34.dp).testTag(TestTags.ammoBucketMinus50(bucket.id))
                    ) {
                        Text("−50", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onAdd,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, RangeColors.SyncEmerald.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = RangeColors.SyncEmerald),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 34.dp).testTag(TestTags.ammoBucketAdd(bucket.id))
                    ) {
                        Text(t("ammo.quick_add"), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (expanded) {
                HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    bucket.purchases.take(8).forEach { purchase ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${purchase.date} · +${purchase.qty} ${purchase.note.orEmpty()}".trim(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Text(
                                text = purchase.totalPaid?.let { AmmoInventoryEngine.formatMoney(it) } ?: "—",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = onDelete,
                            colors = ButtonDefaults.textButtonColors(contentColor = RangeColors.AlertCrimson)
                        ) {
                            Icon(RangeIcons.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(t("ammo.delete_bucket"), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

private data class MultiItemDraft(
    val item: ParsedAmmoItem,
    val selected: Boolean = true
)

/**
 * Single unified Add / Scan Ammo dialog:
 *  - Scan Box (on-device OCR on Android ML Kit / iOS Apple Vision, hidden on Web)
 *  - Paste Order / Receipt text (multi-item Shopify orders supported)
 *  - Quick pack-size chips + `Rounds / box` × `Boxes` stepper + optional Total Paid & Brand/Grain note
 *  - Auto-creates new Caliber + Category buckets automatically on save
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AmmoAddDialog(
    existingBuckets: List<AmmoBucket>,
    initialBucket: AmmoBucket?,
    onSaveRestock: (caliber: String, category: AmmoCategory, qty: Int, totalPaid: Double?, note: String?, lowThresholdOverride: Int?) -> Unit,
    onDismiss: () -> Unit
) {
    val scanSupported = remember { PlatformBridge.isAmmoBoxScanSupported() }
    var caliber by remember(initialBucket) { mutableStateOf(initialBucket?.caliber ?: "9mm") }
    var category by remember(initialBucket) { mutableStateOf(initialBucket?.category ?: AmmoCategory.PRACTICE) }
    var roundsPerBoxText by remember { mutableStateOf("50") }
    var boxesCount by remember { mutableIntStateOf(1) }
    var totalPaidText by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }
    var lowThresholdText by remember(initialBucket) {
        mutableStateOf((initialBucket?.lowStockThreshold ?: AmmoInventoryEngine.defaultLowThreshold(caliber, category)).toString())
    }

    var caliberMenuOpen by remember { mutableStateOf(false) }
    var categoryMenuOpen by remember { mutableStateOf(false) }

    var showPasteBox by remember { mutableStateOf(false) }
    var pasteDraft by remember { mutableStateOf("") }
    var scanBusy by remember { mutableStateOf(false) }
    var statusError by remember { mutableStateOf<String?>(null) }
    var detectedBanner by remember { mutableStateOf<Pair<String, String>?>(null) }
    val multiItems = remember { mutableStateListOf<MultiItemDraft>() }

    val matchingBucket = remember(existingBuckets, caliber, category) {
        val targetId = AmmoInventoryEngine.bucketId(caliber, category)
        existingBuckets.firstOrNull { it.id == targetId }
    }

    val roundsPerBox = (roundsPerBoxText.toIntOrNull() ?: 0).coerceAtLeast(0)
    val totalRounds = roundsPerBox * boxesCount.coerceAtLeast(1)
    val totalPaid = totalPaidText.replace("$", "").replace(",", "").trim().toDoubleOrNull()?.takeIf { it > 0.0 }
    val unitPrice = if (totalPaid != null && totalRounds > 0) totalPaid / totalRounds.toDouble() else null

    fun applyParsedItems(items: List<ParsedAmmoItem>, sourceLabel: String) {
        if (items.isEmpty()) return
        statusError = null
        multiItems.clear()
        if (items.size == 1) {
            val item = items.first()
            caliber = item.caliber
            category = item.category
            roundsPerBoxText = item.roundsPerBox.toString()
            boxesCount = item.boxCount.coerceAtLeast(1)
            totalPaidText = item.totalPaid?.let { ((it * 100.0).roundToInt() / 100.0).toString() }.orEmpty()
            noteText = item.note.orEmpty()
            lowThresholdText = (
                existingBuckets.firstOrNull { it.id == AmmoInventoryEngine.bucketId(item.caliber, item.category) }
                    ?.lowStockThreshold
                    ?: AmmoInventoryEngine.defaultLowThreshold(item.caliber, item.category)
                ).toString()
            val summary = buildList {
                add(item.caliber)
                add(item.category.name.lowercase().replaceFirstChar { it.uppercase() })
                add("+${item.totalRounds}")
                item.totalPaid?.let { add(AmmoInventoryEngine.formatMoney(it)) }
            }.joinToString(" · ")
            detectedBanner = sourceLabel to summary
        } else {
            multiItems.addAll(items.map { MultiItemDraft(it, selected = true) })
            detectedBanner = sourceLabel to "${items.size} items"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.enableTestTagsAsResourceId(),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(t("ammo.add_title"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    t("ammo.add_subtitle"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Unified Scan button (mobile) or Paste Order button (web)
                val scanBoxLabel = t("ammo.scan_box")
                val pasteOrderLabel = t("ammo.paste_order")
                if (scanSupported) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(
                            onClick = {
                                scanBusy = true
                                statusError = null
                                PlatformBridge.scanAmmoBoxImage(
                                    onText = { ocrText ->
                                        scanBusy = false
                                        val parsed = AmmoLabelParser.parse(ocrText)
                                        if (parsed.isEmpty()) {
                                            statusError = "No ammo details found."
                                        } else {
                                            showPasteBox = false
                                            applyParsedItems(parsed, scanBoxLabel)
                                        }
                                    },
                                    onError = { err ->
                                        scanBusy = false
                                        if (err.isNotBlank()) statusError = err
                                    }
                                )
                            },
                            enabled = !scanBusy,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, RangeColors.SkyInfo.copy(alpha = 0.6f)),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                            modifier = Modifier.fillMaxWidth().testTag(TestTags.AMMO_SCAN_BTN)
                        ) {
                            Icon(RangeIcons.Camera, contentDescription = null, tint = RangeColors.SkyInfo, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                                Text(
                                    if (scanBusy) t("ammo.scanning") else t("ammo.scan_box"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = RangeColors.SkyInfo,
                                    maxLines = 1
                                )
                                Text(
                                    t("ammo.scan_box_sub"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = t("ammo.scan_tip"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f).padding(end = 6.dp)
                            )
                            TextButton(
                                onClick = { showPasteBox = !showPasteBox },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                modifier = Modifier.testTag(TestTags.AMMO_PASTE_TOGGLE_BTN)
                            ) {
                                Text(
                                    t("ammo.or_paste_text"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = RangeColors.TacticalAmber,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = { showPasteBox = !showPasteBox },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, RangeColors.TacticalAmber.copy(alpha = 0.55f)),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier.fillMaxWidth().testTag(TestTags.AMMO_PASTE_TOGGLE_BTN)
                    ) {
                        Icon(RangeIcons.SessionLog, contentDescription = null, tint = RangeColors.TacticalAmber, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                            Text(
                                t("ammo.paste_order"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = RangeColors.TacticalAmber,
                                maxLines = 1
                            )
                            Text(
                                t("ammo.paste_order_sub"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (showPasteBox) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = pasteDraft,
                            onValueChange = { pasteDraft = it },
                            placeholder = { Text(t("ammo.paste_placeholder"), style = MaterialTheme.typography.bodySmall) },
                            minLines = 3,
                            maxLines = 6,
                            modifier = Modifier.fillMaxWidth().testTag(TestTags.AMMO_PASTE_INPUT)
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Button(
                                onClick = {
                                    val parsed = AmmoLabelParser.parse(pasteDraft)
                                    if (parsed.isNotEmpty()) {
                                        showPasteBox = false
                                        applyParsedItems(parsed, pasteOrderLabel)
                                    }
                                },
                                enabled = pasteDraft.isNotBlank(),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag(TestTags.AMMO_DETECT_BTN)
                            ) {
                                Text(t("ammo.detect_fill"), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                statusError?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodySmall, color = RangeColors.AlertCrimson)
                }

                detectedBanner?.let { (source, summary) ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = RangeColors.SyncEmerald.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, RangeColors.SyncEmerald.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                t("ammo.detected_from", source),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = RangeColors.SyncEmerald
                            )
                            Text(summary, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                if (multiItems.isNotEmpty()) {
                    Text(
                        t("ammo.detected_multi", multiItems.size),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    multiItems.forEachIndexed { idx, draft ->
                        val catLabel = t(draft.item.category.labelKey)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth().clickable {
                                multiItems[idx] = draft.copy(selected = !draft.selected)
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = draft.selected,
                                    onCheckedChange = { multiItems[idx] = draft.copy(selected = it) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "${draft.item.caliber} • $catLabel (+${draft.item.totalRounds})",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    val sub = buildList {
                                        if (draft.item.boxCount > 1) add("${draft.item.roundsPerBox} × ${draft.item.boxCount}")
                                        draft.item.totalPaid?.let { add(AmmoInventoryEngine.formatMoney(it)) }
                                        draft.item.note?.let { add(it) }
                                    }.joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        Text(
                                            sub,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Single unified editable form
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(modifier = Modifier.weight(1f)) {
                            OutlinedButton(
                                onClick = { caliberMenuOpen = true },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
                                    Text(t("ammo.caliber"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(caliber, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                            DropdownMenu(expanded = caliberMenuOpen, onDismissRequest = { caliberMenuOpen = false }) {
                                AmmoInventoryEngine.SUPPORTED_CALIBERS.forEach { cal ->
                                    DropdownMenuItem(
                                        text = { Text(cal) },
                                        onClick = {
                                            caliber = cal
                                            caliberMenuOpen = false
                                            val existing = existingBuckets.firstOrNull { it.id == AmmoInventoryEngine.bucketId(cal, category) }
                                            lowThresholdText = (existing?.lowStockThreshold ?: AmmoInventoryEngine.defaultLowThreshold(cal, category)).toString()
                                        }
                                    )
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            OutlinedButton(
                                onClick = { categoryMenuOpen = true },
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
                                    Text(t("ammo.category"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(t(category.labelKey), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                                }
                            }
                            DropdownMenu(expanded = categoryMenuOpen, onDismissRequest = { categoryMenuOpen = false }) {
                                AmmoCategory.entries.forEach { cat ->
                                    DropdownMenuItem(
                                        text = { Text(t(cat.labelKey)) },
                                        onClick = {
                                            category = cat
                                            categoryMenuOpen = false
                                            val existing = existingBuckets.firstOrNull { it.id == AmmoInventoryEngine.bucketId(caliber, cat) }
                                            lowThresholdText = (existing?.lowStockThreshold ?: AmmoInventoryEngine.defaultLowThreshold(caliber, cat)).toString()
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Existing vs New Bucket badge
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (matchingBucket != null) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f) else RangeColors.SkyInfo.copy(alpha = 0.12f),
                        border = BorderStroke(
                            1.dp,
                            if (matchingBucket != null) MaterialTheme.colorScheme.outline.copy(alpha = 0.35f) else RangeColors.SkyInfo.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (matchingBucket != null) {
                                t("ammo.matches_existing", matchingBucket.roundsRemaining)
                            } else {
                                t("ammo.new_bucket_hint")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (matchingBucket != null) RangeColors.SyncEmerald else RangeColors.SkyInfo,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }

                    // Quick pack-size chips (single scrollable row so `1000` never orphans onto line 2)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AmmoInventoryEngine.QUICK_PACK_SIZES.forEach { pack ->
                            FilterChip(
                                selected = roundsPerBox == pack,
                                onClick = { roundsPerBoxText = pack.toString() },
                                label = { Text(pack.toString(), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) },
                                modifier = Modifier.testTag(TestTags.ammoPackChip(pack))
                            )
                        }
                    }

                    // Rounds / box × Boxes stepper
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = roundsPerBoxText,
                            onValueChange = { roundsPerBoxText = it.filter(Char::isDigit).take(5) },
                            label = { Text(t("ammo.rounds_per_box")) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f).testTag(TestTags.AMMO_PER_BOX_INPUT)
                        )
                        Column(modifier = Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(t("ammo.boxes"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { if (boxesCount > 1) boxesCount-- },
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(38.dp).testTag(TestTags.AMMO_BOX_MINUS_BTN)
                                ) {
                                    Text("−", fontWeight = FontWeight.Bold)
                                }
                                Text(
                                    text = boxesCount.toString(),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f).testTag(TestTags.AMMO_BOXES_INPUT)
                                )
                                OutlinedButton(
                                    onClick = { boxesCount++ },
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.size(38.dp).testTag(TestTags.AMMO_BOX_PLUS_BTN)
                                ) {
                                    Text("+", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            t("ammo.total_preview", roundsPerBox, boxesCount, totalRounds),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = RangeColors.SyncEmerald
                        )
                        if (unitPrice != null) {
                            Text(
                                "${AmmoInventoryEngine.formatMoney(unitPrice)}/rd",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = RangeColors.SkyInfo
                            )
                        }
                    }

                    OutlinedTextField(
                        value = totalPaidText,
                        onValueChange = { totalPaidText = it.filter { ch -> ch.isDigit() || ch == '.' }.take(10) },
                        label = { Text(t("ammo.total_paid_label", totalRounds)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth().testTag(TestTags.AMMO_PAID_INPUT)
                    )

                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it.take(120) },
                        label = { Text(t("ammo.note_label")) },
                        placeholder = { Text(t("ammo.note_placeholder")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag(TestTags.AMMO_NOTE_INPUT)
                    )

                    OutlinedTextField(
                        value = lowThresholdText,
                        onValueChange = { lowThresholdText = it.filter(Char::isDigit).take(6) },
                        label = { Text(t("ammo.low_alert_at")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            if (multiItems.isNotEmpty()) {
                val chosen = multiItems.filter { it.selected }.map { it.item }
                Button(
                    onClick = {
                        chosen.forEach { item ->
                            onSaveRestock(
                                item.caliber,
                                item.category,
                                item.totalRounds,
                                item.totalPaid,
                                item.note,
                                null
                            )
                        }
                        onDismiss()
                    },
                    enabled = chosen.isNotEmpty(),
                    modifier = Modifier.testTag(TestTags.AMMO_SAVE_BTN)
                ) {
                    Text(t("ammo.save_multi", chosen.size), fontWeight = FontWeight.Bold)
                }
            } else {
                val bucketLabel = "$caliber • ${t(category.labelKey)}"
                Button(
                    onClick = {
                        onSaveRestock(
                            caliber,
                            category,
                            totalRounds.coerceAtLeast(1),
                            totalPaid,
                            noteText.trim().takeIf { it.isNotEmpty() },
                            lowThresholdText.toIntOrNull()
                        )
                        onDismiss()
                    },
                    enabled = totalRounds > 0,
                    modifier = Modifier.testTag(TestTags.AMMO_SAVE_BTN)
                ) {
                    Text(
                        text = if (matchingBucket != null) t("ammo.save_add", totalRounds, bucketLabel)
                        else t("ammo.save_create", bucketLabel, totalRounds),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag(TestTags.AMMO_CANCEL_BTN)) {
                Text(t("dfreport.cancel"))
            }
        }
    )
}

@Composable
fun LowAmmoReminderCard(
    bucket: AmmoBucket,
    onRestock: () -> Unit,
    onDismiss: () -> Unit
) {
    val bucketLabel = "${bucket.caliber} • ${t(bucket.category.labelKey)}"
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = RangeColors.TacticalAmber.copy(alpha = 0.10f)),
        border = BorderStroke(1.dp, RangeColors.TacticalAmber.copy(alpha = 0.50f)),
        modifier = Modifier.fillMaxWidth().testTag(TestTags.AMMO_HOME_CARD)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(RangeIcons.Warning, contentDescription = null, tint = RangeColors.TacticalAmber, modifier = Modifier.size(20.dp))
                Text(
                    t("ammo.home_low_title"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = RangeColors.TacticalAmber
                )
            }
            Text(
                t("ammo.home_low_body", bucketLabel, bucket.roundsRemaining, bucket.lowStockThreshold),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onRestock,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag(TestTags.AMMO_HOME_RESTOCK_BTN)
                ) {
                    Text(t("ammo.restock"), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag(TestTags.AMMO_HOME_DISMISS_BTN)
                ) {
                    Text(t("ammo.dismiss"), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
