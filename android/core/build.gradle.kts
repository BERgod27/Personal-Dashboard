import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-test-fixtures`
}

kotlin {
    compilerOptions {
        // Java 11's library is what every supported Android version has, so nothing newer slips in.
        jvmTarget = JvmTarget.JVM_11
        freeCompilerArgs.add("-Xjdk-release=11")
        allWarningsAsErrors = true
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

dependencies {
    api(libs.coroutines.core)
    api(libs.serialization.json)
    testImplementation(kotlin("test"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The exercise library is the website's own file, so the app always has the same one.
tasks.processResources {
    from("../../modules/workouts") { include("exercises.js", "exercise-howto.js") }
}

tasks.test {
    useJUnitPlatform()
    // The sync tests start the real server from this repository.
    inputs.files(fileTree("../../server") { include("*.mjs") })
}
