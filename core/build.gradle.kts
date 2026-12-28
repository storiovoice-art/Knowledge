plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    api(libs.kotlinx.serialization.json)
    api(libs.kotlinx.coroutines.core)
    api(libs.okhttp)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
}

tasks.test {
    // Die ausgelieferten Inhaltsdateien sind Teil der Prüfung.
    val contentDir = rootProject.layout.projectDirectory.dir("content")
    inputs.dir(contentDir)
    systemProperty("wissensatlas.content", contentDir.asFile.absolutePath)
    // Abfragen an echte Dienste nur auf ausdrücklichen Wunsch: -PechteDienste
    val live = providers.gradleProperty("echteDienste").isPresent
    systemProperty("wissensatlas.echteDienste", live)
    testLogging.showStandardStreams = live
}
