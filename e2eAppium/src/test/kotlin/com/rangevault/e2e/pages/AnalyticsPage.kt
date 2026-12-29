package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumDriver

class AnalyticsPage(
    driver: AppiumDriver,
    platform: TargetPlatform
) : BasePage(driver, platform) {

    fun waitOpen() {
        waitTag(E2eTags.ANALYTICS_MODE_TARGETS, timeoutSec = 12)
    }

    fun isProLockCardVisible(): Boolean =
        isTagVisible(E2eTags.ANALYTICS_PRO_LOCK_CARD, timeoutSec = 8) ||
            isTagVisible(E2eTags.ANALYTICS_UNLOCK_PRO_BTN, timeoutSec = 4)

    fun tapUnlockPro() {
        scrollToTag(E2eTags.ANALYTICS_UNLOCK_PRO_BTN, timeoutSec = 8).click()
        Thread.sleep(300)
    }

    fun selectTargetsMode() {
        scrollToTop()
        tapTag(E2eTags.ANALYTICS_MODE_TARGETS)
        Thread.sleep(250)
    }

    fun selectDryFireMode() {
        if (!isTagVisible(E2eTags.ANALYTICS_MODE_DRY_FIRE, timeoutSec = 1)) {
            scrollToTop()
        }
        tapTag(E2eTags.ANALYTICS_MODE_DRY_FIRE)
        Thread.sleep(300)
    }

    fun isDryFireKpiStripVisible(): Boolean =
        isTagVisible(E2eTags.ANALYTICS_DRY_FIRE_KPI_STRIP, timeoutSec = 6) ||
            isTextVisible("Best Time PR", timeoutSec = 4) ||
            isTextVisible("Mejor tiempo PR", timeoutSec = 2)

    fun isDryFireChartVisible(): Boolean =
        runCatching {
            scrollToTag(E2eTags.ANALYTICS_DRY_FIRE_CHART, timeoutSec = 8)
            true
        }.getOrDefault(false)

    fun isDryFireMonthlyBucketToggleVisible(): Boolean =
        runCatching {
            scrollToTag(E2eTags.ANALYTICS_DRY_FIRE_BUCKET_TOGGLE, timeoutSec = 8)
            true
        }.getOrDefault(false)

    fun toggleDryFireMonthlyBucketing() {
        scrollToTag(E2eTags.ANALYTICS_DRY_FIRE_BUCKET_TOGGLE, timeoutSec = 8).click()
        Thread.sleep(200)
    }

    fun selectDryFireDrill(drillName: String) {
        val tag = E2eTags.analyticsDryFireDrillChip(drillName)
        if (!isTagVisible(tag, timeoutSec = 2)) {
            scrollToTop()
        }
        scrollToTag(tag, timeoutSec = 8).click()
        Thread.sleep(250)
    }

    fun expandFirstDryFireStringAndVerifyReps(): Boolean {
        val card = scrollToTag(E2eTags.ANALYTICS_DRY_FIRE_FIRST_STRING_CARD, timeoutSec = 10)
        val winHeight = driver.manage().window().size.height
        if (card.rect.y > (winHeight * 0.72).toInt()) {
            swipeUpSmall()
            Thread.sleep(200)
        }
        waitTag(E2eTags.ANALYTICS_DRY_FIRE_FIRST_STRING_CARD, timeoutSec = 6).click()
        Thread.sleep(300)
        return isTagVisible(E2eTags.ANALYTICS_DRY_FIRE_EXPANDED_REPS, timeoutSec = 4) ||
            runCatching { scrollToTag(E2eTags.ANALYTICS_DRY_FIRE_EXPANDED_REPS, timeoutSec = 5); true }.getOrDefault(false)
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
        val tag = E2eTags.analyticsYearChip(year)
        if (!isTagVisible(tag, timeoutSec = 2)) {
            scrollToTop()
        }
        scrollToTag(tag, timeoutSec = 10).click()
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

    fun scrollFirearmChipIntoView(tag: String, maxSwipes: Int = 8): Boolean {
        if (isTagVisible(tag, timeoutSec = 2)) return true
        val anchor = waitTag(E2eTags.ANALYTICS_FIREARM_ALL, timeoutSec = 5)
        val y = anchor.rect.y + anchor.rect.height / 2
        val w = driver.manage().window().size.width
        val startX = (w * 0.82).toInt()
        val endX = (w * 0.22).toInt()
        repeat(maxSwipes) {
            val finger = org.openqa.selenium.interactions.PointerInput(
                org.openqa.selenium.interactions.PointerInput.Kind.TOUCH,
                "finger"
            )
            val seq = org.openqa.selenium.interactions.Sequence(finger, 1).apply {
                addAction(finger.createPointerMove(java.time.Duration.ZERO, org.openqa.selenium.interactions.PointerInput.Origin.viewport(), startX, y))
                addAction(finger.createPointerDown(org.openqa.selenium.interactions.PointerInput.MouseButton.LEFT.asArg()))
                addAction(finger.createPointerMove(java.time.Duration.ofMillis(280), org.openqa.selenium.interactions.PointerInput.Origin.viewport(), endX, y))
                addAction(finger.createPointerUp(org.openqa.selenium.interactions.PointerInput.MouseButton.LEFT.asArg()))
            }
            driver.perform(listOf(seq))
            Thread.sleep(200)
            if (isTagVisible(tag, timeoutSec = 1)) return true
        }
        return false
    }
}
