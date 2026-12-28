plugins {
    alias(libs.plugins.kotlin.jvm)
    application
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
    implementation(project(":core"))
}

application {
    mainClass.set("de.wissensatlas.tools.MainKt")
}

// Pfade in den Befehlen beziehen sich auf den Projektordner.
tasks.named<JavaExec>("run") { workingDir = rootProject.projectDir }

/** Prüft alle Pakete unter content/ in der Reihenfolge, in der sie eingespielt würden. */
tasks.register<JavaExec>("validateContent") {
    group = "verification"
    description = "Prüft Startbestand, Beispiel-Update und Ausbaupakete."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("de.wissensatlas.tools.MainKt")
    val content = rootProject.layout.projectDirectory.dir("content")
    args("pruefen-alles", content.asFile.absolutePath)
}
