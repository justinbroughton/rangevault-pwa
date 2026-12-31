import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

val keystorePropsFile = file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}

val localPropsFile = rootProject.file("local.properties")
val localProps = Properties().apply {
    if (localPropsFile.exists()) {
        localPropsFile.inputStream().use { load(it) }
    }
}
val revenueCatAndroidKey = (
    System.getenv("REVENUECAT_ANDROID_API_KEY")
        ?: localProps.getProperty("revenuecat.android.apiKey")
        ?: ""
).trim()

android {
    namespace = "com.rangevault.app"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.rangevault.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 100
        versionName = "2.12.64"
        resValue("string", "revenuecat_api_key", revenueCatAndroidKey)
    }

    signingConfigs {
        if (keystorePropsFile.exists()) {
            create("release") {
                val storePath = keystoreProps.getProperty("storeFile")
                if (!storePath.isNullOrBlank()) {
                    storeFile = file(storePath)
                }
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (keystorePropsFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            applicationIdSuffix = ""
        }
    }

    buildFeatures {
        compose = true
        resValues = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(projects.composeApp)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
}

// Automatically mirror signed Play Store AAB to C:\temp on Windows after every release bundle build
tasks.matching { it.name == "bundleRelease" }.configureEach {
    doLast {
        if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) {
            val aab = layout.buildDirectory.file("outputs/bundle/release/androidApp-release.aab").get().asFile
            if (aab.exists()) {
                val destDir = file("C:/temp")
                destDir.mkdirs()
                aab.copyTo(destDir.resolve(aab.name), overwrite = true)
            }
        }
    }
}
