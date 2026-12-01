# Monster Companion

Ein unabhängiger Android-Begleiter für den **Speediance Gym Monster**: verschiebbares Overlay, deutsche Offline-Spracheingabe und Musiksteuerung während des Trainings.

**Status: Prototyp 0.1.2.** APK gebaut und auf einem Gym Monster 2 mit Android 13 installiert. Nicht mit Speediance oder Spotify verbunden.

## Erste Version

- Verschiebbares Overlay mit Mikrofontaste, Textanzeige, Play/Pause/Weiter und Spotify-Start.
- Lokale deutsche Spracherkennung mit Vosk; Aufnahme nur nach Antippen, maximal zwölf Sekunden. Kein Cloud-Schlüssel nötig.
- „Bildschirm drehen“: 180° drehen und beim nächsten Aufruf die vorherige Dreheinstellung wiederherstellen. Benötigt die Android-Freigabe „Systemeinstellungen ändern“, kein Root oder GMVoice.
- Musikbefehle: „Spotify öffnen“, „Musik abspielen“, „Musik pausieren“, „Weiter“, „Zurück“, „Lauter“, „Leiser“.
- USB-Mikrofon, Gerätemikrofon oder Bluetooth-Headset separat wählbar, mit Prüfung des tatsächlich verwendeten Eingangs. Für durchgehende Stereo-Musik wird ein separater Mikrofoneingang benötigt; das AirPods-Mikrofon führt auf dieser Verbindung zum Telefonie-/Mono-Modus.
- Grundlegende Android-Mediensteuerung des aktiven Players. Noch keine Spotify-Titelsuche, Playlist-Auswahl, App-Remote- oder Web-API-Integration.

## Bereits am Gerät geprüft

- **Internes Bluetooth-Senden funktioniert ohne Root:** Am oberen Bildschirmrand nach unten wischen → Kontrollzentrum → Kopfhörer. Die Hersteller-App schaltet dabei von Empfang auf Senden um.
- **AirPods Pro verbunden:** SBC-Stereo, 44,1 kHz / 16 Bit. Auch der Headset-Mikrofoneingang wird erkannt.
- **Speediance-Musik plus Geräteansage:** vom Nutzer gemeinsam über die AirPods gehört; Musikqualität beidseitig bestätigt. Anschließend wurde die Testmusik pausiert.
- **Spotify 9.2.4.2659:** APK-Signatur und Herausgeberzertifikat geprüft, installiert, vom Nutzer angemeldet. Streaming über AirPods sowie Play/Pause über das Overlay bestätigt. Der Nutzer bestätigte anschließend auch Spotify-Musik und tatsächliche Geräteansage gemeinsam über die AirPods bei erhaltener Stereo-Musik.
- **Overlay und Spracheingabe:** installiert, dargestellt und am Griff verschoben. Deutsches Modell und Aufnahme funktionieren. „Musik pausieren“ wurde über den BOYA erkannt und Spotify pausierte anschließend tatsächlich; der Nutzer bestätigte ebenfalls das Starten mit „Musik abspielen“. Das sind erfolgreiche erste Tests, noch keine umfassende Erkennungsbewertung.
- **Mikrofon und Stereo:** Die AirPods-Mikrofonaufnahme führt zum Telefonie-/Mono-Modus. Mit dem separaten **BOYA mini 2 über USB** wurden dagegen tatsächliche Mikrofonaufnahme und gleichzeitig laufende Spotify-Musik über A2DP-Stereo bestätigt; SCO blieb aus.
- **Funktionierender USB-Weg:** Gym Monster **USB-A → Daten-Hub → USB-C-Datenbuchse → BOYA mini 2**. Die falsche USB-C-Buchse am Hub hatte zunächst nur Strom geliefert. Ein Aktivieren des Hersteller-OTG-Schalters ist für den funktionierenden Datenweg nicht erforderlich.

Die ausgelesenen Bluetooth-Werte `A2DP Source=false / Sink=true` beschrieben nur den anfänglichen Empfangsmodus. Sie sind keine feste Hardware- oder Firmwaregrenze.

## Einstieg und Build

Bedienung, Build-Anleitung, Grenzen und genaue Installationsnachweise: **[Prototyp 0.1](docs/prototype-0.1.md)**.

```sh
python3 scripts/build.py
```

Voraussetzungen und Umgebungsvariablen stehen in der Build-Anleitung. Ergebnis: `dist/monster-companion-0.1.2.apk`. Abhängigkeiten und Modell werden anhand festgelegter SHA-256-Werte geprüft; die 18 Befehlsparserfälle und zusätzliche Grammatikprüfungen laufen während des Builds. Die APK ist eine lokal signierte Entwicklungsversion für ARM64.

## Architektur und nächste Schritte

Native Android-App in Java: `MainActivity` für Einrichtung, `OverlayService` für die schwebende Oberfläche, `SpeechEngine` für Vosk und begrenzte Mikrofonaufnahme, `VoiceCommands` für die Sprachgrammatik und Befehlszuordnung, `MusicCommands` für Musik und `ScreenCommands` für die rootfreie Bildschirmdrehung.

Das Ziel bleibt die gemeinsame lokale Ausgabe von Spotify-Musik und Geräteansagen über Lautsprecher oder Kopfhörer. Spotify Connect kann später als Fernsteuerung ergänzt werden; ein externer Connect-Player allein führt die lokalen Geräteansagen nicht zusammen.

Der erste durchgängige Test mit BOYA-USB-Mikrofon, deutschen Start-/Pause-Befehlen, Spotify und Geräteansagen über Stereo-AirPods ist bestanden. Noch nicht umfassend geprüft sind Erkennungszuverlässigkeit unter Trainingsgeräuschen, längere Sitzungen und Wiederverbindung nach Neustart. Wake Word und Playlist-Auswahl sind spätere Erweiterungen. Das AirPods-Mikrofon bleibt wegen des beobachteten Telefonie-/Mono-Modus eine Alternative für kurze Eingaben, nicht die bevorzugte Lösung für kontinuierliche Stereo-Musik.

## Datenschutz und Umfang

Die Companion-App besitzt **keine Internetberechtigung** und speichert keine Audioaufnahmen. Geräteadressen, Konten, Diagnosedumps, Tokens, private Playlists und Signierschlüssel gehören nicht ins öffentliche Repository. Spotify ist eine separat installierte Anwendung mit eigener Anmeldung und eigenen Netzwerkzugriffen.

Widerstand, Gerätemotoren und Trainingsprogramme werden von diesem Prototyp nicht gesteuert.

## Weitere Dokumentation

- [Bildschirmdrehung: Einrichtung und Gerätetest](docs/screen-rotation.md)
- [Extrahierte Gerätesteuerbefehle und offene Integrationsfragen](docs/device-commands.md)
- [Gerätecheck über WLAN-ADB](docs/device-check.md)
- [Audio- und Bluetooth-Machbarkeitsprüfung](docs/audio-feasibility.md)
- [USB-Host/OTG-Prüfung ohne Root und bestätigtes Rücksetzen](docs/usb-otg-check.md)
- [Lizenzen eingebundener Komponenten](THIRD_PARTY_NOTICES.md)
- [Vosk-Sprachmodelle](https://alphacephei.com/vosk/models)
- [Speediance: Bluetooth-Kopfhörerunterstützung](https://www.speediance.com/blogs/product-updates/speediance-product-updates-july-2026)
