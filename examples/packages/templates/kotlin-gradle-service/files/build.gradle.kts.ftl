// Kotlin/JVM toolchain pinned by the ForgeX compatibility catalog (ADR-044).
plugins {
    kotlin("jvm") version "2.1.21"
    application
}

group = "${project.groupId}"
version = "${project.version}"

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.1.21")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit5:2.1.21")
    testImplementation("org.junit.jupiter:junit-jupiter:5.12.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.12.2")
}

application {
    mainClass.set("${project.packageName}.ApplicationKt")
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

tasks.test {
    useJUnitPlatform()
}