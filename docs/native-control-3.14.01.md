# Eigener nativer Steuerweg für Speediance 3.14.01

## Ergebnis

**Ein rootfreier Debug-Zugang zum laufenden Herstellerprozess wurde praktisch nachgewiesen. Eine verlässliche native Gewichtssteuerung ist damit noch nicht implementiert oder getestet.**

Auf der aktuellen Systemkonfiguration lässt sich der vorhandene Java-Debug-Endpunkt über den bereits vertrauten ADB-Zugang erreichen. Eigener Code konnte Klassenmetadaten und ausgewählte Framework-/Plugin-Objektreferenzen lesen, ohne Root einzuschalten, Threads explizit anzuhalten oder eine App-Methode aufzurufen.

Der naheliegende Kandidat – das native Sprach-Plugin als Eingang zur vorhandenen Flutter-Trainingslogik – ist im untersuchten Zustand nicht betriebsbereit: Das Plugin ist geladen, aber Sprachprozessor und verbundener Ereignisempfänger fehlen. Ein bloßes Weiterreichen unserer erkannten Befehle ist deshalb noch keine nutzbare Lösung.

Der Aufwand für eine belastbare schreibende Brücke ist deutlich größer als für diese Untersuchung. Entsprechend der vereinbarten Begrenzung bleibt Gewichtssteuerung unter Last vorerst ausgeklammert. Das Overlay bleibt in Version 0.2.1 unverändert; es wurde keine experimentelle Laststeuerung eingebaut.

## Untersuchte offizielle Einstiegspunkte

Die installierte APK und die registrierten Android-Empfänger wurden lokal gelesen:

- Keine nachgewiesene exportierte Gewichts-Activity, kein entsprechender Broadcast und kein solcher gebundener Dienst.
- `MainActivity.onNewIntent` behandelt im untersuchten nativen Code Installationsrückmeldungen, keinen allgemeinen Gewichtsauftrag.
- Die untersuchte `ViewService.onBind` liefert keinen Binder-Steuerzugang.
- Die eingebauten Flutter-MethodChannels verbinden Android und Dart **innerhalb** von Speediance. Eine getrennte Overlay-App kann diese nicht einfach über ihren Kanalnamen aufrufen.
- Der Herstellerdienst `yx_device_management` bietet unter anderem Display-, USB-, GPIO- und Systemverwaltung. Seine gelesene Schnittstelle enthält keinen ausdrücklich benannten Gewichtsaufruf. Unbekannte generische OEM-Funktionen wurden nicht ausprobiert.
- Die dynamisch registrierten Empfänger zeigten die üblichen System-, Bluetooth-, Netzwerk- und Geräteereignisse, keinen erkennbaren Gewichts-Intent.

Das ist ein negativer Befund der konkret untersuchten Schnittstellen, kein Beweis, dass in jeder Bibliothek und in jedem möglichen Protokoll jeglicher Steuerweg fehlt.

## Prozessrechte und tatsächlicher Debug-Zugang

| Prüfung | Beobachtung |
|---|---|
| Android-Buildtyp | `userdebug`, `ro.debuggable=1` |
| Bestehender ADB-Zugang | UID 2000 (`shell`), keine effektiven Linux-Capabilities |
| Speediance | Version 3.14.01 / 31401, gemeinsame System-UID 1000 |
| Paketkennzeichnung | Kein reguläres `DEBUGGABLE`-Flag |
| `run-as` | Abgewiesen: `package not an application` |
| `/proc/<Speediance-PID>/maps` und Öffnen von `mem` ohne Datenlesung | Beides für diesen Shell-Zugang abgewiesen |
| Bestehendes JDWP-Angebot | Speediance-PID wurde von ADB als Debug-Endpunkt angeboten |
| Direkter eigener JDWP-Handshake | Erfolgreich, Protokoll 1.8, VM meldet `Dalvik` / Version `8` |

Die Paketflags allein hätten hier also zu einer falschen pauschalen Schlussfolgerung geführt: Trotz des fehlenden App-Debugflags ist der laufende Prozess in dieser konkreten Hersteller-/Entwicklungsumgebung über JDWP erreichbar. Das wurde mit Metadatenabfragen geprüft, ohne Debug-Einstellungen umzuschalten oder Speediance neu zu starten.

Diese Aussage gilt für die aktuelle Systemkonfiguration. Ein normales Android-Produktionsgerät oder eine andere Firmware muss denselben Zugang nicht bieten. Der normale Overlay-Prozess erhält dadurch auch nicht automatisch dieselben Möglichkeiten: Eine spätere Brücke wäre an den vertrauten ADB-/Debug-Zugang gebunden.

## Gefundener interner Kandidat

Im unveränderten Herstellerprogramm sind geladen:

- `com.speediance.faraday.MainActivity` mit Referenz auf die aktive Flutter-Engine.
- `com.speediance.voice_assistant_plugin.VoiceAssistantPlugin` mit Konvertierung von Intent-Ergebnissen und Weiterleitung von Ereignissen.
- Flutters `EventChannel.EventSink` als Ereignisempfänger auf der Android-Seite.

Die statische Untersuchung zeigt eine Weiterleitung über den Android-Handler an den Flutter-Ereigniskanal. Zu den strukturellen Intentfeldern gehören etwa `intent`, `slots` und `intentPayload`. Diese interne Ereignisstrecke ist ein möglicher Ansatz, um später die vorhandene Hersteller-Trainingslogik zu nutzen, anstatt eine eigene rohe Motorregelung aufzubauen. Das ist eine technische Hypothese, kein bereits getesteter Gewichtsaufruf.

Die rein lesende Objektprüfung folgte bekannten Referenzen von `ActivityThread` über die aktuelle Activity und Flutter-Plugin-Registry bis zum Sprach-Plugin. Gemessen wurde:

```text
activity_found=true
engine_present=true
voice_plugin_found=true
event_sink_connected=false
voice_processor_present=false
```

Dabei wurden keine Konfigurations-, Konto-, Session- oder Sprachdaten ausgelesen. Im erfolgreichen Durchlauf wurden 64 JDWP-Anfragen mit ausschließlich lesenden Metadaten-/Referenzoperationen gesendet. Es gab weder einen Heap-Dump noch Methodenaufrufe, Breakpoints, Thread-Suspend-Befehle, Feldänderungen oder selbst erzeugte VM-Objekte.

Für einen schreibenden Prototyp müsste zusätzlich geklärt und kontrolliert getestet werden, wie eine eigene Brücke im Herstellerprozess arbeitet, wie Befehle auf dem richtigen Thread ankommen und ob die konkrete Flutter-Gegenseite samt Parametervertrag verfügbar ist. Erst danach wären ein harmloser Funktionstest und ein beaufsichtigter Lasttest sinnvoll. Die bestehenden Prüfungen zu kg, Seite, Modus, Grenzen, Bestätigung und Gerätezustand dürften dabei nicht durch Annahmen ersetzt werden.

## Serielle Schnittstellen

Die APK enthält serielle Bibliotheken und Bezeichner für `/dev/ttyS3` sowie weitere Modellvarianten. Auf dem Gerät waren unter anderem `/dev/ttyS2` und `/dev/ttyS3` mit weit gefassten Unix-Dateirechten sichtbar; `/dev/ttyS5` verweist auf `ttyS3`.

Das ist lediglich ein Hinweis auf eine mögliche niedrigere Hardwareebene. Die Dateirechte beweisen weder tatsächlichen App-Zugriff noch die genaue Funktion des Ports. Protokoll, Prüfsummen, Zustandsführung und gemeinsame Nutzung mit Speediance sind damit nicht geklärt. Keiner dieser Ports wurde geöffnet, gelesen oder beschrieben. Ein paralleler direkter Zugriff wurde nicht als Ersatz für die Hersteller-Geschäftslogik implementiert.

## Unabhängigkeit und unveränderter Gerätezustand

Die Untersuchung und das eigene Diagnosewerkzeug verwenden ausschließlich ADB/JDWP und die vorhandene Speediance-App. Kein GMVoice-/Monster-Remote-Steuerkanal, kein fremdes natives Offsetprofil und keine fremde Helper-Bibliothek wurden genutzt. Ein bereits vorhandener privilegierter Drittanbieterprozess wurde nur anhand seiner Klassenkennung abgegrenzt; er wurde weder aufgerufen noch verändert.

Root wurde nicht aktiviert. SELinux-Zustand, Systemproperties, Debug-Einstellungen, Firmware, UART-Konfiguration und installierte Apps wurden durch diese Untersuchung nicht verändert. Vor der Debug-Abfrage wurde im sichtbaren Training „EINSCHALTEN“ gelesen, also ausgeschaltete Last. Kein Training oder Motor wurde durch den Test betätigt.

## Reproduzierbare eigene Diagnose

```sh
python3 scripts/probe-native-jdwp.py --serial DEVICE:PORT
python3 scripts/probe-native-jdwp.py --serial DEVICE:PORT --inspect-routing
python3 -m unittest discover -s tests -p test_jdwp_probe.py -v
```

Mit `--adb /absoluter/pfad/adb` kann das vorhandene SDK angegeben werden. Der Standardmodus ist auf fünf JDWP-Metadatenbefehle begrenzt. Der optionale Referenzmodus ergänzt nur die für den beschriebenen Objektpfad erforderlichen Leseoperationen. Methodenaufruf, Schreiben, Stringinhalte, Heap-Instanzsuche und Thread-Steuerung sind im Werkzeug nicht freigegeben. Die temporäre lokale ADB-Weiterleitung wird anschließend entfernt.

Fünf gerätefreie Tests prüfen fragmentierte Protokollantworten, nicht geladene Klassen, ungültige Datenlängen sowie die Ablehnung von Ausführungs-, Schreib-, Suspend- und weitergehenden Datenlesebefehlen vor dem Senden. Rohmetadaten, Frameworkdateien und APK-Analysen bleiben lokal im ignorierten Diagnoseverzeichnis.

Grundlagen: [offizielle JDWP-Spezifikation](https://docs.oracle.com/en/java/javase/17/docs/specs/jdwp/jdwp-protocol.html), [Android: Debugger an laufende Prozesse anhängen](https://developer.android.com/studio/debug/), [Android-13-Prozessstart und Debugflags](https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-13.0.0_r1/services/core/java/com/android/server/am/ProcessList.java).
