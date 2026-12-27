plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    id("maven-publish")
}

group = "com.tony.coreui"
version = providers.gradleProperty("coreuiVersion").get()

android {
    namespace = "com.tony.coreui"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        minSdk = 29

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    resourcePrefix = "coreui_"

    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    api(libs.androidx.lifecycle.viewmodel.ktx)
    api(libs.coroutines.android)
    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui)
    api(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    api(libs.androidx.navigation.compose)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

afterEvaluate {
    publishing {
        publications {
            register<MavenPublication>("release") {
                groupId = project.group.toString()
                artifactId = "coreui"
                version = project.version.toString()
                pom {
                    name.set("CoreUI")
                    description.set("Android presentation state, Compose screens and navigation")
                    url.set("https://github.com/androidexpert35/CoreUI")
                    licenses {
                        license {
                            name.set("MIT License")
                            url.set("https://opensource.org/license/mit")
                        }
                    }
                    developers {
                        developer {
                            id.set("androidexpert35")
                            name.set("Tony")
                        }
                    }
                    scm {
                        connection.set("scm:git:https://github.com/androidexpert35/CoreUI.git")
                        url.set("https://github.com/androidexpert35/CoreUI")
                    }
                }

                from(components["release"])
            }
        }

        repositories {
            maven {
                name = "Verification"
                url = rootProject.layout.buildDirectory.dir("verification-repo").get().asFile.toURI()
            }
            maven {
                name = "GitHubPackages"
                url = uri("https://maven.pkg.github.com/androidexpert35/CoreUI")
                credentials {
                    username = System.getenv("GITHUB_ACTOR")
                        ?: project.findProperty("gpr.user")?.toString()

                    password = System.getenv("GITHUB_TOKEN")
                        ?: project.findProperty("gpr.key")?.toString()
                }
            }
        }
    }
}
