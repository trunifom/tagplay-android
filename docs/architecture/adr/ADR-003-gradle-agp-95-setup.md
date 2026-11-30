# ADR-003: Gradle 9.6, AGP 9.5 (Built-in Kotlin), KSP2 & syncSharedConfig

- Status: Akzeptiert
- Datum: 2026-11-30
- Kontext: TagPlay Android (Phase 2, Task P2-01) benoetigt ein reproduzierbares, VS-Code- und CLI-faehiges Android-Build-Geruest auf dem verbindlichen 2026-Stack ohne veraltete Plugins (kein `org.jetbrains.kotlin.android`, kein KAPT, kein Material 2) und mit verbindlicher Build-Zeit-Validierung der geteilten Konfigurationsdateien in `config/*.json`.

## Entscheidung
1. **Gradle & AGP**: Gradle Wrapper `9.6.1` mit Android Gradle Plugin `9.5.3` und aktiviertem Built-in Kotlin (kein separates `org.jetbrains.kotlin.android`-Plugin). Compile-Ziel ist JVM 17 (`sourceCompatibility` / `targetCompatibility` / `jvmTarget = JVM_17`), kompatibel mit JDK 17 und JDK 21.
2. **SDK & Compose**: `minSdk = 30`, `compileSdk = 37.1` (`release(37) { minorApiLevel = 1 }`), `targetSdk = 37`. Jetpack Compose BOM `2026.11.01` liefert Material 3 `1.5.0` (inkl. `TextFieldState`-APIs).
3. **Compiler, KSP2 & Persistenz**: Kotlin `2.4.21` (Compose- & Serialization-Plugin), KSP2 `2.3.14` (`com.google.devtools.ksp`), Room `2.8.5` inkl. Room Gradle Plugin mit exportiertem Schema-Verzeichnis `app/schemas/`, Jetpack DataStore `1.3.0`, `kotlinx-serialization-json` `1.11.0`.
4. **Media3**: `androidx.media3` (`media3-exoplayer`, `media3-session`, `media3-ui-compose-material3`) auf `1.12.0-rc01` (neueste verfuegbare 1.12.0-Veroeffentlichung auf Google Maven am 2026-11-30; direkter Bump auf `1.12.0` im Version Catalog sobald final veroeffentlicht).
5. **Konfigurations-Synchronisation (`syncSharedConfig`)**: Eigener Configuration-Cache-kompatibler Gradle-Task (`SyncSharedConfigTask`) in `app/build.gradle.kts`, der vor `preBuild` alle sechs Dateien in `config/` (`app.defaults.json`, `ui.themes.json`, `features.flags.json`, `nfc.profiles.json`, `env.dev.json`, `env.prod.json`) auf gueltige JSON-Syntax und Grundschema-Vertraege (u. a. `schemas/settings.v1.schema.json`) prueft und bei jedem Fehler den Build mit `GradleException` abbricht. Die kopierten Dateien unter `app/src/main/assets/config/*.json` sind per `.gitignore` ausgeschlossen, damit `config/*.json` die einzige Single Source of Truth bleibt.
6. **Qualitaets-Pipeline**: `org.jlleitschuh.gradle.ktlint` `14.2.0` (ktlint Engine `1.8.0`, `.editorconfig` mit `@Composable`-Ausnahme) und `dev.detekt` `2.0.0-alpha.7` (Gradle-9-/Kotlin-2.4-kompatibel) mit Compose-angepasster `config/detekt.yml`, ergaenzt um Android Lint (`lintDebug`) und R8-Konfiguration (`isMinifyEnabled = true`, `isShrinkResources = true`, `app/proguard-rules.pro`) fuer Release-Builds.

## Konsequenzen
- Zentrale, transparente Versionsverwaltung in `gradle/libs.versions.toml` fuer schnelle Upgrades (z. B. Media3 `1.12.0` final, Detekt `2.0.0` final).
- Invalide Projekt-Konfigurationsdateien in `config/*.json` werden bereits vor dem Kompilieren gestoppt und gelangen niemals ungeprueft ins APK.
- Durch strikte Trennung von `config/*.json` (Git-Quelle) und `app/src/main/assets/config/*.json` (Build-Artefakt) gibt es keinen Konfigurations-Drift.
