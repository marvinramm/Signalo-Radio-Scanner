import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.signalo"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.signalo"
        minSdk = 26 // Android 8
        targetSdk = 36
        versionCode = 4
        versionName = "1.3.0"
    }

    androidResources {
        // Only ship the app's own languages (drops unused library translations).
        localeFilters += listOf("en", "de", "fr", "es", "it", "nl")
        generateLocaleConfig = true // per-app language on Android 13+
    }

    signingConfigs {
        // Signing key, first match wins:
        //  1. SIGNALO_KEYSTORE_FILE & co. environment variables (GitHub Actions, from the repository secrets)
        //  2. ~/.signalo/signing.properties (the maintainer's machine, never committed)
        //  3. the shared project key from signing/ (forks and development builds)
        // Official releases are signed with the private key, so builds with the shared key can't replace them.
        create("sig") {
            val ks = System.getenv("SIGNALO_KEYSTORE_FILE")
            val local = File(System.getProperty("user.home"), ".signalo/signing.properties")
            if (!ks.isNullOrBlank()) {
                storeFile = file(ks)
                storePassword = System.getenv("SIGNALO_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("SIGNALO_KEY_ALIAS")
                keyPassword = System.getenv("SIGNALO_KEY_PASSWORD")
            } else if (local.isFile) {
                val p = Properties().apply { local.inputStream().use { load(it) } }
                storeFile = File(local.parentFile, p.getProperty("storeFile"))
                storePassword = p.getProperty("storePassword")
                keyAlias = p.getProperty("keyAlias")
                keyPassword = p.getProperty("keyPassword")
            } else {
                storeFile = rootProject.file("signing/signalo-shared.keystore")
                storePassword = "android"
                keyAlias = "signalo"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("sig")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("sig")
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

    testOptions {
        unitTests {
            isReturnDefaultValues = true
            isIncludeAndroidResources = true
            all {
                // ./gradlew :app:testDebugUnitTest -Pscreenshots renders the UI to docs/screenshots/
                it.systemProperty("roborazzi.test.record", project.hasProperty("screenshots").toString())
                it.systemProperty("signalo.screenshotDir", rootProject.file("docs/screenshots").absolutePath)
            }
        }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

// Robolectric's Android image, resolved by Gradle (cached, works behind proxies) instead of at test time.
val robolectricRuntime: Configuration by configurations.creating
val copyRobolectricRuntime by tasks.registering(Sync::class) {
    from(robolectricRuntime)
    into(layout.buildDirectory.dir("robolectric-runtime"))
}
tasks.withType<Test>().configureEach {
    dependsOn(copyRobolectricRuntime)
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", layout.buildDirectory.dir("robolectric-runtime").get().asFile.absolutePath)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    robolectricRuntime(libs.robolectric.android.all)
}
