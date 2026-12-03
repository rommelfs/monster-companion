# Aktuelles Gerätekonto und Spotify-Wrapper (0.12.0)

## Trainingsansicht

Die Planung zeigt ausschließlich das bestätigte angemeldete Speediance-Erwachsenenprofil. Es gibt keine Benutzerauswahl und keinen Rückfall auf eine früher ausgewählte Person. Die Zuordnung verwendet das native Kontocache im laufenden Speediance-Prozess, serverbezogene Herstellerkennungen und eine kurzlebige Bestätigung. Der lokale Helfer muss dafür erreichbar sein. Bei fehlender Bestätigung lässt sich Speediance direkt öffnen; eine Anfrage bleibt gesperrt.

„Neuen Entwurf erstellen“ fordert ausdrücklich eine neue Planung an. Ohne verbundenen Helfer wird kein bloßer lokaler Wunsch angeboten. Der neueste gespeicherte Entwurf trägt Datum, Uhrzeit und Dauer. Weitere geprüfte Entwürfe stehen eingeklappt unter „Ältere Entwürfe“. Das Datum unterscheidet einen vorhandenen Entwurf vom Ergebnis einer neuen Anfrage.

„Prüfen & im Kalender planen“ öffnet die Importvorschau. Dort bleiben historische Gewichte mit Herkunft sichtbar, offene Gewichte erfordern Bestätigung. „Übernehmen & im Kalender planen“ wird erst nach abgeschlossener Prüfung nutzbar. App und Helfer prüfen erneut die aktive Profilzuordnung. Das Verfahren legt Vorlage und Kalenderziel an, startet jedoch kein Training. Bestehende optionale PIN- und Kinderfreigaberichtlinien bleiben unverändert.

## Spotify

Der gewöhnliche Spotify-Befehl öffnet ein begrenztes Companion-Musikfenster mit Medien- und Lautstärketasten. Die native Spotify-App ist nur über den ausdrücklich beschrifteten Vollbild-/Anmeldungsknopf nötig. Das Haus-Symbol in der kleinen Leiste führt jederzeit zu Speediance zurück.

Ein eigener lokaler Wrapper ordnet jedem Familienprofil ein bereits angemeldetes natives Spotify-Konto zu. Er öffnet kurz die native Kontoansicht, vergleicht den exakten sichtbaren Profilnamen, wählt bei Bedarf einen eindeutig gespeicherten Eintrag und prüft das Ergebnis. Anschließend kehrt er zum kompakten Fenster über Speediance zurück. Es werden weder Spotify-Passwörter noch Sitzungstokens gelesen oder gespeichert. Kontozuordnungen bleiben in der privaten lokalen Datenbank.

Unbekannte Oberflächen, fehlende Anmeldungen, mehrdeutige Namen oder eine Spotify-PIN stoppen den Wechsel. Der Wrapper gibt keine PIN ein. Ein unverbundenes Familienprofil verwendet nicht ersatzweise das Konto eines anderen Mitglieds. Vor weiterführenden Medienbefehlen ist eine aktuelle Kontobestätigung erforderlich; Pause und Lautstärke bleiben unmittelbar erreichbar. Eine reine Kontoprüfung startet keine Musik.

Der Wrapper benötigt zurzeit den Rechner-Helfer und WLAN-Debugging. Er ist eine Bedienung der nativen Spotify-Oberfläche, keine eingebettete Spotify-App und kein dauerhaft geräteautarker Kontomanager. Änderungen der Spotify-Oberfläche können eine Anpassung erfordern.

## Prüfung am 3. Dezember 2026

- 216 Python-Prüfungen, 12 lokale Android-Prüfungen und 115 Geräteprüfungen bestanden; APK 0.12.0 gebaut und installiert.
- Tatsächliche Trainingsansicht: angemeldetes Erwachsenenprofil ohne Profilwähler, vorhandener Entwurf mit Zeitangabe, sichtbarer Kalenderweg in der Importvorschau.
- Trainingsansicht und Importvorschau geöffnet und geschlossen; anschließend native Speediance-Oberfläche im Vordergrund.
- Kompaktes Musikfenster sichtbar; Haus-Symbol holt Speediance aus Spotify-Vollbild zurück.
- Die native Spotify-Kontoprüfung für das angemeldete Erwachsenenprofil war erfolgreich; automatische Rückkehr ins kompakte Fenster bestätigt.
- Keine neue KI-Planung, keine Vorlagen-/Kalenderschreibanfrage und kein Trainingsstart während dieser Prüfung.

Der Wechsel zwischen den Kinderkonten und die erstmalige Anmeldung des noch nicht eingerichteten zweiten Erwachsenenkontos benötigen einen gesonderten Gerätetest. Ein echter längerer Trainingsbetrieb mit paralleler Musik wurde hier nicht geprüft.
