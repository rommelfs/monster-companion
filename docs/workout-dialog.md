# Einfacher Trainingsdialog · 0.6.0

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

**Noch kein angebundener KI-Planer:** Der Wunsch wartet nach dem Speichern auf Planung. Es entstehen durch diesen Dialog keine Übungsauswahl, Sätze, Gewichte, Freigaben oder ChatGPT-Aufrufe. „Wenig Umbau“ wird als Wunsch übergeben; ein Zubehörvergleich oder eine Umbauoptimierung ist noch nicht implementiert. Die Historienoption bleibt deaktiviert, weil der bestehende profilbezogene Reader keinen verifizierten Trainingsverlaufsvertrag anbietet. Ein Muskel-Snapshot oder eine frühere Anfrage wird nicht als tatsächlich absolviertes Training ausgegeben.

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

Der Dialog ist zunächst für Erwachsenenprofile vorgesehen. Kinderentwürfe und Freigaben bleiben im bestehenden geschützten Elternablauf. Diese Umsetzung verbindet kein persönliches ChatGPT-Konto und verwendet keine API-Schlüssel.

## Fenster und Touch-Befund

Familien- und Trainingsansicht sind jetzt schwebende Dialogfenster mit höchstens 94 Prozent Bildschirmbreite (zusätzlich maximal 680 dp) und 82 Prozent Bildschirmhöhe. Der Schließen-Knopf liegt dauerhaft außerhalb des scrollbaren Inhalts. Ein Antippen außerhalb schließt zunächst den Dialog, ohne dabei gleichzeitig ein darunterliegendes Gym-Bedienelement auszulösen. Android-Zurück und der dauerhafte Schließen-Knopf verlassen die Ansicht ebenfalls. Die kleine eigentliche Overlay-Leiste bleibt bei ihrer begrenzten Breite und Höhe.

Beim gemeldeten blockierten Bildschirm wurde Companion sofort beendet; der Nutzer bestätigte anschließend wieder funktionierenden Touch. Die rein gelesene Eingabegeräteliste enthielt zu diesem Zeitpunkt keinen registrierten USB-Touchscreen und keinen BOYA. Das ist ein Befund, keine bewiesene alleinige Ursache. Es wurde kein USB-/OTG-Modus umgeschaltet und kein Gerät neu gestartet.

Die neue Oberfläche wird deshalb nicht ungefragt auf dem Gerät geöffnet. Nach dem Update bleibt Companion beendet. Eine erneute tatsächliche Touch-Prüfung mit den neuen Dialogfenstern steht aus.

## Prüfung

84 Python-Tests einschließlich sieben neuer Anfrageprüfungen bestehen: Profiltrennung, idempotenter Import, unveränderte Einschränkungen, keine Planerzeugung/Freigabe/Modellaufrufe, abgelehnte Kinderanfragen, nicht verfügbare Historienauswahl und Freitext als reine Anfragedaten. Der Android-Build kompiliert die neuen Dialoge und prüft zusätzlich 18 Eingabefälle sowie die bestehenden 60 Sprach- und 26 Trainings-/Kontextfälle. Die neue UI wurde nach der Touch-Störung nicht auf dem Gym Monster gestartet; die Fenster-/Touch-Validierung am Gerät bleibt offen.
