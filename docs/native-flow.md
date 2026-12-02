# Native Flow · 0.8.0

Die ausgewählte Designrichtung ist als native Android-Oberfläche in Trainingsdialog und Importvorschau umgesetzt. Die bisherigen Formulardaten und der Rechner-Helfer bleiben kompatibel. Es wird keine HTML-Oberfläche in die App eingebettet.

## Trainingsansicht

- Anthrazitfarbene Fläche mit 24-dp-Rundung, helle Pillentaste für die Hauptaktion und dezente grüne Schalter.
- Profilwahl und dauerhafter Schließen-Knopf außerhalb des scrollbaren Formulars.
- Große Zeitangabe, 15-Minuten-Schritte von 15 bis 180 Minuten sowie Schnellwahl für 15/30/45/60 Minuten. Eine größere Dauer wird nicht auf einen Schnellwahlwert gerundet.
- Direkte Auswahlflächen für Push, Pull, Legs, Oberkörper, Core und Ganzkörper. Die technische Zuordnung bleibt `push`, `pull`, `legs`, `upper_body`, `core`, `full_body`.
- Aufwärmen, Cool-down, wenig Umbau und Satzpause mit den bisherigen Voreinstellungen. Auf schmalen Displays stehen Aufwärmen und Cool-down untereinander.
- „Weitere Wünsche“ klappt ein optionales Textfeld mit Kinder-Datenschutzhinweis auf. Der Text ist weiterhin auf 2.000 Zeichen begrenzt und nur für den aktuellen Entwurf bestimmt.
- „Entwurf erstellen“ öffnet bei bestehender ChatGPT-Verbindung denselben eigenen PIN-Autorisierungsweg wie zuvor. Ohne Verbindung werden lokale Wünsche gespeichert. Nutzungseinstellungen und Verbindungsstatus bleiben erreichbar.

Profilwechsel übernehmen weiterhin nur die zum jeweiligen Erwachsenenprofil gespeicherten Standardwerte. Kinderprofile werden nicht in die KI-Anfrageauswahl aufgenommen. Trainingshistorie bleibt als noch nicht verfügbar gekennzeichnet.

## Importvorschau

„Entwurf ansehen“ öffnet jetzt unmittelbar die gemeinsame Native-Flow-Vorschau. Auch ein freigegebener Bibliotheksplan führt direkt dorthin. Im geschützten Elternmodus bleibt die Vorschau über „Importvorschau“ in der Planprüfung erreichbar.

Die Liste gruppiert aufeinanderfolgende Übungen nach Aufwärmen, Hauptteil und Cool-down. Unbekannte Phasen heißen ausdrücklich „Phase noch offen“. Jede Zeile zeigt Titel und eine kompakte Satzübersicht; durch Antippen werden alle einzelnen Sätze mit Wiederholungen bzw. Zeit und Pause sichtbar. Ein erneutes Antippen klappt sie zu. Aufklappen ist auch über eine beschriftete, fokussierbare Bedienfläche möglich.

Unterschiedliche Satzvorgaben werden nicht auf den ersten Satz reduziert: Die Übersicht nennt sie „unterschiedliche Vorgaben“, während die Details jeden Wert zeigen. Fehlende Werte bleiben offen; gleichzeitige Zeit- und Wiederholungsangaben werden als prüfbedürftig markiert. Satzpause null ist eine bestätigte Null, keine fehlende Angabe.

Freigabestand, veraltete Profilhinweise und Ausschlusskonflikte stehen sichtbar oberhalb der Übungen. Die noch offenen Importfelder Gewicht, Einheit, Seitenzuordnung und Widerstandsmodus sind unter „Vor dem Import noch zu klären“ zusammengefasst. „Nur Vorschau · noch kein Import“ bleibt sichtbar. Der dauerhafte Knopf „Prüfung schließen“ schließt ausschließlich die Vorschau.

## Elternfreigabe und Fenster

Die neue Darstellung erteilt keine Freigabe. Der bestehende Elternmodus verlangt weiterhin PIN, passende Planversion, aktuelle Profilhinweise und die eigene Bestätigung mit Prüfungserklärung. Unfreigegebene Kinderentwürfe bleiben im privaten Elternablauf. Dessen Vorschau verwendet denselben Dialogverwalter: `FLAG_SECURE`, Sperre bei Hintergrundwechsel/Inaktivität und Schließen aller privaten Dialoge bleiben erhalten.

Die bewährte Fensterverwaltung in `CompanionDialogActivity` ist unverändert: begrenztes Fenster, eigener sichtbarer Schließen-Knopf, kompakte Overlay-Leiste während eigener Dialoge verborgen und konsumierter erster Außentipp. Die neue Ansicht greift nicht in Trainings- oder Laststeuerung ein. Das vorhandene Musik-/Mikrofon-Dock wurde für diese Änderung nicht umgebaut.

## Gestaltung

| Element | Farbe |
| --- | --- |
| Hauptfläche | `#202127` |
| Auswahlflächen | `#2b2c33` |
| Haupttext | `#f6f5fb` |
| Zweittext | `#a8a8b2` |
| Primärtaste | `#f4f3fc` auf `#16161c` |
| Schalterakzent | `#bacf91` |
| Offene Prüfung | `#dfc495` |

Die gemeinsamen Hilfen liegen in `NativeFlow.java`. Schließen- und Auswahltasten haben mindestens 48 dp Höhe. Schriftgrößen verwenden Android-sp und die Fenster behalten ihre bestehende Größenbegrenzung.

## Auslieferung und Prüfstand

APK `dist/monster-companion-0.8.0.apk` gebaut und signaturgeprüft. Nicht auf dem Gym Monster installiert. Bestehende Konten, Sitzungen, Freigaben und Trainingspläne wurden für diese Änderung nicht am Gerät angefasst.

Lokal bestanden: 118 Python-Tests sowie im APK-Build 60 Sprachfälle, 26 Trainings-/Kontextfälle, 18 Eingabefälle und 22 Vorschau-Darstellungsfälle. Die synthetische Eltern-Instrumentierung ist um Auf-/Zuklappen der Satzdetails ergänzt und kompiliert. Sie ist für diesen Stand noch nicht am Gerät ausgeführt.

Beim späteren Gerätetest zu prüfen:

1. Profilwechsel, Zeit-Schnellwahl und freie 15-Minuten-Schritte, Fokusauswahl, Schalter und Pausen auf dem echten Touchscreen.
2. Zusatzwünsche mit Tastatur, Schließen und anschließende Speediance-Bedienung.
3. Erwachsenen-Entwurf sowie freigegebener Bibliotheksplan mit ausklappbaren Satzdetails und dauerhaft erreichbarem Schließen-Knopf.
4. Kinderentwurf nur im entsperrten Elternmodus, private Vorschau ohne Freigabeänderung, Verriegelung beim Verlassen und nach Inaktivität; anschließend isolierte Instrumentierung.
5. Den eigentlichen [Speediance-Import](speediance-import.md) separat prüfen. Diese Version enthält weiterhin keinen allgemeinen Schreibweg.

## Kompakte Historie · 0.10.0

Im geschlossenen Verlauf stehen nur Datum und Trainingsart der letzten drei gelesenen Trainings. Antippen von „Zuletzt trainiert“ öffnet die Erklärung zur Ableitung aus Trainingsnamen, die Originaltitel und gegebenenfalls den Hinweis auf einen gespeicherten Stand. Beim Profilwechsel schließen sich beide Hinweisbereiche wieder. Fehlende Daten werden weiterhin ausdrücklich angezeigt. „Entwurf erstellen“ bleibt unabhängig vom Scrollen und Aufklappen sichtbar.

Die Produktionsansicht wurde lokal mit Android-13-Native-Grafik gerendert: drei reine Datums-/Typzeilen, Auf-/Zuklappen, Rücksetzen bei Profilwechsel, unveränderte Fußposition beim Scrollen und Zusatzwünschen sowie Erreichbarkeit bei verkleinertem Fenster bestanden. Die Eltern-Instrumentierung kompiliert; eine Geräteausführung ist noch offen. APK 0.10.0 gebaut und signaturgeprüft, nicht installiert. Zusammen bestehen 137 Python-Tests und die bisherigen APK-Buildprüfungen.
