# USB-Ausfall nach Standby und Wiederherstellung · 3. Dezember 2026

## Ergebnis

**Der interne Touchscreen und BOYA mini 2 wurden ohne Root oder Firmwareänderung durch einen normalen Android-Neustart wieder erkannt.** Eine gezielte Wiederaktivierung im laufenden System gelang mit den untersuchten Steuerwegen nicht. Es wurde kein Training gestartet und keine Last aktiviert.

## Was die Untersuchung belegt

Die zuvor gesicherten Logs zeigen nach `Going to sleep due to power_button` zunächst die Deaktivierung des Touch-Viewports und etwa neun Sekunden später die nahezu gleichzeitige USB-Abmeldung von BOYA, ILITEK-Touchscreen und Hub-Geräten. Beim späteren Aufwecken fehlten die Geräte weiterhin. Während der anfänglichen Sicherung lief kein Companion-Prozess. Die Input-Verarbeitung war aktiviert und nicht eingefroren; der physische Touch-Eingang fehlte.

Der gemeinsame USB-Gerätebaum wird im funktionierenden Zustand vom **MUSB-Controller `64a00000.usb` / `musb-hdrc.1.auto`** versorgt:

```text
MUSB-Root-Hub
└── interner USB-2.0-Hub (1a40:0101)
    ├── ILITEK-TOUCH (222a:0001)
    └── externer Daten-Hub (05e3:0610)
        └── BOYA mini 2 (2f05:003b)
```

Vor der Wiederherstellung existierte der MUSB-Root-Hub weiterhin, aber ohne diesen nachgeschalteten Gerätebaum; sein Laufzeitzustand war `suspended`. Nach dem Neustart war der Gerätebaum wieder vorhanden und der Root-Hub `active`. Es fehlte also der gemeinsame Host-Zweig, nicht zwingend jeder Host-Controller im System.

Die Android-Typ-C-Ports `port0` und `port1` meldeten dagegen `connected=false` und nur `no-power:no-data`. Die zusätzlich betrachtete DWC3-Instanz ist nicht der Controller, an dem die wiederhergestellten Endgeräte hängen. Das erklärt die begrenzte Aussagekraft der Typ-C-Steuerwege für diesen USB-A-/internen Hub-Zweig.

Diese Befunde grenzen den Fehler auf den gemeinsamen USB-/Standby-Wiederanlauf ein. Sie beweisen nicht, ob die tiefere Ursache im MUSB-/Power-Management-Treiber, der Hub-/Stromversorgung oder zusätzlicher Herstellerlogik liegt. Ein kontrollierter erneuter Standby-Test mit anschließender Fehlerdiagnose wurde nach der Wiederherstellung nicht ausgeführt.

## Versuchte Wiederherstellung ohne Root

| Versuch | Ergebnis und Rückstellung |
| --- | --- |
| Display aufwecken | Android wird wach; USB-Zweig kehrt nicht zurück. |
| Vorhandener Hersteller-OTG-Schalter, 0 → 1 → 0 | Änderungen bestätigt, Ausgangswert 0 wiederhergestellt; keine Endgeräte erkannt. |
| Gezieltes Einschalten `USB_HOST5V_EN2` über den für shell beschreibbaren Herstellerknoten | Keine Rückkehr der Geräte; Ausgangswert 0 wiederhergestellt. **Auch im anschließend funktionierenden Zustand bleibt dieser Wert 0. Er ist allein kein Fehlermerkmal.** |
| Android `UsbPort.enableUsbData(false/true)` an port0 | Beide Aufrufe melden Erfolg; Datenfreigabe wird wieder aktiviert und anschließend an beiden Ports bestätigt. Endgeräte bleiben verschwunden. Ein kurzzeitig verzögerter Portstatus wurde nachträglich als wieder enabled kontrolliert. |
| Android `svc usb resetUsbPort 0` | Meldet `There is no available reset USB port`; keine Wiederherstellung. |
| Native Speediance-Hauptansicht öffnen | Startseite lädt, aber Geräte bleiben abgemeldet. Kein Trainingsaufruf. |
| Normaler `adb reboot` | Bootabschluss nach rund 30 Sekunden, Hub, Touchscreen und BOYA wieder erkannt. Keine Firmware-/Bootloaderaktion, kein Werksreset. |

Die Android-USB-API wurde mit einem temporären Diagnoseprogramm ausschließlich als normaler ADB-Benutzer `uid=2000(shell)` angesprochen. Es wurden weder Root eingeschaltet noch Rechte, SELinux, Treiberbindung oder Firmware verändert. Der temporäre Helfer wurde danach entfernt. Die vorherigen Herstellerwerte wurden vor dem Neustart kontrolliert: OTG 0, USB_HOST5V_EN2 0, USB-Datenfreigabe 1.

## Rücklesekontrolle

- InputReader registriert `ILITEK-TOUCH` wieder; das rohe Eingabegerät besitzt `BTN_TOUCH` und Multitouch-Achsen.
- BOYA steht im USB-Gerätebaum und als ALSA-Karte `USB-Audio - BOYA mini 2` mit `capture 1`.
- Android AudioPolicy führt `AUDIO_DEVICE_IN_USB_DEVICE`, Adresse `card=1;device=0`, für BOYA.
- OTG bleibt 0; die USB-Stromschalter haben wieder dieselben Werte wie vor den Versuchen. USB_HOST5V_EN2 bleibt auch bei funktionierendem Touch/BOYA 0.
- Overlay und Rechner-Helfer bleiben für die Fehlerabgrenzung ausgeschaltet. Es wurde weder ein Training noch eine neue Sprachaufnahme gestartet.

Die Audio-Geräteerkennung ersetzt keinen neuen Hör-/Spracherkennungstest. Die physische Fingerbedienung wurde anschließend vom Nutzer bestätigt. Ein kurzer anschließender Beobachtungslauf ist im [Prüfbeleg](usb-standby-recovery-validation.json) erfasst. Eine dauerhafte Behebung des Standby-Problems ist damit noch nicht nachgewiesen.

Rohlogs und Herstellerklassenauszüge bleiben im privaten, ignorierten Diagnoseordner. Der öffentliche Bericht enthält weder Sitzungstokens noch Konto-/Gesundheitsdaten. Der nächste gezielte Fehlervergleich sollte insbesondere `musb_hostenable`, Root-Hub-Runtime-Status, USB-Topologie und Kernelmeldungen unmittelbar beim nächsten Ausfall vor einem Neustart erfassen.

Die abschließenden vier Messpunkte über 90 Sekunden zeigen Touchscreen und BOYA durchgehend vorhanden sowie den MUSB-Host als `enabled` / `active`. Der Nutzer bestätigte anschließend, dass die echte Fingerbedienung wieder reagiert.

## Nachfolgender kontrollierter Versuch

Der Nutzer bestätigte die Wiederherstellung per Fingerbedienung. Anschließend wurde ein [kontrollierter Standby-/Aufwachzyklus ohne Companion und Rechner-Helfer](controlled-standby-test.md) ausgeführt: Der USB-Ausfall ist auch unter diesen Bedingungen reproduziert. Die Kernelaufnahme enthält neue MUSB-/VBUS-Reglerwarnungen. Nach Logsicherung wurden Touchscreen und BOYA erneut durch einen normalen Android-Neustart wiederhergestellt.
