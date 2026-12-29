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
import com.rangevault.i18n.t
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
                    text = t("dfsafety.dry_fire_safety_confirmation"),
                    color = RangeColors.AlertCrimson,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = t("dfsafety.before_starting_dry_fire_practice_conf"),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = t("dfsafety.1_chamber_is_visually_physically_verif"),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = t("dfsafety.2_all_live_ammunition_and_loaded_magaz"),
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = t("dfsafety.3_muzzle_will_remain_pointed_strictly"),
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
                    text = t("dfsafety.i_confirm_firearm_room_clear"),
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                modifier = Modifier.testTag(TestTags.DRY_FIRE_SAFETY_CANCEL_BTN),
                onClick = onCancel
            ) {
                Text(t("dfreport.cancel"))
            }
        }
    )
}
