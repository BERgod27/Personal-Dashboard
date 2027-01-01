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
    implementation(libs.rhino)
    testImplementation(kotlin("test"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// The exercise library, the map of the world and the tutor's checks are the website's own files, so the app always has the same ones.
tasks.processResources {
    from("../../modules/workouts") { include("exercises.js", "exercise-howto.js", "exercise-names.js") }
    from("../../modules/meals") { include("food-names.js") }
    from("../../modules/news") { include("world.json") }
    from("../../js") { include("tutor-actions.js", "tutor-assistant.js") }
}

tasks.test {
    useJUnitPlatform()
    // The sync tests start the real server from this repository.
    inputs.files(fileTree("../../server") { include("*.mjs") })
}
