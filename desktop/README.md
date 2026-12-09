# TuTu TV for Windows

Compose for Desktop app in the same repo as the Android app. It reuses the Android app's playlist code
(`XtreamClient.kt`, `M3uParser.kt`, copied in at build time) and plays video through VLC's engine (vlcj),
which the Windows workflow bundles into the installer.

- Build & test locally: `./gradlew :desktop:test` (Linux/Mac/Windows), run: `./gradlew :desktop:run` (needs VLC installed).
- Installer: `.github/workflows/windows.yml` on a Windows runner → release `windows-v<version>-<run>` (never "latest",
  so the TV app's updater is not affected).
- Version: `desktopVersion` in `desktop/build.gradle.kts`.
- Settings and the channel list are kept in `%USERPROFILE%\.tututv`.
