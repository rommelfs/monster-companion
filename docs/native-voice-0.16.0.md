# 0.16.0: Nativer Setzweg in der Overlay-Sprachsteuerung

Stand: 4. Dezember 2026. APK 0.16.0 enthält den eigenen nativen Adapter für
Speediance 3.15.02. `Gewicht auf 34 Kilo` läuft vom deutschen Sprachparser über
`OverlayService` und `LocalDeviceControl` direkt auf dem Gym Monster. Ein
Rechner, GMVoice, Monster Remote, Root oder eine Firmwareänderung sind dafür
nicht erforderlich. Die vorhandene lokale Debug-Schnittstelle muss erreichbar
bleiben. Andere Funktionen wie ChatGPT-Planung behalten ihre bisherigen Wege.

## Ablauf und Grenzen

Die bisherige Wischbewegung wird für `weight_set` vollständig durch genau
eine absolute Flutter-Scrollaktion ersetzt. Der Agent liest den Gewichtsregler
auf dem Android-Hauptthread und lässt Flutter die Aktion auf seinem regulären
UI-/Dart-Weg ausführen. Er bietet keine Lastaktivierung und keinen Trainingsstart.
Die bestehende Bildschirmdrehung bleibt unverändert.

Vor der Aktion prüft das Overlay das aktuelle Herstellerprofil gegen die
signierte Familienzuordnung, den nativen Fokus, kg und die ausgeschaltete Last.
Profil und Ausgangsgewicht werden erneut gelesen. Der native Adapter prüft
zusätzlich selbst Profil-ID, Region, Fokus, Last aus, Ausgangsgewicht, das
Gewichtsraster und die kurze Auftragsfrist unmittelbar vor der Aktion und beim
Rücklesen. Die Bibliotheken sind an die bekannten App-/Engine-Build-IDs gebunden.
Abschließend prüft das Overlay Gewicht, Last, Profil und Herstellerprozess.

Die aus dem Prototyp übernommenen Rasterregeln bleiben strikt: Alle zu den
sichtbaren Werten und nativen Metadaten passenden Modelle müssen sich für
das Ziel auf denselben Index einigen. Ein mehrdeutiges Ziel wird abgelehnt.
Es gibt weder eine Kalibrierbewegung noch einen Wisch-/Rechner-Fallback.
`native_min_kg` und `native_max_kg` sind die konservative Schnittmenge der
passenden Rastermodelle, keine unabhängig gelesenen Motorgrenzen.

Aufträge werden mit eindeutiger Kennung und einem dauerhaften Beleg versendet.
Ausbleibende oder widersprüchliche Bestätigung bedeutet „Anzeige am Gerät
prüfen“, ohne automatische Wiederholung. Eine bestätigte Ablehnung vor der
Aktion meldet dagegen ausdrücklich „keine Änderung“.

## APK und lokaler Ladeweg

Die eigene Bibliothek und ihre kleine eingebettete Java-Bridge werden während
des normalen APK-Builds erstellt. Quellen liegen in `app/src/main/native/`.
Erforderlich ist ein ARM64-Android-NDK, konfigurierbar über `ANDROID_NDK_ROOT`.
Es werden keine Hersteller- oder GMVoice-Binärdateien mitgeliefert.

Der erste Integrationstest blieb ohne Verstellung, weil ART den Adapterpfad
am ersten `=` trennt und Android dieses Zeichen in APK-Installationspfaden
verwendet. Der korrigierte Aufruf kopiert ausschließlich die eigene gebündelte
Bibliothek lokal nach `/data/local/tmp/monster-companion-weight-<SHA256>.so`
und prüft die Kopie gegen die Originalbytes aus der APK. Der Dateiname enthält
keine Options-Trennzeichen; Pfade und Aufrufdaten sind streng begrenzt und
für die Shell zitiert. Die Kopie enthält keine Sitzungen oder Profile und bleibt
auf dem Gerät. Es gibt keinen Netzwerkdownload und keinen neuen Dienst.

## Verifikation

Der erste erfolgreiche Integrationstest lief mit angehaltenem Rechner-Helfer
und 45 Sekunden getrennter externer ADB-Verbindung. Eine erkannte deutsche
Sprachsequenz wurde in die echte Overlay-Befehlsstrecke eingespeist; es wurde
keine akustische BOYA-Aufnahme simuliert oder als Hörtest ausgegeben.

20 → 34 kg wurde korrekt zurückgelesen, Last blieb aus. Native Prüfung,
Setzen und Bestätigung: 46 ms; lokaler Dispatch bis empfangener Rückmeldung:
243 ms. Die gesamte Befehlsstrecke inklusive zusätzlicher Profil-/Fokusprüfungen
und abschließender Kontrolle brauchte 1537 ms. Damit ist der Setzkern schnell,
aber die gesamte Sprachbefehlstrecke noch nicht innerhalb von 0,5 Sekunden.
Die Zeit für echte Spracherkennung kommt hinzu.

Auch 34 → 20 kg, 20 → 19 kg und 19 → 20 kg wurden in einem zweiten
rechnerunabhängigen Durchlauf zurückgelesen. Native Bestätigung: 41–47 ms;
Dispatch bis Antwort: 247–259 ms; gesamte Befehlsstrecke jeweils rund 1530 ms.

Der dritte Durchlauf lehnte `Gewicht auf 8 Kilo` mit
`target_index_ambiguous` ab: keine Aktion ausgelöst, Anzeige blieb bei 20 kg,
Last aus. Die Nutzermeldung lautete „Gewichtsraster nicht eindeutig · keine
Änderung“. Alle fünf Einzelbefehle der drei Durchläufe bestanden.

Abschlusszustand: 20 kg bei Last aus, Overlay wieder normal gestartet,
Rechner-Helfer für die übrigen Funktionen wiederhergestellt. Kein Training
gestartet und keine Last eingeschaltet.

Sanitisierte Messwerte: [Validierungsbericht](native-voice-0.16.0-validation.json).

33 lokale Adaptertests prüfen unter anderem entfernte Zielwerte, Profil- und
Regionswechsel, Lastzustand, Rasterablehnung, fehlende Rückmeldung ohne
Wiederholung, Prozesswechsel, eindeutige Antworten und den ART-Pfadfehler.
27 gerätefreie native Prüfungen decken Raster- und Szenenregeln ab. Bestehende
Parser-, Trainings-, Formular- und Importvorschauprüfungen bestehen weiterhin.

Reproduktion nur bei bereits geöffnetem freiem Training und ausgeschalteter Last:

```sh
python3 scripts/build.py
python3 scripts/test-local-device-control.py
python3 scripts/build-overlay-control-tests.py
# Rechner-Helfer muss für --offline angehalten sein.
python3 scripts/run-overlay-control-tests.py --serial DEVICE:PORT --mode single_weight --restore-kg 34 --offline
# Mehrdeutiges Ziel im hier untersuchten Raster, keine Änderung erwartet:
python3 scripts/run-overlay-control-tests.py --serial DEVICE:PORT --mode weight_reject --restore-kg 8 --offline
```
