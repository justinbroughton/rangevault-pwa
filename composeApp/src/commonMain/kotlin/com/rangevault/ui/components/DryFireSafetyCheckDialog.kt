package com.rangevault.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rangevault.i18n.tr
import com.rangevault.ui.TestTags
import com.rangevault.ui.enableTestTagsAsResourceId
import com.rangevault.ui.icons.RangeIcons
import com.rangevault.ui.theme.RangeColors

/**
 * Shared California-accurate dry-fire safety confirmation dialog used before starting
 * the Dry-Fire Par Timer or Test Click.
 */
@Composable
fun DryFireSafetyCheckDialog(
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        modifier = Modifier.enableTestTagsAsResourceId(),
        onDismissRequest = onCancel,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = RangeIcons.Warning,
                    contentDescription = null,
                    tint = RangeColors.AlertCrimson,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = tr("Dry-Fire Safety Confirmation", "Confirmación de seguridad"),
                    color = RangeColors.AlertCrimson,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = tr(
                        "Before starting dry-fire practice, confirm all three rules:",
                        "Antes de iniciar el tiro en seco, confirma las tres reglas:"
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = tr(
                        "1. Chamber is visually & physically verified EMPTY, and any magazine inserted (e.g., for magazine-disconnect firearms) is verified completely EMPTY.",
                        "1. La recámara está verificada visual y físicamente VACÍA, y cualquier cargador insertado está completamente VACÍO."
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = tr(
                        "2. ALL live ammunition and loaded magazines are completely out of the room.",
                        "2. TODA munición real y cargadores abastecidos están fuera de la habitación."
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = tr(
                        "3. Muzzle will remain pointed strictly at a safe backstop at all times.",
                        "3. El cañón apuntará siempre únicamente hacia un respaldo seguro."
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            Button(
                modifier = Modifier.testTag(TestTags.DRY_FIRE_SAFETY_CONFIRM_BTN),
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = RangeColors.SyncEmerald,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = tr("I Confirm — Firearm & Room Clear", "Confirmo — Arma y sala seguras"),
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                modifier = Modifier.testTag(TestTags.DRY_FIRE_SAFETY_CANCEL_BTN),
                onClick = onCancel
            ) {
                Text(tr("Cancel", "Cancelar"))
            }
        }
    )
}
