# Eigene ChatGPT-Anbindung und Trainingspläne

Seit 0.7.0 erstellt die [offizielle ChatGPT-Anbindung](chatgpt-integration.md) Erwachsenen-Entwürfe im Overlay. Dieses Dokument beschreibt den getrennten früheren Speediance-Vorlagentest und den weiterhin offenen allgemeinen Import.

## Ergebnis des rootfreien Gerätetests

**Eine persönliche Testvorlage wurde über unseren eigenen Adapter in Speediance gespeichert und nach Verlassen der Seite erneut geöffnet und strukturiert ausgelesen.** Monster Voice, GMVoice und Monster Remote wurden dafür nicht verwendet; Root wurde nicht aktiviert.

Die Vorlage `MC TEST 20261201-2130` enthält eine Katalogübung: „Sitzender Latzug mit zwei Griffen (Hauptrahmen)“. Die Hersteller-Voreinstellung führte zu vier Sätzen mit je 12 Wiederholungen; nach erneutem Öffnen zeigte Speediance jeweils 10,0 kg und 13RM. Diese Werte dienen ausschließlich dem Speicher-/Lesetest und sind kein Trainingsvorschlag. Die persönliche Vorlagenliste enthält anschließend einen Eintrag mehr. Kein Training oder Motor wurde gestartet und keine bestehende Vorlage geändert. Die neue Testvorlage bleibt erhalten.

Der Weg ist ein **ADB-gestützter UI-Prototyp**, keine nachgewiesene öffentliche HTTP-API. Unser separates Instrumentierungspaket `de.monstercompanion.templateadapter` nutzt Android `UiAutomation` und normale zugängliche Speediance-Elemente. Es lief mit gewöhnlicher App-UID, nicht mit Root-/System-UID. Vorhandene Bedienungshilfen werden beim Zugriff nicht unterdrückt. Die normale Overlay-App wurde hierfür nicht geändert und bleibt ohne Internetberechtigung.

Die ersten Navigationsschritte und die Katalogauswahl wurden bei der Untersuchung anhand der sichtbaren Oberfläche per ADB durchgeführt. Übungsübernahme, Namenseingabe, Speichern, Wiederöffnen und Auslesen liefen über unseren eigenen Adapter. Der gesamte Ablauf ist noch kein unbeaufsichtigter allgemeiner Planimport.

## Wiederholbarer Lesezugriff

```sh
python3 scripts/build-template-adapter.py
# APK: dist/monster-companion-template-adapter.apk
# Nach Installation und Öffnen der gespeicherten Testvorlage:
python3 scripts/template-adapter.py read_test_template --serial DEVICE:PORT
```

Wenn die Liste „MEINE VORLAGE“ sichtbar ist, kann `open_test_template` den eindeutig benannten Testeintrag öffnen. `read_test_template` akzeptiert ausschließlich die passende gespeicherte Detailansicht mit dem erwarteten Namen, der einen Katalogübung und vier lesbaren Sätzen. Es liefert die tatsächlich angezeigten Werte als JSON. Ein angenommener Klick oder ein lokaler Entwurf gilt nicht als erfolgreicher Rücklesetest.

Schreiboperationen sind ausdrücklich auf diesen Testnamen und konkrete bekannte Editorzustände begrenzt. Es gibt keine Trainingsstart-, Last-, Lösch- oder allgemeinen Koordinatenaktionen im Adapter. Bei mehrdeutigen Zielen, unvollständiger Ansicht oder geänderter Zielbeschriftung wird abgebrochen. Die feste Testvorlage darf nicht durch blindes Wiederholen der Erstellung dupliziert werden. Roh-Snapshots bleiben in `diagnostics/` außerhalb von Git.

Die Ablage wurde im aktuell angemeldeten Speediance-Profil geprüft. Herstellerseitige Vorlagen-ID, produktive Zuordnung von Vorlagen zu Konten sowie Synchronisation nach einem kompletten App-/Geräteneustart sind noch nicht nachgewiesen. Im folgenden [Profiltest](profile-context-investigation.md) wurden inzwischen vier echte Kontokennungen und die aktive Zuordnung beim Wechsel zwischen zwei Erwachsenenkonten rootfrei gelesen. Das JSON benennt `vendor_id=null` und `profile_binding_verified=false` ausdrücklich. Der Adapter ist noch nicht an das Overlay oder einen MCP-Dienst angeschlossen.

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

## Ausbau zum allgemeinen Planimport

Die [Offline-Importvorbereitung](speediance-import.md) ist inzwischen implementiert: exakte Planversionen, Kontozuordnung, geordnete Satzdaten, Freigabeprüfung und Rücklesevergleich. Der allgemeine Geräteschreibweg bleibt ausstehend.

1. ChatGPT erstellt einen Planentwurf in einem von uns definierten JSON-Format. Benötigt werden mindestens Vorlagenname, eindeutige Speediance-Übungskennungen, Satzreihenfolge, Wiederholungen oder Zeit, Pause, Zubehör, Widerstandsmodus und ausdrücklich bezeichnete Gewichtseinheit und Seitenzuordnung.
2. Unser Dienst prüft den Entwurf gegen den tatsächlichen Übungskatalog und unterstützt zunächst nur sicher rekonstruierte Felder. Mehrdeutige Übungsnamen und unbekannte Modi werden zurückgemeldet; es werden keine Übungskennungen erfunden.
3. Ein eigener Adapter speichert nach Planprüfung eine neue persönliche Speediance-Vorlage. Den bevorzugten Ansatz bildet eine nachvollziehbare Vorlagen-/Synchronisationsschnittstelle mit eigener autorisierter Anmeldung, sofern der Vertrag rekonstruierbar und nutzbar ist. Als Alternative kann die vorhandene Herstelleroberfläche über unsere eigene Bedienungshilfe bedient werden, wenn der Editor die nötigen Felder zugänglich bereitstellt. Der oben dokumentierte Editorweg wurde für die einzelne Testvorlage praktisch bestätigt; ein allgemeiner Feldvertrag steht noch aus.
4. Erfolg gilt erst dann als bestätigt, wenn die gespeicherte Vorlage erneut aus Speediance gelesen bzw. dort angezeigt werden kann. Eine lokale Entwurfsablage bleibt ausdrücklich ein Entwurf.

Die Verbindung zu ChatGPT kann über einen **eigenen MCP-Dienst** erfolgen; Monster Voice wird dafür nicht benötigt. Sinnvolle Werkzeuge wären `list_exercises`, `validate_plan`, `preview_plan`, `create_template` und `list_templates`. Planverwaltung würde keine Lastaktivierung oder automatische Trainingsausführung enthalten. Gewichtssteuerung unter Last bleibt eine getrennte zentrale offene Anforderung.

Für diesen Codex-Desktop-Zugang kann ein lokaler Dienst den bestehenden autorisierten WLAN-ADB-Zugang verwenden. Für ChatGPT im Web ist die Erreichbarkeit separat einzurichten: OpenAI dokumentiert eigene entfernte MCP-Server und für private Netze einen Secure MCP Tunnel. Das Gym und sein ADB-Port werden dafür nicht öffentlich freigegeben. Konkrete Produkt-/Kontoverfügbarkeit und Authentifizierung sind beim Aufbau zu prüfen: [OpenAI: eigene MCP-Server](https://help.openai.com/en/articles/12584461-connecting-custom-mcp-servers-in-chatgpt).

Das jetzige Overlay bleibt offline und besitzt weiterhin keine Internetberechtigung. Es wurden weder ein MCP-Server noch ein Netzdienst im Overlay eingerichtet. Der allgemeine Planimport bleibt offen; die ChatGPT-Generierung über den lokalen Rechner ist inzwischen angebunden. Der lokale UI-Speicher-/Lesetest ist bereits erfolgt.

## Nächste technische Schritte

- Stabile Speediance-Profil- und Vorlagenkennungen ermitteln und jede schreibende Aktion an das aktuell bestätigte Zielprofil binden.
- Eigenes Planformat mit Übungskennungen, Satzdaten, Einheiten, Pausen und unterstützten Modi definieren; Felder nicht aus gerenderten Namen oder dem RM-Wert erraten.
- Den belegten Editorweg für mehrere Übungen und frei vorgegebene Satzdaten verallgemeinern, anschließend gespeicherte Daten vollständig vergleichen.
- Freigegebene Planversionen dauerhaft und getrennt je Profil verwalten; neue Entwürfe dürfen vorhandene freigegebene Pläne nicht überschreiben.

Das Familien-/Elternkonzept und die aktuelle offizielle ChatGPT-Anmeldemöglichkeit stehen in [Planung für mehrere Benutzer](family-training-planner.md).

## Zusätzliche Validierung

Der finale Adapter lieferte nach Standby, Rückkehr zur Startseite und erneutem Öffnen der vorhandenen Testvorlage die vier Satzobjekte als JSON mit Nummer, Gewicht, Einheit, RM und Wiederholungen. Ein Speicheraufruf aus der gespeicherten Detailansicht wurde erwartungsgemäß vor jeder Aktion abgewiesen. Python-Syntaxprüfung, Java-/APK-Build und APK-Signaturprüfung bestanden. Ein eingeblendetes Hersteller-Update wurde abgebrochen; Speediance blieb bei 3.14.01. Der Standby-Test ersetzt keinen kompletten App-/Geräteneustart.
