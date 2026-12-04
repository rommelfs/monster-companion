# 0.17.0: Gewichts-Befehlsstrecke für 0,5 Sekunden vorbereitet

Stand: 4. Dezember 2026. **Implementiert und gebaut, noch nicht auf dem Gerät
installiert.** Die erreichte Zeit einer tatsächlichen Gewichtsänderung ist noch
nicht gemessen. Auf dem Gym Monster stand zuletzt die Speediance-Startseite
mit „Motor … gesperrter Zustand (Fehlercode 6)“. Der Wiederherstellen-Knopf wurde
nicht betätigt. Freies Training wurde nicht geöffnet, Training und Last wurden
nicht gestartet. Die installierte Version bleibt 0.16.1.

## Bisheriger Zeitverlust und Änderung

Die bisherige Strecke las das aktive Herstellerprofil dreimal über einzelne
JDWP-Verbindungen, zusätzlich zu den frischen Profilprüfungen im nativen
Setzadapter. Wiederholte `dumpsys window`-Abfragen prüften ebenfalls einen
Zustand, den der native Adapter unmittelbar vor der Aktion erneut prüft.
Die gemessene frühere Strecke benötigte etwa 1,5 Sekunden ab erkanntem Befehl.

0.17.0 übergibt stattdessen die **signaturgeprüften Familienkandidaten**, keine
zwischengespeicherte aktive Identität. Der native Adapter liest das aktuelle
Herstellerprofil, bestimmt dessen Region und löst es eindeutig gegen diese
Kandidaten auf. Er bindet genau diese Identität für den Auftrag und prüft sie
frisch in der Anfangsansicht, unmittelbar vor der Aktion und beim Rücklesen.
Ein nicht zugeordnetes oder mehrdeutiges Profil wird abgelehnt. Die Rückmeldung
muss genau einer freigegebenen lokalen Profilkennung entsprechen.

Die vorherigen zusätzlichen Profil-Leseverbindungen und Fenster-Dumps werden
für Gewichtsbefehle dadurch überflüssig. Stattdessen gelten am Aktionspunkt
weiterhin Fokus des nativen Fensters, interaktives Display, sichtbares Fenster,
freies Training, kg, eindeutig ausgeschaltete Last, unverändertes Ausgangs-
gewicht, frisches Raster und kurze Auftragsfrist. Nach der Aktion werden Profil,
Last aus, Zielgewicht und Scrollposition erneut nativ geprüft. **Beide unabhängigen
Android-Bedienbaum-Prüfungen der sichtbaren Gewichtsanzeige bleiben erhalten**, vor
und nach dem nativen Aufruf; ebenso der Vergleich des Herstellerprozesses.

Die signierte Familienkonfiguration wird bei jedem Auftrag erneut geprüft.
Reflection-Metadaten dürfen wiederverwendet werden; Profil-, Last- und UI-Werte
werden dadurch nicht zwischengespeichert.
Die vorhandene Agentkopie wird bei passender SHA-256-Prüfsumme wiederverwendet;
es gibt keine ungeprüfte Wiederverwendung einer Bibliothek. Der feste Build-
Abgleich für Speediance 3.15.02 und seine Flutter-Engine bleibt erhalten.

Sichtbare Motorfehlermeldungen sperren zusätzlich die Gewichtsbedienung, sowohl
in der unabhängigen Anzeigeprüfung als auch im nativen Adapter. Es wird keine
Motor-Wiederherstellung ausgelöst.

Die Rasterberechnung bleibt unverändert: Alle passenden Modelle müssen sich
für das Ziel auf denselben Index einigen. Keine Kalibrierbewegung, kein
Wisch-Fallback, keine automatische Wiederholung einer Eingabe und keine
Gewichtssteuerung bei eingeschalteter oder unklarer Last.

## Sprachabschluss und vollständige Zeitmessung

Bisher wartete das PCM-Gate 650 ms auf Ruhe. Für ein vollständig erkanntes
**absolutes Gewichtsziel einschließlich kg-Einheit** kann der Decoderabschnitt
nun nach mindestens 180 ms tatsächlicher PCM-Ruhe und mindestens 64 ms
unverändertem Teiltext abgeschlossen werden. Aufnahmeblöcke sind 64 statt
128 ms lang. Unvollständige Zahlen, Negationen, Musik- und Lastbefehle erhalten
diesen verkürzten Abschluss nicht.

Es wird weiterhin ausschließlich das **endgültige** Vosk-Ergebnis ausgeführt.
Zahlen-/Negationsparser und Wort-Konfidenzgrenzen wurden nicht gelockert.
Dauergeräusche können den kurzen Ruheabschluss verhindern; die vorherige
begrenzte Abschlusslogik bleibt dann erhalten. Die reale akustische Latenz
hängt zusätzlich von Erkennung, Geräuschpegel und Hardware ab.

Der Zeitstempel wird am Eingang der endgültigen Erkennung gesetzt und über
denselben Listener wie das BOYA-Signal bis zur Abschlussrückmeldung mitgeführt.
`command_latency_ms` umfasst somit den Parser-/UI-Übergang, Prüfungen, nativen
Aufruf, unabhängiges Rücklesen und die Rückkehr auf den UI-Thread. Die Aufnahme-
und Ruhezeit liegt vor diesem Messpunkt und muss für eine Aussage ab dem
letzten gesprochenen Wort zusätzlich gemessen werden.

`timings_ms` schlüsselt Geräteverriegelung, Konfigurationsprüfung, erste Anzeige,
Agent-/Prozessprüfung, Auftragsbeleg, native Bestätigung, unabhängiges Rücklesen
und Prozesskontrolle auf. Die Instrumentierung verwendet jetzt den echten
Produktionslistener und beobachtet frische Rückmeldungen im Abstand von 10 ms.

## Bisheriger Nachweis

- 46 lokale Adapter-/Sprachprüfungen bestanden.
- 17 Prüfungen führen die **echte Java-Bridge** gegen eigene minimale Android-/
  Flutter-Testdoubles aus. Sie prüfen unter anderem unbekannte Profile, falsche
  Region, Profil- und Lastwechsel unmittelbar vor der Aktion und danach, Fokus,
  Standby, alte Ausgangsgewichte, mehrdeutige Raster, Ablauf und fehlende Eingaben
  beim Probe-/Nulländerungsauftrag. Testdoubles werden nicht in die APK eingebaut.
- 27 Raster-/Szenenprüfungen und 12 Profilkandidatenprüfungen bestanden.
- Bestehende Parser-, Trainings-, Formular- und Vorschauprüfungen sowie die
  sechs Verbindungs- und 16 Spotify-Wrapperprüfungen bestanden ebenfalls.
- Ein garantiert eingabefreier **Probe-Aufruf des neuen nativen Profilwegs** lief
  auf dem tatsächlichen Gym Monster. Das frische Herstellerprofil wurde der
  freigegebenen Familienzuordnung zugeordnet. Der finale Stand erkannte die sichtbare
  Motorsperrmeldung mit `motor_fault_visible` und lehnte jede Eingabe ab.
  Native Laufzeit: 14 ms; Versand bis beobachtete Antwort: 274 ms.

**Diese 274 ms sind keine Gewichtsänderungs- oder Gesamt-Sprachmessung.** Weder
„Gewicht auf 34 Kilo“ unter 500 ms noch eine neue tatsächliche Verstellung wurde
mit diesem Stand nachgewiesen. Dafür muss die Motorsperrmeldung vom Benutzer am
Gerät geklärt und anschließend freies Training mit ausgeschalteter Last geöffnet
werden. Ein Fehlzustand wird nicht zur Beschleunigung übergangen.

Sanitisierter Stand: [Validierung](weight-latency-0.17.0-validation.json).

## Reproduktion

```sh
python3 scripts/build.py
python3 scripts/test-local-device-control.py
python3 scripts/test-native-weight-local.py
# Rein lesend, ohne Training zu öffnen oder APK zu installieren:
python3 scripts/test-native-profile-probe.py --serial DEVICE:PORT --owner-key PRIVATE_OWNER_KEY
# Erst nach sicherem Gerätezustand und Installation, Last aus, Training vom Benutzer geöffnet:
python3 scripts/build-overlay-control-tests.py
python3 scripts/run-overlay-control-tests.py --serial DEVICE:PORT --mode single_weight --restore-kg 34
```
