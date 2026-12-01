# Eigene ChatGPT-Anbindung und Trainingspläne

## Ergebnis der ersten Machbarkeitsprüfung

Eine eigene Anbindung ohne Monster Voice ist plausibel. Noch nicht nachgewiesen ist das erfolgreiche Anlegen eines Speediance-Trainingsplans über einen eigenen Adapter. Diese Prüfung hat keinen Plan angelegt oder geändert und keine Kontodaten oder Tokens ausgelesen.

Die Aufgaben sind unabhängig: ChatGPT muss einen strukturierten Plan an unseren Dienst übergeben können; anschließend muss ein eigener Speediance-Adapter diesen Plan als echte, wieder aufrufbare Speediance-Vorlage speichern. Eine JSON-Datei im Companion allein erfüllt den zweiten Teil nicht.

## Befunde zur installierten Speediance-Version 3.14.01

Die bereits lokal vorliegende Herstelleranalyse enthält unter anderem diese exakten Flutter-Snapshot-Bezeichner:

| Kennung | Belegoffset | Aussagegrenze |
|---|---|---|
| `CourseTemplateFlowRepository` | `0x9823cd` | Vorlagenablauf im Herstellerprogramm vorhanden |
| `CourseTemplateSaveDecision` | `0xde2eeb` | Interne Entscheidung über das Speichern |
| `PersonalTemplateSaveResult` | `0x4ce5e5` | Persönliche Vorlagen als internes Ergebnis vorgesehen |
| `TemplateSaveEntity` | `0x11109c6` | Datenmodell mit Speicherbezug vorhanden |
| `addCustomized` | `0x10913b9` | Interne Funktion; Parameter noch offen |
| `addTemplate` | `0xc2c3cd` | Interne Funktion; Aufrufvertrag noch offen |

Zusätzlich wurden in der lokalen `libapp.so` druckbare Pfadkandidaten wie `/app/customTrainingTemplate/getActionLibraryList`, `/app/v2/temporaryTrainingTemplate/saveAsPersonalTemplate` und `/app/v2/temporaryTrainingTemplate/update/` gefunden. Das sind statische Hinweise auf einen Übungskatalog und Vorlagenspeicherung, keine verifizierten API-Routen. Host, HTTP-Methode, Anmeldung, Schema, Versionskompatibilität und Ergebnis müssen gesondert geprüft werden. Keiner dieser Pfade wurde aufgerufen.

Speediance beschreibt das Erstellen eigener Workouts und das Speichern bzw. Teilen von Vorlagen selbst: [Eigene Workouts](https://www.speediance.com/pages/hyrox-training-with-speediance-equipment), [Vorlagenfreigabe](https://www.speediance.com/blogs/product-updates/whats-new-at-speediance-august-2026). Daraus folgt keine Freigabe einer externen API.

## Vorgeschlagener eigener Weg

1. ChatGPT erstellt einen Planentwurf in einem von uns definierten JSON-Format. Benötigt werden mindestens Vorlagenname, eindeutige Speediance-Übungskennungen, Satzreihenfolge, Wiederholungen oder Zeit, Pause, Zubehör, Widerstandsmodus und ausdrücklich bezeichnete Gewichtseinheit und Seitenzuordnung.
2. Unser Dienst prüft den Entwurf gegen den tatsächlichen Übungskatalog und unterstützt zunächst nur sicher rekonstruierte Felder. Mehrdeutige Übungsnamen und unbekannte Modi werden zurückgemeldet; es werden keine Übungskennungen erfunden.
3. Ein eigener Adapter speichert nach Planprüfung eine neue persönliche Speediance-Vorlage. Den bevorzugten Ansatz bildet eine nachvollziehbare Vorlagen-/Synchronisationsschnittstelle mit eigener autorisierter Anmeldung, sofern der Vertrag rekonstruierbar und nutzbar ist. Als Alternative kann die vorhandene Herstelleroberfläche über unsere eigene Bedienungshilfe bedient werden, wenn der Editor die nötigen Felder zugänglich bereitstellt. Auch dieser Editorweg ist noch nicht geprüft.
4. Erfolg gilt erst dann als bestätigt, wenn die gespeicherte Vorlage erneut aus Speediance gelesen bzw. dort angezeigt werden kann. Eine lokale Entwurfsablage bleibt ausdrücklich ein Entwurf.

Die Verbindung zu ChatGPT kann über einen **eigenen MCP-Dienst** erfolgen; Monster Voice wird dafür nicht benötigt. Sinnvolle Werkzeuge wären `list_exercises`, `validate_plan`, `preview_plan`, `create_template` und `list_templates`. Planverwaltung würde keine Lastaktivierung oder automatische Trainingsausführung enthalten. Gewichtssteuerung unter Last bleibt eine getrennte zentrale offene Anforderung.

Für diesen Codex-Desktop-Zugang kann ein lokaler Dienst den bestehenden autorisierten WLAN-ADB-Zugang verwenden. Für ChatGPT im Web ist die Erreichbarkeit separat einzurichten: OpenAI dokumentiert eigene entfernte MCP-Server und für private Netze einen Secure MCP Tunnel. Das Gym und sein ADB-Port werden dafür nicht öffentlich freigegeben. Konkrete Produkt-/Kontoverfügbarkeit und Authentifizierung sind beim Aufbau zu prüfen: [OpenAI: eigene MCP-Server](https://help.openai.com/en/articles/12584461-connecting-custom-mcp-servers-in-chatgpt).

Das jetzige Overlay bleibt offline und besitzt weiterhin keine Internetberechtigung. Es wurden weder ein MCP-Server noch ein Netzdienst im Overlay eingerichtet. Die hier beschriebene Architektur ist ein Vorschlag für die nächste gesonderte Umsetzung.

## Nächster entscheidender Nachweis

Den Datenvertrag des Vorlageneditors und dessen regulären Speicherweg ermitteln; danach eine kleine Testvorlage neu anlegen und unabhängig wieder lesen. Erst dieser Test zeigt, ob die native Speediance-Ablage über unseren eigenen Adapter praktisch funktioniert. Der bisherige native Gewichts-/Sprach-Plugin-Kandidat liefert dafür noch keinen fertigen Zugang.
