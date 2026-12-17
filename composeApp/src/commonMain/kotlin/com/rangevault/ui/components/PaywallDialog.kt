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
import com.rangevault.i18n.LocalIsSpanish
import com.rangevault.i18n.tr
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
    val isEs = LocalIsSpanish.current
    val packages = remember(proState.packages, isEs) {
        proState.packages.ifEmpty { ProFeatureGate.defaultFallbackPackages(isEs) }
    }
    var selectedPlanType by remember { mutableStateOf(ProPlanType.ANNUAL) }
    val selectedPkg = packages.firstOrNull { it.planType == selectedPlanType } ?: packages.first()

    val heroSubtitle = when (trigger) {
        PaywallTrigger.TARGET_ANALYZER -> tr(
            "You've used all ${proState.freeTargetLimit} free target photo analyses. Upgrade to RangeVault Pro for unlimited target analysis & full analytics.",
            "Usaste tus ${proState.freeTargetLimit} análisis gratis de blancos. Pasa a RangeVault Pro para análisis ilimitados y gráficas completas."
        )
        PaywallTrigger.ANALYTICS -> tr(
            "Track MOA, Mean Radius, Ring Score %, POI coaching, and Dry-Fire speed progression over time.",
            "Mide tu MOA, radio medio, puntaje de anillos, guía de POI y evolución de velocidad en tiro en seco."
        )
        PaywallTrigger.AUTO_GEOFENCING -> tr(
            "Automatically start your range clock after 3 minutes within 500 ft of your saved ranges and stop it when you leave.",
            "Inicia tu reloj automáticamente tras 3 minutos a menos de 500 ft de tus campos guardados y detenlo al salir."
        )
        PaywallTrigger.CSV_IMPORT -> tr(
            "Import years of existing shooting logs from spreadsheets in seconds. CSV & JSON export is always free.",
            "Importa años de registros desde hojas de cálculo en segundos. La exportación CSV/JSON siempre es gratis."
        )
        PaywallTrigger.UPGRADE_BUTTON -> tr(
            "Unlock every precision tool in RangeVault — unlimited target analysis, full Live & Dry-Fire analytics, and hands-free range tracking.",
            "Desbloquea todas las herramientas de precisión de RangeVault: análisis de blancos ilimitado, gráficas y rastreo automático."
        )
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
                            Icon(RangeIcons.Close, contentDescription = tr("Close", "Cerrar"))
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
                        text = tr("Shoot Smarter. Measure Everything.", "Entrena mejor. Mide todo."),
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
                                title = tr("Unlimited Target Photo Analysis", "Análisis ilimitado de fotos de blancos"),
                                detail = tr(
                                    "CV bullet-hole auto-detect, 2-pt ruler & ring calibration, MOA, Ring Score %, and optic click adjustments.",
                                    "Detección automática de impactos, calibración con regla/anillo, MOA, puntaje y clics de óptica."
                                )
                            )
                            ProFeatureRow(
                                title = tr("Live & Dry-Fire Analytics", "Analíticas de tiro real y en seco"),
                                detail = tr(
                                    "MOA & score trend charts, Composite POI coaching, and Dry-Fire Best & Avg speed trends over time.",
                                    "Gráficas de MOA y puntaje, diagnóstico compuesto de POI y evolución de velocidad en tiro en seco."
                                )
                            )
                            ProFeatureRow(
                                title = tr("Hands-Free 500-ft Range Auto-Tracking", "Rastreo automático de 500 ft en campos"),
                                detail = tr(
                                    "Background arrival & departure range clock with pending visit review queue.",
                                    "Reloj automático de llegada y salida en segundo plano con cola de visitas pendientes."
                                )
                            )
                            ProFeatureRow(
                                title = tr("CSV Bulk Logbook Import", "Importación masiva por CSV"),
                                detail = tr(
                                    "Bring in years of spreadsheet logs in seconds. Manual logging, Dry-Fire Timer & Export stay free.",
                                    "Importa años de registros al instante. El registro manual, temporizador en seco y exportación siempre son gratis."
                                )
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
                                isEs = isEs,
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
                            Text(tr("Processing...", "Procesando..."), fontWeight = FontWeight.Bold)
                        } else {
                            val cta = when {
                                selectedPkg.planType == ProPlanType.ANNUAL && selectedPkg.hasFreeTrial -> tr(
                                    "Start 14-Day Free Trial (${selectedPkg.priceString}/yr)",
                                    "Iniciar prueba gratis de 14 días (${selectedPkg.priceString}/año)"
                                )
                                selectedPkg.planType == ProPlanType.LIFETIME -> tr(
                                    "Unlock Lifetime Pro — ${selectedPkg.priceString}",
                                    "Desbloquear Pro de por vida — ${selectedPkg.priceString}"
                                )
                                else -> tr(
                                    "Continue — ${selectedPkg.priceString} ${selectedPkg.billingPeriodLabel}",
                                    "Continuar — ${selectedPkg.priceString} ${selectedPkg.billingPeriodLabel}"
                                )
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
                            Text(tr("Restore Purchases", "Restaurar compras"))
                        }
                        TextButton(
                            onClick = { onOpenUrl("https://range-vault.web.app/privacy") },
                            modifier = Modifier.testTag(TestTags.PAYWALL_PRIVACY_BTN)
                        ) {
                            Text(tr("Privacy Policy", "Privacidad"))
                        }
                        TextButton(
                            onClick = { onOpenUrl("https://range-vault.web.app/terms") },
                            modifier = Modifier.testTag(TestTags.PAYWALL_TERMS_BTN)
                        ) {
                            Text(tr("Terms of Use", "Términos de uso"))
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    Text(
                        text = tr(
                            "Payment will be charged to your Apple ID or Google Play account at confirmation of purchase (or after any 14-day free trial ends). Subscriptions automatically renew unless canceled at least 24 hours before the end of the current period. Manage or cancel anytime in your store account settings.",
                            "El cobro se aplicará a tu cuenta de Apple ID o Google Play al confirmar (o al finalizar la prueba gratis de 14 días). La suscripción se renueva automáticamente salvo que se cancele al menos 24 horas antes del final del periodo. Administra o cancela en los ajustes de tu tienda."
                        ),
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
    isEs: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val bgColor = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface
    val planTitle = when (pkg.planType) {
        ProPlanType.ANNUAL -> tr(isEs, "Annual Pro", "Pro Anual")
        ProPlanType.MONTHLY -> tr(isEs, "Monthly Pro", "Pro Mensual")
        ProPlanType.LIFETIME -> tr(isEs, "Lifetime Unlock", "Pro de por vida")
    }
    val subLine = when {
        pkg.planType == ProPlanType.ANNUAL && pkg.hasFreeTrial -> tr(
            isEs,
            "14-day free trial, then ${pkg.priceString}/year",
            "14 días gratis, luego ${pkg.priceString}/año"
        )
        pkg.planType == ProPlanType.LIFETIME -> tr(
            isEs,
            "Pay once — own RangeVault Pro forever",
            "Paga una vez — RangeVault Pro para siempre"
        )
        else -> tr(
            isEs,
            "Flexible monthly billing • cancel anytime",
            "Pago mensual flexible • cancela cuando quieras"
        )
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
