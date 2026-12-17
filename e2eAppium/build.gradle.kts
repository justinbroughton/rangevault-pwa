plugins {
    kotlin("jvm")
}

dependencies {
    testImplementation("io.appium:java-client:9.3.0")
    testImplementation("org.seleniumhq.selenium:selenium-java:4.27.0")
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

fun Test.configureE2eSystemProperties() {
    // Forward all -Drv.* system properties and -Prv.* Gradle properties into the test JVM
    System.getProperties().forEach { (k, v) ->
        val key = k.toString()
        if (key.startsWith("rv.")) {
            systemProperty(key, v.toString())
        }
    }
    providers.gradlePropertiesPrefixedBy("rv.").get().forEach { (k, v) ->
        systemProperty(k, v)
    }
    systemProperty("rv.rootDir", rootProject.projectDir.absolutePath)
    testLogging {
        events("passed", "skipped", "failed", "standardOut", "standardError")
        showStandardStreams = true
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

tasks.test {
    description = "Runs the standard RangeVault Appium E2E test suite (excludes @Tag(\"destructive\"))."
    group = "verification"
    mustRunAfter(":androidApp:assembleDebug")
    useJUnitPlatform {
        excludeTags("destructive")
    }
    configureE2eSystemProperties()
}

tasks.register<Test>("destructiveTest") {
    description = "Runs opt-in destructive Appium E2E tests (e.g. Delete Account & All Data on the dedicated test account)."
    group = "verification"
    mustRunAfter(":androidApp:assembleDebug")
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform {
        includeTags("destructive")
    }
    configureE2eSystemProperties()
}
