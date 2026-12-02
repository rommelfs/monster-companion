# Trainingsdialog · Native Flow 0.9.0

Seit 0.7.0 kann der Dialog ausdrücklich angeforderte Erwachsenenwünsche über die [offizielle ChatGPT-Anbindung](chatgpt-integration.md) generieren lassen. Seit 0.8.0 verwendet die Ansicht [Native Flow](native-flow.md) mit direkter Fokusauswahl und ausklappbaren Zusatzwünschen. Die folgenden Eingabedaten bleiben gleich; der frühere reine Ablagemodus ist weiterhin der Offline-Fallback.

Erreichbar über „Training zusammenstellen“ im Overlay-Detailmenü, in der Einrichtung und im gewählten Erwachsenenprofil. Die Profilwahl steht oben ausdrücklich sichtbar; das zuletzt gewählte Profil bzw. anfangs der lokale Kontoinhaber wird vorgeschlagen. Das Speediance-Konto wird dadurch nicht gewechselt.

## Eingaben

| Feld | Verhalten / Anfangswert |
|---|---|
| Dauer insgesamt | 30 Minuten; −15/+15, mindestens 15, höchstens 180; inklusive gewünschtem Aufwärmen/Cool-down |
| Aufwärmen | An, umschaltbar |
| Cool-down | An, umschaltbar |
| Trainingsart | Push, Pull, Legs, nur Oberkörper, nur Core, Ganzkörper; anfangs Ganzkörper |
| Aus Trainingshistorie vorschlagen | Sichtbar, derzeit deaktiviert |
| Wenig Umbau zwischen Übungen | Vorausgewählt |
| Pause zwischen Sätzen | Vorausgewählt 30 Sekunden; außerdem 0, 15, 45, 60, 90, 120 |
| Weitere Wünsche für dieses Training | Optionaler Freitext, maximal 2.000 Zeichen |

„Entwurf anfordern“ speichert diese Angaben vollständig und profilgebunden als lokalen Trainingswunsch. Die Auswahlwerte bleiben je Erwachsenenprofil für den nächsten Wunsch erhalten. Freitext gehört ausschließlich zur konkreten Anfrage und wird nicht als dauerhafte Profilvorgabe übernommen. Der Dialog setzt keine Trainingslast und startet kein Training.

**ChatGPT-Planer angebunden:** Wenn der lokale Helfer verbunden ist, wählt der Kontoinhaber „Entwurf erstellen“. Der PIN-Schutz ist seit 0.10.2 optional; bei aktiviertem Schutz wird zusätzlich die PIN abgefragt. Geprüfte Erwachsenen-Entwürfe erscheinen anschließend als Vorschau. Ohne Verbindung werden weiterhin nur lokale Wünsche gespeichert. Zubehör-Kombinationen werden zur Umbaupräferenz mitgegeben, ohne mathematische Optimierung zu versprechen. Die Historienoption bleibt deaktiviert, weil noch kein verifizierter Trainingsverlaufsvertrag angebunden ist. Ein Muskel-Snapshot oder eine frühere Anfrage wird nicht als tatsächlich absolviertes Training ausgegeben.

## Ablage und Übernahme

`WorkoutRequestStore` speichert die Ausgangsqueue im privaten App-Speicher und erzeugt eine Übertragungskopie unter dem eigenen Android-Datenordner als `workout-requests.json`. Eine fehlgeschlagene Übertragungskopie löscht den privat gespeicherten Wunsch nicht. Die Queue ist auf 500 Einträge begrenzt; automatische Quittierung und Archivierung sind spätere Schritte.

Der bestehende Familienabgleich übernimmt neue Wünsche nur mit zusätzlichem ausdrücklichem Schalter:

```sh
python3 scripts/sync-family-device.py --serial DEVICE:PORT \
  --owner-key diagnostics/family/owner.key --use-device-sessions \
  --import-workout-requests
```

Alternativ kann die Ausgangsdatei in den privaten Diagnoseordner übernommen und mit `family_planner.py import-workout-requests DATEI --owner-key …` eingelesen werden. `family_planner.py workout-requests PROFILE_ID` liest die erhaltenen Wünsche. Der Import ist idempotent und prüft Profilrolle, Schema, Auswahlbereiche und feste Anfrage-Identität. Gleiche ID mit anderem Inhalt wird abgelehnt.

Die lokale Datenbank hält Anfragen getrennt von Plänen und Freigaben. Bekannte vollständige Profilquellen ergeben `awaiting_planning`, noch zu prüfende Quellen `awaiting_context`. Beide Zustände erteilen keine Planfreigabe. Zusätzliche Freitexte ändern weder Herstellerverbote noch die Elternregeln und werden nicht als ausführbare Anweisungen interpretiert. Ein zukünftiger KI-Adapter muss vor der Planung den aktuellen Profilkontext erneut prüfen und darf Freitext nicht als Berechtigung behandeln.

Der Dialog ist zunächst für Erwachsenenprofile vorgesehen. Kinderentwürfe und Freigaben bleiben im bestehenden geschützten Elternablauf. Die neue ChatGPT-Verbindung verwendet die offizielle Anmeldung und keine API-Schlüssel. Kinder-Cloudgenerierung ist nicht aktiviert; der Elternmodus bleibt verbindlich.

## Fenster und Touch-Befund

Familien- und Trainingsansicht sind jetzt schwebende Dialogfenster mit höchstens 94 Prozent Bildschirmbreite (zusätzlich maximal 680 dp) und 82 Prozent Bildschirmhöhe. Der Schließen-Knopf liegt dauerhaft außerhalb des scrollbaren Inhalts. Ein Antippen außerhalb schließt zunächst den Dialog, ohne dabei gleichzeitig ein darunterliegendes Gym-Bedienelement auszulösen. Android-Zurück und der dauerhafte Schließen-Knopf verlassen die Ansicht ebenfalls. Die kleine eigentliche Overlay-Leiste bleibt bei ihrer begrenzten Breite und Höhe.

Beim gemeldeten blockierten Bildschirm wurde Companion sofort beendet; der Nutzer bestätigte anschließend wieder funktionierenden Touch. Die rein gelesene Eingabegeräteliste enthielt zu diesem Zeitpunkt keinen registrierten USB-Touchscreen und keinen BOYA. Das ist ein Befund, keine bewiesene alleinige Ursache. Es wurde kein USB-/OTG-Modus umgeschaltet und kein Gerät neu gestartet.

Der anschließende ausdrücklich beauftragte Gerätetest zeigte zwei zusätzliche UI-Probleme: Die eigene Overlay-Leiste verdeckte den Dialog-Schließen-Knopf, und der Start aus dem Dienst holte die Einrichtungsseite unter den Dialog. Seit 0.6.1 werden sichtbare eigene Dialoge im gemeinsamen Lebenszyklus registriert; die Leiste ist währenddessen ausgeblendet und erscheint danach kompakt. Leere Task-Affinität und Ausschluss aus den letzten Apps verhindern beim Start aus dem Overlay die Wiederherstellung der Einrichtungsseite.

Die Außentipp-Behandlung schließt den Dialog ausdrücklich über Ereignisse außerhalb seiner Grenzen. Der Dialog bleibt dabei modal; der gleiche Tipp löst kein darunterliegendes Gym-Bedienelement aus. Die Ausblendung berücksichtigt mehrere gleichzeitig sichtbare eigene Dialoge und verzögert das Wiedereinblenden kurz, damit Wechsel zwischen diesen Ansichten die Leiste nicht dazwischen einblenden.

Auf dem Gym Monster wurden Öffnen, Dauer-Vorschau ohne Speichern, Schließen per ×, Android-Zurück und Außentipp per ADB erfolgreich getestet. Ein Außentipp über dem Profilmenü schloss nur den Dialog; der Screenshot zeigte die Startseite ohne geöffnetes Menü. Das anschließend separat betätigte Profilmenü wurde im Screenshot als geöffnet bestätigt und danach ohne Kontowechsel verlassen. Android-Zurück verließ dabei die Herstelleransicht; Speediance wurde anschließend über seine normale MainActivity wieder in den Vordergrund geholt. Die Flutter-Accessibility-Hierarchie spiegelte die Menüänderung nicht zuverlässig wider, deshalb wurde dieser Teil visuell geprüft. Am 02.12.2026 bestätigte der Nutzer zusätzlich direkt am Gerät: Die Trainingsansicht lässt sich per Touch öffnen und schließen; Speediance bleibt danach normal bedienbar. Diese Rückmeldung bestätigt den kurzen physischen Bedienungstest, keine allgemeine Langzeitstabilität.

## Prüfung

84 Python-Tests einschließlich sieben neuer Anfrageprüfungen bestehen: Profiltrennung, idempotenter Import, unveränderte Einschränkungen, keine Planerzeugung/Freigabe/Modellaufrufe, abgelehnte Kinderanfragen, nicht verfügbare Historienauswahl und Freitext als reine Anfragedaten. Der Android-Build kompiliert die neuen Dialoge und prüft zusätzlich 18 Eingabefälle sowie die bestehenden 60 Sprach- und 26 Trainings-/Kontextfälle. Die neue UI wurde im ausdrücklich beauftragten Folgetest auf dem Gym Monster visuell und per ADB-Eingabe geprüft. ADB-Ergebnisse und die getrennte physische Touch-Bestätigung des Nutzers stehen in [Dialog-Geräteprüfung](overlay-dialog-test.json).

### Importvorschau 0.7.1

Seit Native Flow öffnet „Entwurf ansehen“ direkt die geordnete Übungs- und Satzprüfung. Die Ansicht zeigt fehlende Werte und den Freigabestand; ein tatsächlicher Import wird nicht ausgelöst. APK gebaut, Installation und Touchprüfung ausstehend. [Details](speediance-import.md).

### Native Flow 0.8.0

Dunkle gemeinsame Gestaltung, große Zeitwahl, Fokusflächen und helle Haupttaste sind nativ umgesetzt. Satzdetails sind aufklappbar, Prüfsperren bleiben sichtbar. PIN-Autorisierung, Profilzuordnung und Elternfreigaben verwenden weiterhin die bestehenden Wege. [Umsetzung und lokaler Prüfstand](native-flow.md).

### Kompakter Planer 0.9.0

Die Haupttaste bleibt jetzt unter den scrollenden Feldern sichtbar. Der profilgebundene Trainingskontext zeigt bis zu drei gelesene Trainingseinträge und die Original-Muskelgrafik aus Speediance. Verlaufstypen sind ausdrücklich Namenshinweise; der neue Live-Lesevertrag und die Messaktualität bleiben offen. [Umsetzung, Grenzen und Prüfstand](training-context.md).

Ab 0.10.4 zeigt der feste Fußbereich einen [Erstellungsfortschritt](workout-progress.md). Während einer ausstehenden signierten Anfrage bleibt „Entwurf erstellen“ gesperrt; Wiederöffnen und Verbindungsabbruch ermöglichen keine doppelte Anfrage.
