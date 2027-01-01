package com.rangevault.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rangevault.domain.PaywallPackage
import com.rangevault.domain.PaywallTrigger
import com.rangevault.domain.ProEntitlementState
import com.rangevault.domain.ProFeatureGate
import com.rangevault.domain.ProPlanType
import com.rangevault.i18n.LocalAppLocale
import com.rangevault.i18n.t
import com.rangevault.i18n.L10n
import com.rangevault.i18n.AppLocale
import com.rangevault.ui.TestTags
import com.rangevault.ui.enableTestTagsAsResourceId
import com.rangevault.ui.icons.RangeIcons
import com.rangevault.ui.theme.RangeColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaywallDialog(
    proState: ProEntitlementState,
    trigger: PaywallTrigger,
    onDismiss: () -> Unit,
    onPurchase: (packageId: String) -> Unit,
    onRestore: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val locale = LocalAppLocale.current
    val packages = remember(proState.packages, locale) {
        proState.packages.ifEmpty { ProFeatureGate.defaultFallbackPackages(locale) }
    }
    var selectedPlanType by remember { mutableStateOf(ProPlanType.ANNUAL) }
    val selectedPkg = packages.firstOrNull { it.planType == selectedPlanType } ?: packages.first()

    val heroSubtitle = when (trigger) {
        PaywallTrigger.TARGET_ANALYZER -> t("paywall.you_ve_used_all_free_target_photo_anal", proState.freeTargetLimit)
        PaywallTrigger.ANALYTICS -> t("paywall.track_moa_mean_radius_ring_score_poi_c")
        PaywallTrigger.AUTO_GEOFENCING -> t("paywall.automatically_start_your_range_clock_a")
        PaywallTrigger.CSV_IMPORT -> t("paywall.import_years_of_existing_shooting_logs")
        PaywallTrigger.AI_AMMO_SCAN -> t("paywall.ai_ammo_scan_subtitle", proState.freeAiAmmoScanLimit)
        PaywallTrigger.UPGRADE_BUTTON -> t("paywall.unlock_every_precision_tool_in_rangeva")
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp)
                .enableTestTagsAsResourceId()
                .testTag(TestTags.PAYWALL_DIALOG),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.background,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = RangeIcons.Target,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "RangeVault Pro",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = "PRO",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag(TestTags.PAYWALL_CLOSE_BTN)
                        ) {
                            Icon(RangeIcons.Close, contentDescription = t("dryfire.close"))
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = t("paywall.shoot_smarter_measure_everything"),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = heroSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // 4 Pro Pillars
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            ProFeatureRow(
                                title = t("paywall.unlimited_target_photo_analysis"),
                                detail = t("paywall.cv_bullet_hole_auto_detect_2_pt_ruler")
                            )
                            ProFeatureRow(
                                title = t("paywall.live_dry_fire_analytics"),
                                detail = t("paywall.moa_score_trend_charts_composite_poi_c")
                            )
                            ProFeatureRow(
                                title = t("paywall.hands_free_range_auto_tracking"),
                                detail = t("paywall.background_arrival_departure_range_clo")
                            )
                            ProFeatureRow(
                                title = t("paywall.smart_ai_ammo_title"),
                                detail = t("paywall.smart_ai_ammo_detail")
                            )
                        }
                    }

                    // Selectable Pricing Cards
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        packages.forEach { pkg ->
                            val isSelected = pkg.planType == selectedPlanType
                            val cardTag = when (pkg.planType) {
                                ProPlanType.ANNUAL -> TestTags.PAYWALL_PLAN_ANNUAL
                                ProPlanType.MONTHLY -> TestTags.PAYWALL_PLAN_MONTHLY
                                ProPlanType.LIFETIME -> TestTags.PAYWALL_PLAN_LIFETIME
                            }
                            PlanOptionCard(
                                pkg = pkg,
                                isSelected = isSelected,
                                locale = locale,
                                onClick = { selectedPlanType = pkg.planType },
                                modifier = Modifier.testTag(cardTag)
                            )
                        }
                    }

                    proState.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    // Primary Purchase CTA
                    Button(
                        onClick = { onPurchase(selectedPkg.id) },
                        enabled = !proState.isPurchasing,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag(TestTags.PAYWALL_PURCHASE_BTN)
                    ) {
                        if (proState.isPurchasing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(t("paywall.processing"), fontWeight = FontWeight.Bold)
                        } else {
                            val cta = when {
                                selectedPkg.planType == ProPlanType.ANNUAL && selectedPkg.hasFreeTrial -> t("paywall.start_14_day_free_trial_yr", selectedPkg.priceString)
                                selectedPkg.planType == ProPlanType.LIFETIME -> t("paywall.unlock_lifetime_pro", selectedPkg.priceString)
                                else -> t("paywall.continue", selectedPkg.priceString, selectedPkg.billingPeriodLabel)
                            }
                            Text(cta, fontWeight = FontWeight.ExtraBold)
                        }
                    }

                    // Restore & Legal links (Apple Guideline 3.1.2 required)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TextButton(
                            onClick = onRestore,
                            enabled = !proState.isPurchasing,
                            modifier = Modifier.testTag(TestTags.PAYWALL_RESTORE_BTN)
                        ) {
                            Text(t("paywall.restore_purchases"))
                        }
                        TextButton(
                            onClick = { onOpenUrl("https://range-vault.web.app/privacy") },
                            modifier = Modifier.testTag(TestTags.PAYWALL_PRIVACY_BTN)
                        ) {
                            Text(t("paywall.privacy_policy"))
                        }
                        TextButton(
                            onClick = { onOpenUrl("https://range-vault.web.app/terms") },
                            modifier = Modifier.testTag(TestTags.PAYWALL_TERMS_BTN)
                        ) {
                            Text(t("paywall.terms_of_use"))
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    Text(
                        text = t("paywall.payment_will_be_charged_to_your_apple"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun ProFeatureRow(title: String, detail: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = RangeIcons.Check,
            contentDescription = null,
            tint = RangeColors.SyncEmerald,
            modifier = Modifier.size(18.dp).padding(top = 2.dp)
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PlanOptionCard(
    pkg: PaywallPackage,
    isSelected: Boolean,
    locale: AppLocale,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val bgColor = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface
    val planTitle = when (pkg.planType) {
        ProPlanType.ANNUAL -> L10n.str(locale, "paywall.annual_pro")
        ProPlanType.MONTHLY -> L10n.str(locale, "paywall.monthly_pro")
        ProPlanType.LIFETIME -> L10n.str(locale, "paywall.lifetime_unlock")
    }
    val subLine = when {
        pkg.planType == ProPlanType.ANNUAL && pkg.hasFreeTrial -> L10n.str(locale, "paywall.14_day_free_trial_then_year", pkg.priceString)
        pkg.planType == ProPlanType.LIFETIME -> L10n.str(locale, "paywall.pay_once_own_rangevault_pro_forever")
        else -> L10n.str(locale, "paywall.flexible_monthly_billing_cancel_anytim")
    }

    Card(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(planTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    pkg.badgeText?.takeIf { it.isNotBlank() }?.let { badge ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (pkg.planType == ProPlanType.ANNUAL) RangeColors.SyncEmerald.copy(alpha = 0.18f) else RangeColors.SkyInfo.copy(alpha = 0.18f)
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (pkg.planType == ProPlanType.ANNUAL) RangeColors.SyncEmerald else RangeColors.SkyInfo,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(subLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = pkg.priceString,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
                if (pkg.billingPeriodLabel.isNotBlank()) {
                    Text(
                        text = pkg.billingPeriodLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
