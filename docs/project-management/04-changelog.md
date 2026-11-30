# Changelog

## [Unreleased]
### Added
- **P2-02**: Kotlin-Domaenenkern implementiert (`Result<T, TagPlayError>` mit allen 26 Fehlercodes aus `schemas/errors.v1.schema.json`, 3-stufiges `ConfigRepository` inkl. `ConfigMerger`/`ConfigValidator` und Jetpack-DataStore-Adapter, `NfcTagNormalizer` inkl. `NfcV`-Byte-Inversion und 4-Byte-`08`-Random-UID-Sperre, `TagScanDebouncer`, `YouTubeUrlNormalizer`, `ActionRouter` fuer alle 10 Aktionstypen inkl. Kindermodus-Sperre, `DiagnosticLogBuffer` mit 500er-Ringpuffer & PAN-Redaktion). Alle geteilten `test-fixtures` gruen; JaCoCo-Coverage im Domaenenkern: 96,3 % Line / 91,9 % Branch.
- **P2-01**: Vollstaendiges Android-Gradle-Geruest mit Gradle 9.6.1 Wrapper, AGP 9.5.3 (Built-in Kotlin), Kotlin 2.4.21, KSP2 2.3.14, Version Catalog (`gradle/libs.versions.toml`), Compose BOM 2026.11.01 (Material 3 1.5.0), Media3 `1.12.0-rc01`, Room 2.8.5 (`app/schemas/`), DataStore 1.3.0, `kotlinx-serialization-json` 1.11.0, `ktlint` + `dev.detekt` (`config/detekt.yml`), `syncSharedConfig`-Validierungs-Task vor `preBuild`, minimaler Compose-App (`TagPlayApplication`, `MainActivity`, Adaptive Icon, Local-First Backup-Regeln), erstem JUnit-/Coroutines-Smoke-Test sowie ADR-003.
- Git-Remote origin (https://github.com/trunifom/tagplay-android.git) verknuepft; Git-Workflow dokumentiert (nur lokale Commits, niemals pushen).
- Initiales Projekt-Grundgeruest, VS-Code-Konfiguration, geteilte JSON-Schemas v1, Projekt-Settingdateien (config/*.json), Test-Fixtures und 4-Saeulen-Dokumentation.
