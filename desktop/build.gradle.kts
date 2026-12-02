import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Enigmessage para Debian y Windows: la interfaz y lo propio del sistema; todo lo demás viene de :core

val appVersion = "1.0.1"
val jdk21 = "/usr/lib/jvm/java-21-openjdk-amd64"

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

// Bouncy Castle viene firmado: al juntarlo todo en un jar con ProGuard la firma deja de cuadrar
// y Java se niega a arrancar. Se usa una copia idéntica sin los archivos de firma.
val bouncyCastle: Configuration by configurations.creating { isTransitive = false }
val unsignedBouncyCastle = tasks.register<Jar>("unsignedBouncyCastle") {
    archiveFileName.set("bcprov-unsigned.jar")
    destinationDirectory.set(layout.buildDirectory.dir("unsigned"))
    from({ bouncyCastle.map { zipTree(it) } }) {
        exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/*.EC", "META-INF/MANIFEST.MF")
    }
}

dependencies {
    bouncyCastle(libs.bouncycastle)
    implementation(project(":core")) { exclude(group = "org.bouncycastle") }
    implementation(files(unsignedBouncyCastle))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.lazysodium.java)
    implementation(libs.jna)
    implementation(libs.sqlite.jdbc)
    implementation(libs.zxing.core)

    testImplementation(libs.junit)
    testImplementation(compose.desktop.uiTestJUnit4)
}

compose.desktop {
    application {
        mainClass = "com.enigmessage.desktop.PrincipalKt"
        javaHome = jdk21
        // SerialGC y solo el compilador C1: medido, unos 35-40 MB y 9 hilos menos que lo de serie,
        // que está pensado para servidores. Para una app de mensajería sobra.
        jvmArgs += listOf("-Xss2m", "-XX:+DisableAttachMechanism", "-XX:+UseSerialGC", "-Xms16m", "-Xmx384m", "-XX:TieredStopAtLevel=1")

        nativeDistributions {
            targetFormats(TargetFormat.Deb)
            packageName = "enigmessage"
            packageVersion = appVersion
            description = "Mensajería privada de persona a persona por Tor"
            vendor = "zil00g"
            copyright = "© 2026 zil00g"
            modules("java.sql", "jdk.unsupported", "java.naming")

            // Debian: depende del paquete tor oficial, que se actualiza con apt
            linux {
                debPackageVersion = appVersion
                iconFile.set(project.file("icons/enigmessage.png"))
                debMaintainer = "zil00g@protonmail.com"
                menuGroup = "Network;InstantMessaging;"
                appCategory = "net"
                shortcut = true
            }
        }

        buildTypes.release.proguard {
            version.set("7.10.0")
            configurationFiles.from(project.file("proguard-desktop.pro"))
            obfuscate.set(false)
            optimize.set(true)
            joinOutputJars.set(true)
        }
    }
}

// Prueba a mano contra otra instancia (ver BotInterop.kt)
tasks.register<JavaExec>("interopBot") {
    group = "verification"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.enigmessage.desktop.BotInteropKt")
    javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) })
    workingDir = projectDir
}

// .deb final: el de jpackage más la dependencia del paquete tor de Debian
tasks.register<Exec>("distDeb") {
    group = "distribution"
    dependsOn("packageReleaseDeb")
    val input = layout.buildDirectory.file("compose/binaries/main-release/deb/enigmessage_${appVersion}_amd64.deb")
    val output = layout.buildDirectory.file("dist/enigmessage_${appVersion}_amd64.deb")
    commandLine(rootProject.file("tools/finalize-deb.sh").absolutePath, input.get().asFile.absolutePath, output.get().asFile.absolutePath)
}

// Windows x64 desde Linux: el instalador (.exe), ver tools/build-windows.sh
val windowsSkiko: Configuration by configurations.creating { isTransitive = false }
dependencies {
    windowsSkiko("org.jetbrains.skiko:skiko-awt-runtime-windows-x64:0.150.2")
}

tasks.register<Exec>("distWindows") {
    group = "distribution"
    dependsOn("proguardReleaseJars")
    val script = rootProject.file("tools/build-windows.sh").absolutePath
    val jar = layout.buildDirectory.file("compose/tmp/main-release/proguard/desktop.jar").get().asFile.absolutePath
    val out = layout.buildDirectory.dir("dist").get().asFile.absolutePath
    val version = appVersion
    val skiko: FileCollection = windowsSkiko
    inputs.files(skiko)
    executable = script
    argumentProviders.add(CommandLineArgumentProvider { listOf(jar, skiko.singleFile.absolutePath, version, out) })
}
