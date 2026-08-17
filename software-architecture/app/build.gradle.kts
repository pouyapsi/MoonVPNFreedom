plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

import java.util.Properties
import java.security.MessageDigest

android {
    val localProperties = Properties().apply {
        val file = rootProject.file("local.properties")
        if (file.isFile) {
            file.inputStream().use(::load)
        }
    }
    val ownerPlusCode =
        localProperties.getProperty("moonvpn.ownerPlusCode")
            ?.takeIf { it.matches(Regex("\\d{24}")) }
            ?: ""
    val ownerPlusCodeHash = if (ownerPlusCode.isEmpty()) "" else
        MessageDigest.getInstance("SHA-256")
            .digest(ownerPlusCode.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    val releaseStoreFile = providers.environmentVariable("MOONVPN_KEYSTORE_FILE")
    val releaseStorePassword = providers.environmentVariable("MOONVPN_KEYSTORE_PASSWORD")
    val releaseKeyAlias = providers.environmentVariable("MOONVPN_KEY_ALIAS")
    val releaseKeyPassword = providers.environmentVariable("MOONVPN_KEY_PASSWORD")
    val releaseSigningAvailable =
        listOf(
            releaseStoreFile,
            releaseStorePassword,
            releaseKeyAlias,
            releaseKeyPassword
        ).all { it.isPresent }

packaging {
    resources {
        excludes += "/META-INF/DEPENDENCIES"
        excludes += "/META-INF/LICENSE"
        excludes += "/META-INF/LICENSE.txt"
        excludes += "/META-INF/NOTICE"
        excludes += "/META-INF/NOTICE.txt"
    }
}
    namespace = "com.moonvpn.freedom"

    compileSdk = 36

    defaultConfig {
        applicationId = "com.moonvpn.freedom"
        // BlueStacks Nougat/Marshmallow instances and older test devices.
        minSdk = 23
        targetSdk = 36

        versionCode =
            providers.environmentVariable("MOONVPN_VERSION_CODE")
                .orNull?.toIntOrNull() ?: 1
        versionName =
            providers.environmentVariable("MOONVPN_VERSION_NAME")
                .orNull ?: "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters.addAll(setOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64"))
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            buildConfigField("String", "OWNER_PLUS_CODE_SHA256", "\"$ownerPlusCodeHash\"")
        }

        release {
            isDebuggable = false
            buildConfigField("String", "OWNER_PLUS_CODE_SHA256", "\"\"")
            isMinifyEnabled = true
            isShrinkResources = true
            if (releaseSigningAvailable) {
                signingConfig = signingConfigs.create("moonVpnRelease") {
                    storeFile = file(releaseStoreFile.get())
                    storePassword = releaseStorePassword.get()
                    keyAlias = releaseKeyAlias.get()
                    keyPassword = releaseKeyPassword.get()
                }
            }

            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        disable += "NullSafeMutableLiveData"
        abortOnError = false
    }
}

dependencies {

    implementation(platform(libs.androidx.compose.bom))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)

    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)

    // Stable versions compatible with current Kotlin + AGP
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    // SSH Client
    implementation("com.github.mwiede:jsch:0.2.20")

    testImplementation(libs.junit)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)

    androidTestImplementation(
        libs.androidx.compose.ui.test.junit4
    )

    debugImplementation(
        libs.androidx.compose.ui.tooling
    )

    debugImplementation(
        libs.androidx.compose.ui.test.manifest
    )
}
