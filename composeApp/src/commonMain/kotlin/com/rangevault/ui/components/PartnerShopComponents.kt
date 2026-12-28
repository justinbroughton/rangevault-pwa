package com.rangevault.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rangevault.domain.GunsmithMilestoneAlert
import com.rangevault.domain.PartnerShop
import com.rangevault.i18n.tr
import com.rangevault.model.Firearm
import com.rangevault.ui.TestTags
import com.rangevault.ui.enableTestTagsAsResourceId
import com.rangevault.ui.icons.RangeIcons
import com.rangevault.ui.theme.RangeColors

@Composable
fun PartnerShopWelcomeDialog(
    shop: PartnerShop,
    alreadyUsedTrial: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (optInPreferredShop: Boolean) -> Unit
) {
    var optInPreferred by remember(shop.code) { mutableStateOf(true) }

    AlertDialog(
        modifier = Modifier.enableTestTagsAsResourceId().testTag(TestTags.PARTNER_WELCOME_DIALOG),
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = RangeColors.SyncEmerald.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, RangeColors.SyncEmerald.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = if (alreadyUsedTrial) {
                            tr("PREFERRED SHOP", "TIENDA PREFERIDA")
                        } else {
                            tr("${shop.trialDays} DAYS OF PRO FREE", "${shop.trialDays} DÍAS DE PRO GRATIS")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = RangeColors.SyncEmerald,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
                Text(
                    text = tr("Compliments of ${shop.name}", "Cortesía de ${shop.name}"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (alreadyUsedTrial) {
                        tr(
                            "Your account has already redeemed a partner Pro bonus, but you can still save ${shop.name} for quick gunsmithing & maintenance access.",
                            "Tu cuenta ya usó un bono Pro de socio, pero puedes guardar a ${shop.name} para acceso rápido a armería y mantenimiento."
                        )
                    } else {
                        tr(
                            "Enjoy ${shop.trialDays} days of RangeVault Pro features — AI target measuring, full accuracy trends, and automatic range tracking.",
                            "Disfruta ${shop.trialDays} días de RangeVault Pro: análisis de blancos, gráficas de precisión y rastreo automático de campos."
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (!alreadyUsedTrial) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = tr(
                                "No credit card. No auto-charge. Your firearm logbook, round counts, cleaning alerts, and dry-fire timer stay free forever after.",
                                "Sin tarjeta ni cobros automáticos. Tu registro, conteo de disparos, alertas de limpieza y temporizador siguen gratis para siempre."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Switch(
                            checked = optInPreferred,
                            onCheckedChange = { optInPreferred = it },
                            modifier = Modifier.testTag(TestTags.PARTNER_OPT_IN_SWITCH)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = tr(
                                    "Set ${shop.name} as my preferred gunsmith & maintenance shop",
                                    "Usar ${shop.name} como mi tienda y armería preferida"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = shop.tagline.ifBlank { shop.city },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Text(
                    text = tr(
                        "100% Private: RangeVault never shares your firearms, round counts, or personal details with any shop. Change or remove anytime in Settings.",
                        "100% Privado: RangeVault nunca comparte tus armas ni tus datos personales con ninguna tienda. Puedes cambiarla o quitarla en Ajustes."
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(optInPreferred) },
                modifier = Modifier.testTag(TestTags.PARTNER_ACTIVATE_BTN)
            ) {
                Text(
                    if (alreadyUsedTrial) {
                        tr("Save Preference", "Guardar")
                    } else {
                        tr("Activate ${shop.trialDays}-Day Pro", "Activar ${shop.trialDays} días Pro")
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(TestTags.PARTNER_CANCEL_BTN)
            ) {
                Text(tr("Cancel", "Cancelar"))
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PreferredShopCard(
    shop: PartnerShop,
    compact: Boolean = false,
    cardTestTag: String = TestTags.PARTNER_PREFERRED_SHOP_CARD,
    onOpenUrl: (String) -> Unit,
    onRemove: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth().testTag(cardTestTag)
    ) {
        Column(
            modifier = Modifier.padding(if (compact) 10.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = shop.name,
                        style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (shop.city.isNotBlank()) {
                        Text(
                            text = tr("Preferred Shop • ${shop.city}", "Tienda preferida • ${shop.city}"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (onRemove != null) {
                    TextButton(
                        onClick = onRemove,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.testTag(TestTags.PARTNER_REMOVE_SHOP_BTN)
                    ) {
                        Text(
                            tr("Remove", "Quitar"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            if (shop.tagline.isNotBlank() && !compact) {
                Text(
                    text = shop.tagline,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                shop.telUrl()?.let { tel ->
                    OutlinedButton(
                        onClick = { onOpenUrl(tel) },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(tr("Call", "Llamar"), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                    }
                }
                shop.effectiveMapsUrl()?.let { maps ->
                    OutlinedButton(
                        onClick = { onOpenUrl(maps) },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(tr("Directions", "Cómo llegar"), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                    }
                }
                shop.website?.takeIf { it.isNotBlank() }?.let { site ->
                    OutlinedButton(
                        onClick = { onOpenUrl(site) },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(tr("Website", "Sitio web"), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

private fun formatRoundsCount(rounds: Int): String =
    rounds.toString().reversed().chunked(3).joinToString(",").reversed()

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GunsmithMilestoneCard(
    alerts: List<GunsmithMilestoneAlert>,
    shop: PartnerShop,
    onContactShop: () -> Unit,
    onLogService: (Firearm) -> Unit,
    onDismissAll: () -> Unit
) {
    if (alerts.isEmpty()) return

    val single = alerts.singleOrNull()
    var showAll by remember(alerts.size) { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.11f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth().testTag(TestTags.DASH_MILESTONE_CARD)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (single != null) {
                val formattedMilestone = formatRoundsCount(single.milestoneRounds)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = RangeIcons.Wrench,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = tr(
                            "${formattedMilestone}-Round Checkup Recommended",
                            "Revisión recomendada (${formattedMilestone} disp.)"
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onDismissAll,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        modifier = Modifier.testTag(TestTags.DASH_MILESTONE_DISMISS_BTN)
                    ) {
                        Text(tr("Dismiss", "Descartar"), style = MaterialTheme.typography.labelSmall)
                    }
                }
                Text(
                    text = tr(
                        "Your ${single.firearm.name} has passed $formattedMilestone rounds — a good time for a recoil spring check, optic torque check, or deep clean.",
                        "Tu ${single.firearm.name} superó los $formattedMilestone disparos — buen momento para revisar resortes, óptica o hacer una limpieza profunda."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = onContactShop,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            tr("Contact ${shop.name}", "Contactar ${shop.name}"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedButton(
                        onClick = { onLogService(single.firearm) },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag(TestTags.DASH_MILESTONE_LOG_SERVICE_BTN)
                    ) {
                        Text(tr("Log Service", "Registrar servicio"), style = MaterialTheme.typography.labelSmall)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = RangeIcons.Wrench,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = tr(
                            "Checkups Recommended (${alerts.size} Firearms)",
                            "Revisiones recomendadas (${alerts.size} armas)"
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onDismissAll,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                        modifier = Modifier.testTag(TestTags.DASH_MILESTONE_DISMISS_BTN)
                    ) {
                        Text(tr("Dismiss All", "Descartar"), style = MaterialTheme.typography.labelSmall)
                    }
                }
                Text(
                    text = tr(
                        "Good time for a recoil spring check, optic torque check, or deep clean:",
                        "Buen momento para revisar resortes, óptica o hacer limpieza profunda:"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val visibleAlerts = if (showAll || alerts.size <= 4) alerts else alerts.take(4)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    visibleAlerts.forEach { alert ->
                        val formattedMilestone = formatRoundsCount(alert.milestoneRounds)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = alert.firearm.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = tr(
                                            "${formattedMilestone}+ rounds",
                                            "${formattedMilestone}+ disparos"
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                OutlinedButton(
                                    onClick = { onLogService(alert.firearm) },
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag(TestTags.dashMilestoneLogServiceBtn(alert.firearm.id))
                                ) {
                                    Text(
                                        text = tr("Log Service", "Registrar servicio"),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
                if (alerts.size > 4) {
                    TextButton(
                        onClick = { showAll = !showAll },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (showAll) {
                                tr("Show fewer", "Ver menos")
                            } else {
                                tr("Show all (${alerts.size})", "Ver todas (${alerts.size})")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = onContactShop,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            tr("Contact ${shop.name}", "Contactar ${shop.name}"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
