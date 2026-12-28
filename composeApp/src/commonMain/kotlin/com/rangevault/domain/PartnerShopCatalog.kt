package com.rangevault.domain

import com.rangevault.model.Firearm
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable

@Serializable
data class PartnerShop(
    val code: String = "",
    val name: String = "",
    val city: String = "",
    val tagline: String = "",
    val phone: String? = null,
    val address: String? = null,
    val website: String? = null,
    val mapsUrl: String? = null,
    val trialDays: Int = 90,
    val active: Boolean = true
) {
    fun telUrl(): String? {
        val digits = phone?.filter { it.isDigit() }.orEmpty()
        if (digits.isEmpty()) return null
        val normalized = if (digits.length == 10) "+1$digits" else if (phone!!.trim().startsWith("+")) "+$digits" else digits
        return "tel:$normalized"
    }

    fun effectiveMapsUrl(): String? {
        mapsUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val query = listOfNotNull(name.takeIf { it.isNotBlank() }, address?.takeIf { it.isNotBlank() })
            .joinToString(" ")
            .trim()
        if (query.isEmpty()) return null
        return "https://www.google.com/maps/search/?api=1&query=${query.replace(Regex("\\s+"), "+")}"
    }
}

@Serializable
data class PartnerShopPreference(
    val preferredShop: PartnerShop? = null,
    val partnerTrialCode: String? = null,
    val partnerTrialActivatedAt: String? = null,
    val partnerTrialEndsAt: String? = null,
    val dismissedMilestones: List<String> = emptyList()
)

data class GunsmithMilestoneAlert(
    val firearm: Firearm,
    val milestoneRounds: Int,
    val key: String
)

object PartnerShopCatalog {

    val MILESTONE_THRESHOLDS: List<Int> = listOf(1000, 2500, 5000, 7500, 10000)

    val E2_GUN_VAULT = PartnerShop(
        code = "E2VAULT",
        name = "E2 Gun Vault",
        city = "Mountain View, CA",
        tagline = "Gunsmithing • Deep Cleaning • Optic & Sight Installs • Ammo",
        phone = "(650) 960-3006",
        address = "363 West El Camino Real, Mountain View, CA 94040",
        website = "https://e2gunvault.com/",
        mapsUrl = "https://www.google.com/maps/search/?api=1&query=E2+Gun+Vault+363+West+El+Camino+Real+Mountain+View+CA+94040",
        trialDays = 90,
        active = true
    )

    private val bundledShops: Map<String, PartnerShop> = listOf(E2_GUN_VAULT).associateBy { it.code }

    fun normalizeCode(raw: String): String =
        raw.trim().uppercase().filter { it.isLetterOrDigit() }

    fun findBundled(rawCode: String): PartnerShop? {
        val code = normalizeCode(rawCode)
        if (code.isEmpty()) return null
        return bundledShops[code]
    }

    fun addDaysIso(isoDate: String, days: Int): String {
        val base = runCatching { LocalDate.parse(isoDate.trim()) }.getOrNull() ?: return isoDate.trim()
        return base.plus(days, DateTimeUnit.DAY).toString()
    }

    fun daysRemaining(todayIso: String, endsAtIso: String?): Int {
        if (endsAtIso.isNullOrBlank()) return 0
        val today = runCatching { LocalDate.parse(todayIso.trim()) }.getOrNull() ?: return 0
        val end = runCatching { LocalDate.parse(endsAtIso.trim()) }.getOrNull() ?: return 0
        val diff = (end.toEpochDays() - today.toEpochDays()).toInt()
        return if (diff >= 0) diff + 1 else 0
    }

    fun activeMilestones(
        firearms: List<Firearm>,
        dismissedKeys: List<String>
    ): List<GunsmithMilestoneAlert> {
        val dismissed = dismissedKeys.toSet()
        return firearms
            .filter { it.isActive && !it.isBorrowedOrRented }
            .sortedByDescending { it.lifetimeRounds }
            .mapNotNull { gun ->
                val highestCrossed = MILESTONE_THRESHOLDS
                    .filter { gun.lifetimeRounds >= it }
                    .maxOrNull() ?: return@mapNotNull null
                val key = "${gun.id}:$highestCrossed"
                if (key in dismissed) null else GunsmithMilestoneAlert(gun, highestCrossed, key)
            }
    }

    fun highestActiveMilestone(
        firearms: List<Firearm>,
        dismissedKeys: List<String>
    ): GunsmithMilestoneAlert? = activeMilestones(firearms, dismissedKeys).firstOrNull()
}
