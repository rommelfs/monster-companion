# Kontrollierter Standby-Test ohne Companion · 3. Dezember 2026

## Prüfaufbau

Nach der zuvor bestätigten Wiederherstellung und Fingerbedienung sind interner Touchscreen, BOYA mini 2 und beide Hub-Geräte vorhanden. Die native Speediance-Startseite ist sichtbar; es läuft kein Training. Companion wurde für den Versuch ausdrücklich per `am force-stop` beendet. Kein Companion-Prozess und kein Overlay-Service sind vorhanden. Auf dem Rechner wurde zusätzlich zur gestoppten Helfer-Statusdatei die tatsächliche Abwesenheit des `chatgpt_bridge.py`-Prozesses geprüft.

Die übrige Hersteller-/App-Konfiguration sowie der externe Hub bleiben unverändert. Root, Firmware, Berechtigungen, SELinux, USB-Portrollen und Hersteller-OTG-Werte werden für diesen Versuch nicht geändert. Es wird weder Musik noch eine Mikrofonaufnahme oder ein Training gestartet.

## Ablauf

Aus dem bestätigten Awake-Zustand wird einmal `KEYCODE_POWER` eingespeist. Anschließend erfolgen 60 Sekunden lang keine ADB-Abfragen und keine laufenden Logcat-Streams, damit der Test nicht durch ständige Diagnosezugriffe im Wachzustand gehalten wird. Nach dem Ruheintervall wird einmal `KEYCODE_WAKEUP` eingespeist. ADB bleibt als grundsätzlich eingerichteter Zugang bestehen; dieser Versuch ist damit kein Test ohne WLAN-Debugging.

Nach dem Aufwecken werden drei Eingabegeräte-/Host-Zustände im Abstand von fünf Sekunden gesichert. Zusätzlich folgen InputReader, USB-Topologie, AudioPolicy, Fenster, Prozesse, Kernel-/Systemlogs und ANR-Status. Logmarker begrenzen den eigenen Prüfzeitraum, ohne vorhandene Logs zu löschen. Private Rohdaten verbleiben lokal im ignorierten Diagnoseverzeichnis.

## Ergebnis des einen kontrollierten Zyklus

**Der Fehler wurde ohne laufenden Companion-Prozess, ohne Overlay und ohne Rechner-Helfer reproduziert.** Vorher waren Touchscreen und BOYA vorhanden, MUSB stand auf `enabled`, der Root-Hub auf `active` und Speediance auf der Startseite.

Die eigenen Logmarker und Systemmeldungen zeigen:

- Standby durch den eingespeisten Power-Tastendruck.
- Rund vier Sekunden später werden BOYA, ILITEK-Touchscreen und beide nachgeschalteten Hubs aus USB/Input/Audio entfernt.
- Nach 60,01 Sekunden ohne ADB-Abfragen wird der Wake-Tastendruck angenommen; PowerManager bestätigt den Wechsel von Asleep zu Awake.
- Unmittelbar nach dem Aufwecken und in zwei weiteren Messungen im Abstand von fünf Sekunden fehlen beide Geräte weiter.
- Eine spätere Kontrolle rund 70 Sekunden nach dem Aufwecken zeigt ebenfalls keinen Touchscreen und keinen BOYA. Dies ist keine bloß kurze Neuanmeldung während des Aufwachens.
- MUSB meldet weiter `enabled`, der verbliebene Root-Hub aber `suspended`, und extcon meldet weiterhin `USB-HOST=1`. Der suspendierte Root-Hub kann auch Folge der fehlenden Endgeräte sein; diese Messung allein beweist keinen bestimmten Treiberfehler.
- Auch nach dem Zyklus läuft kein Companion-Prozess. Android meldet keine ANR seit dem Boot.

Der Test belegt, dass ein laufendes Overlay oder unser Rechner-Helfer für diesen Fehler im vorhandenen Aufbau **nicht erforderlich** ist. Er beweist weder die genaue Hersteller-/Kernelursache noch die Unabhängigkeit von Hub, BOYA, Stromversorgung, übrigen Apps oder früheren Geräteeinstellungen. Die Rolle des externen Hubs bleibt als mögliche Einflussgröße offen.

## Wiederherstellung und Aussagegrenze

Nach Sicherung der Fehlerlogs wurde ein normaler Android-Neustart zur Wiederherstellung angefordert. Es gab keine Root-, Firmware-, USB-Rollen- oder Trainingsaktion. Der endgültige Rücklesestand ist im [Prüfbeleg](controlled-standby-test-validation.json) erfasst.

Eine sinnvolle spätere Gegenprobe wäre derselbe Standby-/Aufwachtest nur mit dem internen Touchscreen, ohne externen Hub und BOYA. Diese zusätzliche Gegenprobe wurde hier nicht ausgeführt. Eine dauerhafte Behebung des Standby-Problems ist aus dem einmaligen Versuch nicht abzuleiten.

## Zusätzliche Kernelbefunde

Im Vergleich zur Aufnahme vor dem Versuch treten während dieses Zyklus neu auf:

```text
unbalanced disables for vddvbus
WARNING ... drivers/regulator/core.c ... _regulator_disable
musb-sprd 64a00000.usb: Failed to disable vbus: -5
musb-hdrc musb-hdrc.1.auto: Wait for musb controller enter suspend failed!
```

Der gesicherte Aufrufpfad führt von `sprd_musb_work` über `regulator_disable` zu `_regulator_disable`. Zusätzlich werden Workqueue-Warnungen beim Suspend protokolliert. Das sind konkrete Fehlersignale aus dem Kernel-/USB-Stromversorgungspfad. Welcher vorgeschaltete Zustand diese Warnungen auslöst und ob ein anderer Hub den Fehler vermeidet, ist damit noch nicht entschieden.

Der Wiederherstellungsneustart war erfolgreich; der Bootabschluss wurde nach rund 23 Sekunden beobachtet. Touchscreen und BOYA sind wieder registriert, BOYA auch als Android-USB-Audioeingang. MUSB steht wieder auf `enabled`, der Root-Hub auf `active`. Companion und Rechner-Helfer bleiben aus. Es wurde kein zweiter Standby-Zyklus ausgeführt.

Die drei abschließenden Messpunkte über 61 Sekunden zeigen Touchscreen und BOYA wieder durchgehend vorhanden sowie MUSB als `enabled` / Root-Hub als `active`. Die Fingerbestätigung nach diesem zweiten Wiederherstellungsneustart wurde angefragt, ist im Bericht aber noch nicht bestätigt.
