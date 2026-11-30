# AGENTS.md - TagPlay Android (Native Kotlin)

## Auftrag
Dieses Repository implementiert App 2 (Phase 2: Tasks P2-01 bis P2-10) gemaess docs/project-management/02-aufgabenplan-wbs.md und docs/PFLICHTENHEFT.md (falls dort abgelegt) in VS Code mit Gradle-CLI als verbindlicher Pruef-Autoritaet.

## Befehle (aktiv seit P2-01)
- Gesamtpruefung: ./gradlew syncSharedConfig ktlintCheck detekt lintDebug testDebugUnitTest assembleDebug
- Coverage-Pruefung: ./gradlew createDebugUnitTestCoverageReport
- Code-Formatierung: ./gradlew ktlintFormat
- Auf Geraet installieren: ./gradlew installDebug
- Instrumentierte Tests: ./gradlew connectedDebugAndroidTest

## Unveraenderliche Regeln
1. Stack: Gradle 9.6.1 Wrapper, AGP 9.5.3 mit Built-in Kotlin (kein separates kotlin-android-Plugin), Kotlin 2.4.21, KSP2 2.3.14, `minSdk = 30`, `compileSdk = 37.1`, `targetSdk = 37`, Jetpack Compose BOM 2026.11.01 / Material 3 1.5.0 (kein Material 2), Media3 1.12.0 (`1.12.0-rc01` bis Final-Release), Room 2.8.5 (nur suspend/Flow-DAOs, `app/schemas/` in Git, kein `fallbackToDestructiveMigration()`), `kotlinx-serialization-json` 1.11.0, Jetpack DataStore 1.3.0, `ktlint` + `dev.detekt` (`config/detekt.yml`). Details: `docs/architecture/adr/ADR-003-gradle-agp-95-setup.md`.
2. NFC: enableReaderMode() nur in onResume()/onPause(); android.nfc.tech.NfcV UID zwingend byteweise invertieren (reversedArray() -> MSB-first); 4-Byte-UID mit Praefix 08 als ERR_NFC_RANDOM_UID blockieren; niemals EMV-APDUs senden.
3. Hintergrundstart: Abschaltbarer activity-alias fuer ACTION_TECH_DISCOVERED mit vier getrennten tech-list ODER-Bloecken, Android-16 isTagIntentAllowed() und Android-17 DISPATCH_NFC_MESSAGE.
4. SAF: Ordner-First (ACTION_OPEN_DOCUMENT_TREE), schnelle DocumentsContract-Abfragen statt DocumentFile, keine pauschalen Berechtigungen (READ_EXTERNAL_STORAGE/MANAGE_EXTERNAL_STORAGE/QUERY_ALL_PACKAGES).
5. Alle Fehler ueber Result<T, TagPlayError>, keine ungefangenen Exceptions, >= 90 % Coverage im Domaenenkern.
6. Nach jedem Task alle 4 Dokumentationen synchronisieren.
7. Git: Nach jedem abgeschlossenen Task bzw. sinnvollen Teilschritt lokal mit ausfuehrlicher Commit-Nachricht committen. Im lokalen VS-Code-Betrieb niemals pushen; in Cloud-Umgebungen (Antigravity) ist Pushen nach kurzer Rueckfrage / expliziter Freigabe des Nutzers erlaubt (niemals ungefragt und niemals `--force`). Details: docs/ai-agents/03-git-workflow.md.

## Git-Server-Repository
- GitHub (remote origin): https://github.com/trunifom/tagplay-android.git
- Dieses Repo gehoert ausschliesslich zu tagplay-android. Das Schwesterprojekt tagplay-web (https://github.com/trunifom/tagplay-web.git) liegt in einem separaten Ordner und darf von hier aus weder committet noch veraendert noch gepusht werden. Vor jedem Commit: pwd und git remote -v pruefen.
