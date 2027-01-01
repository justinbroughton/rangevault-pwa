package com.rangevault.domain

import com.rangevault.i18n.L10n
import com.rangevault.i18n.AppLocale
import com.rangevault.model.Session
import kotlinx.serialization.Serializable

const val FREE_TARGET_ANALYSIS_LIMIT = 3
const val FREE_AI_AMMO_SCAN_LIMIT = 3
const val REVENUECAT_PRO_ENTITLEMENT_ID = "pro"
const val PRODUCT_ID_ANNUAL = "rangevault_pro_annual"
const val PRODUCT_ID_MONTHLY = "rangevault_pro_monthly"
const val PRODUCT_ID_LIFETIME = "rangevault_pro_lifetime"

@Serializable
enum class ProPlanType {
    ANNUAL,
    MONTHLY,
    LIFETIME
}

enum class PaywallTrigger {
    TARGET_ANALYZER,
    ANALYTICS,
    AUTO_GEOFENCING,
    CSV_IMPORT,
    AI_AMMO_SCAN,
    UPGRADE_BUTTON
}

@Serializable
data class PaywallPackage(
    val id: String,
    val planType: ProPlanType,
    val priceString: String,
    val billingPeriodLabel: String = "",
    val hasFreeTrial: Boolean = false,
    val trialLabel: String? = null,
    val badgeText: String? = null
)

@Serializable
data class EntitlementSnapshot(
    val isActive: Boolean = false,
    val activePlanLabel: String? = null,
    val expirationIso: String? = null,
    val managementUrl: String? = null
)

data class ProEntitlementState(
    val hasActiveSubscription: Boolean = false,
    val isBillingConfigured: Boolean = false,
    val isDemoOrSandbox: Boolean = false,
    val isDeveloper: Boolean = false,
    val simulateFreeTier: Boolean = false,
    val activePlanLabel: String? = null,
    val expirationIso: String? = null,
    val managementUrl: String? = null,
    val partnerTrialEndsAt: String? = null,
    val partnerShopName: String? = null,
    val partnerTrialDaysRemaining: Int = 0,
    val analyzedTargetCount: Int = 0,
    val freeTargetLimit: Int = FREE_TARGET_ANALYSIS_LIMIT,
    val aiAmmoScansUsed: Int = 0,
    val freeAiAmmoScanLimit: Int = FREE_AI_AMMO_SCAN_LIMIT,
    val packages: List<PaywallPackage> = ProFeatureGate.defaultFallbackPackages(AppLocale.EN),
    val isLoadingOfferings: Boolean = false,
    val isPurchasing: Boolean = false,
    val errorMessage: String? = null
) {
    val isPro: Boolean
        get() = ProFeatureGate.isProEffective(this)

    val remainingFreeTargets: Int
        get() = ProFeatureGate.remainingFreeTargetAnalyses(this)

    val canAnalyzeNewTarget: Boolean
        get() = ProFeatureGate.canAnalyzeNewTarget(this)

    val remainingFreeAiScans: Int
        get() = ProFeatureGate.remainingFreeAiAmmoScans(this)

    val canUseAiAmmoScan: Boolean
        get() = ProFeatureGate.canUseAiAmmoScan(this)

    val canUseAnalytics: Boolean
        get() = ProFeatureGate.canUseAnalytics(this)

    val canUseAutoGeofencing: Boolean
        get() = ProFeatureGate.canUseAutoGeofencing(this)

    val canUseCsvImport: Boolean
        get() = ProFeatureGate.canUseCsvImport(this)
}

object ProFeatureGate {

    /**
     * Resolves effective Pro access:
     * - Explicit `simulateFreeTier` (Developer/Demo paywall preview) ALWAYS forces Free tier so every gate is testable.
     * - Otherwise active RevenueCat subscription, Developer override, Demo/Sandbox exploration,
     *   or pre-key builds where billing isn't configured yet unlock Pro cleanly.
     */
    fun isProEffective(state: ProEntitlementState): Boolean {
        if (state.simulateFreeTier) return false
        return state.hasActiveSubscription ||
            state.partnerTrialDaysRemaining > 0 ||
            state.isDeveloper ||
            state.isDemoOrSandbox ||
            !state.isBillingConfigured
    }

    fun effectivePlanBadge(state: ProEntitlementState, locale: AppLocale): String? {
        if (state.hasActiveSubscription) return state.activePlanLabel
        if (state.partnerTrialDaysRemaining > 0) {
            val shop = state.partnerShopName?.takeIf { it.isNotBlank() } ?: L10n.str(locale, "pro.shop")
            return L10n.str(locale, "pro.partner_pro_d", shop, state.partnerTrialDaysRemaining)
        }
        return state.activePlanLabel
    }

    fun countAnalyzedTargets(sessions: List<Session>): Int =
        sessions.sumOf { s -> s.photos.count { it.analysis != null } }

    fun remainingFreeTargetAnalyses(state: ProEntitlementState): Int =
        (state.freeTargetLimit - state.analyzedTargetCount).coerceAtLeast(0)

    fun canAnalyzeNewTarget(state: ProEntitlementState): Boolean =
        isProEffective(state) || state.analyzedTargetCount < state.freeTargetLimit

    fun remainingFreeAiAmmoScans(state: ProEntitlementState): Int =
        (state.freeAiAmmoScanLimit - state.aiAmmoScansUsed).coerceAtLeast(0)

    fun canUseAiAmmoScan(state: ProEntitlementState): Boolean =
        isProEffective(state) || state.aiAmmoScansUsed < state.freeAiAmmoScanLimit

    fun canUseAnalytics(state: ProEntitlementState): Boolean = isProEffective(state)

    fun canUseAutoGeofencing(state: ProEntitlementState): Boolean = isProEffective(state)

    // CSV bulk import & export are always free so shooters can bring their history in easily.
    fun canUseCsvImport(state: ProEntitlementState): Boolean = true

    fun defaultFallbackPackages(locale: AppLocale): List<PaywallPackage> = listOf(
        PaywallPackage(
            id = PRODUCT_ID_ANNUAL,
            planType = ProPlanType.ANNUAL,
            priceString = "$19.99",
            billingPeriodLabel = L10n.str(locale, "pro.year"),
            hasFreeTrial = true,
            trialLabel = L10n.str(locale, "pro.14_day_free_trial"),
            badgeText = L10n.str(locale, "pro.best_value_save_44")
        ),
        PaywallPackage(
            id = PRODUCT_ID_MONTHLY,
            planType = ProPlanType.MONTHLY,
            priceString = "$2.99",
            billingPeriodLabel = L10n.str(locale, "pro.month"),
            hasFreeTrial = false,
            trialLabel = null,
            badgeText = null
        ),
        PaywallPackage(
            id = PRODUCT_ID_LIFETIME,
            planType = ProPlanType.LIFETIME,
            priceString = "$49.99",
            billingPeriodLabel = L10n.str(locale, "pro.one_time"),
            hasFreeTrial = false,
            trialLabel = null,
            badgeText = L10n.str(locale, "pro.no_subscription")
        )
    )
}
