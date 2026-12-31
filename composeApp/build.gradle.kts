import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.targets.js.webpack.KotlinWebpackConfig

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        outputModuleName.set("rangevaultWasm")
        browser {
            val rootDirPath = project.rootDir.path
            val projectDirPath = project.projectDir.path
            commonWebpackConfig {
                outputFileName = "rangevault-wasm.js"
                devServer = (devServer ?: KotlinWebpackConfig.DevServer()).apply {
                    port = 8080
                    open = false
                    static(rootDirPath)
                    static(projectDirPath)
                }
            }
            testTask {
                enabled = false
            }
        }
        binaries.executable()
    }

    js {
        outputModuleName.set("rangevaultJs")
        browser {
            commonWebpackConfig {
                outputFileName = "rangevault-js.js"
                devServer = (devServer ?: KotlinWebpackConfig.DevServer()).apply {
                    port = 8081
                    open = false
                }
            }
            testTask {
                enabled = false
            }
        }
        binaries.executable()
    }

    // Native Android library target consumed by :androidApp (AGP 9 KMP architecture)
    android {
        namespace = "com.rangevault.shared"
        compileSdk {
            version = release(37) {
                minorApiLevel = 1
            }
        }
        minSdk = 26
    }

    // Native iOS targets consumed by iosApp/RangeVault.xcodeproj on macOS
    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    // JVM target used for fast commonTest unit test execution locally and in CI
    jvm("desktopTest")

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)
        }

        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }

        androidMain.dependencies {
            implementation(libs.androidx.core.ktx)
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.exifinterface)
            implementation(libs.androidx.credentials)
            implementation(libs.androidx.credentials.play.services.auth)
            implementation(libs.googleid)
            implementation(libs.play.services.location)
            implementation(libs.revenuecat.purchases)
            implementation(libs.mlkit.text.recognition)
            implementation(libs.kotlinx.coroutines.android)
            implementation(project.dependencies.platform(libs.firebase.bom))
            implementation(libs.firebase.auth)
            implementation(libs.firebase.firestore)
        }

        webMain.dependencies {
            implementation(libs.kotlinx.browser)
            implementation(npm("firebase", "11.9.1"))
            implementation(npm("pdfjs-dist", "4.10.38"))
        }

        wasmJsMain.dependencies {
            implementation(npm("firebase", "11.9.1"))
            implementation(npm("pdfjs-dist", "4.10.38"))
        }

        jsMain.dependencies {
            implementation(npm("firebase", "11.9.1"))
            implementation(npm("pdfjs-dist", "4.10.38"))
        }
    }
}

// Ensure changes to the external JS Firebase/IndexedDB & target CV bridges always invalidate Webpack up-to-date checks
tasks.withType<org.jetbrains.kotlin.gradle.targets.js.webpack.KotlinWebpack>().configureEach {
    inputs.file(layout.projectDirectory.file("src/webMain/js/rangevault-bridge.mjs"))
    inputs.file(layout.projectDirectory.file("src/webMain/js/target-analyzer.mjs"))
}

fun stampPwaBuildVersion(distDir: java.io.File) {
    // Derive a deterministic version token from the emitted .wasm filenames + build timestamp
    val wasmNames = distDir.listFiles()
        ?.filter { it.name.endsWith(".wasm") }
        ?.map { it.nameWithoutExtension }
        ?.sorted()
        ?.joinToString("-")
        .orEmpty()
    val buildVersion = if (wasmNames.isNotEmpty()) {
        "${wasmNames.take(16)}-${System.currentTimeMillis() / 1000}"
    } else {
        (System.currentTimeMillis() / 1000).toString()
    }
    listOf("index.html", "sw.js", "boot.js").forEach { name ->
        val f = distDir.resolve(name)
        if (f.exists()) {
            f.writeText(f.readText().replace("__BUILD_VERSION__", buildVersion))
        }
    }
}

// Assemble a unified distribution using WasmGC dev executable (no binaryen required) + JS production fallback
tasks.register("assemblePwaDevDist") {
    group = "distribution"
    description = "Builds wasmJs (without binaryen) and js production bundles into root dist/ for local verification."
    dependsOn("wasmJsBrowserDevelopmentExecutableDistribution", "jsBrowserDistribution")
    doLast {
        val distDir = rootProject.layout.projectDirectory.dir("dist").asFile
        distDir.deleteRecursively()
        distDir.mkdirs()

        val wasmDist = layout.buildDirectory.dir("dist/wasmJs/developmentExecutable").get().asFile
        val jsDist = layout.buildDirectory.dir("dist/js/productionExecutable").get().asFile

        if (wasmDist.exists()) {
            wasmDist.copyRecursively(distDir, overwrite = true)
        }
        if (jsDist.exists()) {
            val jsFallbackDir = distDir.resolve("js-fallback")
            jsFallbackDir.mkdirs()
            jsDist.listFiles()?.forEach { file ->
                if (file.name.endsWith(".js") || file.name.endsWith(".wasm") || file.name.endsWith(".mjs") || file.name.endsWith(".map")) {
                    file.copyTo(jsFallbackDir.resolve(file.name), overwrite = true)
                }
            }
        }
        val exampleCfg = rootProject.file("firebase-config.example.js")
        if (exampleCfg.exists()) {
            exampleCfg.copyTo(distDir.resolve("firebase-config.example.js"), overwrite = true)
        }
        val localCfg = rootProject.file("firebase-config.js")
        if (localCfg.exists()) {
            localCfg.copyTo(distDir.resolve("firebase-config.js"), overwrite = true)
        } else if (exampleCfg.exists()) {
            exampleCfg.copyTo(distDir.resolve("firebase-config.js"), overwrite = true)
        }
        stampPwaBuildVersion(distDir)
    }
}

// Assemble a unified Firebase Hosting distribution containing both WasmGC primary bundle and JS fallback
tasks.register("assemblePwaDist") {
    group = "distribution"
    description = "Builds both wasmJs and js production bundles into root dist/ for Firebase Hosting."
    dependsOn("wasmJsBrowserDistribution", "jsBrowserDistribution")
    doLast {
        val distDir = rootProject.layout.projectDirectory.dir("dist").asFile
        distDir.deleteRecursively()
        distDir.mkdirs()

        val wasmDist = layout.buildDirectory.dir("dist/wasmJs/productionExecutable").get().asFile
        val jsDist = layout.buildDirectory.dir("dist/js/productionExecutable").get().asFile

        if (wasmDist.exists()) {
            wasmDist.copyRecursively(distDir, overwrite = true)
        }
        if (jsDist.exists()) {
            val jsFallbackDir = distDir.resolve("js-fallback")
            jsFallbackDir.mkdirs()
            jsDist.listFiles()?.forEach { file ->
                if (file.name.endsWith(".js") || file.name.endsWith(".wasm") || file.name.endsWith(".mjs") || file.name.endsWith(".map")) {
                    file.copyTo(jsFallbackDir.resolve(file.name), overwrite = true)
                }
            }
        }
        val exampleCfg = rootProject.file("firebase-config.example.js")
        if (exampleCfg.exists()) {
            exampleCfg.copyTo(distDir.resolve("firebase-config.example.js"), overwrite = true)
        }
        val localCfg = rootProject.file("firebase-config.js")
        if (localCfg.exists()) {
            localCfg.copyTo(distDir.resolve("firebase-config.js"), overwrite = true)
        } else if (exampleCfg.exists()) {
            exampleCfg.copyTo(distDir.resolve("firebase-config.js"), overwrite = true)
        }
        stampPwaBuildVersion(distDir)
    }
}
