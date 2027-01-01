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
import androidx.compose.material3.CircularProgressIndicator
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
import com.rangevault.domain.AmmoAiClient
import com.rangevault.domain.AmmoAiOutcome
import com.rangevault.domain.AmmoInventoryEngine
import com.rangevault.domain.AmmoLabelParser
import com.rangevault.domain.AmmoScanSource
import com.rangevault.domain.ParsedAmmoItem
import com.rangevault.domain.ParsedAmmoResult
import com.rangevault.domain.PastSessionMatch
import com.rangevault.domain.ProEntitlementState
import com.rangevault.domain.RetroactiveDeduction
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
    bucket.roundsRemaining == 0 -> RangeColors.TacticalAmber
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
    onUpdateAlerts: (bucketId: String, lowStockThreshold: Int, rotationMonths: Int) -> Unit = { _, _, _ -> },
    onDeletePurchase: (String, String) -> Unit = { _, _ -> },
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
                onUpdateAlerts = { low, rot -> onUpdateAlerts(bucket.id, low, rot) },
                onDeletePurchase = { purchaseId -> onDeletePurchase(bucket.id, purchaseId) },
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AmmoBucketCard(
    bucket: AmmoBucket,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onMinus50: () -> Unit,
    onAdd: () -> Unit,
    onUpdateAlerts: (lowStockThreshold: Int, rotationMonths: Int) -> Unit,
    onDeletePurchase: (String) -> Unit,
    onDelete: () -> Unit
) {
    val catLabel = t(bucket.category.labelKey)
    val catColor = ammoCategoryColor(bucket.category)
    val statusColor = ammoBucketStatusColor(bucket)
    val progressRef = max(bucket.lowStockThreshold * 2, max(bucket.roundsRemaining, 1)).toFloat()
    val progress = (bucket.roundsRemaining / progressRef).coerceIn(0.03f, 1f)
    val todayIso = remember { PlatformBridge.todayIsoDate() }
    val rotationDue = remember(bucket, todayIso) { AmmoInventoryEngine.rotationDue(bucket, todayIso) }
    var pendingDeletePurchase by remember { mutableStateOf<com.rangevault.model.AmmoPurchase?>(null) }
    var confirmDeleteBucket by remember { mutableStateOf(false) }
    var showAlertSettings by remember { mutableStateOf(false) }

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

            rotationDue?.let { due ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = RangeColors.TacticalAmber.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, RangeColors.TacticalAmber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            RangeIcons.Calendar,
                            contentDescription = null,
                            tint = RangeColors.TacticalAmber,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = t("ammo.rotation_due_badge", due.ageMonths, due.purchase.date),
                            style = MaterialTheme.typography.labelSmall,
                            color = RangeColors.TacticalAmber,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Compact clickable alert & rotation summary pill
            val alertSummary = buildList {
                if (bucket.lowStockThreshold > 0) {
                    add(t("ammo.alert_pill_on", bucket.lowStockThreshold))
                } else {
                    add(t("ammo.alert_pill_off"))
                }
                if (bucket.effectiveRotationMonths > 0) {
                    add(t("ammo.rotation_pill_on", bucket.effectiveRotationMonths))
                }
            }.joinToString(" · ")
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { showAlertSettings = true }
                    .testTag(TestTags.ammoBucketAlertsBtn(bucket.id))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = RangeIcons.Settings,
                        contentDescription = t("ammo.alerts_dialog_title"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = alertSummary,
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
                            Box(
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { pendingDeletePurchase = purchase },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = RangeIcons.Delete,
                                    contentDescription = t("ammo.delete_purchase_confirm"),
                                    tint = RangeColors.AlertCrimson.copy(alpha = 0.8f),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = { confirmDeleteBucket = true },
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

    pendingDeletePurchase?.let { purchase ->
        val priceLabel = purchase.totalPaid?.let { AmmoInventoryEngine.formatMoney(it) } ?: "—"
        val bucketLabel = "${bucket.caliber} • $catLabel"
        AlertDialog(
            onDismissRequest = { pendingDeletePurchase = null },
            title = {
                Text(t("ammo.delete_purchase_title"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    t("ammo.delete_purchase_body", purchase.qty, priceLabel, bucketLabel),
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePurchase(purchase.id)
                        pendingDeletePurchase = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RangeColors.AlertCrimson)
                ) {
                    Text(t("ammo.delete_purchase_confirm"), fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeletePurchase = null }) {
                    Text(t("dfreport.cancel"))
                }
            }
        )
    }

    if (confirmDeleteBucket) {
        val bucketLabel = "${bucket.caliber} • $catLabel"
        AlertDialog(
            onDismissRequest = { confirmDeleteBucket = false },
            modifier = Modifier.enableTestTagsAsResourceId(),
            title = {
                Text(t("ammo.delete_bucket_title"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(
                    t("ammo.delete_bucket_body", bucketLabel, bucket.roundsRemaining, bucket.purchases.size),
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDeleteBucket = false
                        onDelete()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RangeColors.AlertCrimson)
                ) {
                    Text(t("ammo.delete_bucket_confirm"), fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteBucket = false }) {
                    Text(t("dfreport.cancel"))
                }
            }
        )
    }

    if (showAlertSettings) {
        AmmoAlertSettingsDialog(
            bucket = bucket,
            onDismiss = { showAlertSettings = false },
            onSave = { low, rot ->
                onUpdateAlerts(low, rot)
                showAlertSettings = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AmmoAlertSettingsDialog(
    bucket: AmmoBucket,
    onDismiss: () -> Unit,
    onSave: (lowStockThreshold: Int, rotationMonths: Int) -> Unit
) {
    val catLabel = t(bucket.category.labelKey)
    var lowEnabled by remember(bucket.id) { mutableStateOf(bucket.lowStockThreshold > 0) }
    var lowText by remember(bucket.id) {
        mutableStateOf(
            if (bucket.lowStockThreshold > 0) {
                bucket.lowStockThreshold.toString()
            } else {
                val fallback = AmmoInventoryEngine.defaultLowThreshold(bucket.caliber, bucket.category)
                (if (fallback > 0) fallback else 20).toString()
            }
        )
    }
    var rotationEnabled by remember(bucket.id) { mutableStateOf(bucket.effectiveRotationMonths > 0) }
    var rotationText by remember(bucket.id) {
        mutableStateOf(
            if (bucket.effectiveRotationMonths > 0) bucket.effectiveRotationMonths.toString() else "12"
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.enableTestTagsAsResourceId(),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(t("ammo.alerts_dialog_title"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "${bucket.caliber} • $catLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(t("ammo.low_alert_toggle"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            t("ammo.low_alert_toggle_sub"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = lowEnabled,
                        onCheckedChange = { lowEnabled = it },
                        modifier = Modifier.testTag(TestTags.AMMO_ALERT_LOW_SWITCH)
                    )
                }

                if (lowEnabled) {
                    OutlinedTextField(
                        value = lowText,
                        onValueChange = { raw -> lowText = raw.filter(Char::isDigit).take(7) },
                        label = { Text(t("ammo.low_alert_at")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(20, 50, 100, 200, 500, 1000).forEach { preset ->
                            FilterChip(
                                selected = lowText.toIntOrNull() == preset,
                                onClick = { lowText = preset.toString() },
                                label = { Text(preset.toString()) }
                            )
                        }
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(t("ammo.rotation_toggle"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            t("ammo.rotation_toggle_sub"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = rotationEnabled,
                        onCheckedChange = { rotationEnabled = it },
                        modifier = Modifier.testTag(TestTags.AMMO_ALERT_ROTATION_SWITCH)
                    )
                }

                if (rotationEnabled) {
                    OutlinedTextField(
                        value = rotationText,
                        onValueChange = { raw -> rotationText = raw.filter(Char::isDigit).take(3) },
                        label = { Text(t("ammo.rotation_months_label")) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(6, 12, 18, 24).forEach { mo ->
                            FilterChip(
                                selected = rotationText.toIntOrNull() == mo,
                                onClick = { rotationText = mo.toString() },
                                label = { Text(t("ammo.months_short", mo)) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val lowVal = if (lowEnabled) (lowText.toIntOrNull() ?: 0).coerceIn(0, 1_000_000) else 0
                    val rotVal = if (rotationEnabled) (rotationText.toIntOrNull() ?: 12).coerceIn(0, 120) else 0
                    onSave(lowVal, rotVal)
                },
                modifier = Modifier.testTag(TestTags.AMMO_ALERT_SAVE_BTN)
            ) {
                Text(t("ammo.alerts_save"), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(t("dfreport.cancel"))
            }
        }
    )
}

private data class ReceiptItemDraft(
    val item: ParsedAmmoItem,
    val selected: Boolean = true,
    val editing: Boolean = false
)

/**
 * Single unified Add / Scan Ammo dialog with two distinct confirmation modes:
 *  - Receipt Review (`AmmoScanSource.RECEIPT`): consistent checklist UI whether 1 item or many;
 *    tap any row (or edit icon) to adjust caliber, category, rounds, price, or note inline.
 *    No box stepper since receipt quantities and prices are already accounted for.
 *  - Box / Manual Entry (`AmmoScanSource.BOX_LABEL` or manual): caliber/category pickers,
 *    pack-size chips, `Rounds / box × Boxes` stepper, optional Total Paid & Brand/Grain note.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AmmoAddDialog(
    existingBuckets: List<AmmoBucket>,
    initialBucket: AmmoBucket?,
    proState: ProEntitlementState = ProEntitlementState(),
    onAiScansUsed: (Int) -> Unit = {},
    onRequestAiUpgrade: () -> Unit = {},
    onSaveRestock: (caliber: String, category: AmmoCategory, qty: Int, totalPaid: Double?, note: String?, lowThresholdOverride: Int?, purchaseDate: String) -> Unit,
    onReceiptSaved: (purchaseDate: String, savedBuckets: List<Pair<String, AmmoCategory>>) -> Unit = { _, _ -> },
    onDismiss: () -> Unit
) {
    val scanSupported = remember { PlatformBridge.isAmmoBoxScanSupported() }
    val pdfSupported = remember { PlatformBridge.isAmmoPdfImportSupported() }
    val todayIso = remember { PlatformBridge.todayIsoDate() }
    var activeMode by remember(initialBucket) { mutableStateOf(AmmoScanSource.BOX_LABEL) }
    var purchaseDate by remember { mutableStateOf(todayIso) }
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
    var busyInput by remember { mutableStateOf<String?>(null) }
    val scanBusy = busyInput != null
    var statusError by remember { mutableStateOf<String?>(null) }
    var detectedBanner by remember { mutableStateOf<Pair<String, String>?>(null) }
    var lastRawScanText by remember { mutableStateOf("") }
    var lastParseWasAi by remember { mutableStateOf(false) }
    var reportBusy by remember { mutableStateOf(false) }
    var reportSent by remember { mutableStateOf(false) }
    var reportError by remember { mutableStateOf<String?>(null) }
    var showAiPreviewDialog by remember { mutableStateOf(false) }
    val receiptItems = remember { mutableStateListOf<ReceiptItemDraft>() }

    val matchingBucket = remember(existingBuckets, caliber, category) {
        val targetId = AmmoInventoryEngine.bucketId(caliber, category)
        existingBuckets.firstOrNull { it.id == targetId }
    }

    val roundsPerBox = (roundsPerBoxText.toIntOrNull() ?: 0).coerceAtLeast(0)
    val totalRounds = roundsPerBox * boxesCount.coerceAtLeast(1)
    val totalPaid = totalPaidText.replace("$", "").replace(",", "").trim().toDoubleOrNull()?.takeIf { it > 0.0 }
    val unitPrice = if (totalPaid != null && totalRounds > 0) totalPaid / totalRounds.toDouble() else null

    val photoLabel = t("ammo.input_photo")
    val pdfLabel = t("ammo.input_pdf")
    val pasteLabel = t("ammo.input_paste")
    val aiSourceLabel = t("ammo.ai_source_label")
    val aiErrAuth = t("ammo.ai_err_auth")
    val aiErrDaily = t("ammo.ai_err_daily")
    val aiErrGeneric = t("ammo.ai_err_generic")
    val aiErrEmpty = t("ammo.ai_err_empty")
    val aiReportFail = t("ammo.ai_report_failed")

    fun applyBoxItem(item: ParsedAmmoItem, sourceLabel: String) {
        receiptItems.clear()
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
    }

    fun applyParsedResult(result: ParsedAmmoResult, sourceLabel: String) {
        val items = result.items
        if (items.isEmpty()) return
        statusError = null
        receiptItems.clear()
        if (result.source == AmmoScanSource.RECEIPT) {
            receiptItems.addAll(items.map { ReceiptItemDraft(it, selected = true, editing = false) })
            result.detectedDate?.let { purchaseDate = it }
            detectedBanner = null
        } else {
            applyBoxItem(items.first(), sourceLabel)
        }
    }

    fun triggerSmartAiParse() {
        val raw = lastRawScanText.trim()
        if (raw.isEmpty()) {
            statusError = aiErrEmpty
            return
        }
        if (!proState.isPro && proState.aiAmmoScansUsed >= proState.freeAiAmmoScanLimit) {
            onRequestAiUpgrade()
            return
        }
        busyInput = "ai"
        statusError = null
        reportError = null
        val targetMode = activeMode
        AmmoAiClient.parseWithAi(
            rawText = raw,
            mode = targetMode,
            todayIso = todayIso,
            clientIsPro = proState.isPro,
            onResult = { outcome ->
                busyInput = null
                when (outcome) {
                    is AmmoAiOutcome.Success -> {
                        onAiScansUsed(outcome.aiScansUsed)
                        if (outcome.result.items.isEmpty()) {
                            statusError = aiErrEmpty
                        } else {
                            showPasteBox = false
                            lastParseWasAi = true
                            reportSent = false
                            applyParsedResult(outcome.result, aiSourceLabel)
                        }
                    }
                    AmmoAiOutcome.ProRequired -> onRequestAiUpgrade()
                    AmmoAiOutcome.AuthRequired -> statusError = aiErrAuth
                    AmmoAiOutcome.DailyLimitReached -> statusError = aiErrDaily
                    is AmmoAiOutcome.Error -> statusError = outcome.message.ifBlank { aiErrGeneric }
                }
            }
        )
    }

    fun submitWrongScanReport(summary: String) {
        if (reportBusy || reportSent || lastRawScanText.isBlank()) return
        reportBusy = true
        reportError = null
        AmmoAiClient.reportWrongScan(
            rawText = lastRawScanText,
            parsedSummary = summary,
            onDone = { ok ->
                reportBusy = false
                if (ok) reportSent = true else reportError = aiReportFail
            }
        )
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
                // Unified Receipt | Ammo Box segmented mode toggle
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(3.dp)) {
                        listOf(
                            AmmoScanSource.RECEIPT to t("ammo.mode_receipt"),
                            AmmoScanSource.BOX_LABEL to t("ammo.mode_box")
                        ).forEach { (mode, label) ->
                            val selected = activeMode == mode
                            val accent = if (mode == AmmoScanSource.RECEIPT) RangeColors.TacticalAmber else RangeColors.SkyInfo
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = if (selected) accent else Color.Transparent,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(9.dp))
                                    .clickable {
                                        activeMode = mode
                                        statusError = null
                                    }
                                    .testTag(
                                        if (mode == AmmoScanSource.RECEIPT) TestTags.AMMO_ADD_MODE_RECEIPT
                                        else TestTags.AMMO_ADD_MODE_BOX
                                    )
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp)
                                )
                            }
                        }
                    }
                }

                // Clean input row tailored to the active mode (Photo / PDF / Paste for Receipt; Photo / Paste for Ammo Box)
                val modeAccent = if (activeMode == AmmoScanSource.RECEIPT) RangeColors.TacticalAmber else RangeColors.SkyInfo
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (scanSupported) {
                        OutlinedButton(
                            onClick = {
                                busyInput = "photo"
                                statusError = null
                                val targetMode = activeMode
                                PlatformBridge.scanAmmoBoxImage(
                                    onText = { ocrText ->
                                        busyInput = null
                                        lastRawScanText = ocrText
                                        lastParseWasAi = false
                                        reportSent = false
                                        reportError = null
                                        val parsed = if (targetMode == AmmoScanSource.RECEIPT) {
                                            AmmoLabelParser.parseReceipt(ocrText, todayIso = todayIso)
                                        } else {
                                            AmmoLabelParser.parseBoxLabel(ocrText)
                                        }
                                        if (parsed.items.isEmpty()) {
                                            statusError = "No ammo details found."
                                        } else {
                                            showPasteBox = false
                                            applyParsedResult(parsed, photoLabel)
                                        }
                                    },
                                    onError = { err ->
                                        busyInput = null
                                        if (err.isNotBlank()) statusError = err
                                    }
                                )
                            },
                            enabled = !scanBusy,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, modeAccent.copy(alpha = 0.6f)),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f).testTag(TestTags.AMMO_SCAN_BTN)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Icon(RangeIcons.Camera, contentDescription = null, tint = modeAccent, modifier = Modifier.size(18.dp))
                                Text(
                                    text = if (busyInput == "photo") t("ammo.scanning_receipt") else photoLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = modeAccent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (activeMode == AmmoScanSource.RECEIPT && pdfSupported) {
                        OutlinedButton(
                            onClick = {
                                busyInput = "pdf"
                                statusError = null
                                PlatformBridge.importAmmoPdf(
                                    onText = { pdfText ->
                                        busyInput = null
                                        lastRawScanText = pdfText
                                        lastParseWasAi = false
                                        reportSent = false
                                        reportError = null
                                        val parsed = AmmoLabelParser.parseReceipt(pdfText, todayIso = todayIso)
                                        if (parsed.items.isEmpty()) {
                                            statusError = "No ammo details found in PDF."
                                        } else {
                                            showPasteBox = false
                                            applyParsedResult(parsed, pdfLabel)
                                        }
                                    },
                                    onError = { err ->
                                        busyInput = null
                                        if (err.isNotBlank()) statusError = err
                                    }
                                )
                            },
                            enabled = !scanBusy,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, modeAccent.copy(alpha = 0.6f)),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f).testTag(TestTags.AMMO_PDF_BTN)
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Icon(RangeIcons.Download, contentDescription = null, tint = modeAccent, modifier = Modifier.size(18.dp))
                                Text(
                                    text = if (busyInput == "pdf") t("ammo.scanning_receipt") else pdfLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = modeAccent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { showPasteBox = !showPasteBox },
                        enabled = !scanBusy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (showPasteBox) modeAccent else modeAccent.copy(alpha = 0.6f)
                        ),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).testTag(TestTags.AMMO_PASTE_TOGGLE_BTN)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Icon(RangeIcons.SessionLog, contentDescription = null, tint = modeAccent, modifier = Modifier.size(18.dp))
                            Text(
                                text = pasteLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = modeAccent,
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
                            placeholder = {
                                Text(
                                    text = if (activeMode == AmmoScanSource.RECEIPT) t("ammo.paste_placeholder")
                                    else t("ammo.paste_box_placeholder"),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            },
                            minLines = 3,
                            maxLines = 6,
                            modifier = Modifier.fillMaxWidth().testTag(TestTags.AMMO_PASTE_INPUT)
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Button(
                                onClick = {
                                    lastRawScanText = pasteDraft
                                    lastParseWasAi = false
                                    reportSent = false
                                    reportError = null
                                    val parsed = if (activeMode == AmmoScanSource.RECEIPT) {
                                        AmmoLabelParser.parseReceipt(pasteDraft, todayIso = todayIso)
                                    } else {
                                        AmmoLabelParser.parseBoxLabel(pasteDraft)
                                    }
                                    if (parsed.items.isNotEmpty()) {
                                        showPasteBox = false
                                        applyParsedResult(parsed, pasteLabel)
                                    } else {
                                        statusError = "No ammo details found."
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

                // Hybrid Smart AI Parse control: shown after any Photo/PDF/Paste scan, emphasized when offline regex missed rounds or found 0 items.
                if (lastRawScanText.isNotBlank()) {
                    val hasUnknownRounds = activeMode == AmmoScanSource.RECEIPT &&
                        (receiptItems.isEmpty() || receiptItems.any { !it.item.detectedRounds })
                    val emphasizeAi = hasUnknownRounds || statusError != null
                    val aiAccent = if (emphasizeAi) RangeColors.TacticalAmber else RangeColors.SkyInfo
                    val aiBusy = busyInput == "ai"

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(
                            onClick = { triggerSmartAiParse() },
                            enabled = !scanBusy,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                if (emphasizeAi) 1.5.dp else 1.dp,
                                aiAccent.copy(alpha = if (emphasizeAi) 0.85f else 0.55f)
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (emphasizeAi) aiAccent.copy(alpha = 0.10f) else Color.Transparent,
                                contentColor = aiAccent
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.fillMaxWidth().testTag(TestTags.AMMO_AI_PARSE_BTN)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (aiBusy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(15.dp),
                                            strokeWidth = 2.dp,
                                            color = aiAccent
                                        )
                                    } else {
                                        Icon(RangeIcons.Sparkles, contentDescription = null, modifier = Modifier.size(16.dp), tint = aiAccent)
                                    }
                                    Text(
                                        text = if (aiBusy) t("ammo.ai_parsing") else t("ammo.ai_parse_btn"),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = aiAccent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (!proState.isPro && !aiBusy) {
                                    val badgeText = if (proState.remainingFreeAiScans > 0) {
                                        t("ammo.ai_free_left", proState.remainingFreeAiScans)
                                    } else {
                                        "PRO"
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = aiAccent.copy(alpha = 0.18f),
                                        border = BorderStroke(1.dp, aiAccent.copy(alpha = 0.45f))
                                    ) {
                                        Text(
                                            text = badgeText,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = aiAccent,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Reassurance line shown BEFORE and AFTER tapping Smart Parse with AI
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = t("ammo.ai_privacy_note"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Text(
                                text = t("ammo.ai_preview_link"),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = RangeColors.SkyInfo,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable { showAiPreviewDialog = true }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                                    .testTag(TestTags.AMMO_AI_PREVIEW_BTN)
                            )
                        }

                        if (lastParseWasAi) {
                            val currentSummary = if (activeMode == AmmoScanSource.RECEIPT && receiptItems.isNotEmpty()) {
                                receiptItems.joinToString("; ") { d ->
                                    "${d.item.caliber} ${d.item.category.name} ${d.item.totalRounds}rd" +
                                        (d.item.totalPaid?.let { " $${it}" } ?: "")
                                }
                            } else {
                                "$caliber ${category.name} ${totalRounds}rd" + (totalPaid?.let { " $${it}" } ?: "")
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (reportSent) {
                                    Text(
                                        text = t("ammo.ai_reported"),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = RangeColors.SyncEmerald
                                    )
                                } else {
                                    Text(
                                        text = if (reportBusy) t("ammo.ai_reporting") else t("ammo.ai_report_wrong"),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable(enabled = !reportBusy) { submitWrongScanReport(currentSummary) }
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                            .testTag(TestTags.AMMO_AI_REPORT_BTN)
                                    )
                                }
                            }
                            reportError?.let { rErr ->
                                Text(
                                    text = rErr,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = RangeColors.AlertCrimson
                                )
                            }
                        }
                    }
                }

                if (activeMode == AmmoScanSource.BOX_LABEL) {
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
                }

                if (activeMode == AmmoScanSource.RECEIPT && receiptItems.isEmpty()) {
                    // Empty Receipt Mode prompt (never show the box stepper under Receipt mode)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (scanSupported) t("ammo.mode_receipt_empty_mobile")
                            else t("ammo.mode_receipt_empty_web"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 18.dp)
                        )
                    }
                } else if (activeMode == AmmoScanSource.RECEIPT && receiptItems.isNotEmpty()) {
                    // Receipt Review Mode: consistent checklist UI for 1 item or N items (no box stepper)
                    val selectedTotalPaid = receiptItems.filter { it.selected }.mapNotNull { it.item.totalPaid }.sum()
                    val hasAnyPrice = receiptItems.any { it.selected && it.item.totalPaid != null }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = RangeColors.SyncEmerald.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, RangeColors.SyncEmerald.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    t("ammo.receipt_review_title"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = RangeColors.SyncEmerald
                                )
                                Text(
                                    text = if (receiptItems.size == 1) t("ammo.receipt_review_single")
                                    else t("ammo.receipt_review_multi", receiptItems.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (hasAnyPrice) {
                                Text(
                                    t("ammo.receipt_total_label", AmmoInventoryEngine.formatMoney(selectedTotalPaid)),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // Editable Purchase Date (receipt-only; auto-filled from receipt text when detected)
                    IsoDatePickerField(
                        value = purchaseDate,
                        onValueChange = { purchaseDate = it },
                        label = t("ammo.purchase_date"),
                        modifier = Modifier.fillMaxWidth()
                    )

                    receiptItems.forEachIndexed { idx, draft ->
                        val item = draft.item
                        val catLabel = t(item.category.labelKey)
                        val existingMatch = existingBuckets.firstOrNull {
                            it.id == AmmoInventoryEngine.bucketId(item.caliber, item.category)
                        }
                        val rowCpr = item.totalPaid?.takeIf { it > 0.0 && item.totalRounds > 0 }
                            ?.let { it / item.totalRounds.toDouble() }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(
                                1.dp,
                                when {
                                    draft.editing -> RangeColors.SkyInfo.copy(alpha = 0.65f)
                                    !item.detectedRounds -> RangeColors.TacticalAmber.copy(alpha = 0.70f)
                                    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                }
                            ),
                            modifier = Modifier.fillMaxWidth().testTag(TestTags.ammoReceiptRow(idx))
                        ) {
                            if (draft.editing) {
                                var rowCalOpen by remember(idx) { mutableStateOf(false) }
                                var rowCatOpen by remember(idx) { mutableStateOf(false) }
                                var rowRoundsText by remember(idx, item.totalRounds) { mutableStateOf(item.totalRounds.toString()) }
                                var rowPriceText by remember(idx, item.totalPaid) {
                                    mutableStateOf(item.totalPaid?.let { ((it * 100.0).roundToInt() / 100.0).toString() }.orEmpty())
                                }
                                var rowNoteText by remember(idx, item.note) { mutableStateOf(item.note.orEmpty()) }

                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            OutlinedButton(
                                                onClick = { rowCalOpen = true },
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                                            ) {
                                                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
                                                    Text(t("ammo.caliber"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    Text(item.caliber, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, maxLines = 1)
                                                }
                                            }
                                            DropdownMenu(expanded = rowCalOpen, onDismissRequest = { rowCalOpen = false }) {
                                                AmmoInventoryEngine.SUPPORTED_CALIBERS.forEach { cal ->
                                                    DropdownMenuItem(
                                                        text = { Text(cal) },
                                                        onClick = {
                                                            receiptItems[idx] = draft.copy(item = item.copy(caliber = cal))
                                                            rowCalOpen = false
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                        Box(modifier = Modifier.weight(1f)) {
                                            OutlinedButton(
                                                onClick = { rowCatOpen = true },
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                                            ) {
                                                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
                                                    Text(t("ammo.category"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    Text(catLabel, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, maxLines = 1)
                                                }
                                            }
                                            DropdownMenu(expanded = rowCatOpen, onDismissRequest = { rowCatOpen = false }) {
                                                AmmoCategory.entries.forEach { cat ->
                                                    DropdownMenuItem(
                                                        text = { Text(t(cat.labelKey)) },
                                                        onClick = {
                                                            receiptItems[idx] = draft.copy(item = item.copy(category = cat))
                                                            rowCatOpen = false
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = rowRoundsText,
                                            onValueChange = { raw ->
                                                val digits = raw.filter(Char::isDigit).take(6)
                                                rowRoundsText = digits
                                                val parsedRounds = digits.toIntOrNull()?.coerceAtLeast(1)
                                                if (parsedRounds != null) {
                                                    receiptItems[idx] = receiptItems[idx].copy(
                                                        item = receiptItems[idx].item.copy(roundsPerBox = parsedRounds, boxCount = 1)
                                                    )
                                                }
                                            },
                                            label = { Text(t("ammo.receipt_rounds_label"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = rowPriceText,
                                            onValueChange = { raw ->
                                                val filtered = raw.filter { ch -> ch.isDigit() || ch == '.' }.take(10)
                                                rowPriceText = filtered
                                                val parsedPrice = filtered.toDoubleOrNull()?.takeIf { it > 0.0 }
                                                receiptItems[idx] = receiptItems[idx].copy(
                                                    item = receiptItems[idx].item.copy(totalPaid = parsedPrice)
                                                )
                                            },
                                            label = { Text(t("ammo.receipt_price_label"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.weight(1.1f)
                                        )
                                    }

                                    OutlinedTextField(
                                        value = rowNoteText,
                                        onValueChange = { raw ->
                                            val trimmed = raw.take(120)
                                            rowNoteText = trimmed
                                            receiptItems[idx] = receiptItems[idx].copy(
                                                item = receiptItems[idx].item.copy(note = trimmed.trim().takeIf { it.isNotEmpty() })
                                            )
                                        },
                                        label = { Text(t("ammo.note_label")) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        TextButton(
                                            onClick = { receiptItems[idx] = receiptItems[idx].copy(editing = false) },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                        ) {
                                            Icon(RangeIcons.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(t("ammo.receipt_done"), fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { receiptItems[idx] = draft.copy(editing = true) }
                                        .padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = draft.selected,
                                        onCheckedChange = { receiptItems[idx] = draft.copy(selected = it) }
                                    )
                                    Column(modifier = Modifier.weight(1f).padding(end = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            "${item.caliber} • $catLabel (+${item.totalRounds})",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        val sub = buildList {
                                            if (item.boxCount > 1) add("${item.roundsPerBox} × ${item.boxCount}")
                                            item.totalPaid?.let { add(AmmoInventoryEngine.formatMoney(it)) }
                                            rowCpr?.let { add("${AmmoInventoryEngine.formatMoney(it)}/rd") }
                                            item.note?.let { add(it) }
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
                                        val badgeColor = if (existingMatch != null) RangeColors.SyncEmerald else RangeColors.SkyInfo
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                            modifier = Modifier.padding(top = 2.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = badgeColor.copy(alpha = 0.12f),
                                                border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.4f))
                                            ) {
                                                Text(
                                                    text = if (existingMatch != null) t("ammo.receipt_existing_bucket", existingMatch.roundsRemaining)
                                                    else t("ammo.receipt_new_bucket"),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = badgeColor,
                                                    maxLines = 1,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                                )
                                            }
                                            if (!item.detectedRounds) {
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = RangeColors.TacticalAmber.copy(alpha = 0.14f),
                                                    border = BorderStroke(1.dp, RangeColors.TacticalAmber.copy(alpha = 0.55f))
                                                ) {
                                                    Text(
                                                        text = t("ammo.receipt_check_rounds"),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = RangeColors.TacticalAmber,
                                                        maxLines = 1,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { receiptItems[idx] = draft.copy(editing = true) }
                                            .testTag(TestTags.ammoReceiptEditBtn(idx)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = RangeIcons.Edit,
                                            contentDescription = t("ammo.receipt_review_title"),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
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
            if (activeMode == AmmoScanSource.RECEIPT) {
                val chosen = receiptItems.filter { it.selected }.map { it.item }
                val totalSelectedRounds = chosen.sumOf { it.totalRounds }
                Button(
                    onClick = {
                        chosen.forEach { item ->
                            onSaveRestock(
                                item.caliber,
                                item.category,
                                item.totalRounds,
                                item.totalPaid,
                                item.note,
                                null,
                                purchaseDate
                            )
                        }
                        val savedPairs = chosen.map { it.caliber to it.category }
                        onDismiss()
                        onReceiptSaved(purchaseDate, savedPairs)
                    },
                    enabled = chosen.isNotEmpty(),
                    modifier = Modifier.testTag(TestTags.AMMO_SAVE_BTN)
                ) {
                    Text(
                        text = when (chosen.size) {
                            0 -> t("ammo.receipt_save_empty")
                            1 -> t("ammo.receipt_save_one", totalSelectedRounds)
                            else -> t("ammo.receipt_save_multi", chosen.size, totalSelectedRounds)
                        },
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge
                    )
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
                            lowThresholdText.toIntOrNull(),
                            todayIso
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

    if (showAiPreviewDialog) {
        val redactedPreview = remember(lastRawScanText) {
            AmmoAiClient.redactForAiParse(lastRawScanText)
        }
        AlertDialog(
            onDismissRequest = { showAiPreviewDialog = false },
            modifier = Modifier.enableTestTagsAsResourceId(),
            title = {
                Text(
                    t("ammo.ai_preview_title"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        t("ammo.ai_preview_subtitle"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = redactedPreview.ifBlank { t("ammo.ai_preview_empty") },
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAiPreviewDialog = false
                        triggerSmartAiParse()
                    },
                    enabled = !scanBusy && redactedPreview.isNotBlank()
                ) {
                    Text(t("ammo.ai_parse_btn"), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAiPreviewDialog = false }) {
                    Text(t("dfreport.cancel"))
                }
            }
        )
    }
}

@Composable
fun AmmoRetroactiveDeductionDialog(
    purchaseDate: String,
    matches: List<PastSessionMatch>,
    currentBuckets: List<AmmoBucket>,
    onApply: (List<RetroactiveDeduction>) -> Unit,
    onSkip: () -> Unit
) {
    // All unchecked by default so Defense / Subsonic stock is never drained accidentally.
    val selectedKeys = remember(matches) { mutableStateListOf<String>() }
    val targetBucketByKey = remember(matches) {
        mutableStateOf(matches.associate { "${it.session.id}__${it.entryIndex}" to it.defaultBucketId })
    }

    val chosenDeductions = matches.mapNotNull { m ->
        val key = "${m.session.id}__${m.entryIndex}"
        if (key !in selectedKeys) return@mapNotNull null
        val bucketId = targetBucketByKey.value[key] ?: m.defaultBucketId
        RetroactiveDeduction(m.session.id, m.entryIndex, bucketId) to m.roundsFired
    }
    val totalDeductedRounds = chosenDeductions.sumOf { it.second }
    val deductedByBucket = chosenDeductions.groupBy({ it.first.bucketId }, { it.second })
        .mapValues { (_, list) -> list.sum() }

    AlertDialog(
        onDismissRequest = onSkip,
        modifier = Modifier.enableTestTagsAsResourceId(),
        title = {
            Text(t("ammo.retro_title"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    t("ammo.retro_body", purchaseDate),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                matches.forEach { m ->
                    val key = "${m.session.id}__${m.entryIndex}"
                    val checked = key in selectedKeys
                    val chosenBucketId = targetBucketByKey.value[key] ?: m.defaultBucketId
                    val chosenLabel = m.candidateBuckets.firstOrNull { it.first == chosenBucketId }?.second
                        ?: m.candidateBuckets.first().second
                    var menuOpen by remember(key) { mutableStateOf(false) }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(
                            1.dp,
                            if (checked) RangeColors.TacticalOrange.copy(alpha = 0.65f)
                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier.fillMaxWidth().clickable {
                            if (checked) selectedKeys.remove(key) else selectedKeys.add(key)
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { want ->
                                    if (want && key !in selectedKeys) selectedKeys.add(key)
                                    else if (!want) selectedKeys.remove(key)
                                }
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "${m.session.sessionDate} · ${m.firearmName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sub = buildList {
                                    add("${m.roundsFired} ${t("ammo.rds_left")}")
                                    m.session.location?.takeIf { it.isNotBlank() }?.let { add(it) }
                                }.joinToString(" · ")
                                Text(
                                    sub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Box {
                                    val canSwitch = m.candidateBuckets.size > 1
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = RangeColors.SkyInfo.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, RangeColors.SkyInfo.copy(alpha = 0.45f)),
                                        modifier = Modifier
                                            .padding(top = 2.dp)
                                            .then(if (canSwitch) Modifier.clickable { menuOpen = true } else Modifier)
                                    ) {
                                        Text(
                                            text = if (canSwitch) "$chosenLabel ▾" else chosenLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = RangeColors.SkyInfo,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                    if (canSwitch) {
                                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                            m.candidateBuckets.forEach { (bId, bLabel) ->
                                                DropdownMenuItem(
                                                    text = { Text(bLabel) },
                                                    onClick = {
                                                        targetBucketByKey.value = targetBucketByKey.value + (key to bId)
                                                        if (key !in selectedKeys) selectedKeys.add(key)
                                                        menuOpen = false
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

                if (deductedByBucket.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = RangeColors.TacticalAmber.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, RangeColors.TacticalAmber.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            deductedByBucket.forEach { (bId, dec) ->
                                val bucket = currentBuckets.firstOrNull { it.id == bId }
                                val label = bucket?.let { "${it.caliber} • ${t(it.category.labelKey)}" } ?: bId
                                val before = bucket?.roundsRemaining ?: 0
                                val after = (before - dec).coerceAtLeast(0)
                                Text(
                                    "$label: $before → $after ${t("ammo.rds_left")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = RangeColors.TacticalAmber
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(chosenDeductions.map { it.first }) },
                enabled = chosenDeductions.isNotEmpty()
            ) {
                Text(t("ammo.retro_apply", totalDeductedRounds), fontWeight = FontWeight.Bold, maxLines = 1)
            }
        },
        dismissButton = {
            TextButton(onClick = onSkip) {
                Text(t("ammo.retro_skip"))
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

@Composable
fun AmmoRotationReminderCard(
    due: AmmoInventoryEngine.AmmoRotationDue,
    onRestock: () -> Unit,
    onDismiss: () -> Unit
) {
    val bucketLabel = "${due.bucket.caliber} • ${t(due.bucket.category.labelKey)}"
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = RangeColors.TacticalAmber.copy(alpha = 0.10f)),
        border = BorderStroke(1.dp, RangeColors.TacticalAmber.copy(alpha = 0.50f)),
        modifier = Modifier.fillMaxWidth().testTag(TestTags.AMMO_ROTATION_HOME_CARD)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(RangeIcons.Calendar, contentDescription = null, tint = RangeColors.TacticalAmber, modifier = Modifier.size(20.dp))
                Text(
                    t("ammo.rotation_home_title"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = RangeColors.TacticalAmber
                )
            }
            Text(
                t("ammo.rotation_home_body", bucketLabel, due.purchase.date, due.ageMonths),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onRestock,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(t("ammo.restock"), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag(TestTags.AMMO_ROTATION_HOME_DISMISS_BTN)
                ) {
                    Text(t("ammo.dismiss"), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
