# Geräteprüfung über WLAN-ADB

Voraussetzung: Android SDK Platform Tools (`adb`) auf dem Entwicklungsrechner. IP-Adresse und Ports werden lokal eingesetzt und nicht eingecheckt.

## Verbindung

Bei moderner Android-WLAN-Kopplung zeigt das Gerät einen separaten Pairing-Port und einen Verbindung-Port an:

```sh
adb pair DEVICE_IP:PAIRING_PORT
adb connect DEVICE_IP:DEBUG_PORT
adb devices -l
```

Bei bereits freigeschaltetem älterem TCP-ADB genügt eventuell `adb connect DEVICE_IP:DEBUG_PORT`. Keine Ports oder Root-Rechte voraussetzen. Bei mehreren Geräten jeden folgenden Befehl mit `adb -s DEVICE_IP:DEBUG_PORT ...` ausführen.

## Nur lesende Basisdiagnose

```sh
adb shell getprop ro.build.version.release
adb shell getprop ro.build.version.sdk
adb shell getprop ro.product.cpu.abilist
adb shell wm size
adb shell wm density
adb shell pm list features
adb shell pm list packages com.spotify.music
adb shell settings get secure voice_recognition_service
adb shell dumpsys audio
```

Die Diagnose bleibt lokal. Vor dem Teilen auf persönliche Daten prüfen. Ein gesetzter Spracherkennungsdienst garantiert noch keine funktionierende Erkennung.

## Anschließend interaktiv testen

- Herstellerfirmware und Gerätemodell festhalten.
- Ist die Installation eigener APKs möglich?
- Lässt sich die Berechtigung „Über anderen Apps einblenden“ erteilen?
- Wird das angeschlossene Mikrofon als Eingabegerät erkannt? Anschlussart festhalten: USB, Bluetooth oder andere.
- Funktioniert die Audioaufnahme tatsächlich über dieses Mikrofon?
- Ist eine deutsche Spracherkennung verfügbar, und arbeitet sie lokal oder über einen Dienst?
- Lässt sich die offizielle Spotify-App installieren, anmelden und abspielen?
- Bleibt das Overlay während der Trainings-App sichtbar und bedienbar?
- Funktionieren Musik und Aufnahme zusammen ohne störende Rückkopplung oder Audiofokus-Probleme?

Noch keine App installieren, Berechtigungen verändern oder Firmware-Eingriffe ausführen, nur um diese Checkliste abzuhaken. Diese Schritte folgen erst mit einer konkreten Test-APK.
