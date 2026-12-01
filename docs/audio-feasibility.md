# Spotify und gemeinsame Audioausgabe

Stand: 1. Dezember 2026. ADB-Prüfung und anschließend bestätigter Bluetooth-Moduswechsel über die unveränderte Hersteller-App. Keine Installation, kein Root und keine Firmwareänderung; noch kein Wiedergabetest.

**Nachtrag:** Danach wurden die Hörtests mit Speediance-Musik bestanden sowie Spotify und der erste Companion-Prototyp installiert. Der aktuelle Stand und die Grenzen dieser Folgetests stehen in [Prototyp 0.1](prototype-0.1.md). Die nachstehenden Punkte dokumentieren die ursprüngliche Machbarkeitsprüfung vor diesen Installationen.

## Ziel

Spotify-Musik und die bestehenden Geräteansagen sollen auf dem Gym Monster zusammenlaufen. Die Ausgabe soll wahlweise über dessen Lautsprecher oder verbundene Kopfhörer erfolgen. Spotify Connect darf als Fernsteuerung dienen; ein externer Connect-Player allein erfüllt das gemeinsame lokale Ausgabeziel nicht.

## Spotify direkt auf dem Gerät

- Android 13 / API 33, ARM64. Android erfüllt die von Spotify veröffentlichte Mindestanforderung (Android 7 oder neuer zum Prüfzeitpunkt).
- Rund 91 GB freier Speicher laut Dateisystemabfrage.
- Spotify, Google Play Store und Google Play Services sind nicht installiert.
- Spotify verweist auf der offiziellen Downloadseite für Android auf Google Play und Amazon. Dort wurde keine aktuelle direkt installierbare APK angeboten. Der historische Direktdownload ist laut Spotify nicht mehr gepflegt und kein geeigneter Testkandidat.
- Eine aktuelle, unveränderte und verifizierbare Spotify-Installation ist Voraussetzung für den praktischen Test. Möglich ist die Übernahme der Installationsdateien aus einer vorhandenen offiziellen Android-Installation; bei Split-APKs müssen alle passenden Bestandteile berücksichtigt werden.

**Ergebnis:** Android-Voraussetzung erfüllt; Installation, Start, Anmeldung und Streaming auf dieser Firmware bleiben unbestätigt. Fehlende Google-Dienste allein beweisen weder Funktion noch Inkompatibilität.

## Gemeinsame Ausgabe über Lautsprecher

- Der aktuelle Medienausgang ist `AUDIO_DEVICE_OUT_SPEAKER`.
- AudioFlinger meldet Mixer-Ausgänge mit 48 kHz und Stereo.
- Medien-, TTS- und weitere relevante Streams sind derzeit auf den Lautsprecher geroutet.
- Die Trainings-App setzt laut AudioService-Protokoll die Lautstärke von `STREAM_MUSIC` und `STREAM_VOICE_CALL`.
- Zum Prüfzeitpunkt lief keine Ansage und keine Spotify-Wiedergabe. Die konkrete Zuordnung der Geräteansagen zu einem Stream ist damit noch nicht bestimmt.

**Ergebnis:** Die Infrastruktur für gemeinsame lokale Ausgabe ist vorhanden. Ob Spotify und Geräteansagen gleichzeitig hörbar bleiben, pausieren oder einander absenken, muss mit echter Wiedergabe geprüft werden. Android-Audiofokus ermöglicht Musikabsenkung, garantiert aber nicht, dass die unveränderte Trainings-App dafür den passenden Fokus anfordert. Ein Overlay kann fremde Ansagen nicht ohne Weiteres automatisch erkennen oder deren Fokusverhalten ändern.

## Ausgabe über Bluetooth-Kopfhörer

Die anfangs ausgelesenen Werte im Empfangsmodus lauteten:

```text
bluetooth.profile.a2dp.source.enabled=false
bluetooth.profile.a2dp.sink.enabled=true
bluetooth.profile.avrcp.target.enabled=false
bluetooth.profile.avrcp.controller.enabled=true
bluetooth.profile.hfp.ag.enabled=true
```

- Bluetooth war während dieser Prüfung ausgeschaltet; kein Headset war verbunden.
- Der Gym Monster ist für A2DP-Musikempfang konfiguriert. Das A2DP-Sendeprofil für gewöhnliche Stereo-Bluetooth-Kopfhörer ist deaktiviert.
- In der Audio-HAL sind zwar A2DP-Ausgaberouten deklariert. Diese allein aktivieren das Bluetooth-Sendeprofil nicht.
- Das aktivierte HFP-Profil ist ein Ansatz für Headset-Mikrofon und Telefonieaudio; es bestätigt keine hochwertige Stereo-Musikausgabe.
- Die A2DP-Profileinstellungen sind Android-Systemkonfiguration (`bluetooth_config_prop`); die öffentliche Sysprop-Schnittstelle ist lesend. Eine normale Overlay-App kann diese Herstellerkonfiguration nicht einfach umstellen. Ob es eine Herstellereinstellung oder einen unterstützten Umschaltweg gibt, bleibt offen.

### Hersteller-Umschalter erfolgreich geprüft

Die erste Einschätzung war unvollständig: Das ausgeschaltete A2DP-Sendeprofil war ein Betriebsmodus, keine feste Sperre. Speediance dokumentiert Bluetooth-Kopfhörerunterstützung für Gym Monster 2 und neuere Geräte. Die Oberfläche des geprüften Geräts identifiziert sich als Gym Monster 2, die installierte Speediance-App hat Version 3.14.01.

Der vorhandene Weg ist **am oberen Bildschirmrand nach unten wischen → Kontrollzentrum → Kopfhörer**. Schon das Öffnen des Kopfhörerdialogs schaltete die Hersteller-App erfolgreich auf Senden um:

```text
bluetooth.profile.a2dp.source.enabled=true
bluetooth.profile.a2dp.sink.enabled=false
bluetooth.profile.avrcp.target.enabled=true
bluetooth.profile.avrcp.controller.enabled=false
bluetooth_disabled_profiles=2048
Bluetooth: ON
Enabled Profile Services: A2dpService, AvrcpTargetService, …
```

Die unveränderte Hersteller-App enthält dafür einen nativen A2DP-Moduswechsel. Für Android 13 aktualisiert dieser sowohl die Profilmaske als auch die A2DP-/AVRCP-Systemwerte und startet Bluetooth neu. Der aktivierte A2DP-Sendedienst wurde anschließend über `dumpsys bluetooth_manager` bestätigt. Ein direkter Schreibzugriff einer gewöhnlichen Overlay-App ist dafür nicht nötig.

**Ergebnis:** Das interne Stereo-Sendeprofil lässt sich am geprüften Gerät über eine normale Hersteller-Einstellung ohne Root, neue APK oder Firmwareänderung aktivieren. Der Kopfhörerdialog wurde geöffnet gelassen. Eine dauerhaft erhaltene Einstellung nach Geräte-Neustart wurde nicht geprüft.

### AirPods-Verbindung bestätigt

Im Anschluss verbanden sich AirPods Pro erfolgreich. Der Herstellerdialog zeigte sowohl Kopfhörer als auch Mikrofon als verbunden an. Die Android-Diagnose bestätigte:

- `A2dpService`: `CONNECTED`, Kopfhörer als aktives Gerät ausgewählt.
- Ausgehandelter Codec: **SBC, 44.100 Hz, 16 Bit, STEREO**.
- A2DP-Ausgang in der Audio-Policy vorhanden, mit Stereo-Kanalmaske `0x0003`.
- Bluetooth-SCO-Headset-Mikrofon als verfügbarer Eingang gemeldet, Mono mit 8/16 kHz.
- Keine Musik gestartet (`mIsPlaying=false`).

Damit sind die Verbindung und der ausgehandelte Stereo-Modus bestätigt. Ein Hörtest sowie Spotify-Musik zusammen mit Geräteansagen wurden noch nicht durchgeführt. Der registrierte Mikrofoneingang ist noch kein erfolgreicher Aufnahmetest; insbesondere kann seine Nutzung Ausgabeweg und Musikqualität verändern.

## Noch erforderliche praktische Tests

1. Aktuelle offizielle Spotify-Installationsdateien beschaffen, Paket und Signatur prüfen und installieren.
2. Spotify starten und Anmeldung durch den Nutzer direkt am Gerät abschließen.
3. Musik über die Lautsprecher abspielen und eine normale Geräteansage auslösen; Stream, Audiofokus und wahrgenommene Lautstärke prüfen.
4. AirPods über das Hersteller-Kopfhörermenü verbinden, A2DP-Codec und Stereo-Kanäle prüfen und den Wiedergabetest darüber wiederholen.
5. Zusätzlich Headset-Mikrofon einschalten und Routing sowie Musikqualität während der Aufnahme testen.

## Quellen

- [Spotify: unterstützte Geräte](https://support.spotify.com/us/article/supported-devices-for-spotify/)
- [Spotify: offizielle Downloads](https://www.spotify.com/us/download/other/)
- [Spotify: historischer APK-Direktdownload nicht mehr gepflegt](https://community.spotify.com/forum/en/discussion/comment/5324439)
- [Android: Audiofokus und Musikabsenkung](https://developer.android.com/media/optimize/audio-focus)
- [Android-Systemeigenschaften der Bluetooth-Profile](https://android.googlesource.com/platform/system/libsysprop/+/refs/heads/main/srcs/android/sysprop/BluetoothProperties.sysprop)
- [Speediance: Bluetooth-Kopfhörerunterstützung für Gym Monster 2 und neuer](https://www.speediance.com/blogs/product-updates/speediance-product-updates-july-2026)
- [Apple: AirPods mit Nicht-Apple-Geräten koppeln](https://support.apple.com/de-de/guide/airpods/-dev499c9718b/web)
