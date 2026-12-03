# Gewichts-Sprachsteuerung und bestätigte Bildschirmdrehung · 0.13.2

## Ergebnis

Das installierte Overlay verwendet für `weight_set` und `rotate` jetzt den eigenen gekoppelten Rechner-Adapter. Der vollständige Pfad wurde am Gym Monster mit dekodierten deutschen Sprachsegmenten geprüft: Parser/Erkennungsausgabe → produktiver Overlay-Dispatcher → signierter Steuerauftrag → frische native Prüfung → Bedienung → bestätigte Rückmeldung im Overlay.

- Gewichte: **12 → 13 → 12 → 13 kg**, alle drei Ziele zusätzlich von der eigenen Bedienungshilfe zurückgelesen; Last blieb aus. Der ursprüngliche Wert von 13 kg wurde wiederhergestellt.
- Drehung: **0 → 2 → 0** (0° → 180° → 0°), tatsächliche Displayrotation jeweils bestätigt. Beim Zurückdrehen werden auch ursprünglicher Drehmodus, Bindung an die Benutzerdrehung, automatische Drehung und gespeicherter Benutzerdrehwert wiederhergestellt.
- Der Nutzer konnte den neuen BOYA-Sprechtest nicht durchführen. Die automatische Prüfung setzt an einem bereits dekodierten Sprachsegment an und ersetzt diesen Hörtest nicht.

Kein Training und keine Last wurden gestartet. Gewichtsänderungen unter Last sind weiterhin gesperrt.

## Bedienung

Der eigene Rechner-Helfer muss laufen und per WLAN-Debug-Verbindung mit dem Gerät verbunden sein. Die Erkennung selbst bleibt lokal auf dem Gym Monster; Audiodaten werden nicht übertragen. Über den Steuerkanal gehen nur Aktion, kg-Ziel, erwarteter Ausgangswert und Profil-/Sitzungskennungen. Das Mikrofon bleibt über den Steuerauftrag hinweg geöffnet.

„Gewicht auf zwölf Kilo“ verlangt eine eindeutig gelesene Trainingsansicht mit ausgeschalteter Last und kg-Einheit. Das Ziel muss innerhalb des sicher bedienbaren sichtbaren Wählerbereichs liegen. Bei fremdem Fenster, fehlender Bedienungshilfe, verändertem Ausgangswert, abweichendem nativem Profil, aktivierter Last oder fehlender Rechnerverbindung wird kein Gewicht gesetzt. Es gibt keine automatische Lastaktivierung und keinen Ersatzaufruf eines fremden Helfers.

„Bildschirm drehen“ verwendet ebenfalls die verbundene eigene Steuerung. Ein zweiter Aufruf stellt den vorherigen Zustand wieder her. Die bisherige zusätzliche Android-Freigabe für lokale Dreheinstellungen allein reicht auf Speediance 3.15.02 nicht aus.

## Steuerkanal und Rückmeldung

Der lokale Helfer enthält einen eigenen kurzlebigen Steuerkanal mit genau zwei erlaubten Aktionen: Gewicht setzen und Bildschirm drehen. Jede Anfrage ist mit dem vorhandenen Geräteschlüssel authentifiziert, auf 15 Sekunden begrenzt und an Android-Neustartzähler sowie Overlay-Sitzung gebunden. Die App akzeptiert nur Rückmeldungen zum passenden Auftrag und zur passenden Sitzung. Ein dauerhafter Beleg wird vor jeder möglichen Eingabe gespeichert; derselbe Auftrag wird nach Neustart oder Rückmeldungsverlust nicht erneut ausgeführt.

Vor einer Gewichtsänderung wird der aktuelle native Speediance-Benutzer frisch gelesen und mit dem angeforderten Familienprofil verglichen. Anschließend fordert der Rechner zwei getrennte, signierte Momentaufnahmen der eigenen Bedienungshilfe an: unmittelbar vor und nach der Bewegung. Jede Aufnahme ist an eine neue Prüfkennung gebunden und sehr kurz gültig. So läuft kein konkurrierender UiAutomation-Oberflächenleser während des Befehls. Die App liest die Einschalten-Taste ausschließlich als Last-aus-Nachweis; sie betätigt sie nicht.

Der eigene zuvor geprüfte Shell-Helfer führt nur die begrenzte horizontale Bedienbewegung aus. Er läuft unter der normalen ADB-Shell-UID 2000, ohne Root, native Offsets oder fremde Komponenten. Eine Rückmeldung gilt erst nach geprüftem Zielwert bei weiterhin ausgeschalteter Last als erfolgreich. Wurde eine Bewegung ausgeführt, aber das Rücklesen unterbrochen, meldet das Overlay ausdrücklich einen unbestätigten Ausgang und sendet nicht automatisch erneut.

Der Bereitschaftsnachweis des Rechners wird unmittelbar vor der abschließenden Rückmeldung erneuert. Dadurch funktioniert auch ein sofort folgender Sprachbefehl nach einer länger laufenden Prüfung. Spotify-Kontowechsel und Gerätebedienungen verwenden im eigenen Helfer dieselbe Sperre, um konkurrierende Oberflächenänderungen zu verhindern; ein Gewichtsbefehl wird hinter einer laufenden Spotify-Bedienung nicht unbemerkt aufgestaut.

Die verworfene Accessibility-Wischsteuerung wurde entfernt, einschließlich ihrer nicht mehr benötigten Gestenberechtigung. Die eigene Bedienungshilfe liest weiterhin Speediance-/Spotify-Elemente und bedient die bestehenden ausdrücklich ausgewählten UI-Tasten.

## Ursache und Lösung der Drehblockade

Beim bisherigen `Settings.System`-Weg akzeptierte Android Auto=0/User=2, ließ die tatsächliche Displayrotation aber auf 0. Das wurde unabhängig von der Instrumentierung über die echte Overlay-Taste bestätigt. Erst Androids eigene Option `wm fixed-to-user-rotation enabled` zusammen mit gesperrter Benutzerdrehung ließ die tatsächliche Ausrichtung auf 2 wechseln. Diese rootfrei geprüfte Kombination verwendet der neue Adapter. Die ursprüngliche Konfiguration wird vor dem Eingriff gespeichert; ein fehlgeschlagener Versuch wird zurückgestellt. Es werden weder Firmware noch System-App-Dateien geändert.

## Geschwindigkeit und Tests

Die bestehende native Profilprüfung las zuvor viele unbeteiligte Preference-Schlüssel und benötigte im Einzeltest etwa 7,6 Sekunden. Der Leseweg greift jetzt gezielt auf die zwei bereits erlaubten Profilfelder im aktuellen Speicherabbild zu; die gleiche frische Benutzerprüfung dauerte etwa **1,3 Sekunden**. Es werden keine langlebigen Objekt-/Profilreferenzen als Ersatz für die aktuelle Zuordnung zwischengespeichert. Zusätzliche Fälle prüfen erlaubte Schlüssel, begrenzte Kollisionsketten und den Ausschluss direkter Geheimnisfelder. Ein kleiner Transportparameter vermeidet außerdem unnötige Verzögerungen der lesenden Debug-Abfragen; es kommt kein schreibender Debug-Aufruf hinzu.

Die gerätefreien Prüfungen umfassen Signatur-/Zweck-/Gerätebindung, Ablauf, doppelte und veränderte Aufträge, Neustartunterbrechung, Last-/Geometrieprüfung, Profilwechsel, tatsächliches kg-Rücklesen, Wiederholungsvermeidung und vollständige Drehrückstellung. Lokale Android-Prüfungen decken zusätzlich Sitzungsbindung, fehlenden Rechner, doppelte Folgeanforderungen und veraltete Bereitschaft ab. Die Live-Instrumentierung ist ein getrenntes Testpaket; die Produktions-APK hat keinen exportierten Testeingang.

Abschließend bestanden 243 Python-Prüfungen; acht weitere waren ohne die optionalen externen Testdaten ausdrücklich übersprungen (251 insgesamt). 27 lokale Android-Prüfungen bestanden. Der APK-Build prüft zusätzlich 70 Sprachbeispiele, 33 Trainingsregeln und zwei Kontextfälle, 18 Formular- sowie 31 Vorschaufälle. Die früheren fehlgeschlagenen Live-Durchläufe bleiben in den privaten Rohbelegen erhalten; die letzten Gewichts- und Drehrunden sind erfolgreich. Die Rückmeldung nach einer tatsächlich ausgeführten Bewegung, deren Rücklesen durch Zeitablauf ausfällt, wird durch einen eigenen Regressionsfall geprüft.

```sh
python3 scripts/build.py
python3 scripts/build-overlay-control-tests.py
python3 scripts/run-overlay-control-tests.py --serial DEVICE:PORT --mode weights
python3 scripts/run-overlay-control-tests.py --serial DEVICE:PORT --mode rotation
```

Die Gerätetests setzen ein vom Benutzer geöffnetes freies Training mit ausgeschalteter Last voraus. Sie starten keine Trainingseinheit und schalten keine Last ein. Die Mikrofonaufnahme und kleine Leiste werden nach der Instrumentierung wieder gestartet. Private Rohbelege bleiben unter `diagnostics/voice-0132/` außerhalb des Repositories.
