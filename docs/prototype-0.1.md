> Historische Dokumentation der Versionen 0.1.x. Aktuell: [Overlay 0.2.0](overlay-0.2.md). Die damaligen Aussagen zu ausschließlich Musikbefehlen und fehlender Internetberechtigung gelten für 0.1.x.

# Prototyp 0.1

Aktueller Build: **0.1.2**. Neu: „Bildschirm drehen“ über die normale Android-Systemeinstellungsfreigabe; siehe [Drehung und Gerätetest](screen-rotation.md). Nach dem ersten Sprechtest wurde die Erkennung auf die unterstützten Befehle plus einen Unbekannt-Pfad begrenzt. USB-, Geräte- und Bluetooth-Mikrofone sind jetzt getrennte Auswahlmöglichkeiten. Ein fehlender USB-Empfänger führt zu einer Fehlermeldung statt einem stillen Rückfall auf das Gerätemikrofon. Die Aufnahme überprüft außerdem den tatsächlich verwendeten Eingang.

## Bedienung

Monster Companion öffnen und „Overlay starten“ wählen. Das Overlay lässt sich am MONSTER-Griff verschieben und mit × oder über die Benachrichtigung beenden. Es startet keine Aufnahme automatisch.

Mikrofonquelle wählen, „Mikrofon starten“ antippen und nach „Sprich jetzt“ sprechen. Bei erkannter Sprechpause, erneutem Antippen oder nach maximal zwölf Sekunden wird die Aufnahme beendet. Die erste Version zeigt den erkannten deutschen Text und führt bekannte Musik- und Bildschirmbefehle aus. Unbekannte Sätze verändern nichts.

| Spracheingabe | Wirkung |
| --- | --- |
| Spotify öffnen | Spotify-App öffnen |
| Musik abspielen | Play an den aktiven Android-Player senden |
| Musik pausieren | Pause an den aktiven Android-Player senden |
| Weiter / nächster Titel | Nächster Titel im aktiven Player |
| Zurück / vorheriger Titel | Vorheriger Titel im aktiven Player |
| Lauter / leiser | System-Medienlautstärke um eine Stufe ändern |

Die Play/Pause/Weiter-Tasten nutzen dieselbe Android-Mediensteuerung. Die App bestätigt das Senden eines Befehls, nicht dessen Ausführung im fremden Player. Spotify muss zunächst angemeldet sein und einmal Musik abspielen. Auf dem Testgerät sind Play/Pause über das Overlay und erste Start-/Pause-Sprachbefehle mittlerweile bestätigt. Keine Titelsuche, Playlist-Auswahl oder Spotify-Connect-Geräteauswahl in 0.1.

## Mikrofon und Privatsphäre

- Deutsche Offline-Erkennung mit Vosk und `vosk-model-small-de-0.15`.
- Modell wird beim Start des Overlays lokal entpackt und geladen; erst danach ist die Mikrofontaste freigegeben.
- Keine Internetberechtigung, keine Cloud-Anfragen, keine Audioaufzeichnungen auf dem Dateisystem und keine Protokollierung erkannter Sätze.
- Standard ist nun ein ausdrücklich ausgewähltes USB-Mikrofon. Fehlt es, wird keine Aufnahme begonnen. Das Gerätemikrofon ist separat wählbar; seine akustische Qualität ist noch nicht bestätigt.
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

Die heruntergeladenen Bibliotheken, das deutsche Modell, Android API 33 und D8 werden gegen festgelegte SHA-256-Werte geprüft. Der Build führt außerdem die 18 Parserfälle in `tests/CommandTest.java` aus; zusätzlich werden alle 20 Grammatikphrasen auf eine Befehlszuordnung und das Vorhandensein des Unbekannt-Pfads geprüft. Die signierte Entwicklungs-APK entsteht unter `dist/monster-companion-0.1.2.apk`. Der lokale Entwicklungsschlüssel liegt ausschließlich in `.build-cache/debug.keystore`; für spätere Updates denselben Schlüssel behalten. Keine Produktionssignierung oder Veröffentlichung im Play Store.

```sh
adb -s DEVICE:PORT install -r dist/monster-companion-0.1.2.apk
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

## Folgetest mit angemeldetem Spotify und AirPods-Mikrofon

- Der Nutzer meldete sich bei Spotify an; Spotify spielte tatsächlich über die AirPods. Android meldete eine aktive Spotify-Mediensitzung (`state=3`), aktive A2DP-Wiedergabe und SBC-Stereo bei 44,1 kHz / 16 Bit.
- Die Overlay-Pausetaste erreichte Spotify: dessen Sitzung wechselte zu `state=2`. Play setzte die Sitzung wieder auf `state=3`. Damit ist der Mediensteuerungsweg unabhängig von der Spracherkennung bestätigt.
- Während der Headset-Sprachaufnahme meldeten AudioFlinger und AudioService `AUDIO_DEVICE_IN_BLUETOOTH_SCO_HEADSET`, aktive Aufnahme und `SCO_STATE_ACTIVE_INTERNAL`. Die Aufnahme erfolgte somit tatsächlich über das Headset. Nach Aufnahmeende war SCO wieder inaktiv und A2DP-Stereo verfügbar.
- Der Nutzer meldete ungenaue Erkennung sowie Mono-Musik während der Headset-Aufnahme. Durchgehende Stereo-Musik und AirPods-Mikrofonaufnahme sind mit diesem klassischen A2DP/HFP-Umschalten nicht erreicht. Deshalb wählte der Nutzer einen separaten BOYA-USB-C-Empfänger für die Eingabe.
- Der erste unbeschränkte Sprachdecoder wurde durch eine Musikbefehlsgrammatik ersetzt. Die Korrektur ist gebaut und installiert; eine verbesserte reale Erkennungsqualität ist damit noch nicht bestätigt.
- BOYA-Empfänger laut Nutzer direkt per USB-C eingesteckt, LED leuchtet auch nach erneutem Einstecken. Android enumerierte jedoch weiterhin kein zusätzliches USB-Gerät und keine zusätzliche USB-Audiokarte. Der USB-Daten-/Host-Pfad ist deshalb vor einem BOYA-Aufnahmetest zu klären. Stromversorgung allein bestätigt keine USB-Datenverbindung.
- Version 0.1.1 ist installiert. Ihr Fehlerpfad wurde am Gerät geprüft: Bei gewähltem USB-Mikrofon und fehlendem Empfänger erscheint „USB-Mikrofon nicht erkannt · Empfänger prüfen“; es wird keine Aufnahme begonnen, SCO bleibt inaktiv. Die App weicht nicht auf das AirPods- oder Gerätemikrofon aus.
- Der gemeinsame Hörtest **Spotify plus tatsächliche Geräteansage** bleibt offen. Der frühere Hörtest mit Speediance-Musik bestätigt diesen separaten Spotify-Test nicht.

Der anschließend getestete Hersteller-OTG-Schalter aktivierte keinen BOYA-Eingang und meldete den internen Touchscreen ab. Er wurde auf den ursprünglichen Wert `0` zurückgesetzt; der Touchscreen wurde danach wieder im USB- und Eingabesystem erkannt. Details: [USB-Host-/OTG-Prüfung](usb-otg-check.md).

### BOYA-Anschluss anschließend gelöst

Nach Umstecken in die richtige USB-C-Datenbuchse des am USB-A-Anschluss verwendeten Hubs wurde der BOYA mini 2 als USB-Audiogerät und Mikrofoneingang erkannt. Hardwareformat: 48 kHz, 24 Bit, zwei Kanäle. Android stellte der Companion-App daraus den angeforderten 16-kHz-Mono-PCM-Stream bereit.

Während einer tatsächlichen Aufnahme zeigten die Diagnosen gleichzeitig `AUDIO_DEVICE_IN_USB_DEVICE`, aktive Spotify-Wiedergabe über SBC-Stereo mit 44,1 kHz / 16 Bit und `SCO_STATE_INACTIVE`. Die separate BOYA-Eingabe vermeidet also den zuvor beobachteten Telefonie-/Mono-Modus während der AirPods-Aufnahme.

„Musik pausieren“ wurde erkannt, der Medienbefehl gesendet und Spotify anschließend im Pausenzustand bestätigt. Weitere Befehle und die Erkennungszuverlässigkeit unter Trainingsgeräuschen sind damit noch nicht umfassend getestet.

### Abschließende Hörtest-Rückmeldung

Der Nutzer bestätigte anschließend ausdrücklich:

1. „Musik abspielen“ wird über den BOYA erkannt und startet Spotify über die AirPods.
2. Nach Auslösen einer normalen Geräteansage sind Spotify-Musik und Ansage gemeinsam über die AirPods hörbar; die Musik bleibt Stereo.

Zusammen mit der beobachteten USB-Aufnahme bei gleichzeitig aktiver A2DP-Stereoausgabe und inaktivem SCO ist damit der erste durchgängige Test bestanden. Die Hörbarkeit stammt aus der Rückmeldung des Nutzers; es wurde keine Audioaufnahme zur unabhängigen Auswertung angelegt. Automatische Musikabsenkung, längere Sitzungen und Erkennungszuverlässigkeit bei Trainingsgeräuschen bleiben ungemessen.
