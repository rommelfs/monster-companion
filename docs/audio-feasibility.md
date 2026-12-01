# Spotify und gemeinsame Audioausgabe

Stand: 1. Dezember 2026. Nur lesende ADB-Prüfung; keine Installation, keine Änderung von Bluetooth-Profilen, kein Wiedergabetest.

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

Die ausgelesenen Firmwarewerte lauten:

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

**Ergebnis:** Eine gewöhnliche Stereo-Bluetooth-Kopfhörerausgabe ist in der aktuellen Konfiguration nicht freigeschaltet. Eine grundsätzliche Hardware-Unfähigkeit ist damit nicht bewiesen. Firmwareänderungen wurden nicht versucht. Als separat zu prüfende Alternative käme ein Android-kompatibler USB-Audio-Bluetooth-Sender infrage; dessen Mikrofon-Rückkanal wäre gesondert zu prüfen.

## Noch erforderliche praktische Tests

1. Aktuelle offizielle Spotify-Installationsdateien beschaffen, Paket und Signatur prüfen und installieren.
2. Spotify starten und Anmeldung durch den Nutzer direkt am Gerät abschließen.
3. Musik über die Lautsprecher abspielen und eine normale Geräteansage auslösen; Stream, Audiofokus und wahrgenommene Lautstärke prüfen.
4. Unterstützten Kopfhörer-Ausgabeweg klären und denselben Test darüber wiederholen.
5. Zusätzlich Headset-Mikrofon einschalten und Routing sowie Musikqualität während der Aufnahme testen.

## Quellen

- [Spotify: unterstützte Geräte](https://support.spotify.com/us/article/supported-devices-for-spotify/)
- [Spotify: offizielle Downloads](https://www.spotify.com/us/download/other/)
- [Spotify: historischer APK-Direktdownload nicht mehr gepflegt](https://community.spotify.com/forum/en/discussion/comment/5324439)
- [Android: Audiofokus und Musikabsenkung](https://developer.android.com/media/optimize/audio-focus)
- [Android-Systemeigenschaften der Bluetooth-Profile](https://android.googlesource.com/platform/system/libsysprop/+/refs/heads/main/srcs/android/sysprop/BluetoothProperties.sysprop)
