# Eigene Gewichtssteuerung: Untersuchung am 1. Dezember 2026

## Prüfziel und aktueller eigener Steuerweg

Prüfziel: ein niedriges absolutes kg-Ziel während einer laufenden Trainingseinheit über Monster Companion verändern, ohne GMVoice oder Monster Remote als Laufzeitkomponente.

Overlay 0.2.0 verwendet dafür ausschließlich die eigene Android-Bedienungshilfe und `ACTION_SET_PROGRESS`. Erforderlich sind eine eindeutige Trainingsansicht sowie genau ein sichtbarer, freigegebener, in kg beschrifteter Gewichtsregler mit passendem Wertebereich. Es werden weder Koordinaten geraten noch proprietäre Helper-Befehle gesendet.

Zu Beginn der Untersuchung war weiterhin die Speediance-Start-/Profilauswahl geöffnet. Der Nutzer wurde gebeten, selbst ein freies Training mit niedrigem Gewicht und zunächst ausgeschalteter Last zu öffnen. Ein Live-Test kann nicht durch einen Test auf der Startseite ersetzt werden.

## Technischer Ansatz von Monster Remote

Die öffentlichen Entwicklerquellen belegen drei Ebenen:

1. Die Fernsteuerung kommuniziert mit einem eigenen Monster Helper. Dessen HTTP-Client adressiert unter anderem `/state`, `/health`, `/events` und `/command`; ein lokales Geheimnis authentifiziert den Zugriff. Das ist eine Schnittstelle des Drittanbieter-Helfers, keine öffentliche Speediance-Schnittstelle. [API-Client](https://github.com/LilaQ/ioBroker.monster-remote/blob/main/src/lib/api.ts)
2. Die Gewichtssteuerung unterscheidet absolute Ziele (`set-weight`, Argument `kg`) und relative Änderungen (`increase-weight`, `decrease-weight`). Die Statusverarbeitung unterscheidet Kurs und freies Training sowie aktuellen Wert, Obergrenze, Gerätemodus und tatsächliche Lastaktivierung. Ein offener Trainingsbildschirm gilt nicht automatisch als eingeschaltete Last. [Adapter](https://github.com/LilaQ/ioBroker.monster-remote/blob/main/src/main.ts)
3. Ein gesondertes öffentliches Kompatibilitätsrepository enthält an Version und `libappBuildId` gebundene Funktions-/Hook-Adressen und Objektfelder. Es unterscheidet ausdrücklich freie und kursbezogene Gewichtsänderungen. Das ist ein belastbarer Hinweis auf versionsspezifische Aufrufe beziehungsweise Hooks innerhalb der Flutter-App. Der konkrete Prozesszugriff, die dafür verwendete Injektionstechnik und deren Berechtigungen sind aus diesen Profilen allein nicht rekonstruierbar. [Profilrepository](https://github.com/LilaQ/monster-remote-profiles)

Das erklärt den architektonischen Unterschied zu unserem UI-Weg. Es beweist noch nicht, dass der konkrete aktuelle Monster-Remote-Build auf unserem Gerät jede Änderung unter Last unterstützt.

## Versionsabgleich

Das unmittelbar abgerufene öffentliche Profilverzeichnis hatte Revision 20 und Einträge von 3.06.01 bis 3.10.01, einschließlich zweier Builds von 3.07.02. Die installierte Speediance-App ist 3.14.01 (31401). Der GNU-Build-ID-Abgleich mit der lokal gelesenen `libapp.so` ergab **keinen passenden öffentlichen Profileintrag**.

Daraus folgt keine Aussage über eventuell neuere private oder mit der App ausgelieferte Profile. Es folgt aber, dass die untersuchten öffentlichen Adressen für unseren Build nicht als passend belegt sind. Sie wurden nicht in Monster Companion übernommen oder auf dem Gerät aufgerufen. Es wurden weder Monster Helper installiert noch Zugangsdaten, Lizenzprüfungen oder Drittanbieter-Dienste für Gewichtssteuerung verwendet.

Die Paketmetadaten der installierten Speediance-App weisen außerdem keine `DEBUGGABLE`-Kennzeichnung aus. Ein regulärer App-Debugzugriff ist damit nicht aus diesen Paketflags ableitbar.

## Eigenständige Optionen

- **Direkter zugänglicher UI-Regler:** benötigt keine fremde Komponente; auf der konkreten Trainingsansicht mit ausgeschalteter und anschließend aktivierter Last zu prüfen. Gibt Speediance keinen passenden Regler frei, reicht unser implementierter Weg nicht aus.
- **Eigene native Brücke:** erfordert eine unabhängige Analyse der installierten Speediance-Version, ein geklärtes Prozesszugriffsmodell und echte Rückmeldungen zu kg, Seite, Modus, zulässigem Bereich und Lastzustand. Die öffentliche Helper-API allein ersetzt diese Arbeit nicht.
- **Herstellerschnittstelle:** wäre separat auf dokumentierte oder exportierte Speediance-Aufrufe zu untersuchen. Eine für unser Overlay direkt nutzbare Gewichts-API wurde bislang nicht nachgewiesen.

## Geplanter Gerätetest

| Schritt | Voraussetzung und Nachweis |
|---|---|
| Trainingsansicht lesen | Nutzer vor Ort; eigenes freies Training geöffnet; Istwert und Einheit bekannt |
| Last aus | Einen passenden zugänglichen Regler und seinen tatsächlichen Wertebereich nachweisen |
| Kleines Ziel einstellen | Nur angekündigtes, eindeutiges Ziel; sichtbaren neuen Wert prüfen |
| Last an | Erst nach manueller Aktivierung durch den Nutzer; keine Aktivierung durch Fernzugriff |
| Änderung während Last | Eine kleine angekündigte Änderung über unseren eigenen Weg; Anzeige und tatsächliche Nutzerbeobachtung getrennt festhalten |
| Abschluss | Nutzer deaktiviert Last; Ergebnis einschließlich Grenzen dokumentieren |

Die Existenz einer Methode oder eines UI-Werts ist kein Nachweis einer tatsächlich geänderten Motorlast.

## Unterbrechung durch Touch-/USB-Ausfall

Der Nutzer meldete fehlende Touch-Reaktion, bevor er ein Training öffnen konnte. Android registrierte keinen `ILITEK-TOUCH` und keinen zuvor vorhandenen internen USB-Hub mehr, sondern nur den MUSB-Root-Host. `persist.sys.otgmode` stand auf 0; der InputDispatcher war aktiv und nicht eingefroren.

Die Störung blieb nach Beenden von Monster Companion und nach Abziehen des externen USB-Hubs bestehen. Ein einmaliges Ein-/Ausschalten des bekannten Hersteller-OTG-Schalters über die normale Einstellungsoberfläche brachte den Touchscreen nicht zurück. Der Endwert wurde als 0 kontrolliert. Anschließend wurde ein normaler Android-Neustart zur Wiederherstellung veranlasst. Bis dahin erfolgte keine Gewichtsänderung und kein Trainingsstart.

Nach dem Android-Neustart wurden `sys.boot_completed=1`, `persist.sys.otgmode=0`, `ILITEK-TOUCH` im InputReader sowie interner Hub, externer Hub und BOYA mini 2 im USB-Baum bestätigt. Der Nutzer bestätigte anschließend wieder funktionierenden Touch und öffnete das freie Training.


## Ergebnis des tatsächlichen Trainingsvergleichs

Der Nutzer bestätigte nach dem Neustart wieder funktionierenden Touch, öffnete selbst **FREE LIFT** bei **18 kg**, aktivierte die Last für den Lesetest selbst und bestätigte anschließend wieder „Last aus“.

Die eigene temporäre Diagnose-App verwendete Android `UiAutomation` und denselben `TrainingControls`-Quelltext wie das Overlay. Ihre Instrumentierung zielt auf das eigene Diagnosepaket, nicht auf Speediance oder Companion. Sie ruft **keine** Bedienaktion auf und unterdrückt andere Bedienungshilfen nicht. Es wurde kein GMVoice-/Monster-Remote-Code und kein entsprechender Steuerdienst aufgerufen.

| Tatsächlicher Zustand | Ausgelesener Befund |
|---|---|
| 18 kg, „TURN ON“, Last aus | 71 UI-Knoten; 0 absolute Regler mit `ACTION_SET_PROGRESS` plus `RangeInfo`; zwei horizontale Scroll-Bereiche |
| Gewichtsauswahl bei Last aus | Zahlen 14 bis 22 um den mittigen Wert 18 in einer `HorizontalScrollView`; keine absolute Wertebereichs-Metadaten |
| Last vom Nutzer aktiviert, „TURN OFF“ | 53 UI-Knoten; weiterhin 0 absolute Regler; nur noch ein horizontaler Scroll-Bereich |
| Verbleibender Scroll-Bereich bei Last an | Geräteauswahl „Speediance Strap Pro“, keine Gewichtsleiste |
| Gewicht bei Last an | Reine Textanzeige „18 REAL-TIME WEIGHT(KG)“; die verstellbare Zahlenleiste fehlt im zugänglichen UI-Baum |

Die Scroll-Aktionen allein stellen keinen absoluten kg-Aufruf dar. Ein Antippen des bereits ausgewählten 18-kg-Werts bei ausgeschalteter Last öffnete auch kein separates Eingabefeld und änderte den Wert nicht.

**Fazit: Mit dem derzeit implementierten eigenen Weg über reguläre zugängliche UI-Bedienelemente kann das Gewicht bei aktivierter Last auf diesem Build nicht geändert werden.** Dies ist keine Aussage darüber, dass der Motor oder jede denkbare eigene Schnittstelle dazu grundsätzlich außerstande wäre. Monster Remotes veröffentlichte native Profile beschreiben einen anderen technischen Ansatz, den unser Overlay nicht implementiert.

Im unveränderten Overlay-Code zeigte der Test zusätzlich einen Erkennungsfehler: „FREE LIFT“ mit Leerzeichen wurde noch nicht als Trainingskontext akzeptiert. Version **0.2.1** ergänzt diese Erkennung. Die Auswahlprüfung wurde um zwei Fälle erweitert: englische Trainingsansicht mit geeignetem Regler sowie dieselbe Ansicht ohne absoluten Regler. Nach der Korrektur bleibt der eigentliche Gerätebefund unverändert: Es fehlt unter Last ein geeignetes Bedienelement. Die Korrektur ist deshalb **keine Freischaltung von Gewichtsänderungen unter Last**.

## Diagnose wiederholen

```sh
python3 scripts/build.py
python3 scripts/build-ui-probe.py
adb -s DEVICE:PORT install -r dist/monster-companion-ui-probe.apk
adb -s DEVICE:PORT shell am instrument -w de.monstercompanion.uiprobe/.WeightUiProbe
adb -s DEVICE:PORT uninstall de.monstercompanion.uiprobe
```

Die Probe liest ausschließlich den sichtbaren Speediance-Baum und prüft ein hypothetisches 18,5-kg-Ziel durch die Auswahlfunktion, ohne es auszuführen. Ein `production_policy_target=-1` bezeichnet eine abgelehnte Auswahl. Rohaufnahmen und UI-Dumps bleiben lokal und außerhalb des Git-Repositories.


## Deutscher Sprachvergleich und Abschluss

Nach dem Sprachwechsel war zunächst die deutsche Startseite geöffnet. Dieser Zwischenstand mit 91 UI-Knoten wurde nicht als Trainingsvergleich gewertet. Der Nutzer öffnete danach erneut selbst das freie Training bei ausgeschalteter Last.

Die abschließende reine Leseprobe ergab dort 71 Knoten, zwei horizontale Scroll-Bereiche, **0 absolute Regler** und mit der korrigierten Auswahlfunktion die Rückmeldung „Kein direkt einstellbarer kg-Regler verfügbar · Gewicht unverändert“. Die deutsche Trainingsansicht wird erkannt; die Regler-Anforderung bleibt unerfüllt. Der Last-an-Vergleich wurde auf Englisch durchgeführt und nach dem Sprachwechsel nicht erneut aktiviert.

Version 0.2.1 wurde installiert. Die zuvor freigegebene eigene Bedienungshilfe und die kompakte Overlay-Leiste wurden nach dem vorübergehenden Beenden wiederhergestellt. Android meldete beide internen ILITEK-Eingabegeräte und weiterhin `persist.sys.otgmode=0`. Die separate Diagnose-App wurde wieder deinstalliert. Die Ergebnisprüfung umfasste 55 Sprachfälle, 17 reine Auswahltests sowie die beschriebenen echten, ausschließlich lesenden Trainingsvergleiche.

Es erfolgte zu keinem Zeitpunkt eine Gewichtsänderung durch Monster Companion oder durch die Diagnose-App. Die Last wurde ausschließlich vom Nutzer ein- und wieder ausgeschaltet. Die Ursache des zwischenzeitlichen USB-/Touch-Ausfalls wurde nicht abschließend bestimmt; der Neustart stellte den Hardware-Eintrag wieder her, und der Nutzer bestätigte wieder funktionierenden Touch.


## Anschließende native Untersuchung

Die separate [native Untersuchung für 3.14.01](native-control-3.14.01.md) hat einen rootfreien JDWP-Metadatenzugang nachgewiesen. Das interne Sprach-Plugin ist geladen, aber sein Ereignisempfänger und Sprachprozessor waren nicht verbunden beziehungsweise initialisiert. Eine schreibende Laststeuerung wurde nicht eingebaut oder getestet.
