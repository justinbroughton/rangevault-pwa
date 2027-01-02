package com.rangevault.e2e

import com.rangevault.e2e.config.DriverFactory
import com.rangevault.e2e.config.TestConfig
import com.rangevault.e2e.pages.AnalyticsPage
import com.rangevault.e2e.pages.AppShellPage
import com.rangevault.e2e.pages.AuthPage
import com.rangevault.e2e.pages.DataSettingsPage
import com.rangevault.e2e.pages.DryFireTimerPage
import com.rangevault.e2e.pages.E2eTags
import com.rangevault.e2e.pages.FirearmsPage
import com.rangevault.e2e.pages.PaywallPage
import com.rangevault.e2e.pages.RangesPage
import com.rangevault.e2e.pages.SessionLoggerPage
import com.rangevault.e2e.pages.TargetAnalyzerPage
import io.appium.java_client.AppiumDriver
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.extension.ExtensionContext
import org.junit.jupiter.api.extension.RegisterExtension
import org.junit.jupiter.api.extension.TestWatcher
import org.openqa.selenium.OutputType
import org.openqa.selenium.TakesScreenshot
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class BaseAppiumTest {

    protected lateinit var config: TestConfig
    protected lateinit var driver: AppiumDriver

    protected lateinit var authPage: AuthPage
    protected lateinit var shellPage: AppShellPage
    protected lateinit var analyticsPage: AnalyticsPage
    protected lateinit var firearmsPage: FirearmsPage
    protected lateinit var rangesPage: RangesPage
    protected lateinit var sessionLoggerPage: SessionLoggerPage
    protected lateinit var targetAnalyzerPage: TargetAnalyzerPage
    protected lateinit var dryFireTimerPage: DryFireTimerPage
    protected lateinit var dataSettingsPage: DataSettingsPage
    protected lateinit var paywallPage: PaywallPage

    @RegisterExtension
    @JvmField
    val screenshotOnFailure: TestWatcher = object : TestWatcher {
        override fun testFailed(context: ExtensionContext, cause: Throwable?) {
            captureScreenshot("FAIL_${context.displayName.replace(Regex("[^a-zA-Z0-9_-]"), "_")}")
        }
    }

    @BeforeAll
    fun setUpDriver() {
        config = TestConfig.load()
        driver = DriverFactory.createDriver(config)
        authPage = AuthPage(driver, config.platform)
        shellPage = AppShellPage(driver, config.platform)
        analyticsPage = AnalyticsPage(driver, config.platform)
        firearmsPage = FirearmsPage(driver, config.platform)
        rangesPage = RangesPage(driver, config.platform)
        sessionLoggerPage = SessionLoggerPage(driver, config.platform)
        targetAnalyzerPage = TargetAnalyzerPage(driver, config.platform)
        dryFireTimerPage = DryFireTimerPage(driver, config.platform)
        dataSettingsPage = DataSettingsPage(driver, config.platform)
        paywallPage = PaywallPage(driver, config.platform)
    }

    @BeforeEach
    fun recoverFromLeftoverModal() {
        if (!::shellPage.isInitialized) return
        val android = driver as? io.appium.java_client.android.AndroidDriver
        if (android != null) {
            // Dismiss Android system ANR / crash overlays (e.g. "Pixel Launcher isn't responding")
            runCatching {
                val closeAnr = android.findElements(org.openqa.selenium.By.id("android:id/aerr_close"))
                    .firstOrNull { it.isDisplayed }
                    ?: android.findElements(org.openqa.selenium.By.id("android:id/aerr_wait"))
                        .firstOrNull { it.isDisplayed }
                if (closeAnr != null) {
                    closeAnr.click()
                    Thread.sleep(400)
                }
            }
            // If a prior test failed while an OS picker (e.g. Android Photo Picker) was open, navigate back first
            repeat(2) {
                val pkg = runCatching { android.currentPackage }.getOrNull()
                if (pkg != null && pkg != config.androidAppPackage) {
                    runCatching { android.navigate().back() }
                    Thread.sleep(400)
                }
            }
            // If we landed on the launcher (e.g., transient emulator crash), bring RangeVault back to foreground
            val pkgAfterBack = runCatching { android.currentPackage }.getOrNull()
            if (pkgAfterBack != null && pkgAfterBack != config.androidAppPackage) {
                runCatching { android.activateApp(config.androidAppPackage) }
                Thread.sleep(1200)
            }
        }
        val ios = driver as? io.appium.java_client.ios.IOSDriver
        if (ios != null) {
            // Dismiss any leftover iOS SpringBoard system alert (e.g., Allow Paste) so it cannot stall subsequent tests
            runCatching {
                ios.executeScript("mobile: alert", mapOf("action" to "dismiss"))
            }
        }
        // If a prior test failed while a full-screen dialog or editor was open, dismiss it
        // cleanly back to the main shell so subsequent tests don't cascade-fail.
        repeat(4) {
            shellPage.hideKeyboardSafe()
            if (shellPage.isTagVisible(E2eTags.NAV_DASHBOARD, timeoutSec = 1) ||
                authPage.isOnAuthScreen(timeoutSec = 1)
            ) {
                return
            }
            when {
                shellPage.isTagVisible(E2eTags.SESSION_UNSAVED_DISCARD_BTN, timeoutSec = 1) ->
                    shellPage.tapTag(E2eTags.SESSION_UNSAVED_DISCARD_BTN)
                shellPage.isTagVisible(E2eTags.PARTNER_CANCEL_BTN, timeoutSec = 1) ->
                    shellPage.tapTag(E2eTags.PARTNER_CANCEL_BTN)
                shellPage.isTagVisible(E2eTags.PAYWALL_CLOSE_BTN, timeoutSec = 1) ->
                    shellPage.tapTag(E2eTags.PAYWALL_CLOSE_BTN)
                shellPage.isTagVisible(E2eTags.SETTINGS_CLOSE_BTN, timeoutSec = 1) ->
                    shellPage.tapTag(E2eTags.SETTINGS_CLOSE_BTN)
                shellPage.isTagVisible(E2eTags.TARGET_CLOSE_BTN, timeoutSec = 1) ->
                    shellPage.tapTag(E2eTags.TARGET_CLOSE_BTN)
                shellPage.isTagVisible(E2eTags.DRY_FIRE_SAFETY_CANCEL_BTN, timeoutSec = 1) ->
                    shellPage.tapTag(E2eTags.DRY_FIRE_SAFETY_CANCEL_BTN)
                shellPage.isTagVisible(E2eTags.DRY_FIRE_CLOSE_BTN, timeoutSec = 1) ->
                    shellPage.tapTag(E2eTags.DRY_FIRE_CLOSE_BTN)
                shellPage.isTagVisible(E2eTags.SESSION_CLOSE_BTN, timeoutSec = 1) ->
                    shellPage.tapTag(E2eTags.SESSION_CLOSE_BTN)
                shellPage.isTagVisible(E2eTags.SESSION_DETAIL_CLOSE_BTN, timeoutSec = 1) ->
                    shellPage.tapTag(E2eTags.SESSION_DETAIL_CLOSE_BTN)
                shellPage.isTagVisible(E2eTags.FIREARM_MAINT_DONE_BTN, timeoutSec = 1) ->
                    shellPage.tapTag(E2eTags.FIREARM_MAINT_DONE_BTN)
                shellPage.isTagVisible(E2eTags.FIREARM_CANCEL_BTN, timeoutSec = 1) ->
                    shellPage.tapTag(E2eTags.FIREARM_CANCEL_BTN)
                shellPage.isTagVisible(E2eTags.RANGE_CANCEL_BTN, timeoutSec = 1) ->
                    shellPage.tapTag(E2eTags.RANGE_CANCEL_BTN)
                else -> {
                    // Dismiss any leftover popup DropdownMenu covering dialog buttons
                    if (android != null) {
                        runCatching { android.navigate().back() }
                    } else if (ios != null) {
                        runCatching {
                            val sz = driver.manage().window().size
                            shellPage.tapAt((sz.width * 0.95).toInt(), (sz.height * 0.08).toInt())
                        }
                    }
                    Thread.sleep(300)
                }
            }
        }
    }

    @AfterAll
    fun tearDownDriver() {
        if (::driver.isInitialized) {
            runCatching { driver.quit() }
        }
    }

    protected fun captureScreenshot(name: String) {
        if (!::driver.isInitialized) return
        runCatching {
            val outDir = File(config.rootDir, "e2eAppium/screenshots").apply { mkdirs() }
            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
            val src = (driver as TakesScreenshot).getScreenshotAs(OutputType.FILE)
            val dest = File(outDir, "${stamp}_${name}.png")
            src.copyTo(dest, overwrite = true)
            println("[e2eAppium] Saved failure screenshot: ${dest.absolutePath}")
        }
    }
}
