package com.rangevault.e2e.config

import java.io.File
import java.util.Properties

enum class TargetPlatform {
    ANDROID,
    IOS
}

enum class AuthMode {
    GOOGLE,
    DEMO
}

data class TestConfig(
    val rootDir: File,
    val platform: TargetPlatform,
    val appiumUrl: String,
    val authMode: AuthMode,
    val testEmail: String,
    val noReset: Boolean,
    val androidUdid: String,
    val androidDeviceName: String,
    val androidAppPackage: String,
    val androidAppActivity: String,
    val androidAppPath: String,
    val iosUdid: String,
    val iosDeviceName: String,
    val iosPlatformVersion: String,
    val iosBundleId: String,
    val iosAppPath: String,
    val iosXcodeOrgId: String,
    val iosXcodeSigningId: String
) {
    val resolvedAndroidApk: File?
        get() {
            val explicit = androidAppPath.trim().takeIf { it.isNotEmpty() }?.let { File(it) }
            if (explicit != null && explicit.exists()) return explicit
            val debugApk = File(rootDir, "androidApp/build/outputs/apk/debug/androidApp-debug.apk")
            if (debugApk.exists()) return debugApk
            val releaseApk = File(rootDir, "androidApp/build/outputs/apk/release/androidApp-release.apk")
            if (releaseApk.exists()) return releaseApk
            return null
        }

    companion object {
        fun load(): TestConfig {
            val rootPath = System.getProperty("rv.rootDir")
                ?: File(".").canonicalFile.let { cur ->
                    if (File(cur, "settings.gradle.kts").exists()) cur.absolutePath
                    else cur.parentFile?.absolutePath ?: cur.absolutePath
                }
            val rootDir = File(rootPath)
            val props = Properties()
            val localFile = File(rootDir, "e2eAppium/local-test.properties")
            if (localFile.exists()) {
                localFile.inputStream().use { props.load(it) }
            }

            fun get(propKey: String, envKey: String, defaultValue: String = ""): String {
                val sys = System.getProperty("rv.$propKey")?.trim()
                if (!sys.isNullOrEmpty()) return sys
                val env = System.getenv(envKey)?.trim()
                if (!env.isNullOrEmpty()) return env
                val fileVal = props.getProperty(propKey)?.trim()
                if (!fileVal.isNullOrEmpty()) return fileVal
                return defaultValue
            }

            val platformStr = get("platform", "RV_PLATFORM", "android").lowercase()
            val platform = if (platformStr == "ios") TargetPlatform.IOS else TargetPlatform.ANDROID

            val authStr = get("authMode", "RV_AUTH_MODE", "google").lowercase()
            val authMode = if (authStr == "demo") AuthMode.DEMO else AuthMode.GOOGLE

            return TestConfig(
                rootDir = rootDir,
                platform = platform,
                appiumUrl = get("appiumUrl", "RV_APPIUM_URL", "http://127.0.0.1:4723"),
                authMode = authMode,
                testEmail = get("testEmail", "RV_TEST_EMAIL", ""),
                noReset = get("noReset", "RV_NO_RESET", "false").equals("true", ignoreCase = true),
                androidUdid = get("android.udid", "RV_ANDROID_UDID", ""),
                androidDeviceName = get("android.deviceName", "RV_ANDROID_DEVICE_NAME", "Android"),
                androidAppPackage = get("android.appPackage", "RV_ANDROID_APP_PACKAGE", "com.rangevault.app"),
                androidAppActivity = get("android.appActivity", "RV_ANDROID_APP_ACTIVITY", "com.rangevault.app.MainActivity"),
                androidAppPath = get("android.appPath", "RV_ANDROID_APP_PATH", ""),
                iosUdid = get("ios.udid", "RV_IOS_UDID", ""),
                iosDeviceName = get("ios.deviceName", "RV_IOS_DEVICE_NAME", "iPhone"),
                iosPlatformVersion = get("ios.platformVersion", "RV_IOS_PLATFORM_VERSION", ""),
                iosBundleId = get("ios.bundleId", "RV_IOS_BUNDLE_ID", "com.justinbroughton.rangevault"),
                iosAppPath = get("ios.appPath", "RV_IOS_APP_PATH", ""),
                iosXcodeOrgId = get("ios.xcodeOrgId", "RV_IOS_XCODE_ORG_ID", "T7664329JJ"),
                iosXcodeSigningId = get("ios.xcodeSigningId", "RV_IOS_XCODE_SIGNING_ID", "Apple Development")
            )
        }
    }
}
