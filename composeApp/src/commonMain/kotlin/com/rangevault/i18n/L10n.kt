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
import com.rangevault.i18n.generated.StringsRegistry
import com.rangevault.model.FirearmType
import com.rangevault.model.ServiceType
import com.rangevault.model.SessionType
import com.rangevault.model.SyncStatus
import com.rangevault.model.TargetPreset
import com.rangevault.state.AppTab
import com.rangevault.state.SandboxLocationMode
import com.rangevault.ui.TestTags

const val PREF_APP_LANGUAGE = "app_language"

enum class AppLocale(val code: String, val nativeName: String) {
    EN("en", "English"),
    ES("es", "Español"),
    PT("pt", "Português"),
    FR("fr", "Français"),
    DE("de", "Deutsch"),
    IT("it", "Italiano"),
    PL("pl", "Polski"),
    CS("cs", "Čeština"),
    NL("nl", "Nederlands"),
    SV("sv", "Svenska"),
    NB("nb", "Norsk"),
    FI("fi", "Suomi");

    companion object {
        fun fromDeviceCode(raw: String): AppLocale {
            val prefix = raw.trim().lowercase()
                .substringBefore('-')
                .substringBefore('_')
            return when (prefix) {
                "es" -> ES
                "pt" -> PT
                "fr" -> FR
                "de" -> DE
                "it" -> IT
                "pl" -> PL
                "cs" -> CS
                "nl" -> NL
                "sv" -> SV
                "nb", "no", "nn" -> NB
                "fi" -> FI
                else -> EN
            }
        }
    }
}

enum class AppLanguage(val storageKey: String, val locale: AppLocale?) {
    AUTO("auto", null),
    ENGLISH("en", AppLocale.EN),
    SPANISH("es", AppLocale.ES),
    PORTUGUESE("pt", AppLocale.PT),
    FRENCH("fr", AppLocale.FR),
    GERMAN("de", AppLocale.DE),
    ITALIAN("it", AppLocale.IT),
    POLISH("pl", AppLocale.PL),
    CZECH("cs", AppLocale.CS),
    DUTCH("nl", AppLocale.NL),
    SWEDISH("sv", AppLocale.SV),
    NORWEGIAN("nb", AppLocale.NB),
    FINNISH("fi", AppLocale.FI);

    fun resolve(deviceLangCode: String): AppLocale =
        locale ?: AppLocale.fromDeviceCode(deviceLangCode)

    companion object {
        fun fromStorageKey(raw: String?): AppLanguage {
            val norm = raw?.trim()?.lowercase() ?: return AUTO
            if (norm == "no" || norm == "nn") return NORWEGIAN
            return entries.firstOrNull { it.storageKey == norm } ?: AUTO
        }

        fun fromLocale(locale: AppLocale): AppLanguage =
            entries.firstOrNull { it.locale == locale } ?: AUTO
    }
}

val LocalAppLocale = staticCompositionLocalOf { AppLocale.EN }

object L10n {
    fun str(locale: AppLocale, key: String, vararg args: Any?): String {
        val raw = StringsRegistry.tableFor(locale)[key]
            ?: StringsRegistry.tableFor(AppLocale.EN)[key]
            ?: key
        if (args.isEmpty()) return raw
        var out = raw
        args.forEachIndexed { idx, arg ->
            val token = "{$idx}"
            if (out.contains(token)) {
                out = out.replace(token, arg?.toString().orEmpty())
            }
        }
        return out
    }
}

@Composable
fun t(key: String, vararg args: Any?): String = L10n.str(LocalAppLocale.current, key, *args)

fun AppTab.localizedTitle(locale: AppLocale): String = when (this) {
    AppTab.DASHBOARD -> L10n.str(locale, "tab.dashboard")
    AppTab.LOG -> L10n.str(locale, "tab.log")
    AppTab.ANALYTICS -> L10n.str(locale, "tab.analytics")
    AppTab.RANGES -> L10n.str(locale, "tab.ranges")
    AppTab.FIREARMS -> L10n.str(locale, "tab.firearms")
    AppTab.DATA -> L10n.str(locale, "tab.data")
}

fun AppTab.localizedShortTitle(locale: AppLocale): String = when (this) {
    AppTab.DASHBOARD -> L10n.str(locale, "tab.dashboard.short")
    AppTab.LOG -> L10n.str(locale, "tab.log.short")
    AppTab.ANALYTICS -> L10n.str(locale, "tab.analytics.short")
    AppTab.RANGES -> L10n.str(locale, "tab.ranges.short")
    AppTab.FIREARMS -> L10n.str(locale, "tab.firearms.short")
    AppTab.DATA -> L10n.str(locale, "tab.data.short")
}

fun SessionType.localizedLabel(locale: AppLocale): String = when (this) {
    SessionType.LIVE_FIRE -> L10n.str(locale, "session_type.live_fire")
    SessionType.DRY_FIRE -> L10n.str(locale, "session_type.dry_fire")
    SessionType.CLASS -> L10n.str(locale, "session_type.class")
    SessionType.MATCH -> L10n.str(locale, "session_type.match")
}

fun ServiceType.localizedLabel(locale: AppLocale): String = when (this) {
    ServiceType.CLEANING -> L10n.str(locale, "service_type.cleaning")
    ServiceType.LUBRICATION -> L10n.str(locale, "service_type.lubrication")
    ServiceType.PARTS_REPLACEMENT -> L10n.str(locale, "service_type.parts_replacement")
    ServiceType.OPTIC_BATTERY -> L10n.str(locale, "service_type.optic_battery")
    ServiceType.INSPECTION -> L10n.str(locale, "service_type.inspection")
}

fun FirearmType.localizedLabel(locale: AppLocale): String = when (this) {
    FirearmType.PISTOL -> L10n.str(locale, "firearm_type.pistol")
    FirearmType.RIFLE -> L10n.str(locale, "firearm_type.rifle")
    FirearmType.SHOTGUN -> L10n.str(locale, "firearm_type.shotgun")
}

fun SandboxLocationMode.localizedLabel(locale: AppLocale): String = when (this) {
    SandboxLocationMode.OFF -> L10n.str(locale, "sandbox.loc.off")
    SandboxLocationMode.FOREGROUND -> L10n.str(locale, "sandbox.loc.foreground")
    SandboxLocationMode.REAL -> L10n.str(locale, "sandbox.loc.real")
}

fun TargetPreset.localizedLabel(locale: AppLocale): String = when (this) {
    TargetPreset.SPLATTERBURST_12 -> L10n.str(locale, "target_preset.splatterburst_12")
    TargetPreset.SPLATTERBURST_8 -> L10n.str(locale, "target_preset.splatterburst_8")
    TargetPreset.SPLATTERBURST_6 -> L10n.str(locale, "target_preset.splatterburst_6")
    TargetPreset.SPLATTERBURST_4 -> L10n.str(locale, "target_preset.splatterburst_4")
    TargetPreset.SPLATTERBURST_3 -> L10n.str(locale, "target_preset.splatterburst_3")
    TargetPreset.SPLATTERBURST_2 -> L10n.str(locale, "target_preset.splatterburst_2")
    TargetPreset.B8_BULLSEYE -> L10n.str(locale, "target_preset.b8_bullseye")
    TargetPreset.USPSA_A_ZONE -> L10n.str(locale, "target_preset.uspsa_a_zone")
    TargetPreset.IDPA_SILHOUETTE -> L10n.str(locale, "target_preset.idpa_silhouette")
    TargetPreset.SIGHT_IN_GRID_1 -> L10n.str(locale, "target_preset.sight_in_grid_1")
    TargetPreset.CUSTOM -> L10n.str(locale, "target_preset.custom")
}

fun SyncStatus.localizedDisplayText(locale: AppLocale): String {
    fun queued(prefix: String): String {
        val parts = buildList {
            if (pendingSessionCount > 0) {
                val key = if (pendingSessionCount == 1) "sync.change_one" else "sync.change_many"
                add(L10n.str(locale, key, pendingSessionCount))
            } else if (hasPendingWrites) {
                add(L10n.str(locale, "sync.pending_changes"))
            }
            if (pendingPhotoCount > 0) {
                val key = if (pendingPhotoCount == 1) "sync.photo_one" else "sync.photo_many"
                add(L10n.str(locale, key, pendingPhotoCount))
            }
        }
        return if (parts.isEmpty()) prefix else "$prefix - ${parts.joinToString(", ")}"
    }
    if (isDemoMode) {
        return if (!isOnline || pendingSessionCount > 0 || pendingPhotoCount > 0) {
            queued(L10n.str(locale, "sync.demo_offline"))
        } else {
            L10n.str(locale, "sync.demo_local")
        }
    }
    return if (isSynced) {
        L10n.str(locale, "sync.synced")
    } else {
        queued(
            if (!isOnline) L10n.str(locale, "sync.offline")
            else L10n.str(locale, "sync.syncing")
        )
    }
}

fun ShooterHandedness.localizedLabel(locale: AppLocale): String = when (this) {
    ShooterHandedness.RIGHT -> L10n.str(locale, "hand.right")
    ShooterHandedness.LEFT -> L10n.str(locale, "hand.left")
}

fun ShooterHandedness.localizedShortLabel(locale: AppLocale): String = when (this) {
    ShooterHandedness.RIGHT -> L10n.str(locale, "hand.right.short")
    ShooterHandedness.LEFT -> L10n.str(locale, "hand.left.short")
}

@Composable
fun HandednessSelectorRow(
    selected: ShooterHandedness,
    onSelect: (ShooterHandedness) -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val locale = LocalAppLocale.current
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
                    text = if (compact) hand.localizedShortLabel(locale) else hand.localizedLabel(locale),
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
