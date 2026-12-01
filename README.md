# Monster Companion

Ein unabhängiges Community-Projekt für ein Android-Overlay auf dem Speediance Gym Monster: Spracheingaben über ein angeschlossenes Mikrofon und Spotify-Steuerung während des Trainings.

**Status:** Projektstart und Machbarkeitsprüfung. Noch keine Android-App, keine APK und keine am Gerät bestätigte Funktion. Nicht mit Speediance oder Spotify verbunden.

## Ziel

- Ein kleines, verschiebbares Overlay über der Trainings-App.
- Spracheingaben auf Deutsch, zunächst über eine Mikrofontaste (Push-to-talk).
- Mikrofonquellen: eingebautes Mikrofon, USB-Mikrofon oder verbundenes Bluetooth-Headset.
- Musikbefehle wie „Musik pausieren“, „Weiter“ und später „Spiele meine Trainingsplaylist“.
- Spotify-Musik und Geräteansagen gemeinsam auf dem Gym Monster ausgeben, wahlweise über Lautsprecher oder Kopfhörer. Spotify Connect ist eine optionale Fernsteuerung der lokalen Wiedergabe.
- Installation und Diagnose über die vorhandene WLAN-ADB-Schnittstelle.

## Vorgeschlagene Architektur

Native Android-App in Kotlin. Ein Overlay-Service zeigt die Bedienelemente; ein separat austauschbares Spracherkennungsmodul liefert Text an einen Befehlsparser. Ein Spotify-Adapter führt Musikbefehle aus und meldet den Wiedergabestatus zurück.

Für Android ab API 26 ist `TYPE_APPLICATION_OVERLAY` mit `SYSTEM_ALERT_WINDOW` vorgesehen. Mikrofonzugriff erfordert `RECORD_AUDIO` und je nach Android-Version passende Service- und Laufzeitberechtigungen. Die tatsächliche Android-Version wird vor Festlegung von minSdk und targetSdk geprüft.

Zunächst wird geprüft, ob ein Android-Spracherkennungsdienst vorhanden ist. Auf einer angepassten Gerätefirmware darf das nicht vorausgesetzt werden. Alternativ kommen ein lokales Erkennungsmodell oder ein ausdrücklich konfigurierter externer Dienst infrage. `SpeechRecognizer` ist nicht für dauerhafte Erkennung gedacht; eine spätere Aktivierung per Wake Word benötigt eine eigene Lösung. Erkennung darf nicht unbemerkt Audio übertragen.

Bluetooth-Headsets werden als eigene Eingabequelle berücksichtigt. Für klassische Headsets ist ein Mikrofonprofil (HFP/SCO) erforderlich; A2DP allein liefert keinen Mikrofoneingang. Unter Android 13 wird die Kommunikationsroute über `AudioManager.setCommunicationDevice` gewählt und anschließend wieder freigegeben. Mikrofonaufnahme und gleichzeitige Musikwiedergabe müssen auf der Gerätefirmware getestet werden, einschließlich möglicher Änderungen an Ausgabe und Musikqualität.

Für Spotify werden zwei Adapter vorgesehen:

- **Spotify Connect / Web API:** Das Overlay steuert ein verfügbares Spotify-Wiedergabegerät nach OAuth-Anmeldung. Auf dem Gym Monster selbst muss dafür keine Spotify-App installiert sein. Für die Playback-Steuerung ist Spotify Premium erforderlich. Benötigte Scopes: `user-read-playback-state` und `user-modify-playback-state`. Geräte können eingeschränkt oder über die API nicht verfügbar sein; die Geräteauswahl muss das abfangen.
- **App Remote für lokale Wiedergabe:** Die offizielle Spotify-App muss auf dem Gym Monster installiert, angemeldet und kompatibel sein. Die Integration benötigt eine registrierte Spotify-Developer-App, Client-ID und Redirect-URI sowie je nach Funktion Premium.

Die Connect-Steuerung macht den Gym Monster nicht automatisch zum Spotify-Empfänger. Soll die Musik aus seinen Lautsprechern kommen, wird zusätzlich ein geeigneter lokaler Player oder ein separat zu prüfender Audio-Zuspielweg benötigt. Das Projekt implementiert keinen eigenen Spotify-Streaming-Player.

## Erste Geräteprüfung

Die vertiefte Prüfung von Spotify, gemeinsamem Audio und Bluetooth steht in [docs/audio-feasibility.md](docs/audio-feasibility.md). Das interne A2DP-Sendeprofil wurde über **Kontrollzentrum → Kopfhörer** in der unveränderten Speediance-App erfolgreich aktiviert, ohne Root oder Firmwareänderung. AirPods Pro verbanden sich mit **SBC in Stereo bei 44,1 kHz / 16 Bit**; auch ihr Mikrofoneingang wird erkannt. Hörtest, Spotify-Start, gemeinsames Abspielen und Mikrofonaufnahme sind noch praktisch zu testen.

Siehe [docs/device-check.md](docs/device-check.md). Die lesende Prüfung am 1. Dezember 2026 ergab Android 13 (API 33), ARM64, eine vorhandene Overlay-Einstellungsseite und einen vom Audiosystem gemeldeten eingebauten Mikrofoneingang. Kein externer Audioeingang und kein Android-Spracherkennungsdienst waren registriert; Spotify und Google Play waren nicht installiert. Overlay-Anzeige, tatsächliche Audioaufnahme, Bluetooth-Routing und Spotify-Wiedergabe sind noch nicht praktisch bestätigt.

## Meilensteine

1. ADB-Verbindung herstellen und Gerätefähigkeiten erfassen.
2. Minimale APK installieren und ein verschiebbares Overlay anzeigen.
3. Das angeschlossene Mikrofon testen und einen Sprachbefehl erkennen.
4. Spotify anmelden, verbinden und Play/Pause/Weiter testen.
5. Zusammenspiel während eines Trainings prüfen: Audiofokus, Musiklautstärke, Sprachverständlichkeit und Bedienbarkeit.
6. Optional Wake Word und Playlist-Auswahl ergänzen.

Die erste Ausbaustufe umfasst Musik und Spracheingabe. Eine Steuerung von Widerstand, Trainingsprogramm oder Gerätemotoren ist nicht Teil dieses Entwurfs.

## Entwicklung und Datenschutz

ADB-Zugänge, Geräte-IP-Adressen, Tokens, private Playlists, Aufnahmen und Diagnoseausgaben gehören nicht ins öffentliche Repository. Client-Secrets gehören nicht in eine Android-APK. Eine OAuth-Implementierung muss einen für mobile Apps geeigneten Ablauf verwenden.

Es gibt noch kein Build-System. Dieses wird nach der Geräteprüfung eingerichtet.

## Referenzen

- [Android: Overlay-Fenster](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#TYPE_APPLICATION_OVERLAY)
- [Android: SpeechRecognizer](https://developer.android.com/reference/android/speech/SpeechRecognizer)
- [Android: ADB](https://developer.android.com/tools/adb)
- [Spotify: Android SDK Getting Started](https://developer.spotify.com/documentation/android/tutorials/getting-started)
- [Spotify: App Remote SDK](https://spotify.github.io/android-sdk/app-remote-lib/)

- [Android: Bluetooth-Audiorouting](https://developer.android.com/develop/connectivity/bluetooth/ble-audio/audio-manager)
- [Spotify: verfügbare Connect-Geräte](https://developer.spotify.com/documentation/web-api/reference/get-a-users-available-devices)
- [Spotify: Wiedergabe übertragen](https://developer.spotify.com/documentation/web-api/reference/transfer-a-users-playback)
