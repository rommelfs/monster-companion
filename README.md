# Monster Companion

Ein unabhängiger Android-Begleiter für den **Speediance Gym Monster**: verschiebbares Overlay, deutsche Offline-Spracheingabe und Musiksteuerung während des Trainings.

**Status: Prototyp 0.16.1.** [Spotify-Profilprüfung und Sprache unter Dauergeräuschen](docs/voice-spotify-0.16.1.md): aktive Identität lokal, automatische WLAN-Debug-Wiederverbindung des Helfers, begrenzte Decodersegmente und getrennte Erkennungs-/Ausführungsrückmeldungen. Das Overlay startet nach einem vollständigen Neustart ohne Rechner und übernimmt die gespeicherte Mikrofoneinstellung. [Autostart und Neustarttests](docs/boot-autostart-0.15.0.md). Gewichts-Sprachbefehle bei ausgeschalteter Last und Bildschirmdrehung verwenden einen eigenen Adapter direkt auf dem Gym Monster. Er prüft das angemeldete native Profil und liest den Last-/Gewichtszustand erneut zurück. Kein Root oder fremder Helfer erforderlich. [Lokaler Adapter](docs/local-control-0.14.0.md). Der [native Setzweg](docs/native-weight-fast-3.15.02.md) ist jetzt in die Sprachsteuerung eingebunden; die APK enthält den eigenen Adapter. Er setzt auch entfernte Ziele mit einer einzigen Flutter-Aktion und lehnt mehrdeutige Raster ab. [Integration und Gerätetests](docs/native-voice-0.16.0.md). Die [GMVoice-Analyse](docs/gmvoice-native-path.md) dokumentiert den zuvor untersuchten fremden Steuerweg. Der separate [USB-Ausfall nach Standby](docs/controlled-standby-test.md) ist auch ohne Overlay reproduziert; eine dauerhafte Behebung steht aus. Unabhängiges Projekt ohne Verbindung zu Speediance oder Spotify.

**Vorbereitet, noch nicht installiert: 0.17.0.** [Optimierte Gewichts-Befehlsstrecke](docs/weight-latency-0.17.0.md) mit zusammengeführten frischen Profilprüfungen und kürzerem Abschluss vollständiger Gewichtsansagen. Sicherheitstests bestanden; eine reale Änderung auf 34 kg unter 0,5 Sekunden ist wegen des aktuellen Gerätefehlzustands noch nicht nachgewiesen.

## Aktuelle Version

- [Lokale Sprachsteuerung 0.14.0](docs/local-control-0.14.0.md): feste Loopback-Verbindung, eigene signierte Familienzuordnung, frisches natives Profil, Gewichtsänderungen nur bei Last aus und tatsächliches Rücklesen. Bildschirmdrehung mit vollständiger Rückstellung. Rechner für diese beiden Befehle nicht erforderlich; ChatGPT-Planung und Spotify-Kontowechsel nutzen weiterhin den Rechner-Helfer. [Wiederholbare Testsuite](docs/command-test-suite.md).

- [Sprach- und Spotify-Korrekturen 0.13.1](docs/voice-0.13.1.md): Stille erzeugt im Nutzer-Hörtest kein „nun“ mehr; zwei gesprochene Befehle wurden nacheinander erkannt. Spotify-Wiedergabe und Pause wurden ohne manuellen Kontowechsel im Android-Wiedergabestatus zurückgelesen. Gewichtsänderungen bleiben bis zum erfolgreichen Rücklesen unbestätigt.

- Leere Beschwerdelisten lösen durch ihren wechselnden Antwortzeitstempel keinen falschen Profilwechsel mehr aus. Echte Beschwerden, Verarbeitungsflags und Ausschlüsse bleiben prüfpflichtig. Planungsfehler erscheinen einmal im festen Fußbereich; ältere Fehler überdecken neue fertige Entwürfe nicht.
- [Gewichtsbestätigung und automatische Übernahme](docs/automatic-import.md) für beide Erwachsenenprofile: kg-Werte direkt in der Vorschau prüfen/eingeben, Kalenderdatum wählen und ausdrücklich übernehmen. Neue Vorlage und Kalendereintrag werden im gewählten Konto gespeichert und vollständig zurückgelesen; kein Trainingsstart. Historische Referenzen werden nicht automatisch freigegeben.

- [Entwurfsfortschritt](docs/workout-progress.md): animierter Balken im festen Fußbereich und gedimmter, gesperrter Erstellen-Knopf bis zum Abschluss der Anfrage. Der Schutz bleibt beim Wiederöffnen und bei Verbindungsabbruch erhalten; Fertigstellung oder Fehler erlauben eine neue ausdrückliche Anfrage.

- Unabhängige Schalter für PIN-Schutz und Kinderplan-Freigabe unter „Familientraining → PIN-Schutz einstellen“. Die Kinderplan-Freigabe ist zunächst erforderlich. Wird sie ausdrücklich abgeschaltet, werden passende Entwürfe nach authentifiziertem Rechner-Abgleich ohne Freigabevermerk auswählbar. Ausschlüsse und offene Gewichte bleiben maßgeblich.

- [Historische Gewichte und Bibliotheksvielfalt](docs/historical-weights.md): Referenzen aus passenden absolvierten Sätzen mit Datum, offene Bestätigungen statt Standardgewichten, strukturierter Ohne-Core-Entwurf und rotierende Übungsvorauswahl. Am Gerät installiert und mit der realen Vorschau geprüft; [Geräteprüfung 0.10.1](docs/device-validation-0.10.1.md).

- [Trainingskontext](docs/training-context.md): feste Entwurf-Taste, bis zu drei letzte aufgezeichnete Trainings und Original-Muskelgrafik aus dem installierten Speediance-Paket. Neuer Verlaufs-Leseweg noch nicht live bestätigt; unbekannte Messaktualität bleibt gekennzeichnet.
- [Native Flow](docs/native-flow.md): gemeinsames dunkles Design für Planung und Importprüfung, direkte Fokusauswahl und aufklappbare Satzdetails. Elternfreigaben bleiben geschützt.
- [Speediance-Importvorbereitung](docs/speediance-import.md): lokale Importbelege und Importvorschau im Overlay mit Übungen, Phasen und einzelnen Satzvorgaben. Kinderentwürfe berücksichtigen die eingestellte Elternfreigabepflicht und bleiben an Profil sowie aktuelle Einschränkungen gebunden. Ein enger [Besitzer-Testweg mit Kalenderreservierung](docs/speediance-calendar.md) ist live bestätigt: zwölf Übungen, persönliche Gewichte und vollständiger Rücklesevergleich. Speediance schätzt den 60-Minuten-Entwurf auf 68 Minuten. Nach einer fachlichen Nachprüfung wurde der Testeintrag zurückgenommen: Editor-Startgewichte sind keine bestätigte Gewichtshistorie; ungenaue Ganzkörper-Muskelangaben werden bei Ausschlüssen jetzt gesperrt. Der neue Erwachsenenimport verwendet ausschließlich ausdrücklich bestätigte Gewichte und kontrolliert Vorlage und Kalender erneut.
- [Offizielle ChatGPT-Anbindung](docs/chatgpt-integration.md) über den lokalen Rechner: ausdrückliche Erwachsenen-Anfragen erzeugen mit optionaler Kontoinhaber-PIN ungeprüfte Entwürfe. Profil-Ausschlüsse werden vor und nach der Inferenz geprüft; Gewichte und automatische Freigaben werden nicht erzeugt. Kinderprofile bleiben lokal; die separate Elternfreigabepflicht ist einstellbar.

- [Einfacher Trainingsdialog](docs/workout-dialog.md): Dauer in 15-Minuten-Schritten, Aufwärmen/Cool-down, Trainingsart, wenig Umbau, 30 Sekunden Pause und optionaler Freitext. Speichert profilgebundene Wünsche und zeigt geprüfte ChatGPT-Entwürfe an. Der Rechner-Helfer muss laufen; die Trainingshistorie bleibt offen.
- Familien- und Trainingsansichten als begrenzte Dialogfenster mit dauerhaftem Schließen-Knopf. Das Overlay blendet sich während eigener Dialoge aus. Aus dem Overlay gestartete Dialoge kehren direkt zu Speediance zurück. Schließen per ×, Android-Zurück und Außentipp sind am Gerät per ADB geprüft; der Nutzer bestätigt zusätzlich Öffnen/Schließen per Touch und anschließend normal bedienbares Speediance.

- Elternprüfung und lokale Planvorschau verarbeiten Speediance-Übungskennungen durchgängig als 64-Bit-Werte. Der isolierte Gerätetest verwendet dafür eine große künstliche Kennung.

- [Elternmodus mit optionalem PIN-Schutz](docs/parent-mode.md) direkt aus dem Overlay: vollständige Kinderplan-Prüfung, ausdrückliche Freigabe genau einer Version und automatische Verriegelung. Einmalige Einrichtung mit Code vom Rechner; keine Standard-PIN. Gerätefreigaben werden authentifiziert mit der Familienablage abgeglichen.

- Familienprofile mit eigener lokaler Ablage, profilbezogenen Speediance-Ausschlüssen und Beschwerdeprüfung. Neue Kinderpläne benötigen bei eingeschalteter Freigabepflicht die Bestätigung des Kontoinhabers; passende freigegebene Versionen bleiben erhalten.
- Familienansicht aus dem Overlay: manuelle Companion-Profilwahl, freigegebene Pläne und gefilterte Übungsideen für Erwachsene; neue Kinderpläne sind ausschließlich im geschützten Elternmodus prüfbar. Aktualisierung, neue Entwürfe und die bestätigte Erwachsenenübernahme laufen über den verbundenen Rechner.

- Kurz sichtbares Feedback mit erkanntem Satz und tatsächlicher Rückmeldung; Medienbefehle werden als angefordert gekennzeichnet.
- Laufender Mikrofonstatus mit USB-Gerätename und Hinweis bei fehlendem Eingang; kein stiller Quellenwechsel, Aufnahmeabbruch bei Trennung.
- „Weiter mit dem Training“ und weitere Pausenvarianten wirken nur bei einer eindeutigen aktiven Pausentaste. „Trainingszustand prüfen“ zeigt den aktuell gelesenen Kontext.

- Verschiebbares Overlay mit Mikrofontaste, Textanzeige, Play/Pause/Weiter und Spotify-Start.
- Lokale deutsche Spracherkennung mit Vosk; Dauerhaftes lokales Zuhören ab Overlay-Start; das Mikrofonsymbol schaltet aus und wieder ein. Kein Cloud-Schlüssel nötig.
- „Bildschirm drehen“: 180° drehen und beim nächsten Aufruf die vorherige Dreheinstellung wiederherstellen. Benötigt die Android-Freigabe „Systemeinstellungen ändern“, kein Root oder GMVoice.
- Kompakte halbtransparente Spotify-Leiste, auf eine kleine Mikrofonleiste reduzierbar.
- Natürliche Sprachvarianten und begrenzte Fehlertoleranz; Zahlen werden nicht geraten.
- Eigene optionale Android-Bedienungshilfe für explizite Zielgewichte und Trainingspausen, sofern passende Speediance-Bedienelemente verfügbar sind. Im geprüften FREE-LIFT-Zustand fehlt bei aktivierter Last ein zugänglicher Gewichtsregler; Gewichtsänderungen unter Last funktionieren über diesen UI-Weg nicht.
- Musikbefehle: „Spotify öffnen“, „Musik abspielen“, „Musik pausieren“, „Weiter“, „Zurück“, „Lauter“, „Leiser“.
- USB-Mikrofon, Gerätemikrofon oder Bluetooth-Headset separat wählbar, mit Prüfung des tatsächlich verwendeten Eingangs. Für durchgehende Stereo-Musik wird ein separater Mikrofoneingang benötigt; das AirPods-Mikrofon führt auf dieser Verbindung zum Telefonie-/Mono-Modus.
- Grundlegende Android-Mediensteuerung des aktiven Players. Noch keine Spotify-Titelsuche, Playlist-Auswahl, App-Remote- oder Web-API-Integration.

## Bereits am Gerät geprüft

- **Dialogsteuerung 0.6.1:** Trainingsansicht aus der laufenden Leiste geöffnet, Dauer 30 → 45 → 30 Minuten ohne Speichern bedient und über ×, Android-Zurück sowie zwei Außentipps direkt zu Speediance zurückgekehrt. Die Leiste verdeckt keine Dialogbedienelemente mehr; ein Außentipp wird nicht gleichzeitig an das darunterliegende Profilmenü weitergereicht. Keine Trainingsanfrage oder Freigabe erzeugt.

- **Elternmodus 0.5.0:** 38 isolierte Geräteprüfungen einschließlich PIN-Schutz, persistierender Sperrzeit, Bestätigungsdialog, authentifizierter Gerätefreigabe und Verriegelung. 77 Python-Tests bestehen; keine echten Kinderpläne angelegt oder freigegeben.

- **Familienansicht 0.4.0:** vier getrennte Konten synchronisiert, Übungskandidaten gegen Haupt-/Nebenmuskel-Ausschlüsse geprüft, Profilwahl und Elternfreigabehinweis am Gerät visuell bestätigt. 71 Python-Tests sowie 60 Sprachfälle und 26 Trainings-/Kontextprüfungen im Build bestehen. Keine echten Kinderpläne erstellt oder freigegeben. [Prüfnachweis](docs/family-planner-validation.json).

- **Overlay 0.3.0:** BOYA-Verbindungsanzeige und Lesecheck des Trainingskontexts visuell geprüft. Ein fehlender Headset-Eingang wird markiert und startet keine Aufnahme. Neue akustische Tests und das Abziehen während der Aufnahme stehen aus.

- **Gewichtsdiagnose 0.2.1:** FREE LIFT mit 18 kg bei Last aus und Last an gelesen; bei aktivierter Last fehlt die verstellbare Gewichtsleiste. Keine Gewichtsänderung durchgeführt. Englische Trainingsüberschrift wird jetzt korrekt erkannt.

- **Overlay 0.2.0:** kompakte halbtransparente Leiste, Detailmenü, Miniansicht und Verschieben geprüft. Die eigene Bedienungshilfe liest die Speediance-Startseite; Trainingsaktionen und Gewichtsänderungen unter Last sind noch nicht am Gerät bestätigt.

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

Voraussetzungen und Umgebungsvariablen stehen in der Build-Anleitung. Der native Adapter benötigt zusätzlich ein ARM64-Android-NDK, standardmäßig `ANDROID_SDK_ROOT/ndk-bundle`, alternativ über `ANDROID_NDK_ROOT`. Ergebnis des aktuellen Quellstands: `dist/monster-companion-0.17.0.apk`. Abhängigkeiten und Modell werden anhand festgelegter SHA-256-Werte geprüft; die Sprachparser- und Trainingsadapter-Prüfungen laufen während des Builds. Die APK ist eine lokal signierte Entwicklungsversion für ARM64.

## Architektur und nächste Schritte

Native Android-App in Java: `MainActivity` für Einrichtung, `OverlayService` für die schwebende Oberfläche, `SpeechEngine` für Vosk und dauerhaftes lokales Zuhören, `CommandParser` für natürliche Sprachvarianten und eindeutige Zahlen, `VoiceCommands` für Medien-/Bildschirmbefehle, `MusicCommands` für Musik, `LocalDeviceControl` / `LocalNativeProfile` für lokale Gewichtssteuerung und Bildschirmdrehung und `TrainingControls` / `TrainingAccessibilityService` für die eigenständige Bedienung zugänglicher Speediance-Elemente.

Das Ziel bleibt die gemeinsame lokale Ausgabe von Spotify-Musik und Geräteansagen über Lautsprecher oder Kopfhörer. Spotify Connect kann später als Fernsteuerung ergänzt werden; ein externer Connect-Player allein führt die lokalen Geräteansagen nicht zusammen.

Der erste durchgängige Test mit BOYA-USB-Mikrofon, deutschen Start-/Pause-Befehlen, Spotify und Geräteansagen über Stereo-AirPods ist bestanden. Noch nicht umfassend geprüft sind Erkennungszuverlässigkeit unter Trainingsgeräuschen, längere Sitzungen und Wiederverbindung nach Neustart. Wake Word und Playlist-Auswahl sind spätere Erweiterungen. Das AirPods-Mikrofon bleibt wegen des beobachteten Telefonie-/Mono-Modus eine Alternative für kurze Eingaben, nicht die bevorzugte Lösung für kontinuierliche Stereo-Musik.

## Datenschutz und Umfang

Die Companion-App nutzt die Android-Netzwerkberechtigung für den Debug-Zugang ausschließlich zu `127.0.0.1:5555` auf demselben Gerät. Sie verwendet keine Cloud-Spracherkennung und speichert keine Audioaufnahmen. Sie verwendet keine GMVoice- oder Monster-Remote-Komponenten. Geräteadressen, Konten, Diagnosedumps, Tokens, private Playlists und Signierschlüssel gehören nicht ins öffentliche Repository. Spotify ist eine separat installierte Anwendung mit eigener Anmeldung und eigenen Netzwerkzugriffen. Die optionale ChatGPT-Planung läuft auf dem Rechner: Sie sendet zulässige allgemeine Übungsdaten und ausdrücklich bestätigte Erwachsenenwünsche an OpenAI; Credentials, Kinderprofile und rohe Beschwerdetexte bleiben lokal.

Trainingssteuerung unterstützt explizite absolute kg-Ziele, das Überspringen einer Trainingspause und getrennte Last-ein-/Last-aus-Befehle über eindeutig zugängliche Speediance-Bedienelemente. Ein Training oder die Lastaktivierung werden nicht automatisch gestartet. Beim Gerätetest verschwand die verstellbare Gewichtsleiste nach Aktivierung der Last. Unser aktueller UI-Weg kann deshalb unter Last kein Gewicht setzen.

Gewichtssteuerung unter Last bleibt eine zentrale, vorerst zurückgestellte offene Anforderung. Ein eigener ADB-gestützter Vorlagenadapter hat inzwischen eine persönliche Speediance-Testvorlage rootfrei gespeichert und nach erneutem Öffnen strukturiert wieder ausgelesen. Vier Hersteller-Profilkennungen wurden inzwischen rootfrei gelesen; die aktive ID folgt dem getesteten Wechsel zwischen zwei Erwachsenenkonten. Ein eigener API-Reader bestätigt außerdem alle vier Konten und liest Blacklist-Flags über den vollständigen zurückgegebenen Katalog sowie individuelle Muskel-Rohzustände. Die Muskelcodes sind aus dem Herstellerclient zugeordnet. Ausgeschlossene Muskel-/Körperregionen und die Beschwerdezusammenfassung sind ebenfalls für alle vier Konten rootfrei lesbar. Die Messaktualität der Muskelzustände bleibt offen. Ein eigener lokaler Familienplaner verarbeitet diese Daten inzwischen mit Elternfreigaben und einer Android-Ansicht samt geschützter Elternprüfung. Die offizielle ChatGPT-Anbindung erzeugt inzwischen Erwachsenen-Entwürfe über den lokalen Helfer. Die Erwachsenenplanung und Importprüfung binden sich jetzt an das bestätigte aktive Gerätekonto. Die Übernahme umfasst nach ausdrücklicher Bestätigung eine neue Vorlage und den Kalendereintrag; offene Gewichte müssen vorher bestätigt werden.

## Weitere Dokumentation

- [Neustartprüfung und 0.14.1: lokaler Zugang bleibt erhalten, korrigierte Drehrückstellung auf der Startseite](docs/local-adapter-reboot.md)
- [Nativer Setzweg 3.15.02: eigener Diagnose-Agent ohne Root nachgewiesen, 500-ms-Gewichtssteuerung noch offen](docs/native-setter-3.15.02.md)
- [Schneller nativer Gewichtsadapter: große Sprünge auf 34 kg bei Last aus getestet](docs/native-weight-fast-3.15.02.md)

- [Adapter direkt auf dem Gerät: rootfreier lokaler Zugang und Drehung ohne Rechner nachgewiesen](docs/local-device-adapter.md)

- [Version 0.13.0: feste Prüfaktion und dauerhaftes lokales Zuhören](docs/voice-0.13.0.md)

- [Version 0.12.2: interaktive Körperansicht, Vorschauaktionen und Bauch-Ausschluss](docs/picker-0.12.2.md)

- [Version 0.12.1: gemeinsame Gewichtsbestätigung, Muskelwahl und schnellere Vorbereitung](docs/planning-0.12.1.md)

- [Version 0.12: aktueller Benutzer, eindeutige Entwürfe und kompakter Spotify-Wrapper](docs/current-user-and-spotify.md)

- [ChatGPT: Anmeldung, lokale Verbindung, Ausschlüsse und geschützte Generierung](docs/chatgpt-integration.md)

- [Trainingsdialog: Auswahl, Freitext, lokale Wünsche und Touch-Befund](docs/workout-dialog.md)

- [Elternmodus: Einrichtung, PIN-Schutz, Planprüfung und Abgleich](docs/parent-mode.md)

- [Mobile Verletzungsverwaltung: eigener rootfreier Leseweg für alle vier Konten](docs/injury-management-api-investigation.md)
- [Muskelcodes: belegte Bedeutung, undatierte Snapshots und Verletzungsdaten](docs/muscle-status-semantics.md)
- [Speediance-API: behobenes Invalid appid, vier Konten, Blacklist und Muskel-Rohzustände](docs/speediance-api-read.md)
- [Profile: vier rootfrei gelesene Hersteller-IDs und Wechseltest](docs/profile-context-investigation.md)

- [Overlay 0.3: Sprachfeedback, Mikrofonstatus und zustandsabhängige Befehle](docs/overlay-0.3.md)
- [Eigener Vorlagenadapter: erfolgreicher rootfreier Speicher-/Lesetest](docs/chatgpt-training-plans.md)
- [Familienplaner: getrennte Profile, dauerhafte Freigaben und ChatGPT-Anmeldung](docs/family-training-planner.md)

- [Native Steuerung 3.14.01: rootfreier Debug-Zugang und offene Grenzen](docs/native-control-3.14.01.md)
- [Gewichtssteuerung: tatsächlicher Lastvergleich und Monster-Remote-Analyse](docs/weight-control-investigation.md)
- [Overlay 0.2: Gestaltung, Sprachvarianten und Trainingsanbindung](docs/overlay-0.2.md)
- [Bildschirmdrehung: Einrichtung und Gerätetest](docs/screen-rotation.md)
- [Extrahierte Gerätesteuerbefehle und offene Integrationsfragen](docs/device-commands.md)
- [Gerätecheck über WLAN-ADB](docs/device-check.md)
- [Audio- und Bluetooth-Machbarkeitsprüfung](docs/audio-feasibility.md)
- [USB-Host/OTG-Prüfung ohne Root und bestätigtes Rücksetzen](docs/usb-otg-check.md)
- [Lizenzen eingebundener Komponenten](THIRD_PARTY_NOTICES.md)
- [Vosk-Sprachmodelle](https://alphacephei.com/vosk/models)
- [Speediance: Bluetooth-Kopfhörerunterstützung](https://www.speediance.com/blogs/product-updates/speediance-product-updates-july-2026)
