plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "tv.aniwaves.app"
    compileSdk = 35

    defaultConfig {
        // The package name devices and stores see. Code stays in the tv.aniwaves.app namespace.
        applicationId = "tv.cometapp.moe"
        // Fire OS 6 (Fire TV Stick 2nd gen and newer) is API 25.
        minSdk = 25
        targetSdk = 35
        // The release workflow passes these from the git tag (v1.2.3 → 1.2.3 / 10203).
        versionCode = providers.gradleProperty("versionCode").getOrElse("1").toInt()
        versionName = providers.gradleProperty("versionName").getOrElse("0.1.0")

        // Serve the catalog endpoints on the device from aniwaves.tv HTML (data/site/) until the
        // backend ships /api/tv/v1. Turn off with -PlocalBackend=false.
        val localBackend = providers.gradleProperty("localBackend").getOrElse("true").toBoolean()
        buildConfigField("boolean", "LOCAL_BACKEND", "$localBackend")
    }

    // Release signing comes from ~/.gradle/gradle.properties so no key material is in the repo:
    // cometTvReleaseStoreFile, cometTvReleaseStorePassword, cometTvReleaseKeyAlias,
    // cometTvReleaseKeyPassword. Without them the release build is produced unsigned.
    val releaseSigning = listOf("cometTvReleaseStoreFile", "cometTvReleaseStorePassword", "cometTvReleaseKeyAlias", "cometTvReleaseKeyPassword")
        .map { providers.gradleProperty(it).orNull }
    signingConfigs {
        if (releaseSigning.all { !it.isNullOrBlank() }) {
            create("release") {
                storeFile = file(releaseSigning[0]!!)
                storePassword = releaseSigning[1]
                keyAlias = releaseSigning[2]
                keyPassword = releaseSigning[3]
            }
        }
    }

    buildTypes {
        debug {
            val apiBaseUrl = providers.gradleProperty("apiBaseUrl").getOrElse("http://10.0.2.2:4010/")
            buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
        }
        release {
            buildConfigField("String", "API_BASE_URL", "\"https://aniwaves.tv/api/tv/v1/\"")
            // R8 (full mode): shrink, optimize and obfuscate code, then drop unused resources.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.tv.material)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.ui)

    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    implementation(libs.jsoup)
    implementation(libs.androidx.webkit)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
}
