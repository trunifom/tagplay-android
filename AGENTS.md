# AGENTS.md - TagPlay Android (Native Kotlin)

## Auftrag
Dieses Repository implementiert App 2 (Phase 2: Tasks P2-01 bis P2-10) gemaess docs/project-management/02-aufgabenplan-wbs.md und docs/PFLICHTENHEFT.md (falls dort abgelegt) in VS Code mit Gradle-CLI als verbindlicher Pruef-Autoritaet.

## Befehle (ab P2-01 aktiv)
- Gesamtpruefung: ./gradlew syncSharedConfig ktlintCheck detekt lintDebug testDebugUnitTest assembleDebug
- Auf Geraet installieren: ./gradlew installDebug
- Instrumentierte Tests: ./gradlew connectedDebugAndroidTest

## Unveraenderliche Regeln
1. Stack: AGP 9.5.x mit Built-in Kotlin (kein separates kotlin-android-Plugin), Kotlin 2.4.20+, KSP2, Jetpack Compose / Material 3 (kein Material 2), Media3 1.12.0, Room 2.8.5 (nur suspend/Flow-DAOs, schemas/ in Git, kein fallbackToDestructiveMigration()), kotlinx.serialization, Jetpack DataStore.
2. NFC: enableReaderMode() nur in onResume()/onPause(); android.nfc.tech.NfcV UID zwingend byteweise invertieren (reversedArray() -> MSB-first); 4-Byte-UID mit Praefix 08 als ERR_NFC_RANDOM_UID blockieren; niemals EMV-APDUs senden.
3. Hintergrundstart: Abschaltbarer activity-alias fuer ACTION_TECH_DISCOVERED mit vier getrennten tech-list ODER-Bloecken, Android-16 isTagIntentAllowed() und Android-17 DISPATCH_NFC_MESSAGE.
4. SAF: Ordner-First (ACTION_OPEN_DOCUMENT_TREE), schnelle DocumentsContract-Abfragen statt DocumentFile, keine pauschalen Berechtigungen (READ_EXTERNAL_STORAGE/MANAGE_EXTERNAL_STORAGE/QUERY_ALL_PACKAGES).
5. Alle Fehler ueber Result<T, TagPlayError>, keine ungefangenen Exceptions, >= 90 % Coverage im Domaenenkern.
6. Nach jedem Task alle 4 Dokumentationen synchronisieren.
7. Git: Niemals pushen (kein git push, auch nicht mit --force oder ueber Tools/API) - ausschliesslich lokal committen (nach jedem abgeschlossenen Task bzw. sinnvollen Teilschritt). Pushen macht immer der Mensch. Details: docs/ai-agents/03-git-workflow.md.

## Git-Server-Repository
- GitHub (remote origin): https://github.com/trunifom/tagplay-android.git
- Dieses Repo gehoert ausschliesslich zu tagplay-android. Das Schwesterprojekt tagplay-web (https://github.com/trunifom/tagplay-web.git) liegt in einem separaten Ordner und darf von hier aus weder committet noch veraendert noch gepusht werden. Vor jedem Commit: pwd und git remote -v pruefen.
