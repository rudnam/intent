import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.roborazzi)
}

// The Android runtime Robolectric draws the screenshot tests on: the one for @Config(sdk = [36]).
val robolectricSdk: Configuration by configurations.creating { isTransitive = false }
val robolectricJars = tasks.register<Sync>("robolectricJars") {
    from(robolectricSdk)
    into(layout.buildDirectory.dir("robolectric-sdk"))
}

android {
    namespace = "com.rudnam.morning"
    compileSdk = 37

    defaultConfig {
        // Permanent once the app is on Google Play.
        applicationId = "com.rudnam.morning"
        minSdk = 29
        targetSdk = 36
        versionCode = (System.getenv("INTENT_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("INTENT_VERSION_NAME") ?: "1.0"
    }

    buildFeatures {
        compose = true
    }

    signingConfigs {
        create("release") {
            val ks = rootProject.file("keystore/intent.jks")
            if (ks.exists()) {
                storeFile = ks
                storePassword = System.getenv("INTENT_KEYSTORE_PASSWORD")
                keyAlias = "morning"
                keyPassword = System.getenv("INTENT_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (rootProject.file("keystore/intent.jks").exists()) signingConfig = signingConfigs.getByName("release")
        }
    }

    testOptions {
        // Screenshot tests (ScreensTest) draw the real screens on the JVM with Robolectric:
        // ./gradlew recordRoborazziDebug writes them to app/build/outputs/roborazzi.
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.dependsOn(robolectricJars)
            // On JDK 17+ Robolectric reaches into OpenJDK internals: the flags its setup page lists.
            it.jvmArgs(
                "--add-opens=java.base/java.lang=ALL-UNNAMED",
                "--add-opens=java.base/java.util=ALL-UNNAMED",
                "--add-opens=java.base/java.io=ALL-UNNAMED",
                "--add-opens=java.base/java.net=ALL-UNNAMED",
                "--add-opens=java.base/java.security=ALL-UNNAMED",
                "--add-opens=java.base/java.text=ALL-UNNAMED",
                "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED",
                "--add-opens=java.desktop/java.awt.font=ALL-UNNAMED",
            )
            it.systemProperty("robolectric.offline", "true")
            it.systemProperty("robolectric.dependency.dir", layout.buildDirectory.dir("robolectric-sdk").get().asFile.absolutePath)
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_21) }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.work.runtime)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.play.app.update)
    implementation(libs.androidx.fragment.ktx)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    robolectricSdk("org.robolectric:android-all-instrumented:16-robolectric-13921718-i7")
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
