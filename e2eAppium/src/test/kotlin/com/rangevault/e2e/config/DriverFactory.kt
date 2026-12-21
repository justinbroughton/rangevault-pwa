package com.rangevault.e2e.config

import io.appium.java_client.AppiumClientConfig
import io.appium.java_client.AppiumDriver
import io.appium.java_client.android.AndroidDriver
import io.appium.java_client.android.options.UiAutomator2Options
import io.appium.java_client.ios.IOSDriver
import io.appium.java_client.ios.options.XCUITestOptions
import java.net.URI
import java.time.Duration

object DriverFactory {

    fun createDriver(config: TestConfig): AppiumDriver {
        val serverUrl = URI.create(config.appiumUrl).toURL()
        return when (config.platform) {
            TargetPlatform.ANDROID -> createAndroidDriver(serverUrl, config)
            TargetPlatform.IOS -> createIosDriver(serverUrl, config)
        }
    }

    private fun createAndroidDriver(serverUrl: java.net.URL, config: TestConfig): AndroidDriver {
        val options = UiAutomator2Options()
            .setPlatformName("Android")
            .setAutomationName("UiAutomator2")
            .setDeviceName(config.androidDeviceName)
            .setAppPackage(config.androidAppPackage)
            .setAppActivity(config.androidAppActivity)
            .setAutoGrantPermissions(true)
            .setNoReset(config.noReset)
            .setNewCommandTimeout(Duration.ofSeconds(120))
            .amend("appium:disableIdLocatorAutocompletion", true)
            .amend("appium:androidInstallTimeout", 180_000)
            .amend("appium:enforceAppInstall", System.getProperty("rv.reinstall")?.equals("true", ignoreCase = true) == true)

        if (config.androidUdid.isNotBlank()) {
            options.setUdid(config.androidUdid)
        }
        val apk = config.resolvedAndroidApk
        if (apk != null) {
            options.setApp(apk.absolutePath)
        }
        return AndroidDriver(serverUrl, options)
    }

    private fun createIosDriver(serverUrl: java.net.URL, config: TestConfig): IOSDriver {
        val isHeadlessCi = System.getProperty("rv.ios.headless")?.equals("true", ignoreCase = true) == true ||
            System.getenv("CI")?.equals("true", ignoreCase = true) == true
        val options = XCUITestOptions()
            .setPlatformName("iOS")
            .setAutomationName("XCUITest")
            .setDeviceName(config.iosDeviceName)
            .setBundleId(config.iosBundleId)
            .setNoReset(config.noReset)
            .setNewCommandTimeout(Duration.ofSeconds(120))
            .amend("appium:autoAcceptAlerts", false)
            .amend("appium:isHeadless", isHeadlessCi)
            .amend("appium:simulatorStartupTimeout", 300_000)
            .amend("appium:wdaLaunchTimeout", 180_000)
            .amend("appium:wdaConnectionTimeout", 180_000)
            .amend("appium:wdaStartupRetries", 3)
            .amend("appium:wdaStartupRetryInterval", 10_000)
            .amend("appium:processArguments", mapOf("args" to listOf("-rvDebugAudioReplay")))

        if (config.iosUdid.isNotBlank()) {
            options.setUdid(config.iosUdid)
        }
        if (config.iosPlatformVersion.isNotBlank()) {
            options.setPlatformVersion(config.iosPlatformVersion)
        }
        if (config.iosAppPath.isNotBlank()) {
            options.setApp(config.iosAppPath)
        }
        if (config.iosXcodeOrgId.isNotBlank()) {
            options.amend("appium:xcodeOrgId", config.iosXcodeOrgId)
            options.amend("appium:xcodeSigningId", config.iosXcodeSigningId)
        }
        val clientConfig = AppiumClientConfig.defaultConfig()
            .baseUrl(serverUrl)
            .connectionTimeout(Duration.ofMinutes(2))
            .readTimeout(Duration.ofMinutes(12))
        return IOSDriver(clientConfig, options)
    }
}
