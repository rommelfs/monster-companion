# 0.16.1: Spotify-Profilprüfung und Abschluss erkannter Sprachbefehle

Stand: 4. Dezember 2026. Die spätere Optimierung der gesamten Gewichts-
Befehlsstrecke auf möglichst 0,5 Sekunden bleibt offen. Der native Setzkern,
signierte Profilzuordnungen, Last-aus-Prüfungen und Rasterablehnungen werden
durch diese Version nicht verändert.

## Befund

Das Nutzerfoto zeigt „Speediance-Profil nicht bestätigt · Musik unverändert“.
Bislang prüfte `MusicCommands` vor Wiedergabe ausschließlich eine vom Rechner
veröffentlichte, 18 Sekunden gültige Profilbestätigung. Bei der Diagnose fehlte
die externe ADB-Verbindung, und der Helfer meldete Verbindungsfehler. Nach dem
Wiederverbinden wurden Profil und Auftragsstatus wieder frisch veröffentlicht.
Ein erkanntes Musikkommando konnte somit bereits vor seiner Übergabe an
Spotify abgelehnt werden, obwohl Speediance und das Mikrofon lokal liefen.

Für die zusätzlich gemeldete ausbleibende Ausführung von Sprachkommandos lag
kein vollständiger akustischer Nachweis vor. Ein relevanter Fehlerfall im
Audioverarbeitungspfad wurde behoben: Bei anhaltendem Umgebungsgeräusch kann
die feste PCM-Ruheschwelle ein endgültiges Erkennungsergebnis verzögern,
während die Oberfläche bereits ein erkanntes Teilergebnis zeigt. Der
synthetische Eingabetest der Vorgängerversion hat diese Segmentierung umgangen.

## Änderungen

- Medienbefehle prüfen das aktuelle Herstellerprofil nun auf einem eigenen
  Arbeitsthread direkt am Gerät gegen dieselbe signierte Familienzuordnung wie
  der lokale Gewichtsadapter. Es gibt keinen Rückfall auf ein anderes Konto.
- Kontoabgleich, fehlende Helferverbindung und Befehlsversand werden getrennt
  gemeldet. Eine nachweislich fehlende Rechnerverbindung erscheint nicht als
  Aufforderung, Spotify erneut anzumelden.
- Der Rechner-Helfer prüft seine Verbindung regelmäßig und verbindet nur die
  bereits konfigurierte WLAN-Debug-Adresse erneut. Es erfolgt keine Wiederholung
  eines Gewichts-, Last- oder Trainingsbefehls. Fehler eines fertigen Hintergrund-
  Auftrags können nicht mehr denselben Zukunftswert endlos erneut abfragen.
- Unbestätigte lokale Spotify-Anfragen verfallen nach 120 Sekunden, statt den
  nächsten Versuch unbegrenzt zu sperren.
- Die Spracherkennung schließt nach 1,2 Sekunden unverändertem vollständigem
  Teilergebnis ihren Decoderabschnitt ab; nach spätestens zehn Sekunden wird
  ein Abschnitt ebenfalls beendet. Ausgeführt wird **ausschließlich das danach
  erhaltene endgültige Vosk-Ergebnis**, nie der angezeigte Teiltext. PCM-Gate,
  Negations-/Zahlenparser und Konfidenzgrenzen bleiben aktiv: mindestens 0,90
  für jedes Wort einer Lastaktivierung, mindestens 0,80 für andere Trainings-
  befehle. Manuelles Abschalten verwirft weiterhin unfertige Äußerungen.
- `voice-recognition-status.json` trennt Teiltext, endgültige Erkennung und
  Ablehnung wegen Unsicherheit. Die Datei enthält nur Aktion, gegebenenfalls
  Zielgewicht und Zeitpunkt. Es werden keine Audioaufnahmen oder allgemeinen
  Gesprächstranskripte gespeichert.
- Für Start/Play-Pause prüft der Konto-Wrapper nun die tatsächliche, eindeutig
  Spotify zugehörige Android-Medien-Sitzung. Eine reine Empfangsbestätigung ist
  keine bestätigte Wiedergabe. Nach einem Sprachauftrag kehrt er zu Speediance
  und der kleinen Leiste zurück. Die ausdrückliche Kontoprüfung im Musikfenster
  kehrt weiterhin in das begrenzte Companion-Musikfenster zurück.

Spotify-Kontoanmeldung und automatischer Kontowechsel benötigen weiterhin den
Rechner-Helfer. Eine aktuelle bestätigte Kontozuordnung kann lokale Medien-
steuerung erlauben, macht den gesamten Kontomanager aber nicht geräteautark.
Ohne aktuelle Bestätigung wird kein fremdes Familienkonto verwendet.

## Prüfungen und Grenzen

41 lokale Android-Prüfungen, 27 native Raster-/Szenenprüfungen, sechs
Wiederverbindungsprüfungen und 16 Spotify-Wrapperprüfungen bestehen.
Die bestehenden Parser-, Trainings-, Formular- und Vorschauprüfungen liefen
im APK-Build ebenfalls erfolgreich.

Ein Gerätetest speiste erkannte deutsche Befehle in `OverlayService` ein:
„Musik abspielen“ führte nach frischer Kontoprüfung zum tatsächlichen Spotify-
Playerzustand 3 (Wiedergabe), „Musik pausieren“ zum Zustand 2 (Pause).
Der erste Abgleich brauchte rund 27 Sekunden, die Pause rund 0,8 Sekunden.
Ein absichtlicher Abbruch der externen ADB-Verbindung wurde nach 8,14 Sekunden
automatisch behoben, ohne manuelles `adb connect` im Testtreiber.

Ein erster zusätzlicher Gewichts-Ablehnungstest stoppte bereits am Fokus-
Guard, weil Spotify im Vordergrund war; eine Gewichtsänderung wurde nicht
angefordert. Das war kein Nachweis der anschließend erwarteten Prüfung einer
fehlenden Gewichtsansicht und wird nicht als bestandener Test dieses späteren
Guards gezählt.

Der finale Stand wiederholte den Kontoprüfungsfall mit einer absichtlich zwei
Sekunden belegten, rein lesenden Schnittstelle: Wiedergabe nach 13,122 Sekunden,
Pause nach 0,737 Sekunden, Kontobestätigung danach weiter gültig. Ein normaler
Folgebefehl ohne neue Kontoprüfung startete Spotify in 0,692 Sekunden und
pausierte in 0,335 Sekunden. Jeweils wurde der tatsächliche Playerzustand gelesen.
Die lokale Profilabfrage wartet bei genau diesem Sperrkonflikt begrenzt auf die
Freigabe; erst anschließend erfolgen frische Profilprüfung und Medienauftrag.
Diese Wiederholung betrifft nur die lesende Sperrenübernahme, keine Bedienaktion.

Ein Zwischenstand hatte beim Start des Helfers noch keine lokale Profilbestätigung
bekommen und deshalb keinen neuen Spotify-Auftrag versendet. Der finale Stand
enthält die begrenzte Wartephase und meldet intern zusätzlich Verarbeitungsstufe
und Fehlerklasse, ohne private Ausnahmetexte zu speichern. Drei separate reine
Gerätetests der lokalen Profilabfrage bestanden ebenfalls.

Sanitisierte Ergebnisse: [Validierungsbericht](voice-spotify-0.16.1-validation.json).

Ein echter BOYA-Hörtest wurde separat angefragt. Ohne diesen Nachweis ist keine
Aussage möglich, dass alle zuvor gemeldeten akustischen Probleme behoben sind.
Es wurden weder ein Training gestartet noch eine Last eingeschaltet.
