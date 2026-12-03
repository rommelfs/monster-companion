# Geräteprüfung 0.11.1 · 3. Dezember 2026

## Diagnose vor jeder App-Änderung

19 Diagnosequellen wurden vor Installation lokal gesichert: Build-/Paketstand, InputReader/InputDispatcher, rohe Eingabegeräte, USB-Host/Topologie, Fenster, Power, Audio, Prozesse/Speicher/CPU, letzte ANR, DropBox-Index, Logcat, Kernelring und Screenshot. Zusätzlich wurden die vorhandenen System-/App-ANR-Berichte gesichert. Rohdaten bleiben im ignorierten privaten Diagnoseordner und werden nicht veröffentlicht.

Vor Installation war Version 0.11.0 installiert, aber **kein Companion-Prozess lief**. Android meldete Standby, `DispatchEnabled=true`, `DispatchFrozen=false`, keinen wartenden Eingabe-Event und keine ANR seit dem letzten Start. Der interne `ILITEK-TOUCH` und der BOYA fehlten sowohl bei den Eingabegeräten als auch in der USB-Topologie.

Die vorher gesicherten Logs zeigen am Gerät:

- 12:31:10: Standby angefordert (`Going to sleep due to power_button`), Touch-Viewport deaktiviert.
- 12:31:19–20: BOYA, interner Touchscreen und Hub-Geräte nahezu gleichzeitig entfernt; InputReader meldet einen epoll hang-up und entfernt den Touchscreen.
- Der unveränderte Hersteller-OTG-Wert ist 0.

Das erklärt den aktuellen fehlenden Touch-Eingang besser als ein noch laufendes modales Companion-Fenster. Ein Zusammenhang mit USB-/Standby-Verhalten ist plausibel. Ob vorherige App-Aktivität dazu beigetragen hat, ist dadurch nicht bewiesen oder vollständig ausgeschlossen. Die fünf gespeicherten historischen System-ANRs betreffen Speediance; es wurde kein historischer Companion-ANR gefunden. Fehlende Berichte schließen frühere Fehler nicht aus.

## Installation und automatisierte Bedienung

Die Installation von `monster-companion-0.11.1.apk` per `adb install -r` meldet Success. Das Paket bestätigt Version 0.11.1, Code 25. Es wurden weder App-Daten gelöscht noch Profile, PIN-/Freigabeeinstellungen, Vorlagen oder Kalender verändert.

Das Display wurde mit `KEYCODE_WAKEUP` geweckt. Android meldet danach Awake; Touchscreen und BOYA kehrten beim Aufwecken nicht zurück.

Die isolierte Geräte-Instrumentierung besteht mit **115 Prüfungen**. Sie verwendet synthetische getrennte Prüfdaten und erzeugt keine echten Freigaben, Importe oder Trainingsaktionen.

Die echte kleine Overlay-Leiste wurde über der Speediance-Startseite geöffnet. Das eigene Detailmenü lässt sich per eingespeistem Touch öffnen. Der Trainingsdialog wurde einmal aus der Leiste und viermal über den Companion-Einstieg geöffnet und jeweils mit einem frischen UI-Baum auf dem eigenen ×-Bedienelement geschlossen. Beim Overlay-Einstieg kehrte der Fokus direkt zu Speediance zurück; beim Einstieg aus MainActivity zunächst zur eigenen Hauptansicht und nach Zurück zu Speediance. Alle fünf Durchläufe bestanden. Keine Trainingsanfrage wurde gesendet.

## Aussagegrenze

ADB-Touch-Ereignisse werden softwareseitig eingespeist. Sie belegen den geprüften Touch-Verarbeitungspfad der App, aber keinen funktionierenden physischen Digitizer. Die echte Fingerbedienung kann wegen des fehlenden internen USB-Touchscreens aktuell nicht bestätigt werden. Der Nutzer meldete nach der Aufforderung zum Abziehen des externen Hubs weiterhin keine Touch-Reaktion. Auch die danach gesicherte Eingabegeräteliste enthält keinen Touchscreen. USB-Modi, Treiber und Firmware wurden nicht verändert.

Der Rechner-Helfer bleibt für die Fehlerabgrenzung gestoppt. Es wurde kein Training gestartet und keine Last aktiviert. Ein kurzer beobachteter Lauf ersetzt keinen Langzeit- oder erneuten Standby-Test. Siehe auch [Audit und lokale Tests](overlay-hang-audit.md).

## Dreiminütiger Lauf und Abschluss

Sieben Messpunkte über 180 Sekunden zeigen denselben App-Prozess, keine neue ANR und keinen beobachteten Companion-Absturz. PSS sank nach den Dialogtests von rund 278 MiB auf rund 218 MiB und blieb an den letzten Messpunkten annähernd konstant. Das ist ein unauffälliger Kurztest und kein Nachweis dauerhafter Stabilität oder eines erfolgreichen Standby-/USB-Resume-Zyklus.

Abschließend wurde das Drei-Punkte-Menü der echten Overlay-Leiste und darin das eigene × per eingespeistem Touch bedient. Der Overlay-Service stoppte, das APPLICATION_OVERLAY-Fenster verschwand, kein Companion-Fenster blieb sichtbar und Speediance behielt den Fokus. Die eigene Haupt-Activity blieb nur als unsichtbarer Hintergrundzustand ohne Surface erhalten. Der physische Touchscreen fehlte weiterhin. Overlay und Rechner-Helfer sind zum Abschluss ausgeschaltet; die native Oberfläche wurde nicht durch einen aktiven Companion-Dialog verdeckt.

[Maschinenlesbarer Prüfstand](device-validation-0.11.1.json)

## Nachfolgende USB-Wiederherstellung

Der zum Abschluss dieser Prüfung fehlende Touchscreen und BOYA wurden anschließend ohne Root durch einen normalen Android-Neustart wieder erkannt. Siehe [USB-Standby-Untersuchung](usb-standby-recovery.md). Das ändert die Aussagegrenze des oben beschriebenen ADB-Touch-Tests nicht.
