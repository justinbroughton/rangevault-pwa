import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootPlugin
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsRootPlugin

plugins {
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidKotlinMultiplatformLibrary) apply false
    alias(libs.plugins.googleServices) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
}

// Allow using preinstalled system Node.js (e.g., on managed macOS machines where downloaded binaries are blocked)
val useSystemNode = providers.gradleProperty("rangevault.useSystemNode")
    .map { it.toBoolean() }
    .orElse(false)

if (useSystemNode.get()) {
    plugins.withType<NodeJsRootPlugin> {
        extensions.configure<NodeJsEnvSpec> {
            download.set(false)
        }
    }
    plugins.withType<WasmNodeJsRootPlugin> {
        extensions.configure<WasmNodeJsEnvSpec> {
            download.set(false)
        }
    }
}
