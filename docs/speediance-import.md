# Speediance-Import vorbereiten

Seit 0.11.0 ist die [automatische Erwachsenen-Übernahme mit Gerätebestätigung](automatic-import.md) als eigener validierter Pfad angeschlossen. Die folgenden älteren Abschnitte dokumentieren insbesondere das weiterhin geschlossene Offline-Intent-Format und die vorausgehenden Vertragsprüfungen.

**Ergänzung 0.10.1:** [Historische Gewichtsreferenzen](historical-weights.md) sind jetzt in der privaten Vorschau verfügbar. Passende Werte werden mit Quelldatum dargestellt; fehlende oder unklare Gewichte bleiben zur Bestätigung offen. Die allgemeine Importausführung bleibt gesperrt.

**Aktueller Live-Stand:** Ein ausdrücklich beauftragter 60-Minuten-Erwachsenenentwurf wurde inzwischen als zwölfteilige persönliche Vorlage gespeichert und im bestätigten Konto reserviert. Vollständiges Rücklesen erfolgreich; Speediance schätzt dieselben Vorgaben auf 68 Minuten. Dieser enge Besitzer-Testweg ist noch kein allgemeiner Overlay-Importer. [Vertrag und Prüfergebnis](speediance-calendar.md).

Der eigene Importvorbereiter `scripts/speediance_import.py` übersetzt eine genaue lokale Planversion in einen privaten Prüfbeleg samt lesbarer Vorschau. Er funktioniert ohne Gym Monster, ADB, Herstellerzugang oder Modellanfrage. Er verändert weder Pläne noch Freigaben. Der vorhandene echte Erwachsenen-Testentwurf wurde mit sieben Übungen vorbereitet; es erfolgte keine Übertragung.

**Dies ist noch kein allgemeiner Speediance-Schreibadapter.** Das Format ist ein eigener Companion-Importwunsch, kein belegtes Hersteller-API-Payload. `execution_supported` und `ready_to_write` sind immer `false`. Es gibt keinen `execute`-Befehl und keine automatische Importwarteschlange. Seit 0.7.1 enthält die Android-App eine eigene Anzeige dieser Vorschau; ein Schreibweg wurde nicht ergänzt.

## Importvorschau im Overlay · Native Flow 0.8.0

- **Eigener ChatGPT-Entwurf:** „Training zusammenstellen“ → „Entwurf ansehen“.
- **Freigegebene Bibliothekspläne:** „Familientraining“ → Profil → Plan.
- **Kinderentwürfe:** Elternmodus mit PIN entsperren → Kinderprofil → Plan prüfen → „Importvorschau“. Vor Freigabe bleiben diese Inhalte in der geschützten Elternsitzung. Nach Freigabe kann die normale Kinderbibliothek die passende Version anzeigen.

Die [Native-Flow-Ansicht](native-flow.md) zeigt Profil, Version, Dauer, Freigabestand und Trainingsphasen. Jede Übung bietet eine kompakte Übersicht und aufklappbare einzelne Sätze mit Wiederholungen bzw. Dauer und Pause. Fehlende Angaben heißen „noch offen“, eine unbekannte Phase wird nicht als Hauptteil ausgegeben. Gewicht, Einheit, Seitenzuordnung und Widerstandsmodus bleiben sichtbar unbestätigt. Es gibt ausschließlich einen Schließen-/Zurück-Knopf; die Ansicht erteilt keine Freigabe und schreibt nichts nach Speediance.

Private Kinder-Vorschauen werden durch dieselbe Elternsitzung wie die Planprüfung verwaltet: gesperrt ohne PIN, `FLAG_SECURE`, beim Verlassen und nach Inaktivität geschlossen. Die öffentliche Übertragung enthält keine unfreigegebenen Kinderentwürfe. Der Rechner liefert eine reduzierte Anzeigeprojektion ohne Herstellerkonto-IDs, private Plan-IDs, Tokens oder rohe Beschwerden. Bereits lokal auf dem Gerät erteilte Kinderfreigaben können vor dem Rechnerabgleich ebenfalls angezeigt werden. Für ältere Übertragungsdateien gibt es eine ausdrücklich unvollständige Vorschau aus den vorhandenen Planwerten.

Abgelaufene Profilinformationen werden als gespeicherte Vorschau gekennzeichnet. Die Anzeige ersetzt weder den erneuten Profilabgleich noch die spätere Importprüfung.

**Auslieferungsstand:** APK `dist/monster-companion-0.8.0.apk` gebaut und signaturgeprüft, noch nicht installiert. Sobald das Gerät wieder erreichbar ist, die APK installieren und den laufenden Rechner-Helfer mit `start-chatgpt-bridge.py stop` und anschließend `start --serial DEVICE:PORT` neu starten. Der Helfer überträgt die neue Anzeigeprojektion über den bestehenden Abgleich. Nach einem Rechner-Neustart genügt normales Starten. Für den eigentlichen Import bleibt der oben beschriebene Gerätetest erforderlich.

## Lokale Bedienung

Die Profil-, Plan- und Versionskennung stammen aus der lokalen Familienablage. Namen sind keine Kontokennungen. Die folgenden Platzhalter müssen durch die konkrete lokale Auswahl ersetzt werden:

```sh
python3 scripts/speediance_import.py \
  --owner-key diagnostics/family/owner.key \
  prepare --profile PROFILE_UUID --plan PLAN_UUID --version 1 \
  --output diagnostics/imports/review.json

python3 scripts/speediance_import.py \
  --owner-key diagnostics/family/owner.key \
  check --bundle diagnostics/imports/review.json
```

`prepare` schreibt `review.json` und `review-preview.md` mit Dateirechten 0600. Die Dateien bleiben im ignorierten Diagnoseverzeichnis. Sie enthalten Kontozuordnung, Übungstitel und Planvorgaben, aber keine Tokens, privaten Schlüssel, Altersangaben oder rohen Beschwerden. Sie gehören nicht ins öffentliche Repository. Der Besitzer-Schlüssel wird als Dateipfad übergeben, niemals als Kommandozeilenwert.

`check` vergleicht den Prüfbeleg erneut mit der aktuellen **lokalen** Datenbank. Es ist keine Aktualisierung beim Hersteller. Veraltete Einschränkungen werden als Sperre ausgewiesen; Änderungen an Plan, Katalog, Freigabe oder Einschränkungen machen einen zuvor erstellten Beleg ungültig. Eine bloß nachgerechnete Prüfsumme kann die Datenbankprüfung nicht ersetzen. Der spätere Schreibadapter muss unmittelbar vor dem Import zusätzlich live prüfen.

## Erhaltene Daten und offene Felder

| Inhalt | Behandlung |
| --- | --- |
| Zielkonto | Explizites Paar aus `server_type` und `app_user_id`; vom lokalen Familienprofil abgeleitet |
| Plan | Exakte ID, Version, Inhaltshash, Einschränkungshash und Freigabestand |
| Übungen | Herstellerkennungen als Dezimalstrings, ohne Rundung großer 64-Bit-Werte; Titel dienen nur der Anzeige |
| Reihenfolge | Bleibt erhalten, auch bei derselben Übung in mehreren Phasen |
| Sätze | Aufgelöst in nummerierte Einzelsätze; Wiederholungen oder Zeit und Satzpause bleiben erhalten |
| Phasen | Aufwärmen, Hauptteil, Cool-down; keine stillschweigende Umwandlung in Herstellerfelder |
| Zubehör | Ausschließlich bekannte Katalog-IDs; unbekannte Kombinationen bleiben offen |
| Gewicht | Nicht vorgeschlagen. Auch ein älteres `weight_kg` bestätigt noch keine Seitenzuordnung oder Widerstandsart |
| Fehlende Werte | Sperre statt angenommener Standardwerte; gleichzeitige Zeit- und Wiederholungsangaben sind mehrdeutig |

Der vorbereitete Vorlagenname ergänzt den Plan um einen stabilen `MC`-Marker. Er ist ein Vorschlag, solange das Hersteller-Längenlimit nicht bestätigt ist. Der `import_key` bindet Zielkonto, Plan-ID, Version und Inhalt. Er bleibt für denselben Plan gleich; eine neue Version erhält einen anderen Schlüssel. Das unterstützt späteren Abgleich nach einem unklaren Speicherergebnis. Der Schlüssel allein verhindert keine Duplikate: Ein künftiger Adapter muss vor erneutem Schreiben den vorhandenen Eintrag suchen und vollständig zurücklesen. Bestehende Vorlagen werden nicht zum Überschreiben vorgesehen.

## Freigaben und Ausschlüsse

- Erwachsene können ihren Entwurf als Vorschau vorbereiten. Für einen späteren Import wird eine explizit geprüfte und freigegebene Version vorausgesetzt.
- Unfreigegebene Kinderentwürfe enthalten im Importbeleg **keine übertragbaren Übungsdaten**. Die bestehende Elternfreigabe bleibt erforderlich; die Vorbereitung kann sie nicht erteilen.
- Eine Freigabe für alte Einschränkungen genügt nicht. Der Importbeleg fordert eine erneute Prüfung, sobald sich der Einschränkungshash geändert hat.
- Bewegungsverbote, ausgeschlossene Haupt- und Nebenmuskeln, unvollständige Quellen und ungeprüfte Beschwerden werden durch die vorhandenen Familienregeln geprüft.

## Rücklesevergleich vorbereiten

Ein zukünftiger Adapter muss seine tatsächlichen Beobachtungen in ein eigenes neutrales Leseschema übersetzen:

- `source`: `speediance_saved_template_detail`, `complete`: `true`, `speediance_version`: `3.14.01`;
- `target_account`: exakt dasselbe Herstellerkontopaar wie im Importbeleg;
- `template_name`: tatsächlich gespeicherter Name;
- `exercises`: vollständige geordnete Liste mit `position`, `movement_id` als String, `phase`, `accessories` und `sets`;
- jeder Satz: `number`, `repetitions`, `duration_seconds`, `rest_seconds`, dazu später vollständig bestätigte Lastdaten. Nicht verwendete Dosierungsfelder stehen ausdrücklich auf `null`.

```sh
python3 scripts/speediance_import.py \
  --owner-key diagnostics/family/owner.key \
  compare --bundle diagnostics/imports/review.json \
  --readback diagnostics/imports/observed.json
```

Dieser Befehl vergleicht nur bereitgestellte lokale Dateien. Er kontaktiert kein Gerät und attestiert keine Herkunft der Datei. `known_fields_match` bedeutet nur, dass die derzeit vergleichbaren Felder passen. **`import_verified` bleibt `false`**, solange Lastsemantik und allgemeiner Schreib-/Lesevertrag offen sind. Ein Hersteller-Standardgewicht darf nicht als bestätigtes Importgewicht durchgehen. Die alte Einzelvorlagen-Ausgabe ohne Übungs- und Kontokennung genügt diesem neuen Vertrag ausdrücklich nicht.

## Späterer Test am Gym Monster

1. Aktives Herstellerkonto eindeutig lesen und mit dem Zielkonto vergleichen; Profil-Ausschlüsse frisch lesen und Freigabe erneut prüfen.
2. In einem Vorlageneditor bei ausgeschaltetem Training und ausgeschalteter Last die konkreten Eingabefelder für mehrere Übungen rekonstruieren. Keine Trainingsstart- oder Motoraktion ergänzen.
3. Gewicht, Einheit, Bedeutung pro Seil/gesamt, Widerstandsmodus, Satzpause, Zeitübungen, Phasen, Zubehör und Namensgrenzen belegen. Nicht darstellbare Vorgaben müssen zurückgemeldet werden.
4. Den allgemeinen Adapter an diese belegten Felder anschließen. Vor dem Schreiben genaue Vorschau und ausdrückliche Übertragungsbestätigung anbieten; nie bei bloßem Öffnen oder Vorbereiten schreiben.
5. Eine neue Vorlage speichern, den Editor verlassen, über die Vorlagenliste erneut öffnen und sämtliche Werte sowie Zielkonto vergleichen. Erst danach einen erfolgreichen Importbeleg mit Herstellerkennung speichern. Nach Timeout erst abgleichen, nicht blind erneut erstellen.

Der bisherige [Einzelvorlagen-Test](chatgpt-training-plans.md) belegt grundsätzlich rootfreies Speichern und Wiederöffnen über unsere eigene `UiAutomation`. Er ersetzt die ausstehenden allgemeinen Feld- und Kontotests nicht.

## Offline geprüft

13 neue Importtests prüfen Profiltrennung, Elternfreigaben, Planrevisionen, geänderte Einschränkungen, veraltete Quellen, große Kennungen, Satzreihenfolge, fehlende Angaben, manipulierte Belege und Rückleseabweichungen. Mit den zusätzlichen Prüfungen für Anzeigeprojektion und Kinderfreigaben bestehen insgesamt 118 Python-Tests. Der APK-Build prüft zusätzlich 13 reine Darstellungsfälle für offene Angaben, Zeit/Wiederholungen, Pausen und Freigabehinweise. Die Instrumentierung wurde um private Importdialoge und unveränderte Freigaben erweitert und kompiliert; ihre Ausführung sowie die visuelle und physische Touchprüfung von 0.7.1 am Gerät stehen noch aus. Der echte lokale Erwachsenen-Testentwurf wurde zusätzlich ohne Datenbankänderung vorbereitet und gegen seine aktuelle lokale Planversion geprüft. Kein Gerät wurde dafür kontaktiert.

## Offline-Vorbereitung der 60-Minuten-Simulation · 02.12.2026

Ein geplanter Kalendereintrag ist ein eigener Schritt nach einem bestätigten Vorlagenimport. Er darf nicht durch einen erfundenen abgeschlossenen Trainingsdatensatz simuliert werden. Der Offline-Vorbereiter selbst schreibt keine Einheiten. Der inzwischen separat geprüfte Besitzer-Testadapter speichert geplante Reservierungen; abgeschlossene Trainingsdatensätze werden nicht erzeugt.

Beim ersten Offline-Stand fanden sich in der lokal untersuchten Speediance-Version `/app/v4/trainingCalendar/month`, `/app/v4/trainingCalendar/dayDataWithTrainingGoal` sowie `/app/planTrainingInfo/save`. Diese statischen Zeichenketten belegen **keinen** Schreibvertrag für persönliche Vorlagen: HTTP-Methode, vollständiges Payload, Datum/Zeitzone, Zielkonto, Vorlagenreferenz, Duplikatabgleich und Rücklesen sind noch nicht gemeinsam verifiziert. Es wurde kein vermuteter Schreibendpunkt aufgerufen.

Der 60-Minuten-Erwachsenenentwurf wurde zunächst lokal samt genauer Satzvorschau und Zeitprüfung vorbereitet, weil das Gym Monster nicht erreichbar war. Der spätere erfolgreiche Besitzer-Test ist oben und im Kalenderbericht beschrieben. Der allgemeine automatische Import aus der Overlay-Vorschau bleibt offen. `ready_to_write`, `ready_to_start` und `calendar_written` bleiben entsprechend falsch. Kinderpläne benötigen unverändert die persönliche Elternfreigabe.

Der Offline-Prüfer kann ohne Geräte- oder Netzwerkzugriff ausgeführt werden:

```sh
python3 scripts/workout_simulation.py PRIVATE_PREVIEW.json --output diagnostics/imports/timing.json
```

Er erzeugt einen privaten JSON-Prüfbeleg und eine lesbare Markdown-Vorschau. Überzogenes Zeitbudget wird ausgewiesen; fehlendes Wiederholungstempo führt zu unbekannter Dauer. Er verteilt einen Budgetrest nicht automatisch als Pausen und verändert keine Planvorgaben.


Der [Kalender-Schreibweg ist inzwischen statisch rekonstruiert und für den Besitzer-Test live bestätigt](speediance-calendar.md): Für Vorlagen führt der Reservierungsdialog zu `POST /app/templateReservation` mit vier konkreten Body-Feldern. Ein eigener kontogebundener GET-Probe ist implementiert und nach Wiederherstellung des Gerätezugangs für Monat und Tag erfolgreich live geprüft. Der enge Live-Test für eine markierte Besitzer-Vorlage und ihre Reservierung ist inzwischen erfolgreich abgeschlossen; siehe den aktuellen Kalenderbericht. Der allgemeine Overlay-Import bleibt gesperrt. Die folgenden älteren Offline-Befunde beschreiben die Vorbereitung vor diesem Live-Test.
