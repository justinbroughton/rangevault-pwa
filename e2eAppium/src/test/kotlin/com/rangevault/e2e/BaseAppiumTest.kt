package com.rangevault.e2e

import com.rangevault.e2e.config.DriverFactory
import com.rangevault.e2e.config.TestConfig
import com.rangevault.e2e.pages.AppShellPage
import com.rangevault.e2e.pages.AuthPage
import com.rangevault.e2e.pages.DataSettingsPage
import com.rangevault.e2e.pages.DryFireTimerPage
import com.rangevault.e2e.pages.FirearmsPage
import com.rangevault.e2e.pages.RangesPage
import com.rangevault.e2e.pages.SessionLoggerPage
import io.appium.java_client.AppiumDriver
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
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
    protected lateinit var firearmsPage: FirearmsPage
    protected lateinit var rangesPage: RangesPage
    protected lateinit var sessionLoggerPage: SessionLoggerPage
    protected lateinit var dryFireTimerPage: DryFireTimerPage
    protected lateinit var dataSettingsPage: DataSettingsPage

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
        firearmsPage = FirearmsPage(driver, config.platform)
        rangesPage = RangesPage(driver, config.platform)
        sessionLoggerPage = SessionLoggerPage(driver, config.platform)
        dryFireTimerPage = DryFireTimerPage(driver, config.platform)
        dataSettingsPage = DataSettingsPage(driver, config.platform)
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
