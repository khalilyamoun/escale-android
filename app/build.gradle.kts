plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

fun signingValue(name: String): String? = providers.gradleProperty(name)
    .orElse(providers.environmentVariable(name)).orNull?.takeIf { it.isNotBlank() }

val releaseCredentials = listOf(
    "ESCALE_KEYSTORE", "ESCALE_KEYSTORE_PASSWORD", "ESCALE_KEY_ALIAS", "ESCALE_KEY_PASSWORD"
).associateWith(::signingValue)

val screenshots = project.hasProperty("screenshots")

android {
    namespace = "com.kyamoun.escale"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.kyamoun.escale"
        minSdk = 26
        targetSdk = 37
        versionCode = 21
        versionName = "1.1.0-preview3"
    }

    if (releaseCredentials.values.all { it != null }) {
        signingConfigs {
            create("release") {
                storeFile = file(releaseCredentials.getValue("ESCALE_KEYSTORE")!!)
                storePassword = releaseCredentials.getValue("ESCALE_KEYSTORE_PASSWORD")
                keyAlias = releaseCredentials.getValue("ESCALE_KEY_ALIAS")
                keyPassword = releaseCredentials.getValue("ESCALE_KEY_PASSWORD")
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
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    sourceSets.getByName("main").assets.srcDir(rootProject.file("third_party"))
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    // Store screenshots render the real app under Robolectric. They are heavy, so their sources and
    // dependencies exist only on request: ./gradlew testDebugUnitTest -Pscreenshots --tests '*StoreScreenshots*'
    if (screenshots) {
        sourceSets.getByName("test").java.srcDir("src/screenshotTest/java")
        sourceSets.getByName("test").kotlin.srcDir("src/screenshotTest/java")
        testOptions {
            unitTests.isIncludeAndroidResources = true
            unitTests.all { test ->
                test.systemProperty("roborazzi.test.record", "true")
                test.systemProperty("escale.screenshots.dir", rootProject.file("fastlane/metadata/android/en-US/images/phoneScreenshots").path)
            }
        }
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
    if (screenshots) {
        testImplementation(libs.robolectric)
        testImplementation(platform(libs.compose.bom))
        testImplementation(libs.compose.ui.test)
        debugImplementation(libs.compose.ui.test.manifest)
        testImplementation(libs.roborazzi)
        testImplementation(libs.androidx.test.core)
        testImplementation(libs.androidx.test.junit)
    }
    testImplementation(libs.coroutines.test)
}
