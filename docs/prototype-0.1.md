# Prototyp 0.1

## Bedienung

Monster Companion öffnen und „Overlay starten“ wählen. Das Overlay lässt sich am MONSTER-Griff verschieben und mit × oder über die Benachrichtigung beenden. Es startet keine Aufnahme automatisch.

Mikrofonquelle wählen, „Mikrofon starten“ antippen und nach „Sprich jetzt“ sprechen. Bei erkannter Sprechpause, erneutem Antippen oder nach maximal zwölf Sekunden wird die Aufnahme beendet. Die erste Version zeigt den erkannten deutschen Text und führt bekannte Musikbefehle aus. Unbekannte Sätze verändern nichts.

| Spracheingabe | Wirkung |
| --- | --- |
| Spotify öffnen | Spotify-App öffnen |
| Musik abspielen | Play an den aktiven Android-Player senden |
| Musik pausieren | Pause an den aktiven Android-Player senden |
| Weiter / nächster Titel | Nächster Titel im aktiven Player |
| Zurück / vorheriger Titel | Vorheriger Titel im aktiven Player |
| Lauter / leiser | System-Medienlautstärke um eine Stufe ändern |

Die Play/Pause/Weiter-Tasten nutzen dieselbe Android-Mediensteuerung. Die App bestätigt das Senden eines Befehls, nicht dessen Ausführung im fremden Player. Spotify muss zunächst angemeldet sein und einmal Musik abspielen; ob es die Befehle auf dieser Firmware annimmt, muss nach der Anmeldung geprüft werden. Keine Titelsuche, Playlist-Auswahl oder Spotify-Connect-Geräteauswahl in 0.1.

## Mikrofon und Privatsphäre

- Deutsche Offline-Erkennung mit Vosk und `vosk-model-small-de-0.15`.
- Modell wird beim Start des Overlays lokal entpackt und geladen; erst danach ist die Mikrofontaste freigegeben.
- Keine Internetberechtigung, keine Cloud-Anfragen, keine Audioaufzeichnungen auf dem Dateisystem und keine Protokollierung erkannter Sätze.
- Standardmäßig wird ein USB-Mikrofon bevorzugt, sonst der vom System gemeldete eingebaute Eingang. Seine akustische Qualität ist noch nicht bestätigt.
- Optional Bluetooth-Headset: Android-Kommunikationsroute wird für die Aufnahme gewählt und anschließend freigegeben. Bei AirPods kann das während der Aufnahme Telefoniequalität oder einen anderen Ausgabeweg bewirken. Ein erfolgreicher Stereotest bei inaktivem Mikrofon bestätigt keine gleichzeitige Stereoaufnahme/-wiedergabe.
- Kein Wake Word, kein dauerhaftes Lauschen, kein automatischer Start nach Neustart.
- Keine Steuerung von Widerstand, Motoren oder Trainingsabläufen.

## Build

Native Android-App in Java, minSdk 26, targetSdk/compileSdk 33, zunächst ARM64. Der schlanke Build nutzt vorhandene Android SDK Build Tools und Googles D8 ohne Gradle-Installation. Benötigt werden Python 3.8+, Java 8 und Java 11 sowie Android SDK Build Tools 27.0.3. Andere Build-Tools-Versionen sind noch nicht getestet.

```sh
export ANDROID_SDK_ROOT=/path/to/android-sdk
export JAVA8_HOME=/path/to/jdk8
export JAVA11_HOME=/path/to/jdk11
python3 scripts/build.py
```

Die heruntergeladenen Bibliotheken, das deutsche Modell, Android API 33 und D8 werden gegen festgelegte SHA-256-Werte geprüft. Der Build führt außerdem die 13 Parserfälle in `tests/CommandTest.java` aus. Die signierte Entwicklungs-APK entsteht unter `dist/monster-companion-0.1.0.apk`. Der lokale Entwicklungsschlüssel liegt ausschließlich in `.build-cache/debug.keystore`; für spätere Updates denselben Schlüssel behalten. Keine Produktionssignierung oder Veröffentlichung im Play Store.

```sh
adb -s DEVICE:PORT install -r dist/monster-companion-0.1.0.apk
```

Die App bietet Oberflächen zur Erteilung der Mikrofon- und Overlay-Berechtigung. Auf dem Testgerät wurden diese sowie Benachrichtigungs- und Bluetooth-Verbindungsberechtigungen im Rahmen der beauftragten Installation über ADB erteilt.

## Technische Prototyp-Prüfung

- APK gebaut und Signatur geprüft, 13 Befehlsparserfälle erfolgreich.
- Auf dem Gym Monster installiert; Overlay sichtbar und am Griff verschiebbar.
- Deutsches Modell lädt auf dem Gerät erfolgreich; die Mikrofontaste wird anschließend freigegeben.
- Eine technische Aufnahmeprobe über Gerät/USB wurde durchgeführt: Android meldete aktive, nicht stummgeschaltete Aufnahme für `de.monstercompanion.app`, Mono-PCM mit 16 kHz / 16 Bit. Das AudioService-Protokoll bestätigt automatisches Ende nach rund 12,1 Sekunden. Keine Audiodatei gespeichert.
- Die reale Erkennungsqualität, Befehlsausführung in Spotify und Bluetooth-Mikrofonaufnahme sind durch diese technische Aufnahmeprobe noch nicht bestätigt.

## Spotify-Installation am 1. Dezember 2026

- Paket: `com.spotify.music`, Version **9.2.4.2659**, versionCode **148916405**.
- Unveränderte APK bezogen über [APKPure-Download](https://d.apkpure.net/b/APK/com.spotify.music?version=latest); der Link liefert zukünftig möglicherweise eine andere Version.
- Datei-SHA-256: `d8d18386b3a02db6530264b8cb981e42692603898d91a9b1ac65f4b1d3fad840`.
- Google `apksig` 8.3.2 bestätigte die APK-Signatur für Android 13 erfolgreich, ohne Verifikationsfehler.
- Signer-Zertifikat SHA-256: `6505b181933344f93893d586e399b94616183f04349cb572a9e81a3335e28ffd`; stimmt mit dem unabhängig [dokumentierten Spotify-Zertifikat](https://apk-scanner.com/app/com.spotify.music) überein. Das ist eine Signatur- und Identitätsprüfung, kein umfassendes Sicherheitsaudit.
- Installation erfolgreich; Spotify startete bis zur `LoginActivity`. Anmeldung erfolgt durch den Nutzer direkt am Gerät. Streaming und Medienbefehle sind vor erfolgreicher Anmeldung nicht bestätigt.

## Hörtest mit vorhandener Speediance-Musik

Vor der Installation des Prototyps wurde die vorhandene Speediance-Musik gestartet. Android meldete aktive A2DP-Wiedergabe über die verbundenen AirPods Pro in SBC-Stereo mit 44,1 kHz / 16 Bit. Der Nutzer bestätigte Musik in beiden Ohrhörern in normaler Qualität und anschließend auf die Aufforderung, eine Geräteansage auszulösen, die gemeinsame Hörbarkeit von Ansage und Musik. Eine automatische Musikabsenkung wurde nicht gemessen. Die Testmusik wurde anschließend pausiert. Das bestätigt den Ausgabeweg mit Speediance-Musik; Spotify und aktive Mikrofonaufnahme bleiben separate Tests.
