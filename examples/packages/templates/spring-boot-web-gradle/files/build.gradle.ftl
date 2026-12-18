plugins {
    id 'java'
    id 'org.springframework.boot' version '${springBootVersion}'
}

group = '${project.groupId}'
version = '${project.version}'

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(${javaVersion})
    }
}

repositories {
    mavenCentral()
}

dependencies {
    // FORGEX_DEPENDENCIES
}

tasks.withType(Test).configureEach {
    useJUnitPlatform()
}
