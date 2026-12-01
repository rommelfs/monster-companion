# USB-Host-/OTG-Prüfung ohne Root

Geprüft am 1. Dezember 2026 auf dem vorhandenen Gym Monster 2 mit Android 13. Ziel: einen direkt per USB-C eingesteckten BOYA-Empfänger als separaten Mikrofoneingang verwenden, während die AirPods im Stereo-Musikprofil bleiben.

## Ausgangszustand

- BOYA funktioniert laut Nutzer am iPhone. Am Gym Monster leuchtet seine LED auch nach erneutem Einstecken.
- Android enumeriert keinen BOYA-Empfänger, keine zusätzliche USB-Audiokarte und keinen USB-Mikrofoneingang.
- `persist.sys.otgmode=0`.
- Der interne USB-Touchscreen `ILITEK-TOUCH` ist vorhanden, zusätzlich zu den USB-Root-Hubs und einem internen Hub.
- Die Android-USB-Portverwaltung meldet `port0` und `port1` zwar als `dual`, jedoch beide ohne erkannte Verbindung, ohne aktive Strom-/Datenrolle und nur mit der Kombination `no-power / no-data`.
- Unter `/sys/class/usb_role/25100000.dwc3-role-switch` ist keine nutzbare `role`-Datei vorhanden. Die Benutzeroberfläche benötigt für den getesteten Weg keine direkten Sysfs-Schreibzugriffe.

## Android-Rollensteuerung

Der auf diesem Gerät angebotene Diagnosebefehl lautet:

```text
dumpsys usb set-port-roles <id> <source|sink|no-power> <host|device|no-data>
```

Die Anforderung `source host` wurde für `port0` und `port1` getrennt getestet. Beide Anforderungen wurden vom System als **unsupported role combination** abgewiesen. Es wurde kein Host-Modus aktiviert. Simulierte USB-Ports wurden nicht angelegt: Eine Simulation würde die physische Verbindung nicht herstellen.

## Vorhandener Hersteller-Schalter

In der unveränderten Einstellungs-App befindet sich unter **Android-Einstellungen → Display → ganz unten → `otgmode control`** ein echter Schalter.

Die lokale Untersuchung der Einstellungs-App bestätigte:

- Preference-Key `otgmode` in `res/xml/display_settings.xml`.
- Controller `com.android.settings.display.OtgModePreferenceController`.
- Anzeige des Zustands über `persist.sys.otgmode` (`1` bedeutet Schalter an).
- Umschaltung über den vorgesehenen Herstelleraufruf `android.os.yx.YxDeviceManager.setOtgMode(boolean)`.

Der Schalter wurde einmal über die Oberfläche eingeschaltet. Der Systemwert wechselte tatsächlich von `0` auf `1`, ohne Root, neue System-App oder Firmwareänderung.

**Beobachteter Effekt:** Die USB-Host-Geräte einschließlich des internen Hubs und `ILITEK-TOUCH` verschwanden. Android meldete den Touchscreen nicht mehr als Eingabegerät. Der BOYA-Empfänger und ein USB-Audioeingang erschienen trotzdem nicht. Die Bezeichnung des Schalters allein belegt daher keinen nutzbaren externen Host-Modus.

## Rücksetzen und Prüfung

Der Schalter wurde unmittelbar wieder ausgeschaltet. Danach wurden bestätigt:

- `persist.sys.otgmode=0`.
- `ILITEK-TOUCH` wieder im USB-Gerätebaum.
- Derselbe Touchscreen wieder im InputReader registriert, mit `TOUCH | TOUCH_MT`.

Der getestete OTG-Schalter bleibt **aus**. Es wurden weder Bootloader, Firmware oder Root-Rechte verändert noch Geräte-Neustarts durchgeführt.

## Ergebnis und verbleibende Schritte

Ein Hersteller-Schalter lässt sich ohne Root bedienen, aber er löst das BOYA-Problem auf dem geprüften Gerät nicht und meldet zudem den internen Touchscreen ab. Die normale Android-Rollensteuerung kann die vom Gerät nicht unterstützte Rollenanforderung ebenfalls nicht erzwingen.

Ein brauchbarer Host-/Audioeingang am benutzten USB-C-Anschluss ist damit weiterhin **nicht nachgewiesen**. Das beweist weder einen BOYA-Defekt noch, dass Root oder eine Firmwareänderung die physische Datenverbindung herstellen könnten. Die beobachtete LED bestätigt zunächst nur die Stromversorgung.

Der nächste Hardwaretest ist ein anderer nachweislich datenfähiger Anschluss beziehungsweise ein vorhandener passender USB-Datenadapter/Hub. Ein tatsächlich enumerierter BOYA-Empfänger muss anschließend als USB-Audioeingang erscheinen, bevor Aufnahme, Sprachqualität und gleichzeitiges Stereo sinnvoll geprüft werden können.

Die Companion-App bleibt bei gewähltem USB-Mikrofon strikt: ohne erkannten USB-Eingang keine Aufnahme und kein stiller Rückfall auf AirPods oder Gerätemikrofon.

## Folgetest: Hub am USB-A-Anschluss

Der Nutzer schloss anschließend einen Hub am USB-A-Anschluss mit BOYA-Empfänger an. Bei weiterhin ausgeschaltetem Hersteller-OTG-Schalter (`persist.sys.otgmode=0`) erschien tatsächlich ein zusätzlicher Hub im Kernel-Gerätebaum:

```text
2-1       1a40:0101  USB 2.0 Hub          (bereits vorhandener interner Hub)
2-1.1     05e3:0610  GenesysLogic USB2.1 Hub  (neu angeschlossener Hub)
2-1.3     222a:0001  ILITEK-TOUCH        (interner Touchscreen)
```

Damit ist der verwendete externe USB-A-Anschluss erstmals als funktionierender USB-Daten-/Host-Pfad bestätigt. Eine weitere softwareseitige OTG-Aktivierung ist für die Erkennung dieses Hubs nicht erforderlich. USB-Hubs werden von Androids normaler USB-Geräteliste teilweise nicht als nutzbare Endgeräte angezeigt; die Kontrolle im Kernel-Gerätebaum war hier entscheidend.

Der BOYA-Empfänger erschien zu diesem Zeitpunkt weiterhin nicht als nachgeschaltetes USB-Gerät, Audiokarte oder Audioeingang. Der nächste Prüfschritt betrifft deshalb die Verbindung zwischen Hub und Empfänger: insbesondere die konkrete Hub-Buchse, ihre Datenfähigkeit und gegebenenfalls den verwendeten Adapter. Eine USB-C-Buchse mit reiner Lade-/PD-Eingangsfunktion würde hierfür nicht genügen; die tatsächliche Hub-Ausführung ist noch zu klären.

## Referenz

- [Android USB Service: Rollensteuerung und Prüfung unterstützter Rollen](https://android.googlesource.com/platform/prebuilts/fullsdk/sources/android-30/+/refs/heads/androidx-wear-platform-release/com/android/server/usb/UsbService.java)

Die konkreten Hersteller-Funktionen und Auswirkungen wurden auf dem Gerät geprüft; sie sind keine Zusicherung für andere Gym-Monster-Modelle oder Firmwarestände.
