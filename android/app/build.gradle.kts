import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// What a release needs and a public repository should not have: the website's address and the
// signing key (README.md says what goes in the file). Without it the app talks to a server on this
// computer, as the emulator sees it, and is signed with the debug key.
val release = Properties().apply {
    rootProject.file("release.properties").takeIf { it.exists() }?.inputStream()?.use(::load)
}
val hasKey = release.containsKey("storeFile")
val server = providers.gradleProperty("server").orNull ?: release.getProperty("server") ?: "http://10.0.2.2:8080"

android {
    namespace = "com.bergod27.day"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "com.bergod27.day"
        minSdk = 26
        targetSdk = 37
        versionCode = 5
        versionName = "0.4.0"
        buildConfigField("String", "SERVER", "\"$server\"")
        manifestPlaceholders["cleartext"] = server.startsWith("http://")   // only for that local server
    }

    signingConfigs {
        if (hasKey) create("release") {
            storeFile = rootProject.file(release.getProperty("storeFile"))
            storePassword = release.getProperty("storePassword")
            keyAlias = release.getProperty("keyAlias")
            keyPassword = release.getProperty("storePassword")
        }
    }

    // The tutor's engine is C++, 23 MB for each kind of processor: a release is for phones, unless it is tried in an emulator.
    buildTypes {
        debug { ndk { abiFilters += listOf("arm64-v8a", "x86_64") } }
        release {
            //noinspection ChromeOsAbiSupport
            ndk { abiFilters += providers.gradleProperty("abi").getOrElse("arm64-v8a") }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "rules.pro")
            signingConfig = signingConfigs.getByName(if (hasKey) "release" else "debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.jvmArgs("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED")   // Robolectric needs it since Java 17
            it.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
        allWarningsAsErrors = true
    }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.coroutines.android)
    implementation(libs.litertlm)

    testImplementation(testFixtures(project(":core")))
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    debugImplementation(libs.compose.ui.test.manifest)
}
