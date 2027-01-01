import java.util.Properties

// Release signing reads keystore.properties at the repo root (gitignored, never committed).
// Without that file, release builds are simply left unsigned.
val keystoreProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.gurnoor.orbit"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.gurnoor.orbit"
        minSdk = 29
        targetSdk = 37
        versionCode = 8
        versionName = "3.3.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    // Instrumented tests target Orbit dev (com.gurnoor.orbit.dev), never the real app.
    testBuildType = "dev"

    signingConfigs {
        if (!keystoreProps.isEmpty) create("release") {
            storeFile = file(keystoreProps.getProperty("storeFile"))
            storePassword = keystoreProps.getProperty("storePassword")
            keyAlias = keystoreProps.getProperty("keyAlias")
            keyPassword = keystoreProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        // A side-by-side copy for seeded screenshots and experiments; never touches the real app's data.
        create("dev") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".dev"
            matchingFallbacks += listOf("debug")
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            // R8 over the whole app: 40 MB → 7 MB and about a third off cold start. Don't limit it with
            // packageScope: with only some packages optimised, kotlin.sequences crashed (IllegalAccessError).
            optimization { enable = true }
        }
        // The release build under Orbit dev's id, to test and measure what users really get.
        create("devRelease") {
            initWith(getByName("release"))
            applicationIdSuffix = ".dev"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
        // Same but with readable names: scripts/make-profile.sh records the baseline profile from it.
        create("devProfile") {
            initWith(getByName("devRelease"))
            optimization { enable = false }
            matchingFallbacks += listOf("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    sourceSets {
        // Room schemas are assets for MigrationTestHelper.
        getByName("androidTest").assets.directories.add("$projectDir/schemas")
        // Orbit dev's name and shortcuts.
        getByName("devRelease").res.directories.add("$projectDir/src/dev/res")
        getByName("devProfile").res.directories.add("$projectDir/src/dev/res")
    }
    lint {
        // Calls missing on Android 10–13 must never reach a release again.
        fatal += "NewApi"
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

ksp {
    // Room writes its schema here so migrations can be checked later.
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.health.connect)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    // Compose brings an older one that can't start on Android 17.
    androidTestImplementation(libs.androidx.espresso.core)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    // Instrumented tests run against the dev build type (testBuildType = "dev").
    "devImplementation"(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
