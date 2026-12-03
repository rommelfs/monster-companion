# Eigener Gewichtsadapter für Speediance 3.15.02

## Ergebnis und Umfang

Ein eigener Prototyp hat am Gym Monster **14 auf 13 kg** eingestellt und anschließend den Zielwert sowie weiterhin ausgeschaltete Last direkt aus Speediance zurückgelesen. Eine spätere reine Kontrolle bestätigte 13 kg erneut. Es wurden weder Training noch Last eingeschaltet.

Der Prototyp benötigt den bereits vertrauten WLAN-ADB-Zugang und einen verbundenen Rechner. Er läuft als normaler Android-Shell-Benutzer mit UID 2000, ohne Root, Firmwareänderung, GMVoice, Monster Remote oder native Hook-Adressen. Der kurzlebige eigene Java-Helfer verwendet Androids Eingabeverwaltung; er wird nur für die begrenzte Bewegung gestartet. Die WLAN-Debug-Verbindung ist daher eine Laufzeitvoraussetzung. Eine vollständig auf dem Gym Monster laufende Lösung ist damit nicht nachgewiesen.

**Ab Overlay 0.13.2 ist dieser Weg mit der Sprachsteuerung verbunden.** Die zusätzliche Prüfung bestätigte 12→13→12→13 kg über den vollständigen produktiven Overlay-Befehlspfad. Der gekoppelte Kanal prüft zusätzlich die frische native Profilzuordnung, Ablauf und einmalige Ausführung. [Integration und neue Live-Belege](voice-0.13.2.md). Gewichtsänderungen unter Last sind mit diesem UI-Weg weiterhin nicht verfügbar.

## Alternativen und Versionsabgleich

Das installierte Paket meldet 3.15.02 / 31502; die frühere native Untersuchung galt 3.14.01. Die tatsächlich aus der installierten APK gelesene Bibliothek ist 65.536.904 Byte groß und hat SHA-256 `233d8d31dee7fc475dd0c449eeec84ca5d3ae43b94f08565f6a87d0c84e453d8`. Sie unterscheidet sich von der früher separat heruntergeladenen, ebenfalls als 3.15.02 bezeichneten Bibliothek. Ein Versionsname allein reicht deshalb nicht zur Freigabe nativer Funktionsadressen.

Die erneut gelesenen öffentlichen [Monster-Remote-Profile](https://github.com/LilaQ/monster-remote-profiles/blob/main/watch_requests_offsets.json) stehen bei Revision 20 und enden bei 3.10.01. Die [öffentliche ioBroker-Anbindung](https://github.com/LilaQ/ioBroker.monster-remote/blob/main/src/lib/api.ts) sendet Gewichtsaufträge an einen eigenen Drittanbieter-Helfer. Dessen Steuersemantik unterscheidet [absolute Ziele und relative Änderungen](https://github.com/LilaQ/ioBroker.monster-remote/blob/main/src/main.ts). Daraus folgt keine öffentlich nutzbare Speediance-API für unsere separate Android-App. Es wurden keine dieser Funktionsadressen, Bibliotheken oder Helfer in den eigenen Adapter übernommen.

Der interne Hersteller-Sprachkanal wurde in der laufenden Version erneut ausschließlich lesend über den vorhandenen Debug-Endpunkt geprüft. Flutter-Engine und Sprach-Plugin sind vorhanden; Ereignisempfänger und Sprachprozessor sind nicht verbunden. 136 Metadaten-/Referenzabfragen enthielten keine Methodenaufrufe, Thread-Suspend-Befehle oder Feldänderungen. Dieser Eingang ist deshalb derzeit kein nutzbarer Steuerkanal.

Die Gewichtsliste bietet Androids direkte Scroll-Aktionen an. Der ausdrücklich freigegebene einmalige Test wurde angenommen, verschob den Wert aber von 18 auf **11 kg**, statt um einen Kilogramm-Schritt. Die Last blieb aus. Diese Aktion scrollt offenbar einen größeren Abschnitt; sie eignet sich ohne zusätzliche Kontrolle nicht als präziser Gewichtsbefehl. Es erfolgte kein automatischer Korrekturversuch.

## Eigener rootfreier Bedienweg

`scripts/weight_ui_adapter.py` liest standardmäßig nur. Vor einer ausdrücklich angeforderten Änderung verlangt er eine frisch gelesene native Free-Lift-Ansicht, kg-Einheit, genau eine aktivierte Einschalten-Taste und keine Ausschalten-Taste. Diese Tasten werden ausschließlich gelesen. Er akzeptiert nur einen eindeutig numerischen horizontalen Wähler, ein sichtbares absolutes Ziel und den ausdrücklich genannten erwarteten Ausgangswert. Zahlen mit vollständig abgeschnittenen Grenzen zählen nicht als sichtbare Felder. Widersprüche, fremder Fensterfokus, andere Einheiten, unbekannte Zahlen, nicht sichtbare Ziele und veraltete Zustandsprüfungen führen zu keiner Bewegung. Der getrennte Prototyp bindet noch keine Familienprofil-ID; vor einer automatischen Sprachanbindung ist diese Bindung zusätzlich zu prüfen.

Der eigene Shell-Helfer führt eine einzelne horizontale Bewegung innerhalb des gemessenen Wählers aus. Eine abschließende Ruhephase verhindert beim bestätigten Test das Weiterrollen nach dem Loslassen. Jeder Eingabeaufruf prüft Androids Annahme; auch im Fehlerfall wird das Loslassen versucht. Es gibt keinen Lastklick, Trainingsstart, seriellen Motorbefehl oder Wiederholungsversuch. Nur das erneute Auslesen des Zielwerts bei weiterhin ausgeschalteter Last gilt als Erfolg. Bei fehlender Rückmeldung bleibt der Ausgang unbekannt; es wird nicht blind erneut gesendet.

Quelltext: `tests/ShellWeightDrag.java`, `scripts/build-weight-drag.py`, `scripts/weight_ui_adapter.py`. Der getrennte diagnostische Scroll-Test liegt in `tests/WeightStepProbe.java`; er ist kein Bestandteil der Overlay-APK.

## Wiederholung und Grenzen

Nur lesen oder eine Vorschau berechnen:

```sh
python3 scripts/weight_ui_adapter.py --serial DEVICE:PORT
python3 scripts/weight_ui_adapter.py --serial DEVICE:PORT --expected-kg 14 --target-kg 13
```

Die Änderung benötigt zusätzlich `--apply` und `--gesture-jar dist/monster-companion-weight-drag.jar`. Der Helfer wird mit `scripts/build-weight-drag.py` gebaut. Diese Option darf erst nach Prüfung der konkreten Ausgangseinstellung und ausgeschalteter Last verwendet werden. Die nicht schreibende Vorschau allein führt keine Eingabe aus.

Neun gerätefreie Adaptertests prüfen unter anderem abgeschnittene Zahlen, gemischte Halb-/Ganzkilogramm-Schritte, fremde Apps, aktive Last, doppelte Bedienelemente, veränderte Ausgangswerte, nicht sichtbare Ziele, reine Vorschau ohne Eingabe und ausbleibende Wiederholung bei unbekanntem Ausgang.

Die zusätzliche [Befehlstestsuite](command-test-suite.md) prüft kleine Änderungen in beide Richtungen mit Rückstellung. Ein bestandener UI-Test bei ausgeschalteter Last belegt keine tatsächliche Motorlast und keine Funktion in Kursansichten, unter Last oder auf anderen Firmwareständen. Die verbliebene Sprach-Anbindung und diese weiteren Betriebszustände benötigen gesonderte Prüfung.
