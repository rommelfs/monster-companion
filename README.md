# Monster Companion

Ein unabhängiger Android-Begleiter für den **Speediance Gym Monster**: verschiebbares Overlay, deutsche Offline-Spracheingabe und Musiksteuerung während des Trainings.

**Status: Prototyp 0.1.1.** APK gebaut und auf einem Gym Monster 2 mit Android 13 installiert. Nicht mit Speediance oder Spotify verbunden.

## Erste Version

- Verschiebbares Overlay mit Mikrofontaste, Textanzeige, Play/Pause/Weiter und Spotify-Start.
- Lokale deutsche Spracherkennung mit Vosk; Aufnahme nur nach Antippen, maximal zwölf Sekunden. Kein Cloud-Schlüssel nötig.
- Musikbefehle: „Spotify öffnen“, „Musik abspielen“, „Musik pausieren“, „Weiter“, „Zurück“, „Lauter“, „Leiser“.
- USB-Mikrofon, Gerätemikrofon oder Bluetooth-Headset separat wählbar, mit Prüfung des tatsächlich verwendeten Eingangs. Für durchgehende Stereo-Musik wird ein separater Mikrofoneingang benötigt; das AirPods-Mikrofon führt auf dieser Verbindung zum Telefonie-/Mono-Modus.
- Grundlegende Android-Mediensteuerung des aktiven Players. Noch keine Spotify-Titelsuche, Playlist-Auswahl, App-Remote- oder Web-API-Integration.

## Bereits am Gerät geprüft

- **Internes Bluetooth-Senden funktioniert ohne Root:** Am oberen Bildschirmrand nach unten wischen → Kontrollzentrum → Kopfhörer. Die Hersteller-App schaltet dabei von Empfang auf Senden um.
- **AirPods Pro verbunden:** SBC-Stereo, 44,1 kHz / 16 Bit. Auch der Headset-Mikrofoneingang wird erkannt.
- **Speediance-Musik plus Geräteansage:** vom Nutzer gemeinsam über die AirPods gehört; Musikqualität beidseitig bestätigt. Anschließend wurde die Testmusik pausiert.
- **Spotify 9.2.4.2659:** APK-Signatur und Herausgeberzertifikat geprüft, installiert, vom Nutzer angemeldet. Streaming über AirPods sowie Play/Pause über das Overlay bestätigt. Spotify plus tatsächliche Geräteansage bleibt gesondert zu prüfen.
- **Overlay und Spracheingabe:** installiert, dargestellt und am Griff verschoben. Das deutsche Modell lädt erfolgreich. Eine nicht stummgeschaltete 16-kHz-Aufnahme und ihr automatisches Ende nach rund zwölf Sekunden sind technisch bestätigt. Die tatsächliche Erkennungsqualität bleibt im Sprechtest zu prüfen.
- **AirPods-Mikrofon:** tatsächliche SCO-Aufnahme bestätigt, aber erste Erkennung ungenau. Befehlsgrammatik nachgebessert. Gewünschter separater BOYA-USB-C-Empfänger wird trotz leuchtender LED derzeit noch nicht als USB-Audiogerät erkannt.
- **Externer USB-Host:** Ein am USB-A-Anschluss eingesteckter GenesysLogic-Hub wird im Kernel-Gerätebaum erkannt, bei ausgeschaltetem Hersteller-OTG-Schalter. Die Verbindung vom Hub zum BOYA-Empfänger ist noch zu klären.

Die ausgelesenen Bluetooth-Werte `A2DP Source=false / Sink=true` beschrieben nur den anfänglichen Empfangsmodus. Sie sind keine feste Hardware- oder Firmwaregrenze.

## Einstieg und Build

Bedienung, Build-Anleitung, Grenzen und genaue Installationsnachweise: **[Prototyp 0.1](docs/prototype-0.1.md)**.

```sh
python3 scripts/build.py
```

Voraussetzungen und Umgebungsvariablen stehen in der Build-Anleitung. Ergebnis: `dist/monster-companion-0.1.1.apk`. Abhängigkeiten und Modell werden anhand festgelegter SHA-256-Werte geprüft; die 13 Befehlsparserfälle und zusätzliche Grammatikprüfungen laufen während des Builds. Die APK ist eine lokal signierte Entwicklungsversion für ARM64.

## Architektur und nächste Schritte

Native Android-App in Java: `MainActivity` für Einrichtung, `OverlayService` für die schwebende Oberfläche, `SpeechEngine` für Vosk und begrenzte Mikrofonaufnahme, `MusicCommands` für die erlaubten Musikbefehle.

Das Ziel bleibt die gemeinsame lokale Ausgabe von Spotify-Musik und Geräteansagen über Lautsprecher oder Kopfhörer. Spotify Connect kann später als Fernsteuerung ergänzt werden; ein externer Connect-Player allein führt die lokalen Geräteansagen nicht zusammen.

Nächste praktische Prüfungen: Sprachmodell und Mikrofonaufnahme, deutsche Befehle, Spotify-Anmeldung und Streaming, Mediensteuerung und Zusammenspiel mit den Ansagen, schließlich das AirPods-Mikrofon bei laufender Musik. Wake Word und Playlist-Auswahl sind spätere Erweiterungen.

## Datenschutz und Umfang

Die Companion-App besitzt **keine Internetberechtigung** und speichert keine Audioaufnahmen. Geräteadressen, Konten, Diagnosedumps, Tokens, private Playlists und Signierschlüssel gehören nicht ins öffentliche Repository. Spotify ist eine separat installierte Anwendung mit eigener Anmeldung und eigenen Netzwerkzugriffen.

Widerstand, Gerätemotoren und Trainingsprogramme werden von diesem Prototyp nicht gesteuert.

## Weitere Dokumentation

- [Gerätecheck über WLAN-ADB](docs/device-check.md)
- [Audio- und Bluetooth-Machbarkeitsprüfung](docs/audio-feasibility.md)
- [USB-Host/OTG-Prüfung ohne Root und bestätigtes Rücksetzen](docs/usb-otg-check.md)
- [Lizenzen eingebundener Komponenten](THIRD_PARTY_NOTICES.md)
- [Vosk-Sprachmodelle](https://alphacephei.com/vosk/models)
- [Speediance: Bluetooth-Kopfhörerunterstützung](https://www.speediance.com/blogs/product-updates/speediance-product-updates-july-2026)
