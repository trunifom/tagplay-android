# Abnahmeprotokoll: 5-Tag-Realgeraete-Test (P2-10)

Dieses Protokoll dient der verbindlichen Endabnahme der signierten R8-Release-APK auf einem physischen Android-Smartphone (Android 11–17 / API 30–37) mit NFC-Hardware.

> **Transparenz-Hinweis (Build-Umgebung)**: Alle automatisierten Pruefungen (`syncSharedConfig`, `ktlintCheck`, `detekt`, `lintDebug` = 0 Findings, 64 Unit-/Robolectric-/Compose-UI-Tests, JaCoCo-Domaenen-Coverage >= 90 % sowie der R8-Release-Build `assembleRelease`) wurden in der Entwicklungsumgebung erfolgreich bestanden. Da eine virtuelle Build-Umgebung keinen physischen 13,56-MHz-NFC-Transceiver besitzt, erfolgt das finale Abhaken der Hardware-Checkliste direkt durch den Nutzer am Realgeraet.

## Geraete- & Build-Metadaten
- **Testgeraet / Hersteller / Android-Version**: `[ vom Pruefer ausfuellen ]`
- **APK-Version & SHA-256**: `[ aus GitHub Release / assembleRelease ]`
- **Pruefdatum & Pruefer**: `[ YYYY-MM-DD / Name ]`

## 1. Die 5 verpflichtenden NFC-Tag-Archetypen
| # | Tag-Typ | Erwartetes Verhalten | Status |
| --- | --- | --- | --- |
| 1 | **NTAG213 / 215 / 216 Sticker** (7-Byte-UID) | Sofortige Erkennung im Reader Mode (`uid:04...`), Zuordnung & Media3-Wiedergabe starten ohne System-Toast; Tag wird **nicht** beschrieben. | [ ] Offen |
| 2 | **Tonie-Figur (ICODE SLIX-L / `NfcV`)** | Automatische LSB->MSB-Inversion -> `uid:E00403...` im Tag-Inspektor sichtbar (identisch zur Hersteller-UID); falls Privacy Mode aktiv, funktioniert die dokumentierte Klopfmethode (`< 0,5 s` auf Toniebox). | [ ] Offen |
| 3 | **Alte Hotelkarte (13,56 MHz MIFARE Classic / Ultralight / DESFire)** | Rein lesende Erkennung ueber Chip-UID (`NfcA` / `MifareClassic` / `IsoDep`) ohne Schreibzugriff; ausloesbar als stabiler Trigger. | [ ] Offen |
| 4 | **EMV-Kredit- / Bankkarte (4-Byte-UID mit Praefix `08`)** | Wird sofort mit `ERR_NFC_RANDOM_UID` abgewiesen; Zuordnung blockiert; **keine** EMV-APDUs gesendet, **keine** PAN gelesen oder gespeichert. | [ ] Offen |
| 5 | **7-Byte-UID beginnend mit `08`** (oder simuliert im Debug-Tag-Simulator) | Wird **nicht** als Random-UID blockiert und laesst sich regulaer zuordnen. | [ ] Offen |

## 2. Kernfunktionen & Sicherheits-Guardrails am Realgeraet
- [ ] **SAF Ordner-First**: Ordner mit Unterordnern ueber `ACTION_OPEN_DOCUMENT_TREE` hinzufuegen -> schneller Indexaufbau, Titel abspielbar, persistierte Grants bleiben weit unter 512.
- [ ] **Cross-App-Import (`tagplay-web` -> `tagplay-android`)**: Exportiertes JSON-v1-Backup aus `tagplay-web` importieren -> 3-Stufen-Re-Linking ordnet lokale Dateien zu, fehlende Eintraege erscheinen im Re-Link-Banner.
- [ ] **Media3 Hintergrundwiedergabe**: Display ausschalten -> Audio spielt stabil weiter (Media-Notification sichtbar), Kopfhoerer abziehen pausiert sofort (`BecomingNoisy`), Hoerspiel-Position wird nach Neustart fortgesetzt (`resumePlayback`), Sleep-Timer beendet Wiedergabe sauber.
- [ ] **YouTube / YouTube Music & Teilen (`ACTION_SEND`)**: YouTube-Playlist startet mit `&playnext=1`, YT Music oeffnet nativ bzw. per Browser-Fallback; Teilen eines Links aus YouTube oder einer Datei aus dem Dateimanager landet sauber in TagPlay.
- [ ] **Kindermodus & Parental Gate**: Alle Tasten >= 64–80 dp gut mit Kinderhaenden treffbar; Krabblermodus (`lockButtonsMode`) sperrt Buttons bei aktivem NFC; technische UIDs/Fehlercodes sind ausgeblendet; Rueckweg nur ueber Parental Gate (Rechenaufgabe / 3s-Halten / PIN); Lautstaerke-Obergrenze greift.
- [ ] **Hintergrund-Schnellstart & Rotation (Android 16/17)**: `NfcBackgroundLaunchAlias` laesst sich live in den Einstellungen an-/abschalten; `isTagIntentAllowed()`-Hinweis verlinkt korrekt; Bildschirmdrehung loest keinen doppelten Scan aus.
- [ ] **R8-Release-APK & Obtainium**: Signierte Release-APK startet absturzfrei (keine `kotlinx.serialization`- oder Room-ProGuard-Fehler), Update-Quelle in Obtainium pruefbar.
