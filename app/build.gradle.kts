plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

fun signingValue(name: String): String? = providers.gradleProperty(name)
    .orElse(providers.environmentVariable(name)).orNull?.takeIf { it.isNotBlank() }

val releaseCredentials = listOf(
    "BADBOUD_KEYSTORE", "BADBOUD_KEYSTORE_PASSWORD", "BADBOUD_KEY_ALIAS", "BADBOUD_KEY_PASSWORD"
).associateWith(::signingValue)

android {
    namespace = "com.kyamoun.badboud"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.kyamoun.badboud"
        minSdk = 26
        targetSdk = 37
        versionCode = 12
        versionName = "1.0.0-preview12"
    }

    if (releaseCredentials.values.all { it != null }) {
        signingConfigs {
            create("release") {
                storeFile = file(releaseCredentials.getValue("BADBOUD_KEYSTORE")!!)
                storePassword = releaseCredentials.getValue("BADBOUD_KEYSTORE_PASSWORD")
                keyAlias = releaseCredentials.getValue("BADBOUD_KEY_ALIAS")
                keyPassword = releaseCredentials.getValue("BADBOUD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.serialization.json)
    implementation(libs.coroutines.android)
    implementation(libs.biometric)
    constraints {
        implementation("androidx.fragment:fragment:1.3.6") {
            because("Activity Result permission and document launchers require Fragment 1.3 or later")
        }
    }
    implementation(libs.browser)
    implementation(libs.core.ktx)
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
}
