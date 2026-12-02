# Geplante Trainings im Speediance-Kalender

Stand: 02.12.2026. Der Schreibweg ist im originalen Client statisch rekonstruiert, noch nicht live bestätigt. Monats- und Tageskalender wurden inzwischen unter einer eindeutig bestätigten Kontositzung erfolgreich live gelesen. Kein Training, Konto, Plan, Kalendereintrag oder Lastzustand wurde während dieser Untersuchung geändert. Root, GMVoice und Monster Remote wurden nicht verwendet.

## Konkreter Befund

Für die Reservierung einer Trainingsvorlage verwendet der native Vorlagenablauf **`POST /app/templateReservation`**. Der untersuchte Serializer übergibt genau diese vier Felder:

| Feld | Rekonstruierte Bedeutung | Beleg / Grenze |
| --- | --- | --- |
| `status` | Reservierungsstatus; der Erstellen-Zweig setzt `1` | UI-Aufbau bei `0x3be0bb0`, Serializer bei `0x25f0a74`; keine freie Abschluss-/Historienbuchung |
| `templateCode` | Hersteller-Code der vorhandenen Vorlage | Nicht lokale Plan-UUID, Übungs-ID oder ungeprüft gleichgesetzte numerische Vorlagen-ID |
| `thatDay` | gewählter Kalendertag als `yyyy-MM-dd` | Formatierung im Reservierungsdialog bei `0x3be0af0`; keine Uhrzeit im rekonstruierten Body |
| `deviceType` | Gerätetyp aus dem Vorlagen-/Dialogkontext | Der Command-Prüfer akzeptiert `1` und `1001`; die Bedeutung von `1001` ist nicht geklärt. Der Gym-Tagesleser setzt fest `1` |

Der Serializer `0x25f0a24` übergibt diesen Body an die Repository-Funktion `0x3be0e2c`; diese ruft den HTTP-Wrapper `0x3be0ef0` auf. Dieser lädt `POST` bei `0x3be0fcc` und `/app/templateReservation` bei `0x3be1014`. Damit handelt es sich um einen belegten Call-Pfad und nicht nur um einen gefundenen Endpunktnamen.

Die App enthält daneben `/app/planTrainingInfo/save`, ebenfalls mit POST-Wrapper bei `0x3a94200`. Dessen vollständiger fachlicher Zweck und Body sind nicht rekonstruiert. Er wird daher nicht als Kalender-Speicherweg für unsere Vorlage eingesetzt. Der Reservierungsdialog unterscheidet außerdem Kurs-, Vorlagen- und Assessment-Reservierungen; deren Kennungen sind nicht austauschbar.

## Benutzerzuordnung ohne Root

Im vierteiligen Reservierungsbody steht keine Benutzerkennung. Für unseren Adapter muss die Zuordnung über die **Sitzung des ausdrücklich gewählten, bereits gebundenen Kontos** erfolgen. Der bestehende eigene API-Reader benutzt das Paar `server_type`/`app_user_id`, den zugehörigen Token und den Hersteller-Header `App_user_id`; das wurde bisher für andere Lesewege erfolgreich geprüft. Die Gleichheit von Tokenkonto und ausgewähltem Profil muss unmittelbar vorher mit `GET /app/userinfo/info` bestätigt werden.

Dies ist noch kein Live-Nachweis der Schreibberechtigung am Reservierungsendpunkt. Der Hersteller kann POST-Anfragen unter dem Web-App-Kontext anders behandeln. Body-Kodierung, Signierung, zulässige App-Kennung, Geschäftsantwort und Berechtigungen müssen vor einem produktiven Schreibadapter bestätigt werden. Keine Signierung oder Clientberechtigung wird aufgrund des Pfadnamens angenommen.

Ein Anzeigennamenvergleich oder das gerade auf dem Gerät aktive Profil genügt nicht. Vorlagenimport, Reservierung und Rücklesen müssen dieselbe ausdrücklich bestätigte Kontositzung verwenden. Man muss dafür nicht zwangsläufig die sichtbare Gerätesitzung umschalten; die tatsächliche Kontoisolation am Kalender ist noch mit Live-Antworten zu bestätigen.

Die Sitzungen können über den vorhandenen autorisierten ADB-/JDWP-Leseweg ausschließlich im RAM übernommen werden. Das benötigt den bestehenden Debug-Zugang, kein Root und keine Firmwareänderung. Nach dem vom Benutzer ausgeführten Neustart ist dieser Zugang wieder erreichbar. Es wurden keine vorhandenen Sitzungen auf die Festplatte exportiert.

## Rücklesen

Im installierten Gym-Client sind diese GET-Aufrufe mit ihren Parametern rekonstruiert:

| Sicht | Anfrage | Beleg |
| --- | --- | --- |
| Monat | `GET /app/v4/trainingCalendar/month?date=YYYY-MM` | Wrapper `0x3b92274`; Aufrufer formatiert `yyyy-MM` |
| Tag | `GET /app/v4/trainingCalendar/dayDataWithTrainingGoal?dateStr=YYYY-MM-DD&deviceType=1` | Wrapper `0x3c761ac`; `1` ist der dekodierte Dart-Smi-Wert `2` |

Das Monatsmodell enthält `date` und `trainingPlanList`. Dessen Einträge kennen unter anderem `code`, `templateId`, `templateReservationId`, `deviceType`, `isTemporary`, `isReservation`, `isFinish`, `trainingPlanType` und `trainingDayType`. Beleg: Serializer `0x1f20784` und `0x1f208e8`. Diese Felder erlauben einen gezielten späteren Vergleich; **ihre konkreten Wire-Werte und die Gleichsetzung von `code` mit dem reservierten `templateCode` sind noch nicht live bestätigt**.

Die Tagessicht enthält `dateStr` und `trainingPlanList`, verwendet für die darin enthaltenen Trainings jedoch einen anderen Datentyp. Man darf deshalb nicht stillschweigend dieselben ID- und Statusfelder erwarten. Der Tagesparser bei `0x2bedb20` und der Eintragsparser bei `0x2bedd20` sind getrennt rekonstruiert. Ein geplanter Eintrag wird erst nach Bestätigung von Konto, Datum, Hersteller-Vorlagenreferenz und nicht abgeschlossenem Reservierungsstatus als erfolgreich gespeichert gemeldet. Eine HTTP-200-Antwort allein genügt nicht.

Bei einem unklaren POST-Ergebnis ist zuerst erneut zu lesen. Für den Endpunkt ist kein serverseitiger Idempotenzvertrag belegt. Automatische Wiederholungen könnten doppelte Reservierungen erzeugen. Das Konzept eines lokalen Importmarkers ersetzt diesen Abgleich nicht.

## Eigener Lesetest vorbereitet

`scripts/calendar_probe.py` wählt genau eine bereits gebundene Sitzung, bestätigt das Konto und liest anschließend Monat und Tag über denselben Reader. Fehlende oder doppelte Sitzungen führen zum Abbruch; das aktive andere Familienkonto wird nicht ersatzweise verwendet. Ungültige Datumsangaben, fremde Konto-Queryparameter und andere Gerätetypen werden vor der Anfrage abgewiesen. Der allgemeine Profilreader bleibt strikt GET-only; Reservierungs-, Plan-Speicher- und Löschpfade sind nicht freigeschaltet.

```sh
python3 scripts/calendar_probe.py \
  --owner --serial DEVICE:PORT --date 2026-12-02 \
  --use-device-sessions --output diagnostics/calendar/owner-read.json
```

Für ein anderes gebundenes Profil ersetzt `--profile PROFILE_UUID` die Option `--owner`. Die JSON-Ausgabe enthält nur die rekonstruierten Kalenderfelder, wird privat mit 0600 gespeichert und gehört nicht ins Repository. Fremde Felder werden nicht übernommen; eine unbekannte Antwortstruktur wird ausdrücklich als nicht unterstützt behandelt, nicht als leerer Kalender. Auf der Konsole erscheinen nur der Prüfstatus und die Anzahl der Anfragen, keine Tokens oder Kontokennungen. `reservation_verified` und `calendar_written` bleiben falsch. Der Test besteht mit künstlichen Antworten. Zusätzlich wurden für das gebundene Kontoinhaberprofil zwei Monate mit ihrer jeweiligen Tagessicht live gelesen, pro Durchlauf genau drei GETs einschließlich Kontoprüfung. Die beobachteten Monatslisten und Tagesobjekte entsprechen den rekonstruierten Modellen; sie enthielten keine Trainingseinträge. Statuswerte und die Zuordnung einer tatsächlichen Reservierung konnten deshalb noch nicht live verglichen werden.

## Verbindung zu unserem Trainingsentwurf

Der notwendige Ablauf lautet:

1. Richtige lokale Planversion und ihre Profil-Ausschlüsse frisch prüfen; neue Kinderpläne bleiben bis zur persönlichen Elternfreigabe gesperrt.
2. Die vollständige Vorlage mit Satzvorgaben in Speediance speichern und im richtigen Konto zurücklesen. Dabei den tatsächlichen Hersteller-Code ermitteln. Die bisherige lokale Importvorschau enthält noch keinen bestätigten Code.
3. Tag ausdrücklich auswählen, Kalender dieses Kontos lesen und vorhandene Reservierungen abgleichen.
4. Vorlage mit ihrem bestätigten Code für diesen Tag reservieren. Keine Änderung von Einschränkungen, keine Trainingsstart- oder Lastaktion.
5. Unter demselben Konto erneut lesen und die Reservierung eindeutig zuordnen. Erst dann „Im Speediance-Kalender“ anzeigen.

Der 60-Minuten-Testentwurf bleibt vorerst lokal. Der Kalenderweg ist jetzt wesentlich konkreter belegt; der allgemeine Vorlagenimport und seine Last-/Seitensemantik bleiben eigene Voraussetzungen. Eine Reservierung allein macht einen unvollständig importierten Entwurf nicht startbereit.

## Quellenstand und Prüfung

- Originalbibliothek vom installierten Gym Monster, Speediance `3.14.01`, SHA-256 `413b2a8f54304d49ef7ef5c636cf77a435f62971c6499679115d4a87859b89cf`.
- Statische Analyse mit dem lokal vorhandenen Dart-AOT-Exporter 0.1.17. Unbenannte Funktionen wurden über echte Stub-Grenzen, Disassemblierung und tatsächliche Objektpool-Referenzen untersucht. Rohdisassemblierung und Herstellerbinärdateien bleiben lokal.
- Das signaturgeprüfte mobile Paket `4.25.01` enthält ebenfalls `/app/templateReservation`, `templateCode`, `thatDay` und `templateReservationId`. Sein ARMv7-Snapshot wurde dafür nur auf Stringobjekte untersucht; dies belegt keinen vollständigen mobilen Call-Pfad. Mobile Monats-/Tagesleser heißen dort v5 `monthNew`/`dayNew`; der vorbereitete Probe verwendet ausdrücklich den rekonstruierten v4-Weg der installierten Gym-Version.
- 143 Python-Tests bestehen. Neue Tests prüfen genaues Konto vor Kalenderabfragen, GET-Methode, rekonstruierte Queryparameter, Datumsvalidierung, fehlende/doppelte Sitzungen und die Trennung von aktivem und ausgewähltem Konto.
- Gerät nach physischem Neustart wieder über den bestehenden Debug-Zugang erreichbar. Kontoprüfung und beide Kalender-GETs erfolgreich. Keine Reservierung geschrieben, keine neue APK installiert. Der Benutzer bestätigte wieder funktionierenden Touch ohne USB-Hub; der Neustart beweist noch keine bestimmte Fehlerursache.
