# Installation, Signierung, Obtainium & Limited Distribution

TagPlay Android ist 100 % Local-First und benoetigt keinen Google Play Store. Diese Anleitung beschreibt den sicheren Weg vom Build ueber die Signierung bis zu automatischen Updates ueber **Obtainium** und die **Android Developer Verification (2027)**.

## 1. Release-Keystore lokal erstellen (einmalig)
Erstelle einen eigenen Release-Keystore **ausserhalb** von Git (`.gitignore` schuetzt `*.jks`, `*.keystore` und `keystore.properties`):

```bash
keytool -genkeypair -v \
  -keystore tagplay-release.jks \
  -alias tagplay \
  -keyalg RSA -keysize 4096 -validity 10000
```

### Option A: Lokale Signierung via `keystore.properties`
Lege im Projekt-Root (`tagplay-android/keystore.properties`, **niemals committen!**) an:

```properties
storeFile=/pfad/zu/tagplay-release.jks
storePassword=DEIN_STORE_PASSWORT
keyAlias=tagplay
keyPassword=DEIN_KEY_PASSWORT
```

Anschliessend erstellt Gradle eine R8-minimierte, signierte Release-APK:

```bash
./gradlew assembleRelease
```

### Option B: Signierte Releases ueber GitHub Actions
Hinterlege im GitHub-Repository (`Settings -> Secrets and variables -> Actions`) die vier Secrets:
- `KEYSTORE_BASE64`: `base64 -w 0 tagplay-release.jks`
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

Beim Push eines Git-Tags (z. B. `v1.0.0`) baut `.github/workflows/android-ci.yml` automatisch die R8-Release-APK inkl. `.sha256`-Pruefsumme und veroeffentlicht sie als GitHub Release.

## 2. Automatische Updates mit Obtainium (empfohlen fuer Familien-Geraete)
1. Installiere **Obtainium** (Open-Source-Update-Manager fuer Android).
2. Tippe auf **App hinzufuegen** und gib als Quelle `https://github.com/trunifom/tagplay-android` an.
3. Optionaler APK-Filter: `tagplay-android-.*\.apk`.
4. Obtainium prueft regelmaessig auf neue GitHub Releases, verifiziert die Signatur gegen die bereits installierte Version und installiert Updates direkt.

## 3. Direktinstallation per ADB (Entwicklung & Schnelltest)
```bash
# Debug-Build direkt installieren
./gradlew installDebug

# Signierte Release-APK installieren
adb install -r app/build/outputs/apk/release/app-release.apk
```

## 4. Android Developer Verification 2027 (Limited Distribution Account)
Ab der Durchsetzung der Android Developer Verification fuer zertifizierte Android-Geraete:
- **Entwicklung / Testgeraete**: ADB-Installationen (`adb install` / `./gradlew installDebug`) bleiben weiterhin ohne Verifizierung moeglich.
- **Familien- & Haushaltsverteilung (bis 20 Geraete)**: Registriere ein kostenloses **Limited Distribution Account**-Profil fuer die Paket-ID `com.tagplay` und verknuepfe den SHA-256-Fingerabdruck deines Release-Keystores (`keytool -list -v -keystore tagplay-release.jks`). So bleiben Obtainium- und Direkt-APK-Installationen dauerhaft ohne Play-Store-Veroeffentlichung moeglich.

## 5. Android 16 / 17 Hintergrund-NFC pruefen
Nach der Installation zeigt TagPlay im Tab **Start** an, ob Android Hintergrund-NFC-Intents zulaesst (`isTagIntentAllowed()`). Falls blockiert, fuehrt der Button **NFC-Einstellungen oeffnen** direkt zur System-Einstellung (`ACTION_CHANGE_TAG_INTENT_PREFERENCE`).
