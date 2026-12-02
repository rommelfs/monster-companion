# Geplante Trainings im Speediance-Kalender

Stand: 02.12.2026. Ein ausdrücklich beauftragter Erwachsenen-Testentwurf wurde über unseren eigenen Adapter als persönliche Vorlage gespeichert und im bestätigten Konto für den aktuellen Tag reserviert. Vorlage und Monatskalendereintrag wurden vollständig zurückgelesen. Kein Training wurde gestartet, keine Last aktiviert, kein Motor zurückgesetzt. Root, GMVoice und Monster Remote wurden nicht verwendet.

## Korrektur der fachlichen Prüfung

Der technisch erfolgreiche Rücklesevergleich bestätigt keine verletzungsbezogene Eignung und keine Herleitung aus absolvierten Trainings. Ein anonymisierter Prüffall zeigte eine Lücke: Die native Übungsgruppe „Toter Käfer“ trägt lediglich Muskelkonfiguration `16` / Region `18` („Ganzkörper“). Ein bloßer Schnitt der Muskel-IDs ließ sie trotz eines konkreten Muskelausschlusses passieren. Der Familienfilter sperrt solche ungenauen Ganzkörperzuordnungen jetzt bei vorhandenen Muskelausschlüssen. Dies gilt für Kandidaten, Modellinput und bereits freigegebene lokale Pläne. Auch der Schreibadapter prüft die aktuellen Ausschlüsse nochmals vor Update oder Reservierung. Die Importvorschau erklärt den neuen Sperrgrund. Das ersetzt keine medizinische Eignungsprüfung für nicht erfasste Stütz- oder Stabilisationsarbeit.

**Aktueller Teststatus:** Der beanstandete Testentwurf ist lokal nicht mehr auswählbar. Seine Kalenderreservierung wurde auf ausdrücklichen Benutzerwunsch mit `POST /app/templateReservation`, `status=0`, zurückgenommen. Der native Umschaltzweig bei `0x3bdfb78` baut dafür denselben vierteiligen Body; der Status wird bei `0x3bdfc28`–`0x3bdfc3c` aus der vorhandenen Reservierung abgeleitet. Danach wurde die Abwesenheit des Eintrags im Monatskalender bestätigt; Vorlage und andere Kalendereinträge blieben unverändert. Der separate Stornierer bindet Konto, Datum, Code, Vorlagen-ID und Reservierungs-ID an den privaten ursprünglichen Importbeleg und prüft diese frisch vor dem POST. Er löscht keine Vorlage.

**Gewichtsbasis:** Die bisherigen Werte waren native Editor-Startvorgaben. Sie wurden korrekt gespeichert, waren aber nicht als zuletzt absolvierte Gewichte nachgewiesen. Die Zuordnung führt jetzt ausdrücklich `load_source=native_editor_defaults` und `training_history_verified=false`. Der echte Leseweg `GET /app/report/userActionTrainingHistory?actionLibraryGroupIdList=ID` ist aus dem nativen Wrapper `0x3cdaf90` rekonstruiert und unter dem bestätigten Besitzerkonto erfolgreich gelesen. Er liefert `actionGroupHistoryList`, Gruppenkennungen, Trainingsdatum, Satzdetails, Widerstandsmodus, Gewicht und Ziel-/Istanzahl. Keine passenden Datensätze bedeuten fehlende Historie, nicht bestätigte Standardgewichte. Die inzwischen ergänzte [historische Referenzübernahme](historical-weights.md) bestätigt Einheit und passende Gruppenkonfiguration für die Vorschau. Unterschiedliche Modi, Seitenlasten und neue Satzvorgaben benötigen weiterhin Prüfung; die allgemeine Importausführung bleibt gesperrt. kg/lbs-Header allein änderten die beobachteten historischen Zahlen nicht. Historische Datums-, Gewichts- und Kontowerte bleiben privat.

## Live bestätigter Ablauf

1. Das gebundene Kontoinhaberprofil auswählen und seine Ausschlüsse/Beschwerden frisch synchronisieren. Genaue Planversion, Inhalt, Freigabe und Konfliktfreiheit erneut prüfen.
2. Konto über `GET /app/userinfo/info` bestätigen. Anzeigename und sichtbares Geräteprofil allein genügen nicht.
3. Eine neue markierte Vorlage im nativen Editor mit den zwölf konkreten Übungsgruppen zusammenstellen. Dadurch stammen Bewegungsvarianten, persönliche Startgewichte, Seiten- und Widerstandsparameter vom Herstellerclient, nicht vom Sprachmodell.
4. Die gespeicherte Vorlage unter derselben Sitzung über `GET /app/v3/customTrainingTemplate/detailByCode?code=CODE&weightUnit=1` lesen. Satzzeiten und Pausen über den belegten Editor-POST aktualisieren und sämtliche Werte erneut vergleichen.
5. Den Kalender vorab auf vorhandene Reservierungen prüfen. Erst nach vollständigem Vorlagenvergleich `POST /app/templateReservation` senden.
6. Vorlage und Monatskalender erneut lesen: Datum, Code, aktuelle numerische Vorlagen-ID, Titel, positive Reservierungs-ID, Dauer und noch nicht absolvierter Reservierungsstatus müssen übereinstimmen.

Der Live-Test ergab zwölf Übungsgruppen, 36 logische Sätze und 55 native Satzzeilen, weil einseitige Bewegungen links/rechts getrennt gespeichert werden. Bei diesen Übungen wurde die vorgegebene Satzzeit gleichmäßig auf beide Seiten aufgeteilt; zwischen den Seiten steht keine zusätzliche Pause. Die ursprüngliche Seitenreihenfolge bleibt erhalten. Alle Satzzeiten, Pausen, persönlichen Gewichte und Widerstandsparameter bestanden den Rücklesevergleich. Die aktuelle Vorlage wurde anschließend in der nativen Speediance-Oberfläche erneut geöffnet; dort waren aktualisierte Dauer und kg-/Zeitvorgaben sichtbar.

**Dauergrenze:** Der Companion-Entwurf hat ein Budget von 60 Minuten. Speediance berechnet für dieselben importierten Vorgaben `durationMinute=68`; auch die Reservierung trägt diese Herstellerschätzung. Die Backend-Berechnung ist nicht rekonstruiert. Keine Vorgabe wurde verkürzt und keine Trainingshistorie erfunden, um eine Anzeige von 60 Minuten zu erzwingen. Die Phasen bleiben in ihrer Reihenfolge erhalten; native Abschnittsüberschriften sind für manuelle Vorlagen nicht bestätigt.

## Editor-Vertrag und Gewichtseinheit

Der Editor verwendet **`POST /app/v2/customTrainingTemplate`** mit `TemplateSaveEntity`, auch zum Aktualisieren einer vorhandenen Vorlage mit ID und Code. Editor-Aufrufer `0x386f8ac` serialisiert bei `0x386f910` und ruft bei `0x386f920` den POST-Wrapper `0x3c78b54` auf. Dieser lädt `POST` bei `0x3c78c80` und den Pfad bei `0x3c78cc8`.

Ein gleichnamiger PUT-Wrapper gehört zum Ergebnisbereich, nicht zum Editor. Zwei vorläufige PUT-Versuche wurden mit Geschäftsfehler 10 abgewiesen; das Rücklesen bestätigte unveränderte Daten. Der eigene Schreibadapter erlaubt diesen PUT nicht.

Ein erfolgreicher Editor-POST behält den **Code**, erhöht `version` und vergibt eine neue numerische **ID**. Der Live-Abgleich bestätigte weiterhin genau einen Listeneintrag unter diesem Code. Kalenderreferenzen müssen auf die aktuelle Revision zeigen; die alte ID allein ist kein stabiler Importschlüssel.

**Das Schreibformat verwendet Pfund, auch bei einer Kilogramm-Oberfläche.** Im Editor führt `0x386e2bc` zu `0x1ba1010`: Bei kg multipliziert die native Dezimalroutine mit der Herstellerkonstante `2.2`; bei `0x386e378` wird mit einer Nachkommastelle formatiert. Beispiel mit künstlichen Werten: `3.5 kg` → `7.7` im Schreib-CSV. Lesen mit `weightUnit=1` liefert kg, mit `0` Pfund. Ein bloßer HTTP-Header `weightUnit: 1` ändert den POST-Vertrag nicht. Der zunächst fehlende Konvertierungsschritt führte im Test zu reduzierten kg-Werten; die Vorlage wurde vor der Reservierung korrigiert und vollständig erneut geprüft. `editor_wire_body_kg` konvertiert eine Kopie des Payloads; die geprüften kg-Vorgaben bleiben unverändert.

Die Body-Signatur enthält den **genauen UTF-8-JSON-Text**, nach Query und vor dem Signaturmaterial. Gesendete und signierte Bytes müssen übereinstimmen. Der Vertrag stammt aus dem bereits integritätsgeprüften öffentlichen Web-Client. Signaturmaterial und Kontositzungen bleiben ausschließlich im RAM.

## Reservierung

Der native Serializer `0x25f0a24` übergibt genau vier Felder an Repository `0x3be0e2c` und HTTP-Wrapper `0x3be0ef0`:

| Feld | Bestätigter Wert / Bedeutung |
| --- | --- |
| `status` | `1`, geplante Reservierung anlegen |
| `templateCode` | bestätigter stabiler Hersteller-Code der Vorlage |
| `thatDay` | gewählter Tag als `yyyy-MM-dd`, keine Uhrzeit |
| `deviceType` | `1` für den geprüften Gym-Ablauf |

Die Sitzung und `App_user_id` gehören zum exakt ausgewählten Konto; eine Benutzerkennung steht nicht im Body. `1001` ist ebenfalls im nativen Command-Prüfer erlaubt, wurde aber nicht untersucht und wird vom eigenen Adapter nicht akzeptiert. `/app/planTrainingInfo/save` wird nicht als alternativer Schreibweg verwendet.

## Rücklesen und konkrete Kalendersemantik

| Sicht | Belegter GET | Live-Ergebnis nach Reservierung |
| --- | --- | --- |
| Monat | `/app/v4/trainingCalendar/month?date=YYYY-MM` | genau ein passender geplanter Eintrag am gewählten Datum |
| Tag | `/app/v4/trainingCalendar/dayDataWithTrainingGoal?dateStr=YYYY-MM-DD&deviceType=1` | weiterhin leere `trainingPlanList` |

Der bestätigte Monatseintrag enthält den erwarteten `code`, die aktuelle `templateId`, eine positive `templateReservationId`, `isReservation=true`, `isFinish=0`, `trainingPlanType=3` sowie passenden Titel und Dauer. `verify_month_reservation` prüft diese beobachtete Form. Die leere Tagesantwort wird separat protokolliert; sie ist weder ein bestätigter Tages-Reservierungsnachweis noch ein Grund für erneutes Buchen. Die vollständige fachliche Bedeutung der Tagesliste bleibt offen. Der allgemeine Kalender-Probe meldet weiter keine Reservierung als bestätigt, solange er nicht diesen gezielten Vorlagenvergleich durchführt.

## Umfang und Schutzgrenzen

`scripts/template_transfer.py` ist ein enger Testadapter für das gebundene erwachsene Kontoinhaberprofil und neu angelegte markierte `MC60`-Vorlagen. Der Besitzer-Schlüssel und die passende verifizierte Kontositzung sind erforderlich. Fremde Konten, Kinderprofile, Trainingsstart, Laststeuerung, Vorlagenlöschen ist ausgeschlossen. Stornieren ist ausschließlich über den separaten, explizit aufgerufenen und beleggebundenen Besitzer-Stornierer möglich. Die allgemeine Overlay-Importvorschau und ihre Freigabesperren werden dadurch nicht automatisch freigeschaltet. Kinderpläne benötigen unverändert die persönliche Elternfreigabe.

Vor jedem POST wird ein privater exklusiver Versuchsmarker mit Payload-Hash geschrieben. Existiert er bereits, wird nicht erneut gesendet. Nach Timeout oder unklarem Fehler zuerst zurücklesen und abgleichen: Ein serverseitiger Idempotenzvertrag ist nicht belegt. Private Prüfbelege liegen ausschließlich unter dem ignorierten Diagnoseverzeichnis; keine Tokens, Kontokennungen, Beschwerden oder Herstellerbinärdateien gehören ins öffentliche Repository.

## Quellen und Prüfung

- Originalbibliothek des installierten Speediance `3.14.01`, SHA-256 `413b2a8f54304d49ef7ef5c636cf77a435f62971c6499679115d4a87859b89cf`, statisch untersucht mit Dart-AOT-Exporter 0.1.17. Unbenannte Funktionen wurden über reale Stub-Grenzen, BL-Aufrufe und Objektpool-Referenzen rekonstruiert.
- Das signaturgeprüfte mobile Paket `4.25.01` enthält ebenfalls die Reservierungsbezeichner. Sein ARMv7-Snapshot wurde dafür nur auf Strings untersucht; der Live-Test verwendet ausdrücklich den rekonstruierten Gym-v4-Kalenderweg.
- 160 Python-Tests bestehen, einschließlich genauer Kontoabgrenzung, Kinder-Sperre, nativer kg-Serialisierung, Body-Signatur, Seitendosierung, Revisionswechsel, Kalenderabgleich und Wiederholungsschutz nach Timeout. Der eigene native Vorlagenhelfer wurde gebaut, signaturgeprüft und auf dem Gerät verwendet. Overlay-APK mit dem neuen Sperrhinweis gebaut, nicht installiert.
