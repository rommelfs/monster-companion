# Schneller rootfreier Gewichts-Prototyp für 3.15.02

Stand: 3. Dezember 2026. **Absolute Sprünge auf 34 kg sind bei ausgeschalteter
Last praktisch nachgewiesen, auch über 15 beziehungsweise 25 kg.** Der neue
Setzkern inklusive seiner eigenen Profil-/Lastprüfungen und Rückmeldung blieb
in diesen Versuchen unter 500 ms. Er ist ein separat gebauter Testadapter und
in diesem ursprünglichen Versuch noch nicht in der Overlay-APK aktiviert.
**Nachtrag 4. Dezember: Die Integration in Version 0.16.0 ist separat
[dokumentiert](native-voice-0.16.0.md).** Die folgenden Messungen beziehen sich
weiterhin auf den ursprünglichen isolierten Prototyp.

## Weg zum richtigen Thread

Die Untersuchung konnte zunächst das eindeutige, dauerhaft an den aktuellen
Hauptthread gebundene Dart-Isolate finden, betreten und sauber verlassen.
Die API-Zuordnung stammt aus der eigenen Dart-API-DL-Tabelle der installierten
Engine; Port-Metadaten wurden unter der vorhandenen VM-Sperre gelesen.
Ein leerer API-Scope und eine Nullwertprüfung funktionierten. Es wurden keine
Hooks eingerichtet und keine fremden Threads angehalten.

Die Identität des App-Isolates wurde durch seine Root-Bibliothek
`package:faraday/main.dart` bestätigt. Die Trainingsbibliothek ließ sich über
ihren ursprünglichen URI jedoch nicht auflösen. Das ist ein negativer Befund
dieser konkreten Lookup-Strecke, kein Nachweis, dass jede Form von Zugriff auf
Trainingsobjekte unmöglich wäre. Die Diagnose lieferte keinen verlässlichen
Empfänger für einen direkten Aufruf von `_FreeTrainingDeviceBridge`.
Die entsprechenden Leseversuche bleiben private Analyseartefakte; der finale
Scope-Probe enthält diese erfolglosen Getterversuche nicht mehr.

Der praktisch funktionierende Setzweg verwendet stattdessen
`FlutterJNI.dispatchSemanticsAction` mit genau **`scrollToOffset` (1 << 23)**.
Der native Gewichtswähler bietet diese Aktion selbst an. Die Schnittstelle
übergibt sie auf dem regulären Flutter-/Dart-UI-Weg; es gibt keinen selbst
konstruierten Dart-Stack, keinen Codepatch und keinen direkten Motoraufruf.
Flutter definiert das Argument als standardcodierte Liste von zwei
Fließkommawerten, horizontaler und vertikaler Zielposition.
[Flutter-Aktion](https://api.flutter.dev/flutter/dart-ui/SemanticsAction/scrollToOffset-constant.html),
[JNI-Übergabe](https://github.com/flutter/flutter/blob/master/engine/src/flutter/shell/platform/android/io/flutter/embedding/engine/FlutterJNI.java).

Es handelt sich damit um eine schnelle native UI-Brücke zur vorhandenen
Herstellerlogik, nicht um den privilegierten Speicher-/Aufrufweg von GMVoice.

## Eigene Implementierung und Grenzen

`agent_semantic_weight.c` lädt eigenen kleinen Java-Code in den bereits
laufenden Herstellerprozess. Der Android-Hauptthread, Paketname, UID 1000 und
die Build-IDs von App und Engine werden vorab geprüft. Der Aufrufer verwendet
die vorhandene vertraute ADB-Shell als UID 2000. Kein `su`, Root-Daemon,
Firmwareeingriff, neu gestartetes Training oder Lastbefehl ist beteiligt.

Gebunden ist der Adapter an:

- App-Build-ID `b2c4936caa7dc58726ccd67a863a8164`;
- Engine-Build-ID `5c0a941bda2b55bfb68e94a27d703b0b75a24c0c`;
- die vorhandene native Free-Lift-Ansicht und ihren eindeutigen Zahlenwähler.

Das aktuelle Hersteller-System erlaubt die Agentladung im vorhandenen
`userdebug`-/SELinux-permissive-Zustand. Dieser Zustand wurde nicht verändert.
Das ist keine Zusage für andere Firmware oder ein strikt durchgesetztes
SELinux-System. Der genaue vorherige Bibliotheksvergleich steht in der
[ersten Setzweg-Untersuchung](native-setter-3.15.02.md).

Der Agent führt eigene Prüfungen unmittelbar vor der Aktion auf dem
Hauptthread aus: sichtbare Hersteller-Activity mit Fokus, aktive Profil-ID und
Region, eindeutige Zuordnung im nativen Profilcache, Free Lift, kg ohne
konkurrierende Pfundangabe, genau ein bedienbares „EINSCHALTEN“ und kein
„AUSSCHALTEN“. Anschließend werden Zahlenfolge, Geometrie, Schrittgrößen,
Scrollgrenzen und Ausgangsgewicht geprüft. Vor dem Senden wird dieser Zustand
erneut gelesen. Abgelaufene, doppelte und parallele Aufträge werden abgelehnt.

Der einzige verfügbare Bedienaufruf ist eine absolute Scrollaktion auf dem
eindeutig erkannten Gewichtswähler. Es gibt keine generische Tap-, Last- oder
Trainingssteuerung in diesem Prototyp. Nach der einen Aktion liest ein Callback
auf demselben Hauptthread Profil, Last-aus-Zustand, Zielgewicht und Scrollposition
erneut. Bei Abweichung oder Timeout erfolgt **kein erneutes Senden**.
Ein Fehler nach Beginn der Übergabe gilt als unbestätigt, nicht als sicher
unverändert.

## Gemischtes Raster und verworfener Versuch

Der Wähler enthält in der beobachteten Konfiguration halbe Schritte im
unteren Bereich und ganze Schritte darüber. Eine erste rein lineare
Extrapolation setzte beim Versuch `34 → 6 kg` stattdessen **8 kg**.
Das wurde als unbestätigt zurückgemeldet; Last blieb aus und es gab keine
automatische Wiederholung. Diese Implementierung wurde verworfen.

Die Korrektur prüft vollständige Kandidatenraster gegen die tatsächlich
gelesenen Index-/Wertpaare und die native Anzahl von Einträgen. Unterstützt
sind uniforme halbe/ganze Raster und das im untersuchten Build beobachtete
feine Raster unter 10 kg. Eine Zielposition wird nur akzeptiert, wenn alle
verbleibenden Modelle denselben Index liefern. Nicht unterstützte oder
mehrdeutige Zuordnungen werden vor jeder Eingabe abgelehnt. Die Modellgrenzen
in der Diagnose sind konservative gemeinsame Grenzen, keine separat
abgefragten Motor-Grenzwerte.

Diese Zurückhaltung hat eine praktische Grenze: In einer beobachteten Ansicht
bei 8 kg reichten die vollständig sichtbaren Werte noch nicht aus, um den
Zielindex für 34 kg eindeutig zu bestimmen. Der Adapter lehnte auch diesen
an sich gültigen Zielwunsch ab. Nach einem eigenständig angeforderten und
bestätigten Schritt auf 9 kg war der Rasterwechsel ausreichend sichtbar und
der große Sprung eindeutig. Es gibt keine automatische Vorbewegung zum
Erkunden des Rasters. Vor einer allgemeinen Overlay-Freigabe muss diese
Restmehrdeutigkeit nutzerfreundlich und ohne geratene Zielwerte gelöst werden.

Das korrigierte System hat **6 kg vor einer Eingabe abgelehnt**. Die aktuell
validierte untere Zahlenfolge beginnt bei 7 kg. Der exakte Livefall `6 → 34 kg`
ist deshalb nicht nachgewiesen. Ein tatsächlich uniformes Raster, das 6 kg
enthält, wird im gerätefreien Regressionstest korrekt auf 34 kg abgebildet.
Das ersetzt keinen späteren Gerätetest mit einer solchen Konfiguration.

## Tatsächliche Messungen

| Vorgang | Geräteeigener Auftrag mit Schutzprüfungen und UI-Rückmeldung | Ab ADB-Dispatch bis beobachtete Rückmeldung |
| --- | ---: | ---: |
| 9 → 34 kg, korrigiertes Raster | 55 ms | 239 ms |
| 34 → 19 kg, korrigiertes Raster | 49 ms | 213 ms |
| 19 → 34 kg, finaler Teststand | 50 ms | 212 ms |
| 34 → 20 kg, finale Rückstellung | 57 ms | 208 ms |

Die ersten beiden Messungen stammen vom Stand vor dem anschließenden
Auslagern der unveränderten Szenenprüfungen in eine testbare Klasse. Die
beiden letzten und alle fünf Schutztests wurden mit demselben finalen
Agent-Binary ausgeführt.

**Die Zeitmessung schließt die unabhängige Rechner-Vorprüfung und spätere
Kontrollabfrage nicht ein.** Diese sind ausführlicher und dauern länger.
Enthalten sind die frischen geräteseigenen Profil-/Lastprüfungen, die eine
Aktion und ihr UI-Rücklesen. Spracherkennung und die bisherige Overlay-
Aufrufstrecke sind nicht Teil dieser Messung. Es wurde kein End-to-End-
500-ms-Nachweis für die installierte Sprachsteuerung erbracht und keine
garantierte maximale Latenz zugesichert.

Zurückgelesen wurde die native Gewichtsanzeige bei Last aus. Eine unabhängige
Motor-/Kraftmessung unter Last ist weder Teil dieses Nachweises noch erfolgt.

## Schutztests und Abschlusszustand

27 gerätefreie Prüfungen decken Rasterwechsel, mehrdeutige Ziele, den
gemeldeten 6-/8-kg-Randfall, ungültige Werte, Last-an-/unklare Szenen und
Einheitenkonflikte ab. Fünf zusätzliche tatsächliche Gerätetests lehnten
falsche Profil-ID, falsche Region, veraltetes Ausgangsgewicht, abgelaufenen
Auftrag und doppelte Anfrage ab, jeweils ohne Eingabe. Diese fünf Fälle
verwenden zusätzlich ein Nulländerungsziel, um auch bei einer Regression
keine echte Verstellung zu benötigen. Last an wurde nur als gerätefreie
Fixture geprüft; die reale Last wurde nicht aktiviert.

Nach den Versuchen sind die ursprünglichen **20 kg bei Last aus**
wiederhergestellt. Profil und Herstellerprozess blieben gleich. Die
temporären Agentdateien sind entfernt, geladene Bibliotheken/Klassen bleiben
bis zum Prozessende im Speicher. Es gibt keinen neuen Autostart, Listener
oder dauerhaft laufenden Steuer-Thread für diesen Testadapter. Der zuvor für
die Messung angehaltene Rechner-Helfer wurde anschließend wiederhergestellt.

Sanitisierte Messwerte: [Validierungsbericht](native-weight-fast-3.15.02-validation.json).

## Reproduktion

```sh
python3 scripts/build-native-agent-probe.py --ndk /path/to/ndk --probe weight
# Nur Vorschau, keine Verstellung:
python3 scripts/test-native-weight-bridge.py --serial DEVICE:PORT --target-kg 34
# Nur bei bereits geöffnetem Free Lift, Last aus und tatsächlich 19 kg:
python3 scripts/test-native-weight-bridge.py --serial DEVICE:PORT --target-kg 34 --expected-kg 19 --apply
# Nulländerungs-Schutztests, jeweils einzeln:
python3 scripts/test-native-weight-bridge.py --serial DEVICE:PORT --case profile
```

Weitere negative Fälle heißen `region`, `stale`, `expired` und `replay`.
Der Testtreiber protokolliert vor dem Senden dauerhaft einen offenen Auftrag,
serialisiert den Gerätezugriff und führt weder Navigation noch Wiederholung,
Ersatzgeste oder Lastaktivierung aus. Er aktiviert die neue Methode nicht im
Overlay. Der lokale APK-Aufruf und seine gesamte Befehlslatenz mit denselben
Schutzprüfungen sind Gegenstand der späteren [Overlay-Integration](native-voice-0.16.0.md).
