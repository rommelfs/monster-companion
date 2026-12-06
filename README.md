# Monster Companion

Monster Companion ist ein unabhängiger Android-Begleiter für den **Speediance Gym Monster**. Ein verschiebbares Overlay verbindet Sprachsteuerung, Spotify und Trainingsplanung direkt am Gerät.

**Quellstand 0.19.41** · Android-Entwicklungsversion für den Speediance Gym Monster.

## Funktionen

### Overlay und Sprache

- Verschiebbare, halbtransparente Leiste mit Miniansicht, Schnellzugriffen und optionalem Autostart nach einem Neustart.
- Deutsche und englische **Offline-Spracherkennung** mit Vosk. Die Sprache kann der Speediance-Oberfläche folgen oder fest eingestellt werden.
- Dauerhaftes Zuhören bei eingeschaltetem Mikrofon. Das Overlay zeigt den Mikrofonstatus, den erkannten Befehl und das Ergebnis an.
- USB-Mikrofon, Gerätemikrofon oder Bluetooth-Headset sind auswählbar. Bei unklaren Gewichtsangaben bittet Companion um Wiederholung. Zahlen lassen sich auch als einzelne Ziffern sprechen.
- „Bildschirm drehen“ dreht das Display um 180°. Derselbe Befehl stellt die vorherige Dreheinstellung wieder her.

### Training am Gerät

| Aktion | Beispiele |
| --- | --- |
| Gewicht im freien oder geführten Training einstellen | „Gewicht auf 34 Kilo“, „Senke das Gewicht um zwei Kilo“ |
| Last schalten oder geführtes Satzgewicht abfragen | „Gewicht einschalten“, „Gewicht ausschalten“, „Satzgewicht lesen“ |
| Geführtes Training pausieren und fortsetzen | „Training pausieren“, „Training fortsetzen“ |
| Sätze und Übungen wechseln | „Nächster Satz“, „Vorheriger Satz“, „Nächste Übung“, „Vorherige Übung“ |
| Satzpausen steuern | „Pause überspringen“, „Pause verlängern“ (+15 Sekunden) |
| Geführte Trainingsansicht bedienen | „Übungsliste öffnen“, „Training beenden“ öffnet den Speediance-Bestätigungsdialog |

Der Übungswechsel wählt Satz 1 der benachbarten Übung. Im jüngsten Gerätetest dauerten alle sechs Wechsel **2,09–2,28 Sekunden ab erkanntem Befehl**. Das laufende Speediance-Kursmodell bestätigte jede neue Übungskennung separat. Die Last war ausgeschaltet. Gewichtseingaben setzen ein passendes Profil, Last aus und ein eindeutig erkanntes kg-Raster voraus.

### Spotify und Audio

- Verschiebbarer, separat schließbarer **Spotify-Mini-Player** mit Wiedergabe, Pause und Titelwechsel. Sprachbefehle steuern zusätzlich die Medienlautstärke.
- Lokale Zuordnung bestätigter Spotify-Konten zu Speediance-Profilen. Bei einem bestätigten Konto bleiben normale Wiedergabebefehle in Speediance. Mit aktiver Bedienungshilfe und demselben Spotify-Prozess gilt die Bestätigung bis zu zwei Stunden. Falls eine neue Prüfung nötig ist, führt Companion den gewählten Befehl direkt danach aus.
- Spotify-Musik und Speediance-Ansagen wurden gemeinsam über AirPods bestätigt. Mit dem separaten **BOYA mini 2** über USB bleibt Spotify während der Spracheingabe in Stereo.

### Trainingsplanung und Kalender

- **ChatGPT erstellt Trainingsentwürfe für das angemeldete Speediance-Erwachsenenprofil.** Einstellbar sind Dauer in 15-Minuten-Schritten, Trainingsart, Aufwärmen, Cool-down, Satzpausen, wenig Geräteumbau, Freitext und gezielt ausgewählte Muskelgruppen.
- Die Planung zeigt bis zu drei letzte Trainings und eine interaktive Muskelgrafik mit Vorder- und Rückansicht. Je nach verfügbaren Profildaten berücksichtigt sie Trainingshistorie, Muskelfrische, gesperrte Übungen, ausgeschlossene Körperregionen und hinterlegte Beschwerden.
- Die Importvorschau zeigt Übungen, Sätze, Wiederholungen und Gewichte. Passende historische Gewichte werden übernommen. Offene Werte können vor der gemeinsamen Bestätigung ergänzt werden.
- Nach Bestätigung speichert Companion die Speediance-Vorlage und den geplanten **Kalendereintrag** und liest beide zur Kontrolle zurück. „Zum Training“ öffnet die Vorlagendetails. Den Trainingsstart löst du in Speediance aus.

### Familie und eigenständiger Betrieb

- Optionaler Familienbereich mit getrennten Profilen, Vorlieben, Einschränkungen und gespeicherten Kinderplänen. Elternfreigabe und PIN-Schutz sind separat konfigurierbar. Der ChatGPT-Dialog zur direkten Entwurfserstellung ist für Erwachsene vorgesehen.
- Nach der Einrichtung laufen Sprachsteuerung, Spotify-Steuerung und Erwachsenenplanung ohne laufenden Rechner-Helfer. Spotify, ChatGPT und Kalenderabgleich benötigen gültige Kontositzungen und eine Netzwerkverbindung.

## Bekannte Einschränkungen

- **Gerätekompatibilität.** Die native Steuerung wurde am Gym Monster mit Speediance **3.15.02** geprüft. Die verfügbaren Aktionen hängen von der jeweiligen Speediance-Ansicht und dem erkannten Zustand ab. Die separate Kursrücklesung im geführten Training verwendet auf diesem Build einen lesenden Root-Helfer.
- **Laststeuerung.** Gewichtsänderungen sind auf Last aus und die geprüften kg-Raster begrenzt. Die Rücklesung bestätigt den übernommenen Wert im Speediance-App-Modell. Ein separater Messwert vom Motorcontroller steht dafür aus. „Gewicht ausschalten“ verwendet die Speediance-Oberfläche.
- **Spotify-Konten.** Bei Anmeldung, tatsächlichem Kontowechsel oder erneuter Kontoprüfung kann kurz die Spotify-App erscheinen. Ein verwaltetes Kinderkonto kann Spotifys eigene Elternfreigabe verlangen. Titelsuche, Playlist-Auswahl und Spotify Connect sind derzeit offen.
- **Audio und Standby.** Das AirPods-Mikrofon schaltet die getestete Verbindung in den Telefonie-Modus. In einem kontrollierten Standby-Test verschwanden interner Touchscreen und USB-Mikrofon auch ohne laufenden Companion. Die genaue Ursache ist offen. [Standby-Test](docs/controlled-standby-test.md)
- **Sprachqualität und Profildaten.** Die Zeiten für den Übungswechsel beginnen nach der Erkennung. Die Erkennungsqualität bei natürlicher Sprache und unter Trainingsgeräuschen kann schwanken. Trainingsverlauf, Muskelfrische und historische Gewichte hängen von den verfügbaren Speediance-Daten ab.

## Einstieg und Build

```sh
python3 scripts/build.py
```

Der Build erzeugt eine lokal signierte ARM64-Entwicklungs-APK unter `dist/monster-companion-<version>.apk`. Die Versionsnummer stammt aus dem [Android-Manifest](app/src/main/AndroidManifest.xml). Für diesen Quellstand lautet die Datei `dist/monster-companion-0.19.41.apk`. Die Einrichtung benötigt Android-Berechtigungen für Overlay und Mikrofon, die Speediance-Steuerung zusätzlich die eigene Bedienungshilfe und den lokalen Gerätezugang. Die Build-Umgebung verwendet ein Android-SDK und, für native Komponenten, ein ARM64-Android-NDK. [Build und Einrichtung](docs/prototype-0.1.md)

## Architektur und Datenschutz

Die Android-App ist in Java geschrieben. Vosk verarbeitet Sprache lokal. Ein eingebetteter Python-Planer übernimmt im aktuellen Entwicklungsstand Trainingsentwürfe und Kalenderabgleich. Companion speichert keine Audioaufnahmen. Geräteadressen, Konten, Diagnosedumps, Tokens, private Playlists und Signierschlüssel gehören nicht ins öffentliche Repository.

Monster Companion ist ein unabhängiges Projekt. Spotify wird separat installiert und verwendet eine eigene Anmeldung. [Lizenzen eingebundener Komponenten](THIRD_PARTY_NOTICES.md)

## Entwicklungsdokumentation

Die folgenden verlinkten Dokumente halten die auf GitHub verfügbaren Entwicklungsschritte fest.

- [Befehle und Speediance-Funktionskatalog](docs/device-commands.md)
- [Audio und Bluetooth](docs/audio-feasibility.md) · [Autostart nach einem Neustart](docs/boot-autostart-0.15.0.md)
- [Trainingsdialog und Gestaltung](docs/native-flow.md) · [ChatGPT-Anbindung](docs/chatgpt-integration.md) · [Kalender-Übernahme](docs/calendar-delivery.md)
- [Historische Gewichte](docs/historical-weights.md) · [Familienplaner](docs/family-training-planner.md) · [Elternmodus](docs/parent-mode.md)
