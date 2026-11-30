# Schnellstart (TagPlay Android - Native Kotlin)

TagPlay Android bietet zwei Oberflaechen auf derselben lokalen Datenbasis: den **Erweiterten Modus** (4 Tabs fuer Einrichtung, Bibliothek, Inspektor und Einstellungen) und den **Einfachen Kindermodus** (grosse Schaltflaechen >= 64-80 dp + Elternsperre).

1. App oeffnen und NFC am Smartphone aktivieren (im Tab **Start** wird der NFC-Status und bei Android 16/17 der Hintergrundstart-Status angezeigt).
2. Im Tab **Einstellungen** einen lokalen Medienordner per SAF-Ordnerauswahl (`ACTION_OPEN_DOCUMENT_TREE`) hinzufuegen oder ein vorhandenes `tagplay-web`-Backup (`JSON v1`) importieren.
3. Ersten NFC-Tag (NTAG-Sticker, Hotelkarte oder entsperrte Tonie-Figur) an die Antenne (meist oberer Ruecken / nahe Kamera) halten – bei einem unbekannten Tag oeffnet sich im Erweiterten Modus direkt der **Zuordnungs-Dialog** (alternativ im Tab **Bibliothek** ueber **+ Neu** oder **Bearbeiten**).
4. Lokale Datei, lokalen SAF-Ordner, YouTube-/YouTube-Music-Link (auch direkt ueber die Android-Teilen-Funktion `ACTION_SEND`), Sleep-Timer, Steuerungs- oder Admin-Karte zuweisen und bei fehlenden Pfaden im Tab **Bibliothek** den Re-Link-Assistenten nutzen.
5. Ueber **Vollbild-Player** im Start-Tab oeffnest du die grosse Ansicht mit Video-Flaeche, Seek-Slider, Kapitelliste und Sleep-Timer-Picker (`5–60 Min`); im Tab **Einstellungen** verwaltest du SAF-Ordner (inkl. Neu-Indexierung, Entfernen & `x / 512` Freigabe-Zaehler) sowie JSON-v1-Backups (`Zusammenfuehren` oder `Alles ersetzen`).
6. Alle Einstellungen (Theme, Entprellzeit, Lautstaerke-Obergrenze, Eltern-PIN, Log-Level u. v. m.) lassen sich im Tab **Einstellungen** live anpassen und einzeln, pro Kategorie oder komplett zuruecksetzen; ueber **Kindermodus** wechselst du direkt in die kindgerechte Oberflaeche.
