# TagPlay Android – Native Local-First NFC Media & Action Player

[![Android CI & Release (R8 APK)](https://github.com/trunifom/tagplay-android/actions/workflows/android-ci.yml/badge.svg)](https://github.com/trunifom/tagplay-android/actions/workflows/android-ci.yml)

**TagPlay Android** ist eine produktive, native **Local-First Android-App** in 100 % Kotlin (Jetpack Compose, Jetpack Media3, Room, Android NFC SDK), die Alltags-NFC-Tags auf 13,56 MHz (NTAG-Sticker, alte Hotelkarten, entsperrte Tonie-Figuren) **rein lesend** anhand der Hardware-UID als Medien- und Aktions-Trigger nutzt – ohne Cloud-Zwang, ohne Tracking und mit verlustfreiem JSON-v1-Austausch zur Web-App (`tagplay-web`).

---

## Highlights & Kernfunktionen

| Bereich | Umsetzung |
| --- | --- |
| **Rein lesendes NFC (13,56 MHz)** | `NfcAdapter.enableReaderMode()` strikt in `onResume()`/`onPause()`, automatische ISO-15693-(`NfcV`)-Byte-Inversion (`reversedArray()` → MSB-first `uid:E00403...`), abschaltbarer Hintergrund-Schnellstart (`NfcBackgroundLaunchAlias`, Android 16 `isTagIntentAllowed()`, Android 17 `DISPATCH_NFC_MESSAGE` & `onTagLost`), Rotationsschutz & Debug-Tag-Simulator. |
| **Kartenschutz & Datenschutz** | Striktes EMV-APDU-Verbot (niemals `SELECT PPSE` / `GPO` / `READ RECORD`, niemals PAN lesen/speichern). 4-Byte-Zufalls-UIDs mit Präfix `08` werden als `ERR_NFC_RANDOM_UID` blockiert; legitime 7-Byte-UIDs beginnend mit `08` bleiben erlaubt. |
| **Dual-UX (Kindermodus + Profi-Modus)** | **Einfacher Kindermodus**: ≥ 64–80 dp Touch-Targets, Single-Tap-Kacheln, Krabblermodus (`lockButtonsMode`), kindgerechte Fehlerkarte ohne Fachjargon/UIDs, Lautstärke-Obergrenze, Screen Pinning & Parental Gate (Rechenaufgabe, 3s-Halten, lokal gesalzene SHA-256-PIN, Admin-NFC-Karte).<br>**Erweiterter 4-Tab-Modus**: Start/Scan + MiniController + Simulator, Bibliothek mit `TextFieldState`-Suche + Filter + Re-Link-Banner + interaktivem **Tag-Zuordnungs- & Bearbeitungs-Dialog**, Tag-Inspektor (Raw/MSB/LSB, Tech-List) + Tonie-Hilfe + Verlauf sowie vollständige **3-Stufen-Settings-GUI**. |
| **Ordner-First-SAF & Cross-App-Migration** | `ACTION_OPEN_DOCUMENT_TREE` + direkte `DocumentsContract`-Abfragen (kein langsames `DocumentFile`), `< 512`-Persisted-Grant-Guard, Samsung-SAF-Fehlererkennung, JSON-v1-Export/Import + automatisches 3-Stufen-Re-Linking inkl. interaktivem **Kandidaten-Bestätigungs-Dialog** (`RelinkConfirmationDialog`), Backup-Erinnerung, Merge/Replace-Import-Modus sowie `x / 512` SAF-Freigabezähler inkl. Ordner-Neuindexierung & -Entfernung. |
| **Jetpack Media3 Wiedergabe** | `TagPlayPlaybackService` (`MediaSessionService`), `ExoPlayer` mit AudioFocus, `BecomingNoisy` & WakeLock, Hörspiel-Fortsetzung (`resumePlayback`) in Room, konfigurierbarer Sleep-Timer (inkl. `finishCurrentTrack`), Video-PiP sowie Vollbild-Player (`NowPlayingSheet`) mit Video-Surface, Seek-Slider, Sleep-Timer-Picker (5–60 Min), Wiedergabegeschwindigkeit (`0.75x–1.5x`) und Kapitelliste. |
| **YouTube, YT Music & Share Target** | `<queries>` strikt nur für YouTube & YT Music, URL-Normalisierung (`?si=`-Stripping, Schema-Whitelist), `&playnext=1` / `watch?v=&list=` + Browser-Fallback, non-blocking **oEmbed-Titelabruf direkt im Zuordnungs-Dialog** (`music.youtube.com`-Rewrite) sowie Android `ACTION_SEND` Share Target. |
| **Typisiertes Error-Handling & Live-Diagnose** | Alle fehlbaren Operationen liefern `Result<T, TagPlayError>` über alle 26 Fehlercodes (`schemas/errors.v1.schema.json`); `TagPlayErrorUiMapper` liefert verständliche deutsche Hinweise, und der integrierte **Diagnose-Log-Viewer** (`DiagnosticsLogDialog`) erlaubt Filterung, Leeren und Export direkt in der App. |

---

## NFC-Hardware-Kompatibilität (13,56 MHz)

| Tag-Typ | Unterstützung | Besonderheiten |
| --- | --- | --- |
| **NTAG213 / 215 / 216 Sticker** | Vollständig (Vorder- & Hintergrund) | 7-Byte-UID (`uid:04...`); nicht direkt auf Metall kleben (Anti-Metall-Sticker nutzen). |
| **Tonie-Figuren (ICODE SLIX-L / `NfcV`)** | Vollständig (entsperrt) | Automatische LSB→MSB-Inversion (`uid:E00403...`). Bei aktivem Privacy Mode Klopfmethode (`< 0,5 s` auf Toniebox) nutzen. |
| **Alte Hotelkarten (MIFARE Classic/Ultralight/DESFire)** | Vollständig (13,56 MHz) | Rein lesend per Chip-UID ohne Schreibzugriff. Alte 125-kHz-Karten werden von Smartphones hardwareseitig nicht unterstützt. |
| **EMV-Kredit- / Bankkarten (4-Byte `08...`)** | Bewusst blockiert (`ERR_NFC_RANDOM_UID`) | Wechseln bei jedem Scan die Zufalls-UID; striktes EMV-APDU-Verbot schützt Karten vor ATC-Überlauf. |
| **7-Byte-UID mit Präfix `08`** | Vollständig erlaubt | Wird exakt anhand der Byte-Länge von 4-Byte-Random-UIDs unterschieden. |

---

## Technologie-Stack (Stand Ende 2026)

- **Sprache & Build**: 100 % Kotlin `2.4.21`, Gradle Wrapper `9.6.1`, AGP `9.5.3` mit **Built-in Kotlin** (kein separates `kotlin-android`-Plugin), KSP2 `2.3.14` (kein KAPT), zentraler Version Catalog ([`gradle/libs.versions.toml`](gradle/libs.versions.toml)).
- **Android SDK**: `minSdk = 30` (Android 11), `compileSdk = 37.1`, `targetSdk = 37` (Android 17).
- **UI**: Jetpack Compose BOM `2026.11.01` / Material 3 `1.5.0` (`TextFieldState`, `rememberSliderState`, dynamische Themes aus [`config/ui.themes.json`](config/ui.themes.json), Android 12+ Dynamic Color; kein Material 2).
- **Medien & Daten**: Jetpack Media3 `1.12.0-rc01`, Room `2.8.5` (reine `suspend`/`Flow`-DAOs, exportiertes Schema in [`app/schemas/`](app/schemas/), kein `fallbackToDestructiveMigration()`), Jetpack DataStore `1.3.0`, `kotlinx-serialization-json` `1.11.0`.
- **Qualitätssicherung**: `syncSharedConfig` vor jedem `preBuild`, `ktlint` `14.2.0` (Engine `1.8.0`), `dev.detekt` `2.0.0-alpha.7` ([`config/detekt.yml`](config/detekt.yml)), Android Lint (`0` Findings), JaCoCo-Coverage (**97,70 % Line / 91,16 % Branch** im Domänenkern), R8-Release-Build (**4,5 MB** Release-APK).

---

## Architektur auf einen Blick

```mermaid
flowchart LR
    NFC["NFC Hardware (13,56 MHz)<br/>ReaderMode + Background Alias"] --> NORM["NfcTagNormalizer<br/>(NfcV LSB->MSB, 08-Block)"]
    SHARE["Android ACTION_SEND<br/>Share Target"] --> CTRL["MainActivityController"]
    NORM --> CTRL
    CFG["3-Tier ConfigRepository<br/>config/*.json + DataStore"] --> CTRL
    CTRL --> ROUTER["ActionRouter<br/>(10 Aktionstypen + Kindermodus)"]
    ROUTER --> MEDIA["Jetpack Media3<br/>TagPlayPlaybackService + Resume"]
    ROUTER --> YT["YouTube / YT Music<br/>Intents + OEmbedClient"]
    SAF["SAF Ordner-First<br/>DocumentsContract Indexer"] --> DB["Room 2.8.5 DB<br/>+ JSON v1 Backup & Re-Link"]
    DB --> CTRL
    CTRL --> UI["Jetpack Compose Material 3<br/>Kindermodus & 4-Tab Profi-Modus"]
```

---

## Dreistufiges Dual-Konfigurationssystem (Code + Live-GUI)

Alle anpassbaren Parameter entstehen per deterministischem Deep-Merge ([`ADR-002`](docs/architecture/adr/ADR-002-dual-configuration.md)):

1. **Projekt-Defaults im Code**: [`config/app.defaults.json`](config/app.defaults.json), [`config/ui.themes.json`](config/ui.themes.json), [`config/features.flags.json`](config/features.flags.json), [`config/nfc.profiles.json`](config/nfc.profiles.json) (vor jedem Build durch `syncSharedConfig` validiert).
2. **Umgebungs-Overrides**: [`config/env.dev.json`](config/env.dev.json) (Debug) vs. [`config/env.prod.json`](config/env.prod.json) (Release).
3. **Live-GUI-Overrides**: Persistiert in Jetpack DataStore; jede Abweichung wird im Tab **Einstellungen** markiert (`*` / `Angepasst`) und lässt sich **einzeln**, **pro Kategorie** oder **komplett** auf Standard zurücksetzen.

---

## Build, Test, Coverage & Release (VS Code / CLI)

Voraussetzungen: JDK 17+ (Compile-Ziel JVM 17), Android SDK (`platforms;android-37.1`, `build-tools;37.0.0`), `adb`.

```bash
# Gesamtprüfung (Config-Sync, ktlint, detekt, Android Lint, 83 Unit-/Compose-UI-Tests, Debug-APK)
./gradlew syncSharedConfig ktlintCheck detekt lintDebug testDebugUnitTest assembleDebug

# JaCoCo-Coverage-Report erzeugen
./gradlew createDebugUnitTestCoverageReport

# R8-minimierte Release-APK bauen (optional signiert via keystore.properties oder CI-Secrets)
./gradlew assembleRelease

# Code automatisch formatieren
./gradlew ktlintFormat

# Direkt per ADB auf Testgerät installieren
./gradlew installDebug
```

Windows PowerShell / CMD: ersetze `./gradlew` durch `gradlew.bat`.

---

## Installation, Updates & CI/CD

- **GitHub Actions CI & Releases**: [`.github/workflows/android-ci.yml`](.github/workflows/android-ci.yml) prüft bei jedem Push/PR alle Quality-Gates (0 Lint-Findings, ≥ 90 % Domänen-Coverage), baut die R8-Release-APK und veröffentlicht bei Git-Tags (`v*`) fertige GitHub Releases inkl. `.sha256`.
- **Obtainium & Limited Distribution 2027**: Schritt-für-Schritt-Anleitung für lokale Keystore-Erstellung, Obtainium-Auto-Updates und Android Developer Verification (bis 20 Geräte) in [`docs/user/04-installation-und-updates.md`](docs/user/04-installation-und-updates.md).
- **5-Tag-Realgeräte-Abnahme**: Strukturierte Hardware-Checkliste in [`docs/project-management/05-abnahmeprotokoll-5-tags.md`](docs/project-management/05-abnahmeprotokoll-5-tags.md).

---

## Dokumentation (4 getrennte Zielgruppen)

| Zielgruppe | Einstiegspunkt | Inhalt |
| --- | --- | --- |
| **Endnutzer & Eltern** | [`docs/user/README.md`](docs/user/README.md) | Schnellstart, Kindermodus & Parental Gate, Tonie-/NFC-Hilfe, Installation & Obtainium |
| **Software-Architekten** | [`docs/architecture/README.md`](docs/architecture/README.md) | arc42-Übersicht, ADR-001 (JSON-v1-Vertrag), ADR-002 (Dual-Config), ADR-003 (AGP 9.5 / KSP2) |
| **Projektleitung** | [`docs/project-management/README.md`](docs/project-management/README.md) | Projektcharta, WBS-Aufgabenplan (P2-01–P2-10), Risikoregister, Changelog, 5-Tag-Abnahmeprotokoll |
| **KI-Agenten & Entwickler** | [`AGENTS.md`](AGENTS.md) & [`docs/ai-agents/README.md`](docs/ai-agents/README.md) | Coding-Guardrails, Definition of Done, Git-Workflow & Projekt-Isolation |

## Git-Repository & Schwesterprojekt

- **Dieses Repository**: `https://github.com/trunifom/tagplay-android.git` (Branch `main`)
- **Schwesterprojekt (Web-PWA-Prototyp)**: `https://github.com/trunifom/tagplay-web.git` (getrenntes Repository; verbunden über identische JSON-Schemas in `schemas/` und Test-Fixtures in `test-fixtures/`).
- **Git-Workflow**: KI-Agenten committen ausschließlich lokal und pushen niemals automatisch (siehe [`docs/ai-agents/03-git-workflow.md`](docs/ai-agents/03-git-workflow.md)).
