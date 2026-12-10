plugins {
    `java-library`
}

repositories {
    google()
    mavenCentral()
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(17))
    }
}

dependencies {
    // Artifact transform implementations only need Gradle's own API plus ASM.
    implementation(gradleApi())
    implementation("org.ow2.asm:asm:9.7.1")
}
