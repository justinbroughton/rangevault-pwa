package com.rangevault.domain

import com.rangevault.model.Firearm
import com.rangevault.i18n.AppLocale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PartnerShopTest {

    @Test
    fun e2VaultCatalogHasVerifiedContactInfoAnd90DayTrial() {
        val shop = PartnerShopCatalog.findBundled("  e2-vault ")
        assertNotNull(shop)
        assertEquals("E2VAULT", shop.code)
        assertEquals("E2 Gun Vault", shop.name)
        assertEquals(90, shop.trialDays)
        assertEquals("https://e2gunvault.com/", shop.website)
        assertEquals("tel:+16509603006", shop.telUrl())
        assertTrue(shop.effectiveMapsUrl().orEmpty().contains("363+West+El+Camino+Real"))
    }

    @Test
    fun addDaysIsoAndDaysRemainingComputeAccurate90DayWindow() {
        val start = "2026-12-27"
        val end = PartnerShopCatalog.addDaysIso(start, 90)
        assertEquals("2027-03-27", end)
        assertEquals(91, PartnerShopCatalog.daysRemaining(start, end))
        assertEquals(1, PartnerShopCatalog.daysRemaining(end, end))
        assertEquals(0, PartnerShopCatalog.daysRemaining("2027-03-28", end))
        assertEquals(0, PartnerShopCatalog.daysRemaining(start, null))
    }

    @Test
    fun proFeatureGateGrantsProDuringActivePartnerTrialAndRespectsSimulateFreeTier() {
        val activeTrial = ProEntitlementState(
            hasActiveSubscription = false,
            isBillingConfigured = true,
            isDemoOrSandbox = false,
            isDeveloper = false,
            simulateFreeTier = false,
            partnerTrialEndsAt = "2027-03-27",
            partnerShopName = "E2 Gun Vault",
            partnerTrialDaysRemaining = 90
        )
        assertTrue(ProFeatureGate.isProEffective(activeTrial))
        assertEquals("Partner Pro (E2 Gun Vault) • 90d", ProFeatureGate.effectivePlanBadge(activeTrial, locale = AppLocale.EN))

        val expiredTrial = activeTrial.copy(partnerTrialDaysRemaining = 0)
        assertFalse(ProFeatureGate.isProEffective(expiredTrial))

        val simulatedFree = activeTrial.copy(simulateFreeTier = true)
        assertFalse(ProFeatureGate.isProEffective(simulatedFree))
    }

    @Test
    fun highestActiveMilestoneChecksOwnedActiveFirearmsAndRespectsDismissals() {
        val firearms = listOf(
            Firearm(id = "rented-1", name = "Rental", lifetimeRounds = 5000, isActive = true, isBorrowedOrRented = true),
            Firearm(id = "retired-1", name = "Retired", lifetimeRounds = 3000, isActive = false),
            Firearm(id = "owned-1", name = "Staccato", lifetimeRounds = 2600, isActive = true),
            Firearm(id = "owned-2", name = "Glock 19", lifetimeRounds = 1200, isActive = true)
        )

        val first = PartnerShopCatalog.highestActiveMilestone(firearms, emptyList())
        assertNotNull(first)
        assertEquals("owned-1:2500", first.key)
        assertEquals(2500, first.milestoneRounds)

        val second = PartnerShopCatalog.highestActiveMilestone(firearms, listOf("owned-1:2500"))
        assertNotNull(second)
        assertEquals("owned-2:1000", second.key)

        val none = PartnerShopCatalog.highestActiveMilestone(firearms, listOf("owned-1:2500", "owned-2:1000"))
        assertNull(none)
    }

    @Test
    fun activeMilestonesReturnsAllOwnedActiveFirearmsSortedDescendingAndRespectsDismissals() {
        val firearms = listOf(
            Firearm(id = "rented-1", name = "Rental", lifetimeRounds = 5000, isActive = true, isBorrowedOrRented = true),
            Firearm(id = "retired-1", name = "Retired", lifetimeRounds = 3000, isActive = false),
            Firearm(id = "owned-2", name = "Glock 19", lifetimeRounds = 1200, isActive = true),
            Firearm(id = "owned-1", name = "Staccato", lifetimeRounds = 5200, isActive = true),
            Firearm(id = "low-1", name = "New Gun", lifetimeRounds = 400, isActive = true)
        )

        val all = PartnerShopCatalog.activeMilestones(firearms, emptyList())
        assertEquals(listOf("owned-1:5000", "owned-2:1000"), all.map { it.key })

        val afterOneDismissed = PartnerShopCatalog.activeMilestones(firearms, listOf("owned-1:5000"))
        assertEquals(listOf("owned-2:1000"), afterOneDismissed.map { it.key })

        val afterBothDismissed = PartnerShopCatalog.activeMilestones(firearms, listOf("owned-1:5000", "owned-2:1000"))
        assertTrue(afterBothDismissed.isEmpty())
    }
}
