import java.util.Properties

// Intentionally independent of the producer's version catalog and plugin classpath.
plugins {
    id("com.android.application") version "9.1.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.20"
}

android {
    namespace = "com.tony.verification"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        minSdk = 29
        targetSdk = 37
    }
    buildFeatures { compose = true }
}

val versionFile = file("../../gradle.properties")
val coreuiProperties = Properties().apply {
    versionFile.inputStream().use { load(it) }
}

dependencies {
    implementation("com.tony.coreui:coreui:${coreuiProperties.getProperty("coreuiVersion")}")
}
