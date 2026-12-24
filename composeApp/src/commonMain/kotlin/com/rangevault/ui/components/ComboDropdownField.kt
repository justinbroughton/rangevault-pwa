package com.rangevault.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.rangevault.i18n.tr
import com.rangevault.ui.enableTestTagsAsResourceId
import com.rangevault.ui.icons.RangeIcons

/**
 * Editable text field with a compact trailing chevron dropdown so users can either pick
 * a common preset in one tap OR type/edit custom values directly inline.
 * Works cleanly with narrow numeric fields and preserves direct Appium typing on `fieldTestTag`.
 */
@Composable
fun ComboDropdownField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    options: List<String>,
    modifier: Modifier = Modifier,
    fieldTestTag: String? = null,
    allowClear: Boolean = false,
    clearLabel: String = tr("None", "Ninguno"),
    digitsOnly: Boolean = false,
    optionLabel: (String) -> String = { it },
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = { raw ->
                onValueChange(if (digitsOnly) raw.filter(Char::isDigit) else raw)
            },
            label = { Text(label) },
            singleLine = true,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            trailingIcon = {
                IconButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = RangeIcons.ChevronDown,
                        contentDescription = tr("Choose $label", "Elegir $label"),
                        modifier = Modifier.size(16.dp)
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .then(if (fieldTestTag != null) Modifier.testTag(fieldTestTag) else Modifier)
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.enableTestTagsAsResourceId()
        ) {
            if (allowClear && value.isNotBlank()) {
                DropdownMenuItem(
                    text = {
                        Text(
                            clearLabel,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = {
                        onValueChange("")
                        expanded = false
                    }
                )
            }
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        onValueChange(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

/**
 * Tap-to-pick dropdown menu for fields with standardized choices (e.g., Carry Position, Ammo Type,
 * Cleaning Interval, Geofence Radius). Selecting "Other / Custom..." switches inline to an editable
 * text field with a trailing chevron so users can always reopen the preset list.
 */
@Composable
fun SelectOrCustomDropdownField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    options: List<String>,
    modifier: Modifier = Modifier,
    fieldTestTag: String? = null,
    allowClear: Boolean = false,
    clearLabel: String = tr("None / Range Only", "Ninguna / Solo campo"),
    digitsOnly: Boolean = false,
    allowCustom: Boolean = true,
    optionLabel: (String) -> String = { it },
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    var expanded by remember { mutableStateOf(false) }
    var customMode by remember {
        mutableStateOf(allowCustom && value.isNotBlank() && options.none { it.equals(value.trim(), ignoreCase = true) })
    }
    var requestCustomFocus by remember { mutableStateOf(false) }
    val customFocusRequester = remember { FocusRequester() }
    LaunchedEffect(customMode, requestCustomFocus) {
        if (customMode && requestCustomFocus) {
            runCatching { customFocusRequester.requestFocus() }
            requestCustomFocus = false
        }
    }
    val displayText = if (!customMode && value.isNotBlank()) {
        options.firstOrNull { it.equals(value.trim(), ignoreCase = true) }?.let(optionLabel) ?: value
    } else {
        value
    }

    Box(modifier = modifier) {
        if (!customMode) {
            OutlinedTextField(
                value = displayText,
                onValueChange = {},
                readOnly = true,
                label = { Text(label) },
                singleLine = true,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                trailingIcon = {
                    Icon(
                        imageVector = RangeIcons.ChevronDown,
                        contentDescription = label,
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clickable { expanded = true }
                    .then(if (fieldTestTag != null) Modifier.testTag(fieldTestTag) else Modifier)
            )
        } else {
            OutlinedTextField(
                value = value,
                onValueChange = { raw ->
                    onValueChange(if (digitsOnly) raw.filter(Char::isDigit) else raw)
                },
                label = { Text(label) },
                singleLine = true,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                trailingIcon = {
                    IconButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = RangeIcons.ChevronDown,
                            contentDescription = tr("Choose $label", "Elegir $label"),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(customFocusRequester)
                    .then(if (fieldTestTag != null) Modifier.testTag(fieldTestTag) else Modifier)
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.enableTestTagsAsResourceId()
        ) {
            if (allowClear) {
                DropdownMenuItem(
                    text = {
                        Text(
                            clearLabel,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = {
                        onValueChange("")
                        customMode = false
                        expanded = false
                    }
                )
            }
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        onValueChange(option)
                        customMode = false
                        expanded = false
                    }
                )
            }
            if (allowCustom) {
                DropdownMenuItem(
                    text = { Text(tr("Other / Custom...", "Otro / Personalizado...")) },
                    onClick = {
                        customMode = true
                        requestCustomFocus = true
                        expanded = false
                    },
                    modifier = if (fieldTestTag != null) Modifier.testTag("${fieldTestTag}_other") else Modifier
                )
            }
        }
    }
}
