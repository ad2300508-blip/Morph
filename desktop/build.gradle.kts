import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.3.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.21"
    id("org.jetbrains.compose") version "1.10.3"
}

// MSI versions must be MAJOR.MINOR.BUILD with MAJOR > 0: CI passes 1.0.<run number>.
val appVersion = (findProperty("versionName") as String?) ?: "1.0.0"

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    // Icons stopped following the Compose version after 1.7: pinned explicitly.
    implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    implementation("org.apache.pdfbox:pdfbox:3.0.5")

    // Native Windows file dialogs (IFileOpenDialog) via nativefiledialog-extended; JAWT gives the owner HWND.
    val lwjgl = "3.4.1"
    implementation("org.lwjgl:lwjgl:$lwjgl")
    implementation("org.lwjgl:lwjgl-nfd:$lwjgl")
    implementation("org.lwjgl:lwjgl-jawt:$lwjgl")
    runtimeOnly("org.lwjgl:lwjgl:$lwjgl:natives-windows")
    runtimeOnly("org.lwjgl:lwjgl-nfd:$lwjgl:natives-windows")

    // FFmpeg (GPL build: it has the MP3 encoder) for audio compression; JavaCPP extracts ffmpeg.exe at runtime.
    implementation("org.bytedeco:ffmpeg:7.1.1-1.5.12")
    runtimeOnly("org.bytedeco:ffmpeg:7.1.1-1.5.12:windows-x86_64-gpl")
    runtimeOnly("org.bytedeco:javacpp:1.5.12:windows-x86_64")

    testImplementation("junit:junit:4.13.2")
}

tasks.test {
    useJUnit()
}

compose.desktop {
    application {
        mainClass = "com.example.desktop.MainKt"
        jvmArgs += listOf("-Dfile.encoding=UTF-8", "-Xmx2g")

        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "Morph"
            packageVersion = appVersion
            description = "Morph: converti e comprimi file"
            vendor = "Alessio Delfino"
            copyright = "© 2026 Alessio Delfino"
            includeAllModules = true

            windows {
                menuGroup = "Morph"
                menu = true
                shortcut = true
                dirChooser = true
                perUserInstall = true
                // Fixed so every new MSI upgrades the installed copy instead of adding a second one.
                upgradeUuid = "6f1c2a8e-4b7d-4e39-9c55-2d8a7b3e1f04"
            }
        }
    }
}
