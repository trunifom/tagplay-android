# Schnellstart (TagPlay Android - Native Kotlin)

TagPlay Android bietet zwei Oberflaechen auf derselben lokalen Datenbasis: den **Erweiterten Modus** (4 Tabs fuer Einrichtung, Bibliothek, Inspektor und Einstellungen) und den **Einfachen Kindermodus** (grosse Schaltflaechen >= 64-80 dp + Elternsperre).

1. App oeffnen und NFC am Smartphone aktivieren (im Tab **Start** wird der NFC-Status und bei Android 16/17 der Hintergrundstart-Status angezeigt).
2. Im Tab **Einstellungen** einen lokalen Medienordner per SAF-Ordnerauswahl (`ACTION_OPEN_DOCUMENT_TREE`) hinzufuegen oder ein vorhandenes `tagplay-web`-Backup (`JSON v1`) importieren.
3. Ersten NFC-Tag (NTAG-Sticker, Hotelkarte oder entsperrte Tonie-Figur) an die Antenne (meist oberer Ruecken / nahe Kamera) halten oder im Tab **Inspektor** die Chip-UID (Raw/MSB/LSB & Tech-List) pruefen.
4. Lokale Datei, lokalen Ordner oder YouTube-/YouTube-Music-Link (auch direkt ueber die Android-Teilen-Funktion) zuordnen und bei fehlenden Pfaden im Tab **Bibliothek** den Re-Link-Assistenten nutzen.
5. Ueber den Button **Kindermodus** in den Einfachen Modus wechseln; zurueck geht es ueber das konfigurierte Parental Gate (Rechenaufgabe, 3-Sekunden-Halten oder Eltern-PIN).
