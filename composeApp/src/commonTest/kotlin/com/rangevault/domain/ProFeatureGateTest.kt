package com.rangevault.domain

import com.rangevault.model.Session
import com.rangevault.model.SessionPhoto
import com.rangevault.model.TargetAnalysis
import com.rangevault.i18n.AppLocale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProFeatureGateTest {

    @Test
    fun freeTierEnforcesThreeTargetLimitAndLocksProFeatures() {
        val freeWith0 = ProEntitlementState(
            hasActiveSubscription = false,
            isBillingConfigured = true,
            isDemoOrSandbox = false,
            isDeveloper = false,
            analyzedTargetCount = 0
        )
        assertFalse(freeWith0.isPro)
        assertEquals(3, freeWith0.remainingFreeTargets)
        assertTrue(freeWith0.canAnalyzeNewTarget)
        assertFalse(freeWith0.canUseAnalytics)
        assertFalse(freeWith0.canUseAutoGeofencing)
        assertTrue(freeWith0.canUseCsvImport)

        val freeWith2 = freeWith0.copy(analyzedTargetCount = 2)
        assertEquals(1, freeWith2.remainingFreeTargets)
        assertTrue(freeWith2.canAnalyzeNewTarget)

        val freeWith3 = freeWith0.copy(analyzedTargetCount = 3)
        assertEquals(0, freeWith3.remainingFreeTargets)
        assertFalse(freeWith3.canAnalyzeNewTarget)
    }

    @Test
    fun activeSubscriptionUnlocksAllProFeatures() {
        val pro = ProEntitlementState(
            hasActiveSubscription = true,
            isBillingConfigured = true,
            isDemoOrSandbox = false,
            isDeveloper = false,
            analyzedTargetCount = 50
        )
        assertTrue(pro.isPro)
        assertTrue(pro.canAnalyzeNewTarget)
        assertTrue(pro.canUseAnalytics)
        assertTrue(pro.canUseAutoGeofencing)
        assertTrue(pro.canUseCsvImport)
    }

    @Test
    fun simulateFreeTierOverridesDemoAndDeveloperAccessForPaywallTesting() {
        val simulated = ProEntitlementState(
            hasActiveSubscription = false,
            isBillingConfigured = false,
            isDemoOrSandbox = true,
            isDeveloper = true,
            simulateFreeTier = true,
            analyzedTargetCount = 4
        )
        assertFalse(simulated.isPro)
        assertFalse(simulated.canAnalyzeNewTarget)
        assertFalse(simulated.canUseAnalytics)
        assertFalse(simulated.canUseAutoGeofencing)
        assertTrue(simulated.canUseCsvImport)
    }

    @Test
    fun countAnalyzedTargetsCountsOnlyPhotosWithAnalysis() {
        val sessions = listOf(
            Session(
                id = "s1",
                photos = listOf(
                    SessionPhoto(photoId = "p1", analysis = TargetAnalysis()),
                    SessionPhoto(photoId = "p2", analysis = null)
                )
            ),
            Session(
                id = "s2",
                photos = listOf(
                    SessionPhoto(photoId = "p3", analysis = TargetAnalysis()),
                    SessionPhoto(photoId = "p4", analysis = TargetAnalysis())
                )
            )
        )
        assertEquals(3, ProFeatureGate.countAnalyzedTargets(sessions))
    }

    @Test
    fun defaultFallbackPackagesExposeAnnualMonthlyAndLifetimePlans() {
        val en = ProFeatureGate.defaultFallbackPackages(locale = AppLocale.EN)
        assertEquals(listOf(ProPlanType.ANNUAL, ProPlanType.MONTHLY, ProPlanType.LIFETIME), en.map { it.planType })
        assertTrue(en.first().hasFreeTrial)
        assertEquals("$19.99", en[0].priceString)
        assertEquals("$2.99", en[1].priceString)
        assertEquals("$49.99", en[2].priceString)

        val es = ProFeatureGate.defaultFallbackPackages(locale = AppLocale.ES)
        assertEquals(3, es.size)
        assertTrue(es[0].trialLabel.orEmpty().contains("Prueba gratis", ignoreCase = true))
    }
}
