package com.rangevault.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.rangevault.i18n.tr
import com.rangevault.platform.PlatformBridge
import com.rangevault.ui.enableTestTagsAsResourceId
import com.rangevault.ui.icons.RangeIcons
import kotlinx.datetime.LocalDate

private const val MILLIS_PER_DAY = 86_400_000L

/**
 * Timezone-safe UTC epoch-day <-> ISO `YYYY-MM-DD` helpers for Material 3 [DatePicker].
 */
object IsoDatePickerUtils {
    fun isoToUtcMillis(isoDate: String): Long? {
        val trimmed = isoDate.trim()
        val parsed = runCatching { LocalDate.parse(trimmed) }.getOrNull() ?: return null
        return parsed.toEpochDays().toLong() * MILLIS_PER_DAY
    }

    fun utcMillisToIso(millis: Long): String {
        val days = if (millis >= 0L) {
            millis / MILLIS_PER_DAY
        } else {
            ((millis - MILLIS_PER_DAY + 1L) / MILLIS_PER_DAY)
        }
        return LocalDate.fromEpochDays(days.toInt()).toString()
    }
}

/**
 * Shared read-only ISO date field that opens a Material 3 calendar [DatePickerDialog] on tap
 * (with a quick Today shortcut and keyboard-free interaction across Android, iOS, and Web).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IsoDatePickerField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    fieldTestTag: String? = null
) {
    var showDialog by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = {
                Icon(
                    imageVector = RangeIcons.Calendar,
                    contentDescription = label,
                    modifier = Modifier.size(18.dp)
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fieldTestTag != null) Modifier.testTag(fieldTestTag) else Modifier)
        )
        // Transparent overlay catches taps across the entire field without opening the soft keyboard
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable { showDialog = true }
        )
    }

    if (showDialog) {
        val initialMillis = remember(value) {
            IsoDatePickerUtils.isoToUtcMillis(value)
                ?: IsoDatePickerUtils.isoToUtcMillis(PlatformBridge.todayIsoDate())
        }
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

        DatePickerDialog(
            modifier = Modifier.enableTestTagsAsResourceId(),
            onDismissRequest = { showDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            onValueChange(IsoDatePickerUtils.utcMillisToIso(millis))
                        }
                        showDialog = false
                    }
                ) {
                    Text(tr("OK", "Aceptar"))
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            onValueChange(PlatformBridge.todayIsoDate())
                            showDialog = false
                        }
                    ) {
                        Text(tr("Today", "Hoy"))
                    }
                    TextButton(onClick = { showDialog = false }) {
                        Text(tr("Cancel", "Cancelar"))
                    }
                }
            }
        ) {
            DatePicker(state = pickerState, showModeToggle = true)
        }
    }
}
