# arc42 Architektur-Uebersicht (TagPlay Android - Native Kotlin)

## 1. Qualitaetsziele
1. Zuverlaessigkeit & Fehlerfreiheit: Typisiertes Result<T, TagPlayError>, >= 90 % Coverage im Domaenenkern.
2. Kindgerechte & intuitive UX: Dual-Design (Einfacher Modus >= 64-80 dp + Parental Gate vs. Erweiterter Modus).
3. Konfigurierbarkeit: 3-stufige Config-Hierarchie (Code-Defaults -> Env-Overrides -> GUI-Overrides).
4. Portabilitaet & Datenschutz: 100 % Local-First, verlustfreier JSON-v1-Austausch zwischen tagplay-web und tagplay-android.

## 2. Schichtentrennung
- Domain: Plattformunabhaengige Regeln (UID-Normalisierung, Debounce, Aktions-Routing, Config-Merge, Error-Mapping).
- Adapters / Platform: NFC, Dateisystem (FSA/OPFS bzw. SAF), Medienwiedergabe, externe Intents.
- Storage: Dexie/IndexedDB (App 1) bzw. Room/DataStore (App 2).
- UI: Simple/Kids Mode + Advanced Mode auf derselben Datenbasis.

## 3. Build- & Qualitaets-Pipeline (App 2, siehe ADR-003)
- Gradle 9.6.1 Wrapper, AGP 9.5.3 (Built-in Kotlin), Kotlin 2.4.21, KSP2 2.3.14, zentraler Version Catalog (`gradle/libs.versions.toml`).
- `syncSharedConfig` validiert vor jedem `preBuild` die sechs Projekt-Settingdateien in `config/*.json` gegen die Vertragsregeln und kopiert sie nach `app/src/main/assets/config/`.
- Statische Pruefungen & Builds: `ktlintCheck`, `detekt` (`config/detekt.yml`), Android `lintDebug`, JUnit/Coroutines Unit-Tests (`testDebugUnitTest`), JaCoCo-Coverage (`createDebugUnitTestCoverageReport`), Debug- & R8-Release-Build.

## 4. Implementierte Bausteine (Stand P2-10 + UX-Ausbau)
- `com.tagplay.domain.error`: Typisiertes `Result<T, TagPlayError>`, `TagPlayErrorCode` (26 Codes gemaess `errors.v1.schema.json`), `TagPlayErrorUiMapper` (lokalisierte Titel, Erklaerungen, Loesungshinweise & Severity).
- `com.tagplay.domain.config` & `com.tagplay.data.config`: 3-stufiges `ConfigRepository` (`StateFlow<EffectiveAppConfig>`, Einzel-/Kategorie-/Voll-Reset), `ConfigMerger`, `ConfigValidator`, `AndroidAssetConfigLoader`, `DataStoreConfigOverrideStore`.
- `com.tagplay.domain.nfc`: `NfcTagNormalizer` (inkl. `NfcV`-LSB->MSB-Inversion & 4-Byte-`08`-Random-UID-Schutz), `TagScanDebouncer`.
- `com.tagplay.domain.youtube`: `YouTubeUrlNormalizer` (`?si=`-Stripping, oEmbed-Rewrite fuer `music.youtube.com`, Schema-Whitelisting).
- `com.tagplay.domain.backup`: `BackupReminderEvaluator` (reine Pruefung gegen `storage.backupReminderDays`).
- `com.tagplay.domain.model`: `TagMapping`, `TagAction` (10 Aktionstypen), `ActionRouter` (Kindermodus-Sperre & Feature-Flags), `TagAssignmentValidator` & `WebhookUrlValidator` (Validierung neuer/bearbeiteter Zuordnungen inkl. `08`-Sperre & HTTPS-Webhook-Schutz).
- `com.tagplay.domain.relink`: 3-Stufen-`RelinkEngine` (`relativePath` -> `fileName + fileSizeBytes` -> `needs_confirmation`/`missing_file`).
- `com.tagplay.domain.diagnostics`: `DiagnosticLogBuffer` (500er-Ringpuffer, Log-Level-Filter, PAN-Redaktion).
- `com.tagplay.data.db` & `com.tagplay.data.backup`: Room 2.8.5 (`TagPlayDatabase`, Schema `app/schemas/.../1.json`, reine `suspend`/`Flow`-DAOs, `TagPlayRepository`), JSON-v1-`BackupManager` (Cross-App-PWA-Import & Export).
- `com.tagplay.nfc`: `ReaderModeController` (`onResume`/`onPause`, Android 17 `onTagLost`), `TagRemovalMonitor` (API 30-36 Fallback via `onRawTagDiscovered`), `NfcFeedbackController` (`vibrateOnScan`, `feedbackSoundProfile`), `NfcBackgroundLaunchManager` (`NfcBackgroundLaunchAlias`, `DISPATCH_NFC_MESSAGE`, Android 16 `isTagIntentAllowed()`), `NfcIntentHandler` (Rotationsschutz), `DebugTagSimulator`.
- `com.tagplay.data.saf`: Ordner-First-`SafFolderIndexer` (`DocumentsContract`, `< 512`-Grant-Guard, `NaturalPathComparator`, Samsung-SAF-Fehlererkennung).
- `com.tagplay.media`: `TagPlayPlaybackService` (`MediaSessionService`, `ExoPlayer`, AudioFocus, BecomingNoisy, WakeLock), `MediaControllerClient`, `PlaybackCoordinator` (Room-Resume, `SleepTimerController`, `KidsVolumeCapEnforcer`, `VideoPipHelper`, `MediaErrorMapper`).
- `com.tagplay.external`: `YouTubeIntentLauncher` (`<queries>`, `&playnext=1`, Browser-Fallback), `OEmbedClient` (`music.youtube.com`-Rewrite, Thumbnail-Fallback), `ShareTargetHandler` (`ACTION_SEND` `text/plain` & `EXTRA_STREAM`), `WebhookClient` (HTTPS-only, Privathost-Schutz).
- `com.tagplay.ui.theme`, `com.tagplay.ui.player` & `com.tagplay.ui.simple`: Material-3-`TagPlayTheme` (aus `ui.themes.json` inkl. Dynamic Color), `NowPlayingSheet` (Video-`PlayerSurface`, Seekbar, Sleep-Timer-Picker, Wiedergabegeschwindigkeit, Kapitelliste), `SimpleKidsModeScreen` (>= 64-80 dp Touch-Targets, Akzent-Kacheln, NFC-Puls-Badge, Sleep-Timer-Mond, Krabblermodus), `ParentalGateEngine`/`ParentalGateDialog` (`TextFieldState`), `ScreenPinningHelper`.
- `com.tagplay.ui.advanced` & `com.tagplay`: 4-Tab-`AdvancedModeScreen`, `DashboardVisuals` (`QuickStatsRow`, Media3-Fortschrittsbalken & `±seekStep`, `AccentColorBadge`), `TagAssignmentDialog` & `TagAssignmentSeed` (Erstellen/Bearbeiten, Farbakzent-Auswahl, unbekannte Tags, `ACTION_SEND`, non-blocking oEmbed-Titelabruf), `RelinkConfirmationDialog`, `DiagnosticsLogDialog`, `AdvancedSettingsTab` & `SettingsControls` (volle 3-Stufen-Paritaet, `rememberSliderState`, Einzel-Reset, 4-stellige SHA-256-PIN), `TagPlayAppContainer`, `MainActivity`, `MainActivityController`, `StorageActionsController` & `SafUriTextIo`.

## 5. CI/CD, R8-Release & Distribution (P2-10)
- `.github/workflows/android-ci.yml` fuehrt `syncSharedConfig`, `ktlintCheck`, `detekt`, `lintDebug` (0 Findings), `testDebugUnitTest`, `createDebugUnitTestCoverageReport` (>= 90 % Line/Branch im Domaenenkern), `assembleDebug` und `assembleRelease` (R8 + `isShrinkResources`) aus.
- Optionale Release-Signierung ueber lokale `keystore.properties` (gitignored) oder GitHub Secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`); bei Tag-Push (`v*`) automatische GitHub-Release-Veroeffentlichung inkl. `.sha256` fuer Obtainium-Auto-Updates und Android Limited Distribution (bis 20 Geraete).
