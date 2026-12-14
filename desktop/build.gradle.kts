import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.0.21"
    kotlin("plugin.serialization") version "2.0.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
    id("org.jetbrains.compose") version "1.7.3"
}

group = "com.secureauth"
version = "1.0.0"

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    implementation("org.bouncycastle:bcprov-jdk18on:1.79")
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.google.zxing:javase:3.5.3")
    implementation("net.java.dev.jna:jna-platform:5.15.0")

    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}

tasks.test {
    useJUnit()
    // ./gradlew test -Pscreenshots=<dir> renders every screen to PNG files (off-screen).
    systemProperty("screenshots", findProperty("screenshots")?.toString() ?: "")
}

compose.desktop {
    application {
        mainClass = "com.secureauth.authenticator.desktop.MainKt"
        jvmArgs += listOf("-Xmx512m")
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Deb)
            packageName = "Secure Authenticator"
            packageVersion = "1.0.0"
            description = "Offline two-factor authenticator"
            vendor = "Secure Authenticator"
            copyright = "Secure Authenticator"
            // Only the JDK modules the app needs: keeps the bundled runtime small.
            modules("java.base", "java.desktop", "java.logging", "jdk.unsupported", "java.naming")
            windows {
                menuGroup = "Secure Authenticator"
                shortcut = true
                menu = true
                perUserInstall = true
                dirChooser = true
                upgradeUuid = "6a3f9c62-6b1e-4d1f-9a87-2f1c3c5b8e41"
                iconFile.set(project.file("packaging/icon.ico"))
            }
            linux {
                iconFile.set(project.file("packaging/icon.png"))
            }
        }
        buildTypes.release.proguard { isEnabled.set(false) }
    }
}
