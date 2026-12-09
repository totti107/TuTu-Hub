import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.compose")
}

/** Windows app version (MAJOR.MINOR.BUILD, numbers only — the installer needs that). */
val desktopVersion = "1.0.0"

// The playlist code is shared with the Android app: copied in at build time, so the Android app is untouched.
val sharedSrc = layout.buildDirectory.dir("shared-src")
val syncShared = tasks.register<Sync>("syncShared") {
    from("../app/src/main/java") {
        include("com/arena/tv/data/XtreamClient.kt", "com/arena/tv/data/M3uParser.kt")
    }
    into(sharedSrc)
}
kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    sourceSets["main"].kotlin.srcDir(sharedSrc)
}
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
tasks.named("compileKotlin") { dependsOn(syncShared) }

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // Video: VLC's engine (bundled with the Windows installer).
    implementation("uk.co.caprica:vlcj:4.8.3")
    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}

compose.desktop {
    application {
        mainClass = "tv.tutu.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi)
            packageName = "TuTu TV"
            packageVersion = desktopVersion
            description = "TuTu TV for Windows"
            vendor = "TuTu"
            // resources/windows/vlc (VLC's engine) is added by the Windows build before packaging.
            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))
            modules("jdk.unsupported", "java.naming", "java.management", "java.net.http")
            windows {
                menu = true
                menuGroup = "TuTu TV"
                shortcut = true
                perUserInstall = true
                dirChooser = false
                upgradeUuid = "22b27b40-e4e6-4afb-bd00-19c5cc1de68d"
            }
        }
    }
}
