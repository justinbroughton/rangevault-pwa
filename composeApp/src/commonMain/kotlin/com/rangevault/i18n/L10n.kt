package com.rangevault.i18n

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rangevault.domain.ShooterHandedness
import com.rangevault.model.ServiceType
import com.rangevault.model.SessionType
import com.rangevault.model.SyncStatus
import com.rangevault.model.TargetPreset
import com.rangevault.state.AppTab
import com.rangevault.state.SandboxLocationMode
import com.rangevault.ui.TestTags

const val PREF_APP_LANGUAGE = "app_language"

enum class AppLanguage(val storageKey: String) {
    AUTO("auto"),
    ENGLISH("en"),
    SPANISH("es");

    fun resolvesToSpanish(deviceLangCode: String): Boolean = when (this) {
        ENGLISH -> false
        SPANISH -> true
        AUTO -> deviceLangCode.trim().lowercase().startsWith("es")
    }

    companion object {
        fun fromStorageKey(raw: String?): AppLanguage = when (raw?.trim()?.lowercase()) {
            "en" -> ENGLISH
            "es" -> SPANISH
            else -> AUTO
        }
    }
}

val LocalIsSpanish = staticCompositionLocalOf { false }

@Composable
inline fun tr(en: String, es: String): String = if (LocalIsSpanish.current) es else en

fun tr(isSpanish: Boolean, en: String, es: String): String = if (isSpanish) es else en

fun AppTab.localizedTitle(isEs: Boolean): String = when (this) {
    AppTab.DASHBOARD -> tr(isEs, "Home", "Inicio")
    AppTab.LOG -> tr(isEs, "Log", "Registro")
    AppTab.ANALYTICS -> tr(isEs, "Analytics", "Gráficas")
    AppTab.RANGES -> tr(isEs, "Ranges", "Campos")
    AppTab.FIREARMS -> tr(isEs, "Firearms", "Armas")
    AppTab.DATA -> tr(isEs, "Settings & Data", "Ajustes y datos")
}

fun AppTab.localizedShortTitle(isEs: Boolean): String = when (this) {
    AppTab.DASHBOARD -> tr(isEs, "Home", "Inicio")
    AppTab.LOG -> tr(isEs, "Log", "Registro")
    AppTab.ANALYTICS -> tr(isEs, "Analytics", "Gráficas")
    AppTab.RANGES -> tr(isEs, "Ranges", "Campos")
    AppTab.FIREARMS -> tr(isEs, "Firearms", "Armas")
    AppTab.DATA -> tr(isEs, "Settings", "Ajustes")
}

fun SessionType.localizedLabel(isEs: Boolean): String = when (this) {
    SessionType.LIVE_FIRE -> tr(isEs, "Live Fire", "Fuego real")
    SessionType.DRY_FIRE -> tr(isEs, "Dry Fire", "Tiro en seco")
    SessionType.CLASS -> tr(isEs, "Class", "Clase")
    SessionType.MATCH -> tr(isEs, "Match", "Competencia")
}

fun ServiceType.localizedLabel(isEs: Boolean): String = when (this) {
    ServiceType.CLEANING -> tr(isEs, "Cleaning", "Limpieza")
    ServiceType.LUBRICATION -> tr(isEs, "Lubrication", "Lubricación")
    ServiceType.PARTS_REPLACEMENT -> tr(isEs, "Parts Replacement", "Cambio de piezas")
    ServiceType.OPTIC_BATTERY -> tr(isEs, "Optic Battery", "Batería de mira")
    ServiceType.INSPECTION -> tr(isEs, "Inspection", "Inspección")
}

fun com.rangevault.model.FirearmType.localizedLabel(isEs: Boolean): String = when (this) {
    com.rangevault.model.FirearmType.PISTOL -> tr(isEs, "Pistol", "Pistola")
    com.rangevault.model.FirearmType.RIFLE -> tr(isEs, "Rifle", "Rifle")
    com.rangevault.model.FirearmType.SHOTGUN -> tr(isEs, "Shotgun", "Escopeta")
}

fun SandboxLocationMode.localizedLabel(isEs: Boolean): String = when (this) {
    SandboxLocationMode.OFF -> tr(isEs, "Loc: Off", "Ubic: No")
    SandboxLocationMode.FOREGROUND -> tr(isEs, "Loc: Foreground", "Ubic: En uso")
    SandboxLocationMode.REAL -> tr(isEs, "Loc: Real", "Ubic: Real")
}

fun TargetPreset.localizedLabel(isEs: Boolean): String = when (this) {
    TargetPreset.SPLATTERBURST_12 -> tr(isEs, "12\" Splatterburst", "Splatterburst 12\"")
    TargetPreset.SPLATTERBURST_8 -> tr(isEs, "8\" Splatterburst", "Splatterburst 8\"")
    TargetPreset.SPLATTERBURST_6 -> tr(isEs, "6\" Splatterburst", "Splatterburst 6\"")
    TargetPreset.SPLATTERBURST_4 -> tr(isEs, "4\" Splatterburst", "Splatterburst 4\"")
    TargetPreset.SPLATTERBURST_3 -> tr(isEs, "3\" Splatterburst", "Splatterburst 3\"")
    TargetPreset.SPLATTERBURST_2 -> tr(isEs, "2\" Splatterburst", "Splatterburst 2\"")
    TargetPreset.B8_BULLSEYE -> tr(isEs, "NRA B-8 Bullseye (5.5\" Black)", "NRA B-8 (5.5\" Negro)")
    TargetPreset.USPSA_A_ZONE -> tr(isEs, "USPSA Metric (A/C/D)", "USPSA Métrico (A/C/D)")
    TargetPreset.IDPA_SILHOUETTE -> tr(isEs, "IDPA Silhouette (8\" -0)", "Silueta IDPA (8\" -0)")
    TargetPreset.SIGHT_IN_GRID_1 -> tr(isEs, "1\" Sight-In Grid", "Cuadrícula de ajuste 1\"")
    TargetPreset.CUSTOM -> tr(isEs, "Custom Target", "Blanco personalizado")
}

fun SyncStatus.localizedDisplayText(isEs: Boolean): String {
    if (!isEs) return displayText()
    fun queued(prefix: String): String {
        val parts = buildList {
            if (pendingSessionCount > 0) {
                add("$pendingSessionCount ${if (pendingSessionCount == 1) "cambio" else "cambios"}")
            } else if (hasPendingWrites) {
                add("cambios pendientes")
            }
            if (pendingPhotoCount > 0) {
                add("$pendingPhotoCount ${if (pendingPhotoCount == 1) "foto" else "fotos"}")
            }
        }
        return if (parts.isEmpty()) prefix else "$prefix - ${parts.joinToString(", ")}"
    }
    if (isDemoMode) {
        return if (!isOnline || pendingSessionCount > 0 || pendingPhotoCount > 0) {
            queued("Demo sin red")
        } else {
            "Demo local"
        }
    }
    return if (isSynced) {
        "Sincronizado"
    } else {
        queued(if (!isOnline) "Sin conexión" else "Sincronizando")
    }
}

fun ShooterHandedness.localizedLabel(isEs: Boolean): String = when (this) {
    ShooterHandedness.RIGHT -> tr(isEs, "Right-Handed", "Diestro")
    ShooterHandedness.LEFT -> tr(isEs, "Left-Handed", "Zurdo")
}

fun ShooterHandedness.localizedShortLabel(isEs: Boolean): String = when (this) {
    ShooterHandedness.RIGHT -> tr(isEs, "Right", "Diestro")
    ShooterHandedness.LEFT -> tr(isEs, "Left", "Zurdo")
}

@Composable
fun HandednessSelectorRow(
    selected: ShooterHandedness,
    onSelect: (ShooterHandedness) -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isEs = LocalIsSpanish.current
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ShooterHandedness.entries.forEach { hand ->
            val isSelected = selected == hand
            val tag = if (hand == ShooterHandedness.LEFT) TestTags.HAND_LEFT else TestTags.HAND_RIGHT
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                ),
                modifier = Modifier.testTag(tag).clickable { onSelect(hand) }
            ) {
                Text(
                    text = if (compact) hand.localizedShortLabel(isEs) else hand.localizedLabel(isEs),
                    style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(
                        horizontal = if (compact) 10.dp else 14.dp,
                        vertical = if (compact) 5.dp else 7.dp
                    )
                )
            }
        }
    }
}

/**
 * Compact 3-way language selector pill (Auto / English / Español) reusable on Sign-In and Data screens.
 */
@Composable
fun LanguageSelectorRow(
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val options = listOf(
            AppLanguage.AUTO to tr("Auto", "Auto"),
            AppLanguage.ENGLISH to "English",
            AppLanguage.SPANISH to "Español"
        )
        options.forEach { (lang, label) ->
            val isSelected = selected == lang
            val tag = when (lang) {
                AppLanguage.AUTO -> TestTags.LANG_AUTO
                AppLanguage.ENGLISH -> TestTags.LANG_EN
                AppLanguage.SPANISH -> TestTags.LANG_ES
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                ),
                modifier = Modifier.testTag(tag).clickable { onSelect(lang) }
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
    }
}
