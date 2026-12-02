plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

// Núcleo común a Android, Debian y Windows: cifrado, protocolo, red, Tor y datos.
// No depende de Android; cada plataforma aporta su libsodium, su SQLite cifrado y su forma de lanzar Tor.

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
    // lazysodium-java se publica como "Java 21+", pero aquí solo se compila contra su API
    // (en Android se usa lazysodium-android); el bytecode del núcleo sigue siendo Java 17
    disableAutoTargetJvm()
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    api(libs.kotlinx.serialization.json)
    api(libs.jtorctl)
    api(libs.bouncycastle)
    // Android usa lazysodium-android y el escritorio lazysodium-java: comparten la API de LazySodium
    compileOnly(libs.lazysodium.java)
    compileOnly(libs.jna)
    compileOnly(libs.sqlite.jdbc)

    testImplementation(libs.junit)
    testImplementation(libs.lazysodium.java)
    testImplementation(libs.jna)
    testImplementation(libs.sqlite.jdbc)
}
