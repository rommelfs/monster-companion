# Speediance 3.15.02: nativer Sollwert und rootfreier Agent

**Fortsetzung:** Ein eigener schneller nativer Flutter-Steuerweg wurde
inzwischen bei Last aus am Gerät bestätigt, unter anderem 19 → 34 kg in
50 ms geräteseitiger Bearbeitung. [Implementierung, Messumfang und Grenzen](native-weight-fast-3.15.02.md).
Der folgende Text dokumentiert die vorherige reine Zugangsuntersuchung.

Stand: 3. Dezember 2026. **Eigener nativer Diagnosecode wurde ohne Root im
laufenden Speediance-Prozess ausgeführt. Eine native Gewichtsänderung und das
500-ms-Ziel sind weiterhin nicht umgesetzt oder gemessen.** Das produktive
Overlay und sein vorhandener Gewichtsadapter wurden nicht verändert.

## Exakter Zielbuild

Die SHA-256 der installierten `libapp.so` wurde auf dem Gerät neu berechnet
und stimmt mit der analysierten Datei überein:
`233d8d31dee7fc475dd0c449eeec84ca5d3ae43b94f08565f6a87d0c84e453d8`.
Build-ID: `b2c4936caa7dc58726ccd67a863a8164`, Paketversion 3.15.02.
Eine früher separat heruntergeladene Bibliothek mit derselben Versionsnummer
hat einen anderen Hash und darf nicht als austauschbarer Zielbuild gelten.

## Gefundener Setzpfad

Die Untersuchung verwendet die eigene Auswertung der installierten
ARM64-Bibliothek, nicht die Offsetprofile von GMVoice. Lokale Rohartefakte
bleiben unter `diagnostics/native-31502-setter/` und werden nicht veröffentlicht.

| Stelle im exakten Build | Befund |
| --- | --- |
| `0x3e3e9cc` | Freier Setzeinstieg, verknüpft mit `VoiceBridge` und absolutem Zielwert; optionaler Parameter `keepWeightOff`, Seiten- und Modusprüfung |
| `0x3e3da94` | Folgepfad: unabhängige Seiten, Mindest-/Höchstgewicht, Validierung und Übergabe einer Änderung an den Koordinator |
| `0x3a5229c` | Closure von `_FreeTrainingDeviceBridge`: übernimmt den validierten Wert und protokolliert Ziel, begrenzten Wert, angewandten Wert und Gerätelesung |
| `0x3e2ec38` | Gemeinsamer Koordinator mit `expectedTotalWeight` und `restoreWeightOn`; enthält Entlastungs- und Wiederherstellungszweige |
| `0x3e3d510` | Getrennter kursbezogener Setzeinstieg mit zusätzlichen Ausschlüssen, etwa für Aufwärmen und bestimmte Gerätemodi |

Diese Einordnung beruht auf Maschinencode, direkten Aufrufkanten und
Stringreferenzen. Teilweise fehlen Funktionsnamen; Decompiler-Pseudocode ist
kein ursprünglicher Quellcode und kein verifizierter Aufrufvertrag.
Die Adressen sind reine Analysebefunde und werden von keiner App aufgerufen.

Das Vorhandensein von `keepWeightOff` beweist noch keine sichere Benutzung:
Argumentreihenfolge, Defaultverhalten, Weiterleitung und sämtliche
Wiederherstellungszweige müssen vor einem Setzversuch nachvollzogen werden.
Ein Aufruf mit geratenen Argumenten könnte den falschen Betriebszustand
auslösen. Daher wurde keine dieser Funktionen auf dem Gerät aufgerufen.

## Neue und alte Sprachschnittstelle getrennt prüfen

Die bisherige Prüfung des alten `VoiceAssistantPlugin` reicht für 3.15.02
nicht aus. Diese Version enthält zusätzlich `SpeedianceVoicePlugin` mit
eigener Laufzeit und Kanälen. Die erweiterte, strikt lesende JDWP-Prüfung
ergab im laufenden Gerät:

- Neue Plugin-Instanz, Methodenkanal, Ereigniskanal und Controller vorhanden.
- Ereignisempfänger nicht verbunden.
- Sprachlaufzeit und Laufzeitbindung nicht vorhanden.
- Keine Methodenaufrufe, Thread-Anhaltung oder Feldänderungen durch die
  Metadatenprüfung; keine Ereignis-, Konto- oder Zugangsdaten gelesen.

Ein angelegter Methodenkanal ist damit kein Nachweis einer aktiven
Befehlsstrecke. Die Prüfung umfasst 298 begrenzte Metadaten-/Referenzabfragen
und dauerte vom Rechner etwa 4,17 Sekunden. Das ist eine Diagnosezeit, keine
gemessene Latenz eines späteren lokal residenten Adapters.

## Rootfreier Agent: tatsächlicher Nachweis

Android bietet einen Anschluss für eigene native Diagnose-Agenten.
Der [Android-13-Quellcode](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/android-13.0.0_r1/services/core/java/com/android/server/am/ActivityManagerService.java)
prüft bei `attachAgent` den Debug-Zustand von Build beziehungsweise Prozess.
Das vorhandene `userdebug`-System ließ einen Anschluss über die vertraute
ADB-Shell mit UID 2000 zu. Daraus folgt keine entsprechende Zusage für andere
Speediance-Firmware oder normale Android-Produktionsgeräte.

Nach einem negativen Dateitest wurde ein eigener minimaler ARM64-Agent
gebaut und einmal angeschlossen. Sein vollständiger Quellcode steht unter
`tests/native/agent_probe.c`. Er akzeptiert nur sein festes Diagnoseargument
und die erwartete Prozesskennung/UID. Er meldet ausschließlich Laufzeitstatus
und das Vorhandensein von `libapp.so`/`libflutter.so`.

Tatsächliche Rückmeldung:

```text
uid=1000 jni=0 jvmti=-3 libapp=1 libflutter=1 control_calls=0
```

Der Code läuft damit im System-UID-Kontext von Speediance, ohne Root-Aufruf
oder UID-Wechsel. JNI ist verfügbar. JVMTI 1.2 wurde mit `JNI_EVERSION`
abgelehnt: Der Agent kann nicht einfach von einer verfügbaren JVMTI-
Instrumentierung ausgehen. Für den Nachweis genügen `Agent_OnAttach`,
`JavaVM.GetEnv` und die lesende Bibliotheksauflistung.

Es gibt keine Hooks, angelegten Threads, Listener, Java-/Dart-Methodenaufrufe,
Speicheränderungen an Herstellerobjekten oder Gerätesteuerung im Agenten.
Die temporäre Datei wurde anschließend entfernt. Android kann die geladene
Bibliothek bis zum Ende des Herstellerprozesses im Speicher behalten; es
wurde kein dauerhafter Agentstart oder Neustartmechanismus eingerichtet.

Vorher und nachher wurden **20 kg und ausgeschaltete Last** in der nativen
Ansicht gelesen. Die Hersteller-PID blieb gleich. Keine Trainingsnavigation,
Gewichtsänderung oder Lastaktivierung erfolgte. Die 78 ms des Android-
Anschlussaufrufs sind **keine Gewichts- oder Ende-zu-Ende-Latenz**.

## Verbleibende Arbeit für 500 ms

Der bislang fehlende rootfreie Zugang für eigenen nativen Code ist auf dieser
Firmware nachgewiesen. Offen bleiben die sichere Übergabe auf den richtigen
Dart-/Flutter-Thread, eine gültige lebende Bridge-Instanz, der tatsächliche
Parametervertrag und ein Rückleseprotokoll für Profil, Einheit, Sollwert und
Last aus. JNI-Zugang allein erlaubt keinen beliebigen sicheren Dart-Aufruf.

Eine spätere Brücke muss dem exakten Build zugeordnet werden, bei
Profil-/Prozesswechsel abbrechen, Lastwiederherstellung ausschließen und
keinen unbestätigten Auftrag automatisch wiederholen. Die Schutzprüfungen
müssen Teil der gemessenen Ende-zu-Ende-Zeit bleiben. Es wurde kein Versuch
`6 → 34 kg` ausgeführt und keine Aussage über seine erreichbare Dauer bewiesen.

## Reproduzierbare Diagnose

```sh
python3 scripts/probe-native-jdwp.py --serial DEVICE:PORT --inspect-modern-routing
python3 -m unittest discover -s tests -p test_jdwp_probe.py -v
python3 scripts/build-native-agent-probe.py --ndk /path/to/android-ndk
```

Der letzte Befehl baut nur `dist/monster-companion-native-probe.so` und
verbindet sich nicht mit dem Gerät. Der Agent gehört nicht zur Overlay-APK.
Sieben gerätefreie Prüfungen bestätigen unter anderem die Ablehnung von
Ausführungs-/Schreib-/Suspend-Befehlen, zyklischen Plugin-Referenzen sowie die
Unterscheidung registrierter Kanäle und tatsächlich verbundener Laufzeit.
Sanitisierte Messwerte: [Validierungsbericht](native-setter-3.15.02-validation.json).
