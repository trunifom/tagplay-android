# TagPlay Android - Native Local-First NFC Media & Action Player (Kotlin)

TagPlay Android ist die produktive native Android-App (Kotlin, Jetpack Compose, Jetpack Media3, Room, Android NFC SDK).
Sie liest NDEF- und Non-NDEF-Bestands-Tags auf 13,56 MHz (NTAG-Sticker, alte Hotelkarten, entsperrte Tonie-Figuren) rein lesend anhand der Hardware-UID, spielt lokale Medien im Hintergrund ab, startet YouTube & YouTube Music direkt per Intent und importiert JSON-v1-Backups aus tagplay-web verlustfrei.

## Dokumentationen (4 getrennte Zielgruppen)
- Fuer KI-Agenten: AGENTS.md und docs/ai-agents/README.md
- Fuer Endnutzer: docs/user/README.md
- Fuer Projektleitung: docs/project-management/README.md
- Fuer Software-Architekten: docs/architecture/README.md

## Git-Server-Repository
- GitHub: https://github.com/trunifom/tagplay-android.git (remote `origin`, Branch `main`)
- Schwesterprojekt: https://github.com/trunifom/tagplay-web.git (eigener Ordner `tagplay-web`, eigenes Repo)
- KI-Agenten committen nur lokal und pushen niemals; gepusht wird manuell (siehe docs/ai-agents/03-git-workflow.md).

## Build & Test in VS Code (aktiv seit Task P2-01)
Voraussetzungen: JDK 17+ (Compile-Ziel JVM 17), Android SDK (Platform 37.1, Build-Tools 37.0.0), adb.
```bat
gradlew.bat syncSharedConfig ktlintCheck detekt lintDebug testDebugUnitTest assembleDebug
```
```bash
./gradlew syncSharedConfig ktlintCheck detekt lintDebug testDebugUnitTest assembleDebug
```
