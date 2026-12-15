package com.rangevault.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rangevault.domain.RangeLocationUtils
import com.rangevault.i18n.tr
import com.rangevault.model.Session
import com.rangevault.platform.PlatformBridge
import com.rangevault.ui.icons.RangeIcons
import com.rangevault.ui.theme.RangeColors
import kotlinx.coroutines.delay

/**
 * Mandatory full-screen review queue displayed whenever one or more completed auto-timed range visits
 * have not yet been filled in (needsReview == true && !isActiveVisit). Blocks access to the rest of
 * the app (including any newly started background range visit) until every past entry is completed or discarded.
 */
@Composable
fun PendingRangeVisitsScreen(
    unfilledVisits: List<Session>,
    activeVisit: Session?,
    onFillIn: (Session) -> Unit,
    onDiscard: (String) -> Unit
) {
    var discardingSession by remember { mutableStateOf<Session?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = RangeIcons.MapPin,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr(
                            "Unfilled Range ${if (unfilledVisits.size == 1) "Visit" else "Visits"} (${unfilledVisits.size})",
                            "${if (unfilledVisits.size == 1) "Visita pendiente" else "Visitas pendientes"} (${unfilledVisits.size})"
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = tr(
                            "Fill in or discard past range trips before continuing.",
                            "Completa o descarta tus visitas anteriores al campo de tiro antes de continuar."
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (activeVisit != null) {
                item(key = "bg-active-${activeVisit.id}") {
                    var elapsed by remember(activeVisit.id, activeVisit.startedAt) {
                        mutableStateOf(
                            RangeLocationUtils.computeElapsedMinutes(
                                activeVisit.startedAt,
                                PlatformBridge.nowIsoTimestamp()
                            )
                        )
                    }
                    LaunchedEffect(activeVisit.id, activeVisit.startedAt) {
                        while (true) {
                            elapsed = RangeLocationUtils.computeElapsedMinutes(
                                activeVisit.startedAt,
                                PlatformBridge.nowIsoTimestamp()
                            )
                            delay(15_000L)
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = tr(
                                    "NEW VISIT TIMER RUNNING IN BACKGROUND",
                                    "TEMPORIZADOR DE NUEVA VISITA EN SEGUNDO PLANO"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = tr(
                                    "${activeVisit.location ?: "Shooting Range"} • $elapsed min elapsed. Complete your past ${if (unfilledVisits.size == 1) "visit" else "visits"} below to continue with today's session.",
                                    "${activeVisit.location ?: "Campo de tiro"} • $elapsed min transcurridos. Completa ${if (unfilledVisits.size == 1) "tu visita anterior" else "tus visitas anteriores"} abajo para continuar con la sesión de hoy."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            itemsIndexed(unfilledVisits, key = { _, s -> s.id }) { index, visit ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        width = if (index == 0) 1.5.dp else 1.dp,
                        color = if (index == 0) RangeColors.TacticalAmber else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = visit.location ?: tr("Shooting Range", "Campo de tiro"),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = buildString {
                                        append(visit.sessionDate)
                                        visit.durationMinutes?.let { append(" • $it min") }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = RangeColors.TacticalAmber.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, RangeColors.TacticalAmber.copy(alpha = 0.55f))
                            ) {
                                Text(
                                    text = tr("NEEDS DETAILS", "FALTA COMPLETAR"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = RangeColors.TacticalAmber,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        val gunsText = visit.firearmEntries
                            .map { it.firearmNameSnapshot }
                            .filter { it.isNotBlank() }
                            .joinToString(", ")
                            .ifBlank { tr("No firearm selected yet", "Ninguna arma seleccionada") }
                        Text(
                            text = tr(
                                "Pre-filled: $gunsText (0 rds) — add rounds, ammo, drills, or target photos.",
                                "Prellenado: $gunsText (0 disp.) — agrega disparos, munición, ejercicios o fotos de blancos."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onFillIn(visit) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(RangeIcons.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(tr("Fill In Entry", "Completar sesión"), fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { discardingSession = visit },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(tr("Discard", "Descartar"), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    discardingSession?.let { target ->
        AlertDialog(
            onDismissRequest = { discardingSession = null },
            title = {
                Text(
                    tr(
                        "Discard visit at ${target.location ?: "range"}?",
                        "¿Descartar visita en ${target.location ?: "el campo de tiro"}?"
                    )
                )
            },
            text = {
                Text(
                    tr(
                        "Use Discard if you didn't actually shoot during this trip (${target.sessionDate}, ${target.durationMinutes ?: 0} min). This permanently removes the auto-logged entry.",
                        "Usa Descartar si no disparaste en esta visita (${target.sessionDate}, ${target.durationMinutes ?: 0} min). Esto elimina permanentemente el registro automático."
                    )
                )
            },
            confirmButton = {
                Button(onClick = {
                    onDiscard(target.id)
                    discardingSession = null
                }) {
                    Text(tr("Discard Visit", "Descartar visita"))
                }
            },
            dismissButton = {
                TextButton(onClick = { discardingSession = null }) { Text(tr("Cancel", "Cancelar")) }
            }
        )
    }
}
