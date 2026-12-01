# Monster Companion

Ein unabhängiges Community-Projekt für ein Android-Overlay auf dem Speediance Gym Monster: Spracheingaben über ein angeschlossenes Mikrofon und Spotify-Steuerung während des Trainings.

**Status:** Projektstart und Machbarkeitsprüfung. Noch keine Android-App, keine APK und keine am Gerät bestätigte Funktion. Nicht mit Speediance oder Spotify verbunden.

## Ziel

- Ein kleines, verschiebbares Overlay über der Trainings-App.
- Spracheingaben auf Deutsch, zunächst über eine Mikrofontaste (Push-to-talk).
- Musikbefehle wie „Musik pausieren“, „Weiter“ und später „Spiele meine Trainingsplaylist“.
- Spotify-Wiedergabe auf dem Gym Monster, sofern die Spotify-App auf dessen Firmware läuft.
- Installation und Diagnose über die vorhandene WLAN-ADB-Schnittstelle.

## Vorgeschlagene Architektur

Native Android-App in Kotlin. Ein Overlay-Service zeigt die Bedienelemente; ein separat austauschbares Spracherkennungsmodul liefert Text an einen Befehlsparser. Ein Spotify-Adapter führt Musikbefehle aus und meldet den Wiedergabestatus zurück.

Für Android ab API 26 ist `TYPE_APPLICATION_OVERLAY` mit `SYSTEM_ALERT_WINDOW` vorgesehen. Mikrofonzugriff erfordert `RECORD_AUDIO` und je nach Android-Version passende Service- und Laufzeitberechtigungen. Die tatsächliche Android-Version wird vor Festlegung von minSdk und targetSdk geprüft.

Zunächst wird geprüft, ob ein Android-Spracherkennungsdienst vorhanden ist. Auf einer angepassten Gerätefirmware darf das nicht vorausgesetzt werden. Alternativ kommen ein lokales Erkennungsmodell oder ein ausdrücklich konfigurierter externer Dienst infrage. `SpeechRecognizer` ist nicht für dauerhafte Erkennung gedacht; eine spätere Aktivierung per Wake Word benötigt eine eigene Lösung. Erkennung darf nicht unbemerkt Audio übertragen.

Für Spotify ist zunächst App Remote vorgesehen: Die offizielle Spotify-App muss auf demselben Gerät installiert, angemeldet und kompatibel sein. Dazu sind eine registrierte Spotify-Developer-App, Client-ID und Redirect-URI nötig. Für bestimmte Wiedergabefunktionen ist Premium erforderlich. Das Overlay steuert die Spotify-App; es implementiert keinen eigenen Spotify-Streaming-Player.

## Erste Geräteprüfung

Siehe [docs/device-check.md](docs/device-check.md). Noch offen sind Android-Version, CPU-Architektur, Overlay-Berechtigung, Mikrofon-Routing, vorhandene Spracherkennung und Spotify-Kompatibilität. Geräteprüfungen sind noch nicht durchgeführt.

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
