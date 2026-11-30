# Aufgabenplan (WBS) - Phase 2: TagPlay Android

| Task-ID | Aufgabe | Status | Abnahmekriterium |
| --- | --- | --- | --- |
| P2-01 | Android-Gradle-Geruest (AGP 9.5, Built-in Kotlin, KSP2, Catalog) & syncSharedConfig | Abgeschlossen | gradlew syncSharedConfig ktlintCheck detekt assembleDebug gruen |
| P2-02 | Kotlin-Domaenenkern (NfcTagNormalizer inkl. NfcV-Inversion, Debounce, ConfigRepository) | Abgeschlossen | Alle test-fixtures bestanden, >= 90 % Coverage |
| P2-03 | Room-DB, Schema-Export, BackupManager (JSON v1) & 3-Stufen-RelinkEngine | Abgeschlossen | MigrationTestHelper & Cross-App-Import-Test gruen |
| P2-04 | Native NFC-Schicht (ReaderMode, TagRemovalMonitor, Alias, Android 16/17, Simulator) | Abgeschlossen | Unit-/Robolectric-Tests inkl. 08-Block & Rotationsschutz gruen |
| P2-05 | SAF-Ordnerindexer (ACTION_OPEN_DOCUMENT_TREE, DocumentsContract, < 512 Guard) | Abgeschlossen | Cursor-Mock- & SecurityException-Tests gruen |
| P2-06 | Jetpack Media3 (MediaSessionService, ExoPlayer, Resume, Sleep-Timer, PiP) | Abgeschlossen | Unit-/Turbine-Tests fuer Playback & Fehlerpfade gruen |
| P2-07 | YouTube/YT-Music-Intents (queries), OEmbedClient & ACTION_SEND Share Target | Abgeschlossen | Mock-HTTP- & EXTRA_STREAM-Tests gruen |
| P2-08 | Compose-UI 1: Theme-Engine, Einfacher Kindermodus (>= 64-80 dp), Parental Gate, LockTask | Abgeschlossen | Compose UI-Tests fuer Touch-Targets & Sperre gruen |
| P2-09 | Compose-UI 2: Erweiterter 4-Tab-Modus, Media3-UI, Settings-GUI, Inspektor & Hilfe | Abgeschlossen | Compose UI-Tests fuer Flows & Fehlerbanner gruen |
| P2-10 | GitHub Actions (R8-APK), Obtainium/Limited-Distribution, 5-Tag-Abnahme & Doku-Sync | Umgesetzt (CI/R8/Doku gruen; 5-Tag-Realgeraete-Check bereit) | Signierte Release-APK auf Realgeraet abgenommen (siehe `05-abnahmeprotokoll-5-tags.md`) |
