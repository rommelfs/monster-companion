# Speediance-Import vorbereiten

Der eigene Importvorbereiter `scripts/speediance_import.py` übersetzt eine genaue lokale Planversion in einen privaten Prüfbeleg samt lesbarer Vorschau. Er funktioniert ohne Gym Monster, ADB, Herstellerzugang oder Modellanfrage. Er verändert weder Pläne noch Freigaben. Der vorhandene echte Erwachsenen-Testentwurf wurde mit sieben Übungen vorbereitet; es erfolgte keine Übertragung.

**Dies ist noch kein allgemeiner Speediance-Schreibadapter.** Das Format ist ein eigener Companion-Importwunsch, kein belegtes Hersteller-API-Payload. `execution_supported` und `ready_to_write` sind immer `false`. Es gibt keinen `execute`-Befehl und keine automatische Importwarteschlange. Die Android-App wurde hierfür nicht geändert.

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

13 neue Importtests prüfen Profiltrennung, Elternfreigaben, Planrevisionen, geänderte Einschränkungen, veraltete Quellen, große Kennungen, Satzreihenfolge, fehlende Angaben, manipulierte Belege und Rückleseabweichungen. Insgesamt bestehen 114 Python-Tests. Der echte lokale Erwachsenen-Testentwurf wurde zusätzlich ohne Datenbankänderung vorbereitet und gegen seine aktuelle lokale Planversion geprüft. Kein Gerät wurde dafür kontaktiert.
