package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumDriver

class AnalyticsPage(
    driver: AppiumDriver,
    platform: TargetPlatform
) : BasePage(driver, platform) {

    fun waitOpen() {
        waitTag(E2eTags.ANALYTICS_METRIC_MOA, timeoutSec = 12)
    }

    fun isKpiStripVisible(): Boolean =
        isTextVisible("Best Group PR", timeoutSec = 8) ||
            isTextVisible("Mejor agrupación", timeoutSec = 2)

    fun selectMoaMetric() = tapTag(E2eTags.ANALYTICS_METRIC_MOA)
    fun selectInchesMetric() = tapTag(E2eTags.ANALYTICS_METRIC_INCHES)
    fun selectScoreMetric() = tapTag(E2eTags.ANALYTICS_METRIC_SCORE)

    fun scrollToCompositePoiCard(): Boolean =
        runCatching {
            scrollToTag(E2eTags.HAND_LEFT, timeoutSec = 12)
            true
        }.getOrDefault(false)

    fun toggleHandednessOnPoiCard() {
        scrollToTag(E2eTags.HAND_LEFT, timeoutSec = 8).click()
        scrollToTag(E2eTags.HAND_RIGHT, timeoutSec = 8).click()
    }

    fun selectYear(year: Int) {
        scrollToTag(E2eTags.analyticsYearChip(year), timeoutSec = 10).click()
        Thread.sleep(250)
    }

    fun isMonthlyBucketToggleVisible(): Boolean =
        runCatching {
            scrollToTag(E2eTags.ANALYTICS_BUCKET_TOGGLE, timeoutSec = 8)
            true
        }.getOrDefault(false)

    fun toggleMonthlyBucketing() {
        scrollToTag(E2eTags.ANALYTICS_BUCKET_TOGGLE, timeoutSec = 8).click()
        Thread.sleep(200)
    }
}
