package com.rangevault.e2e.pages

import com.rangevault.e2e.config.TargetPlatform
import io.appium.java_client.AppiumDriver

class AppShellPage(
    driver: AppiumDriver,
    platform: TargetPlatform
) : BasePage(driver, platform) {

    fun openDashboard() = tapTag(E2eTags.NAV_DASHBOARD)
    fun openLog() = tapTag(E2eTags.NAV_LOG)
    fun openAnalytics() = tapTag(E2eTags.NAV_ANALYTICS)
    fun openRanges() = tapTag(E2eTags.NAV_RANGES)
    fun openFirearms() = tapTag(E2eTags.NAV_FIREARMS)
    fun openDataSettings() = tapTag(E2eTags.NAV_DATA)
    fun tapSeeAllSessionsFromHome() = scrollToTag(E2eTags.DASH_SEE_ALL_SESSIONS_BTN, timeoutSec = 10).click()

    fun openNewSessionLogger() = tapTag(E2eTags.FAB_LOG_SESSION)
    fun openDryFireTimerFromDashboard() {
        // Dry-Fire Par Timer card sits near the top of Dashboard — sweep upward directly if needed
        if (!isTagVisible(E2eTags.DASH_DRY_FIRE_TIMER_BTN, timeoutSec = 1)) {
            val maxSwipes = if (platform == TargetPlatform.ANDROID) 28 else 8
            repeat(maxSwipes) {
                if (isTagVisible(E2eTags.DASH_DRY_FIRE_TIMER_BTN, timeoutSec = 1)) return@repeat
                swipeVertical(startRatio = 0.24, endRatio = 0.80, durationMs = 260)
                Thread.sleep(90)
            }
        }
        waitTag(E2eTags.DASH_DRY_FIRE_TIMER_BTN, timeoutSec = 8).click()
    }

    fun hasSessionInLog(noteText: String): Boolean {
        if (isTextVisible(noteText, timeoutSec = 3)) return true
        if (isTagVisible(E2eTags.NAV_LOG, timeoutSec = 2)) {
            openLog()
            if (isTagVisible(E2eTags.DASH_SEARCH_INPUT, timeoutSec = 5)) {
                searchDashboardSessions(noteText)
                val found = isTextVisible(noteText, timeoutSec = 6)
                clearDashboardSearch()
                return found
            }
        }
        return runCatching { scrollToText(noteText, timeoutSec = 8); true }.getOrDefault(false)
    }

    fun openSessionDetailByNote(noteText: String) {
        var usedSearch = false
        if (!isTextVisible(noteText, timeoutSec = 2)) {
            // Home only shows Recent Sessions.take(3); on dates with seeded Demo sessions (e.g. 2027-01-02 UTC),
            // newly saved sessions can sit below the preview. Use the Log tab search deterministically.
            if (isTagVisible(E2eTags.NAV_LOG, timeoutSec = 2)) {
                openLog()
                if (isTagVisible(E2eTags.DASH_SEARCH_INPUT, timeoutSec = 6)) {
                    searchDashboardSessions(noteText)
                    hideKeyboardSafe()
                    usedSearch = true
                }
            }
        }
        val searchBottom = if (usedSearch) {
            runCatching {
                val box = waitTag(E2eTags.DASH_SEARCH_INPUT, timeoutSec = 3)
                box.rect.y + box.rect.height
            }.getOrDefault(0)
        } else {
            0
        }
        fun findCardBelowSearch(): org.openqa.selenium.WebElement? {
            return runCatching {
                driver.findElements(byTextContains(noteText))
                    .mapNotNull { el ->
                        val ok = runCatching { el.isDisplayed }.getOrDefault(false)
                        val y = if (ok) runCatching { el.rect.y }.getOrNull() else null
                        if (ok && y != null && y > searchBottom + 16) el to y else null
                    }
                    .maxByOrNull { it.second }
                    ?.first
            }.getOrNull()
        }
        var cardEl = findCardBelowSearch()
        if (cardEl == null) {
            repeat(6) {
                swipeVertical(startRatio = 0.72, endRatio = 0.30, durationMs = 300)
                Thread.sleep(200)
                cardEl = findCardBelowSearch()
                if (cardEl != null) return@repeat
            }
        }
        if (cardEl == null && !usedSearch) {
            cardEl = scrollToText(noteText, timeoutSec = 18)
        }
        Thread.sleep(250)
        // If card sits near the bottom where the "+ Log Session" FAB lives, nudge up slightly
        val winHeight = driver.manage().window().size.height
        val elY = cardEl?.let { runCatching { it.rect.y }.getOrDefault(0) } ?: 0
        if (elY > (winHeight * 0.74).toInt()) {
            swipeUpSmall()
            Thread.sleep(250)
        }
        // Retry click on the matching card strictly below the search box
        for (attempt in 1..3) {
            val clicked = runCatching {
                val target = findCardBelowSearch() ?: error("Session card '$noteText' not visible below search bar.")
                // Tap left-center of card to stay well clear of the bottom-right "+ Log Session" FAB
                val r = target.rect
                tapAt(r.x + (r.width * 0.25).toInt().coerceAtLeast(12), r.y + r.height / 2)
                true
            }.getOrDefault(false)
            if (clicked && isTagVisible(E2eTags.SESSION_DETAIL_EDIT_BTN, timeoutSec = 4)) {
                break
            }
            Thread.sleep(250)
        }
        if (!isTagVisible(E2eTags.SESSION_DETAIL_EDIT_BTN, timeoutSec = 2)) {
            runCatching { findCardBelowSearch()?.click() }
        }
        waitTag(E2eTags.SESSION_DETAIL_EDIT_BTN, timeoutSec = 10)
        Thread.sleep(300)
    }

    fun tapDetailEdit() = tapTag(E2eTags.SESSION_DETAIL_EDIT_BTN)
    fun tapDetailDelete() {
        tapTag(E2eTags.SESSION_DETAIL_DELETE_BTN)
        // Retry once if the AlertDialog entrance animation swallowed the first tap
        if (isTagVisible(E2eTags.SESSION_DETAIL_DELETE_BTN, timeoutSec = 3)) {
            tapTag(E2eTags.SESSION_DETAIL_DELETE_BTN)
        }
    }
    fun tapDetailClose() = tapTag(E2eTags.SESSION_DETAIL_CLOSE_BTN)

    private fun readElementTextFast(el: org.openqa.selenium.WebElement): String {
        runCatching { el.text }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        runCatching { el.getAttribute("label") }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        return runCatching { el.getAttribute("value") }.getOrNull().orEmpty()
    }

    fun waitSnackbarMessage(timeoutSec: Long = 5): String {
        val deadline = System.currentTimeMillis() + (timeoutSec * 1000L)
        val tagLoc = byTag(E2eTags.SNACKBAR_MESSAGE)
        val fallbacks = listOf(
            byTextContains("dry fire time"),
            byTextContains("tiro en seco")
        )
        while (System.currentTimeMillis() < deadline) {
            val tagEl = runCatching { driver.findElements(tagLoc).firstOrNull() }.getOrNull()
            if (tagEl != null) {
                val txt = readElementTextFast(tagEl)
                if (txt.isNotBlank()) return txt
            }
            for (loc in fallbacks) {
                val el = runCatching { driver.findElements(loc).firstOrNull() }.getOrNull()
                if (el != null) {
                    val txt = readElementTextFast(el)
                    if (txt.isNotBlank()) return txt
                }
            }
            Thread.sleep(100)
        }
        return waitVisible(byTextContains("dry fire time"), timeoutSec = 2).text.orEmpty()
    }

    fun tapSnackbarAction(timeoutSec: Long = 4) {
        val deadline = System.currentTimeMillis() + (timeoutSec * 1000L)
        val tagLoc = byTag(E2eTags.SNACKBAR_ACTION_BTN)
        val fallbacks = listOf(
            byExactText("Undo"),
            byExactText("Deshacer")
        )
        while (System.currentTimeMillis() < deadline) {
            val tagEl = runCatching { driver.findElements(tagLoc).firstOrNull() }.getOrNull()
            if (tagEl != null && runCatching { tagEl.click(); true }.getOrDefault(false)) {
                return
            }
            for (loc in fallbacks) {
                val el = runCatching { driver.findElements(loc).firstOrNull { it.isDisplayed } }.getOrNull()
                if (el != null && runCatching { el.click(); true }.getOrDefault(false)) {
                    return
                }
            }
            Thread.sleep(100)
        }
        tapTag(E2eTags.SNACKBAR_ACTION_BTN, timeoutSec = 2)
    }

    fun signOut() {
        tapTag(E2eTags.TOP_SIGN_OUT_BTN)
        waitTag(E2eTags.SIGN_OUT_CONFIRM_BTN, timeoutSec = 6).click()
        waitTag(E2eTags.AUTH_DEMO_BTN, timeoutSec = 15)
    }

    /** Parses the count from `Sessions (N)` / `Sesiones (N)` on Dashboard. */
    fun readDashboardSessionsCount(): Int {
        val el = scrollToTag(E2eTags.DASH_SESSIONS_HEADER, timeoutSec = 10)
        val txt = listOfNotNull(
            runCatching { el.text }.getOrNull(),
            runCatching { el.getAttribute("label") }.getOrNull(),
            runCatching { el.getAttribute("value") }.getOrNull()
        ).firstOrNull { it.isNotBlank() }.orEmpty()
        return Regex("""\((\d+)\)""").find(txt)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    fun selectDashboardYear(year: Int) {
        scrollToTag(E2eTags.dashYearChip(year), timeoutSec = 10).click()
        Thread.sleep(250)
    }

    fun selectDashboardAllYears() {
        scrollToTag(E2eTags.DASH_YEAR_ALL, timeoutSec = 10).click()
        Thread.sleep(250)
    }

    fun searchDashboardSessions(query: String) {
        val el = scrollToTag(E2eTags.DASH_SEARCH_INPUT, timeoutSec = 10)
        val winHeight = driver.manage().window().size.height
        if (el.rect.y > (winHeight * 0.62).toInt()) {
            swipeVertical(startRatio = 0.65, endRatio = 0.30, durationMs = 300)
            Thread.sleep(250)
        }
        typeIntoTag(E2eTags.DASH_SEARCH_INPUT, query)
        Thread.sleep(300)
    }

    fun clearDashboardSearch() {
        val el = runCatching { scrollToTag(E2eTags.DASH_SEARCH_CLEAR_BTN, timeoutSec = 5) }.getOrNull()
        if (el != null) {
            val winHeight = driver.manage().window().size.height
            if (el.rect.y > (winHeight * 0.68).toInt()) {
                swipeUpSmall()
                Thread.sleep(200)
            }
            waitTag(E2eTags.DASH_SEARCH_CLEAR_BTN, timeoutSec = 4).click()
            Thread.sleep(250)
        }
    }

    fun toggleDashboardMonthHeader(monthKey: String) {
        scrollToTag(E2eTags.dashMonthHeader(monthKey), timeoutSec = 10).click()
        Thread.sleep(250)
    }

    fun isDashboardLoadFullHistoryVisible(): Boolean =
        runCatching { scrollToTag(E2eTags.DASH_LOAD_FULL_HISTORY_BTN, timeoutSec = 8); true }.getOrDefault(false)

    fun tapDashboardLoadFullHistory() {
        val el = scrollToTag(E2eTags.DASH_LOAD_FULL_HISTORY_BTN, timeoutSec = 10)
        val winHeight = driver.manage().window().size.height
        if (el.rect.y > (winHeight * 0.72).toInt()) {
            swipeUpSmall()
            Thread.sleep(200)
        }
        waitTag(E2eTags.DASH_LOAD_FULL_HISTORY_BTN, timeoutSec = 6).click()
        Thread.sleep(500)
    }

    fun tapDetailInspectTarget() {
        val el = runCatching { waitVisible(byExactText("Inspect"), timeoutSec = 5) }.getOrNull()
            ?: waitVisible(byExactText("Ver"), timeoutSec = 3)
        el.click()
        Thread.sleep(400)
    }
}
