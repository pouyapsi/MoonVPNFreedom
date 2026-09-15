import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val moonGateBuildStamp = providers.provider {
    LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
}

android {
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
        ndk { abiFilters += setOf("arm64-v8a") }

        versionCode =
            providers.environmentVariable("MOONVPN_VERSION_CODE")
                .orNull?.toIntOrNull() ?: 1
        versionName =
            providers.environmentVariable("MOONVPN_VERSION_NAME")
                .orNull ?: "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }

        release {
            isDebuggable = false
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
    }

    lint {
        disable += "NullSafeMutableLiveData"
        abortOnError = false
    }
}

androidComponents {
    onVariants { variant ->
        variant.outputs.forEach { output ->
            output.outputFileName.set(
                "MoonGate-${variant.name}-v${output.versionName.get()}-" +
                    "${output.versionCode.get()}-${moonGateBuildStamp.get()}.apk"
            )
        }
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
    implementation(files("libs/libXray-v26.7.28-arm64.aar"))

    testImplementation(libs.junit)
    testImplementation("org.json:json:20250517")

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)

    androidTestImplementation(
        libs.androidx.compose.ui.test.junit4
    )

}
