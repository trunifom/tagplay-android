package com.tagplay.domain.error

/**
 * Presentation severity used by the Advanced Mode error banner and diagnostics UI
 * to visually distinguish blocking hardware/data errors from recoverable warnings.
 */
enum class ErrorSeverity {
    INFO,
    WARNING,
    ERROR,
}

/**
 * Structured, human-readable presentation of a [TagPlayError] for the Advanced Mode UI.
 *
 * Note that Simple/Kids Mode intentionally does NOT expose [codeName] or technical details;
 * it always renders a single child-friendly prompt instead.
 *
 * @property codeName Canonical error code identifier from `schemas/errors.v1.schema.json`.
 * @property title Short, user-friendly German headline summarizing what happened.
 * @property userMessage Clear German explanation without technical jargon.
 * @property recoveryHint Actionable German next step telling the user how to resolve the issue.
 * @property severity Visual urgency level for Material 3 error banner styling.
 * @property isRetryable Whether retrying the operation immediately makes sense.
 */
data class TagPlayErrorPresentation(
    val codeName: String,
    val title: String,
    val userMessage: String,
    val recoveryHint: String,
    val severity: ErrorSeverity,
    val isRetryable: Boolean,
)

private data class ErrorCopy(
    val title: String,
    val message: String,
    val hint: String,
    val severity: ErrorSeverity,
)

/**
 * Exhaustive domain-layer mapper converting every [TagPlayErrorCode] (all 26 codes defined
 * in `schemas/errors.v1.schema.json`) into localized German user guidance with recovery hints.
 */
object TagPlayErrorUiMapper {
    // Declarative catalog guarantees every TagPlayErrorCode has a tailored title, message,
    // and actionable recovery hint without sprawling nested branches.
    private val catalog: Map<TagPlayErrorCode, ErrorCopy> =
        mapOf(
            // --- NFC errors ---
            TagPlayErrorCode.ERR_NFC_UNSUPPORTED to
                ErrorCopy(
                    title = "Kein NFC-Chip erkannt",
                    message = "Dieses Geraet besitzt keine NFC-Hardware (13,56 MHz).",
                    hint = "Nutze die Bibliothek oder den Debug-Tag-Simulator im Tab Start.",
                    severity = ErrorSeverity.ERROR,
                ),
            TagPlayErrorCode.ERR_NFC_DISABLED to
                ErrorCopy(
                    title = "NFC ist ausgeschaltet",
                    message = "Der NFC-Leser ist in den Android-Systemeinstellungen deaktiviert.",
                    hint = "Aktiviere NFC in den Schnelleinstellungen und kehre zu TagPlay zurueck.",
                    severity = ErrorSeverity.WARNING,
                ),
            TagPlayErrorCode.ERR_NFC_PERMISSION_DENIED to
                ErrorCopy(
                    title = "NFC-Zugriff verweigert",
                    message = "Android blockiert derzeit den NFC-Zugriff fuer diese App.",
                    hint = "Pruefe die App-Berechtigungen in den Android-Einstellungen.",
                    severity = ErrorSeverity.ERROR,
                ),
            TagPlayErrorCode.ERR_NFC_NON_NDEF_WEB to
                ErrorCopy(
                    title = "Tag ohne NDEF-Struktur",
                    message = "Dieser Tag enthaelt keinen NDEF-Datensatz fuer den Web-Modus.",
                    hint = "In TagPlay Android wird der Tag automatisch rein lesend per Chip-UID erkannt.",
                    severity = ErrorSeverity.INFO,
                ),
            TagPlayErrorCode.ERR_NFC_RANDOM_UID to
                ErrorCopy(
                    title = "Zufalls-UID blockiert (Kartenschutz)",
                    message =
                        "Dieser 4-Byte-Tag startet mit 08 (z. B. Bankkarte) " +
                            "und wechselt bei jedem Scan die ID.",
                    hint = "Verwende stattdessen NTAG-Sticker, alte Hotelkarten oder entsperrte Tonie-Figuren.",
                    severity = ErrorSeverity.WARNING,
                ),
            TagPlayErrorCode.ERR_NFC_TAG_LOST to
                ErrorCopy(
                    title = "Tag zu frueh weggezogen",
                    message = "Die NFC-Verbindung wurde unterbrochen, bevor die UID gelesen war.",
                    hint = "Halte den Tag etwa eine halbe Sekunde ruhig an die NFC-Antenne.",
                    severity = ErrorSeverity.INFO,
                ),
            TagPlayErrorCode.ERR_NFC_INTENT_BLOCKED_OS to
                ErrorCopy(
                    title = "Hintergrund-NFC durch Android blockiert",
                    message = "Android 16/17 erlaubt dieser App aktuell keinen NFC-Hintergrundstart.",
                    hint = "Tippe im Tab Start auf 'NFC-Einstellungen oeffnen' und erlaube NFC-Tag-Intents.",
                    severity = ErrorSeverity.WARNING,
                ),
            // --- Local media & SAF errors ---
            TagPlayErrorCode.ERR_MEDIA_FILE_NOT_FOUND to
                ErrorCopy(
                    title = "Mediendatei nicht gefunden",
                    message = "Die verknuepfte lokale Datei fehlt oder wurde verschoben.",
                    hint = "Starte im Tab Bibliothek den Re-Link-Abgleich oder waehle den SAF-Ordner neu.",
                    severity = ErrorSeverity.WARNING,
                ),
            TagPlayErrorCode.ERR_MEDIA_PERMISSION_REVOKED to
                ErrorCopy(
                    title = "Ordner-Freigabe abgelaufen",
                    message = "Android hat die dauerhafte Lese-Berechtigung fuer diesen Speicherort entzogen.",
                    hint = "Fuege den Medienordner im Tab Einstellungen erneut hinzu.",
                    severity = ErrorSeverity.WARNING,
                ),
            TagPlayErrorCode.ERR_MEDIA_SAF_GRANT_LIMIT to
                ErrorCopy(
                    title = "Android-Freigabelimit fast erreicht",
                    message = "Android erlaubt maximal 512 persistente SAF-Freigaben pro App.",
                    hint = "Nutze ganze Medienordner statt einzelner Dateien und entferne ungenutzte Ordner.",
                    severity = ErrorSeverity.WARNING,
                ),
            TagPlayErrorCode.ERR_MEDIA_SAMSUNG_EXT_STORAGE_BUG to
                ErrorCopy(
                    title = "Samsung-Speicherfreigabe erneuern",
                    message =
                        "Ein bekannter Fehler im Samsung-System-Dateimanager blockiert " +
                            "den Zugriff auf externen Speicher.",
                    hint = "Waehle den uebergeordneten Ordner im Tab Einstellungen einmal neu aus.",
                    severity = ErrorSeverity.WARNING,
                ),
            TagPlayErrorCode.ERR_MEDIA_CODEC_UNSUPPORTED to
                ErrorCopy(
                    title = "Audio-/Videoformat nicht unterstuetzt",
                    message = "ExoPlayer konnte den Codec dieser Datei auf diesem Geraet nicht dekodieren.",
                    hint = "Konvertiere die Datei in MP3, M4A/AAC, OGG/Opus oder MP4 (H.264/AAC).",
                    severity = ErrorSeverity.ERROR,
                ),
            TagPlayErrorCode.ERR_MEDIA_PICKER_ABORTED to
                ErrorCopy(
                    title = "Auswahl abgebrochen",
                    message = "Es wurde kein Ordner und keine Datei ausgewaehlt.",
                    hint = "Starte die Auswahl erneut, sobald du bereit bist.",
                    severity = ErrorSeverity.INFO,
                ),
            // --- YouTube & YouTube Music errors ---
            TagPlayErrorCode.ERR_YT_APP_NOT_INSTALLED to
                ErrorCopy(
                    title = "YouTube-App nicht verfuegbar",
                    message = "Weder YouTube noch ein geeigneter Browser konnte den Link oeffnen.",
                    hint = "Installiere YouTube/YouTube Music oder einen Standard-Browser.",
                    severity = ErrorSeverity.WARNING,
                ),
            TagPlayErrorCode.ERR_YT_OFFLINE to
                ErrorCopy(
                    title = "Keine Internetverbindung",
                    message = "YouTube-Inhalte benoetigen eine aktive Netzwerkverbindung.",
                    hint = "Aktiviere WLAN oder mobile Daten – lokale Hoerspiele laufen weiterhin offline.",
                    severity = ErrorSeverity.WARNING,
                ),
            TagPlayErrorCode.ERR_YT_INVALID_URL to
                ErrorCopy(
                    title = "Ungueltiger YouTube-Link",
                    message = "Die eingegebene Adresse ist keine unterstuetzte YouTube- oder YT-Music-URL.",
                    hint =
                        "Nutze einen gueltigen Link wie https://youtu.be/... " +
                            "oder https://music.youtube.com/watch?v=...",
                    severity = ErrorSeverity.WARNING,
                ),
            TagPlayErrorCode.ERR_YT_OEMBED_FAILED to
                ErrorCopy(
                    title = "Titelvorschau nicht geladen",
                    message =
                        "YouTube-Metadaten (oEmbed) konnten nicht abgerufen werden " +
                            "(z. B. offline oder eingeschraenkt).",
                    hint = "Der Link funktioniert trotzdem; du kannst den Titel manuell vergeben.",
                    severity = ErrorSeverity.INFO,
                ),
            TagPlayErrorCode.ERR_YT_BLOCKED_IN_KIDS_MODE to
                ErrorCopy(
                    title = "Externer Link im Kindermodus gesperrt",
                    message = "Der Kindermodus blockiert derzeit externe YouTube-Links und Webhooks.",
                    hint = "Oeffne den Elternbereich oder erlaube externe Links in den Einstellungen.",
                    severity = ErrorSeverity.INFO,
                ),
            // --- Storage & database errors ---
            TagPlayErrorCode.ERR_STORAGE_QUOTA_EXCEEDED to
                ErrorCopy(
                    title = "Speicherplatz knapp",
                    message = "Die Datei konnte nicht geschrieben werden (Speicher voll oder Schreibfehler).",
                    hint = "Schaffe freien Speicherplatz auf dem Geraet und versuche es erneut.",
                    severity = ErrorSeverity.ERROR,
                ),
            TagPlayErrorCode.ERR_DB_MIGRATION_FAILED to
                ErrorCopy(
                    title = "Datenbank-Migration fehlgeschlagen",
                    message = "Die lokale Datenbank konnte nicht verlustfrei aktualisiert werden.",
                    hint = "Exportiere ein Diagnose-Log und stelle ein vorhandenes JSON-v1-Backup her.",
                    severity = ErrorSeverity.ERROR,
                ),
            // --- Backup & cross-app migration errors ---
            TagPlayErrorCode.ERR_BACKUP_INVALID_JSON to
                ErrorCopy(
                    title = "Backup-Datei beschaedigt",
                    message = "Die ausgewaehlte Datei enthaelt kein gueltiges TagPlay-JSON.",
                    hint =
                        "Pruefe, ob du eine echte .json-Exportdatei aus tagplay-web " +
                            "oder tagplay-android gewaehlt hast.",
                    severity = ErrorSeverity.ERROR,
                ),
            TagPlayErrorCode.ERR_BACKUP_UNSUPPORTED_SCHEMA to
                ErrorCopy(
                    title = "Nicht unterstuetzte Backup-Version",
                    message = "Diese Backup-Datei nutzt eine neuere oder unbekannte Schema-Version.",
                    hint = "Aktualisiere TagPlay Android ueber Obtainium auf die neueste Version.",
                    severity = ErrorSeverity.ERROR,
                ),
            TagPlayErrorCode.ERR_BACKUP_PARTIAL_RELINK to
                ErrorCopy(
                    title = "Import teilweise verknuepft",
                    message = "Alle Tags wurden importiert, aber einige lokale Dateien fehlen noch.",
                    hint = "Fuege deinen Medienordner hinzu und nutze den Re-Link-Abgleich in der Bibliothek.",
                    severity = ErrorSeverity.WARNING,
                ),
            // --- Configuration errors ---
            TagPlayErrorCode.ERR_CONFIG_SCHEMA_INVALID to
                ErrorCopy(
                    title = "Konfiguration ungueltig",
                    message = "Eine Einstellungsdatei entspricht nicht dem erwarteten Schema.",
                    hint = "Setze die Einstellungen im Tab Einstellungen auf Standard zurueck.",
                    severity = ErrorSeverity.ERROR,
                ),
            TagPlayErrorCode.ERR_CONFIG_VALUE_OUT_OF_RANGE to
                ErrorCopy(
                    title = "Einstellungswert ausserhalb des Bereichs",
                    message = "Der gewaehlte Wert liegt ausserhalb der sicheren Grenzen.",
                    hint = "Waehle einen gueltigen Wert (z. B. Entprellzeit 500–5000 ms, Lautstaerke 10–100 %).",
                    severity = ErrorSeverity.WARNING,
                ),
            // --- Security / Parental Gate errors ---
            TagPlayErrorCode.ERR_PARENTAL_GATE_FAILED to
                ErrorCopy(
                    title = "Elternsperre nicht geloest",
                    message = "Die eingegebene Antwort oder PIN war nicht korrekt.",
                    hint = "Versuche es erneut oder nutze deine registrierte Admin-NFC-Karte.",
                    severity = ErrorSeverity.INFO,
                ),
        )

    /**
     * Maps a [TagPlayError] to its user-facing [TagPlayErrorPresentation].
     */
    fun present(error: TagPlayError): TagPlayErrorPresentation = presentCode(error.code, error.recoverable)

    /**
     * Maps a [TagPlayErrorCode] directly to its [TagPlayErrorPresentation], allowing callers
     * (such as scan history views) to format persisted error codes cleanly.
     */
    fun presentCode(
        code: TagPlayErrorCode,
        recoverableOverride: Boolean? = null,
    ): TagPlayErrorPresentation {
        val copy = catalog.getValue(code)
        return TagPlayErrorPresentation(
            codeName = code.name,
            title = copy.title,
            userMessage = copy.message,
            recoveryHint = copy.hint,
            severity = copy.severity,
            isRetryable = recoverableOverride ?: code.defaultRecoverable,
        )
    }
}
