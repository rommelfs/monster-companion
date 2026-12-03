# Historische Gewichte und abwechslungsreiche Entwürfe

Stand 02.12.2026 · Prototyp 0.10.1. Die Gewichtsreferenzen sind Teil der privaten Importvorschau, kein automatischer Trainingsstart und keine neue Lastfreigabe. Die APK ist auf dem Gym Monster installiert; die reale Vorschau und ihre Schließwege sind mit ADB-Touch-Ereignissen geprüft. Der bestehende lokale Helfer verwendet den neuen Abgleich.

## Gewichtsbasis

`scripts/history_weights.py` bestätigt das ausgewählte Konto, liest die genauen Übungsgruppen und ruft `GET /app/report/userActionTrainingHistory` **einzeln je Gruppenkennung** auf. Ein Live-Gegenvergleich zeigte beim CSV-Sammelaufruf positionsabhängige leere Verlaufslisten: derselbe Eintrag erschien bei Einzelabfrage und verschwand an einer späteren Position der Sammelabfrage. Solche Leerwerte sind kein bestätigter fehlender Verlauf. Alte Sammel-Caches gelten daher nicht als geprüfte Quelle.

Die Einheit ist unabhängig vom Vorlagen-Schreibweg belegt: Im Gym-Client 3.14.01 serialisiert `0x2cc6518` das DTO-Feld `field_1b` als `weight` (`0x2cc65cc`). Die historische Gewichtsanzeige bei `0x1ebe1e8` liest dasselbe Feld, formatiert es bei `0x1ebe1f4` ohne Einheitenumrechnung und setzt bei `0x1ebe21c` die Einheit **kg**. Dies gilt für den geprüften normalen Gewichtsmodus mit `plate=1`. Andere Modi werden nicht als Standardgewicht umgedeutet. Der Vorlagen-POST mit nativer Pfund-Serialisierung ist ein separater Vertrag.

Übernommen wird der letzte **passende, vollständig absolvierte** Satz: gleiche Gruppe, Langhantelkennzeichnung, Zählart und Geräte-/Plate-Kennung; normaler Widerstandsmodus, bekanntes Nicht-Mischlast-Flag, positive Zielanzahl und erreichte Zielvorgabe. Bei einseitigen Bewegungen wird nur ein vollständig absolviertes, gleich schweres Paar als gemeinsame Referenz verwendet. Unterschiedliche Seitengewichte bleiben offen. Es wird kein Höchstwert, Fortschrittsaufschlag oder Editor-Standardgewicht eingesetzt. Fehlende Mischlastangaben bleiben unbekannt. Historischer Trainingstag und Startdatum dürfen im beobachteten Mitternachtsfall um einen Tag abweichen; beide Originalfelder bleiben erhalten, eine Zeitzone wird nicht erfunden.

Jede Referenz enthält kg-Wert, Quelldatum, Satznummer(n), Konfiguration und den Hinweis auf abweichende Wiederholungs-/Zeitvorgaben. Der Referenzwert bleibt prüfpflichtig. Ohne passende Daten steht `weight_kg=null`, `confirmation_required`; ein fehlgeschlagener Abruf heißt `history_unavailable` und wird nicht als leerer Verlauf ausgegeben. Ein Fehler einer Übung verhindert die bestätigten Referenzen anderer Übungen nicht. Übungen ohne Gerätegewicht erhalten `not_required`, keinen erfundenen Null-kg-Wert.

Die private SQLite-Ablage bindet das Ergebnis an Profil, genaue Planversion, Inhaltshash, Einschränkungshash und Abrufzeit. Geänderte/veraltete Quellen und Konflikte verwerfen die Anzeigeprojektion. Unfreigegebene Kinderpläne erhalten diesen Übertragungsweg nicht; Elternfreigaben bleiben unverändert. Das Modell darf keine Gewichte erzeugen und bekommt nur bestätigte Verlaufs-Verfügbarkeit/Datum, keine Lastwerte oder Kontokennungen. Die alte reine Editor-Parameterübernahme ist für Gerätegewichte standardmäßig gesperrt; ihre frühere Testsemantik erfordert einen ausdrücklichen Legacy-Opt-in.

## Ohne Bauch/Core

Ein strukturiertes `avoid_core` bleibt über Anfrage, lokale Filterung, Modellvalidierung und gespeicherten Entwurf erhalten. Haupt- und Nebenmuskeln für Bauch und Rückenstrecker, pauschale Ganzkörperzuordnungen und explizite Core-Titel werden ausgeschlossen. Der konservative Titelfilter umfasst auch Brücken-/Hüfthebevarianten. Die Regel gilt ebenfalls für Aufwärmen und Cool-down. Sie ist eine Auswahlregel für Entwürfe, keine medizinische Freigabe und keine Zusicherung fehlender Stabilisationsarbeit bei Kraftübungen.

## Vielfalt der Bibliothek

Die bisherige alphabetische Vorauswahl wurde ersetzt: Innerhalb von Körperregionen und Zubehörgruppen rotieren geeignete Bewegungen anhand einer stabilen Anfragekennung. Neue Anfragen ergeben andere Vorauswahlen; dieselbe Anfrage bleibt reproduzierbar. Die letzten drei unterschiedlichen Planvorschläge werden als Wiederholungshinweis berücksichtigt. Das sind ausdrücklich **Vorschläge**, keine absolvierten Trainings. Ein bekanntes historisches Gewicht erzwingt keine wiederkehrende Übungsauswahl. Einschränkungen und die gewünschte geringe Zahl an Umbauten bleiben maßgeblich.

Ein separater, begrenzter Historienabgleich kann weitere Kandidaten prüfen; seit 0.12.1 läuft er nicht vor einer interaktiven Generierung (höchstens 32 Einzelabfragen je Durchlauf; frische Einzel-Caches werden wiederverwendet). Er behauptet keine vollständige Auswertung der gesamten persönlichen Historie. Unabhängig davon wird jede tatsächlich ausgewählte Geräteübung vor Anzeige ihrer Gewichtsreferenz einzeln abgeglichen. Die große Bibliothek steht dadurch auch für neue Bewegungen mit noch offenen Gewichten zur Verfügung.

## Vorschau und Teststand

Die Importvorschau zeigt pro Übung die historische Referenz samt Datum oder „Gewicht offen · kg ergänzen“. Details kennzeichnen veränderte Satzvorgaben und gemeinsame Zeitvorgaben für beide Seiten. Fehlende kg-Werte und die noch ausstehende gemeinsame Bestätigung bleiben Importsperren. Einzelbestätigungen je Übung entfallen seit 0.12.1. Der konkrete Erwachsenenentwurf liegt privat als ungeprüfte 60-Minuten-Planversion vor; Profil-Ausschlüsse sind frisch gelesen und der Plan erneut geprüft. Gewichte und Übungstitel dieser persönlichen Vorlage werden nicht öffentlich dokumentiert. Kein neuer Hersteller-Kalendereintrag angelegt und kein Training gestartet.

177 Python-Tests bestehen, einschließlich Profil-/Versionsbindung, Core-Ausschluss, Variantenrotation, Bestätigungslücken, Einzelabfragen, Teilfehlern, unklaren Modi und Seitenpaaren. Der APK-Build prüft zusätzlich 28 Importanzeigefälle sowie die bestehenden Sprach-/Dialogregeln. Die Produktionsansichten wurden mit künstlichen Daten lokal unter Android-13-Native-Grafik gerendert; der feste Entwurf-Button und einklappbare Hinweise bestehen weiterhin. Kein physischer Gerätetest oder APK-Update wurde dadurch behauptet.

Die [Geräteprüfung von 0.10.1](device-validation-0.10.1.md) bestätigt alle 14 Gewichtsanzeigen des privaten Entwurfs: drei historische Referenzen, sechs offene Gerätegewichte und fünf Übungen ohne Gerätegewicht. Der Schließen-Knopf bleibt beim Scrollen sichtbar. Nach dem Schließen lassen sich native Speediance-Reiter bedienen. Ein zusätzlicher Fingertest dieser Version steht aus.
