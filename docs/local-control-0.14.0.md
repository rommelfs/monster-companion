# 0.14.0: Gewichtssteuerung und Bildschirmdrehung direkt auf dem Gym Monster

Nachfolgende Prüfung mit vollständigen Android-Neustarts und Korrektur der
Drehrückstellung in 0.14.1: [Neustartprüfung](local-adapter-reboot.md).

Nachfolger für Gewichtsbefehle: [0.16.0 mit gebündeltem nativem Setzadapter](native-voice-0.16.0.md). Der unten beschriebene Wischweg wird damit ersetzt; die Drehungslogik bleibt bestehen.

## Verhalten

`Gewicht auf zwölf Kilo` und `Bildschirm drehen` werden im Overlay direkt
auf dem Gerät ausgeführt. Ein Rechner-Herzschlag oder eine Antwortdatei vom
Rechner ist für diese beiden Befehle nicht mehr erforderlich. Die Aufnahme
über BOYA bleibt während der Verarbeitung aktiv; weitere Bedienaktionen
werden bis zur Rückmeldung zurückgestellt. Es werden keine Trainings- oder
Lastaktivierungsaktionen über den neuen lokalen Adapter angeboten.

Der bisherige Rechnerkanal bleibt für alte Testfälle erhalten, wird vom
produktiven Overlay für diese Befehle aber nicht mehr benutzt. ChatGPT-Planung,
Speediance-Import/Kalenderabgleich und Spotify-Kontowechsel bleiben eigene
Rechnerfunktionen. Der neue Adapter macht diese Funktionen nicht automatisch
rechnerunabhängig. Gewicht unter Last bleibt ausgeschlossen.

## Lokaler Zugriff und Einrichtung

Die normale App verbindet sich ausschließlich mit `127.0.0.1:5555`.
Der bestehende Debug-Dienst auf dem untersuchten Gym Monster stellt dort
eine Shell mit UID 2000 bereit. Der Adapter akzeptiert keine Root-Shell,
startet keinen Netzwerkserver und ändert weder Debug-Konfiguration noch
Firmware oder SELinux. Er bringt keine fremden Helfer mit und kopiert keine
ADB-/Familien-/Elternschlüssel in ein gemeinsam lesbares Verzeichnis.

`LocalAdb` implementiert den begrenzten lokalen Transport. Der eigene
`ShellWeightDrag` liegt jetzt in der signierten Produktions-APK; die Shell
lädt ihn direkt aus deren tatsächlichem Installationspfad. Dadurch ist keine
zusätzliche JAR unter `/data/local/tmp` für den lokalen Betrieb nötig.
Nur die eigene begrenzte horizontale Bedienbewegung kann gestartet werden.

Die App braucht dafür erstmals `android.permission.INTERNET`, auch wenn
sie den Socket ausschließlich zum eigenen Gerät öffnet. Spracherkennung bleibt
lokal; dieser Adapter überträgt keine Audiodaten oder Tokens ins Netz.

Einmalig wird die Familienzuordnung mit
`scripts/provision-local-control.py --serial DEVICE:5555` bereitgestellt.
Der bestehende gekoppelte Geräteschlüssel authentifiziert eine zeitlich
begrenzte Einrichtung mit ausschließlich Familien-Profil-ID, Hersteller-ID
und Region. Die App prüft die Signatur, Gerätebindung, Frist und Eindeutigkeit,
übernimmt die signierte Zuordnung in ihr privates Verzeichnis und löscht die
Eingangsdatei. Ältere oder veränderte gleich alte Einrichtungen werden
abgelehnt. Die Zuordnung bleibt zwischen App-Starts/Updates bestehen.
Sie ist eine dauerhafte Identitätszuordnung, keine zwischengespeicherte
Bestätigung des aktuell angemeldeten Benutzers.

## Schutzprüfungen pro Gewichtsauftrag

1. Lokale geräteseitige Bedienungssperre erwerben und Shell-UID prüfen.
2. Laufenden Speediance-Prozess und natives aktuelles Profil über den eigenen
   rein lesenden JDWP-Reader bestimmen; eindeutiger Abgleich mit der
   authentifizierten Familienzuordnung. Kein Ersatz durch ein Standardprofil.
3. Eigene Bedienungshilfe liest die fokussierte native Trainingsansicht.
   Last muss eindeutig ausgeschaltet sein, Einheit kg, genau ein sichtbarer
   numerischer Gewichtswähler. Ziel muss sichtbar und eindeutig sein.
4. Eigenen Eingabehelfer ohne Eingabe initialisieren. Natives Profil erneut
   lesen und mit dem ersten Abgleich vergleichen. Geänderte Region oder ID
   führt zum Abbruch.
5. Fokus, aktuellen Gewichtswert und sichtbares Ziel erneut lesen. Nur eine
   frische, begrenzte Bedienbewegung ausführen; keine geratenen Koordinaten,
   unsichtbaren Ziele oder Gewichte. Maximal 400 Pixel innerhalb des Wählers.
6. Nach der Bewegung Zielwert und Last-aus-Zustand erneut lesen und das
   native Profil nochmals vergleichen. Erst danach Erfolg melden.

Ziele müssen eindeutig zwischen 0,5 und 110 kg in halben kg-Schritten liegen.
Ein bereits eingestelltes Ziel benötigt keine Bewegung. Ein fehlendes
Rücklesen oder ein Fehler nach Beginn der Bewegung meldet einen unbestätigten
Ausgang. Es gibt keine automatische Wiederholung der physischen Eingabe.

Der Auftrag wird vor jeder möglichen Eingabe im privaten Verzeichnis mit
UUID als begonnen gespeichert. Die App führt keine gespeicherten Aufträge
beim Neustart aus. Es gibt keinen externen lokalen Befehls-Eingang und keinen
neuen exportierten Test-/Steuerdienst in der Produktions-APK.

Die ausgewählten nativen Profil-Cachewerte werden ausschließlich im
Arbeitsspeicher verarbeitet. Nur Region, Hersteller-ID und lokale Profil-ID
verlassen den Reader. Keine Methodenaufrufe, Feldänderungen,
Threadunterbrechungen oder Heap-Dumps über JDWP.

## Parallele Bedienung und Rotation

Die Sperre liegt auf dem Gerät und wird von Overlay sowie aktualisiertem
Rechner-Helfer geteilt. Dadurch kollidiert ein lokaler Gewichtsauftrag nicht
mit dessen Spotify-Bedienung oder Profil-Reader. Die Android-Version von
`flock` arbeitet auf einem explizit vererbten Dateideskriptor. Der lokale
Adapter beendet die haltende Sitzung ausdrücklich vor dem nächsten Befehl;
ohne Freigabe endet sie nach einem begrenzten Zeitfenster. Das ist eine
Bedienungssperre, kein Motor-/Not-Aus-Mechanismus.

Die tatsächliche Bildschirmdrehung benötigt weiterhin die geprüfte Kombination
`wm user-rotation lock 2` und `wm fixed-to-user-rotation enabled`.
Der Adapter speichert die ursprünglichen Einstellungen privat vor der
Änderung. Nach erfolgreicher tatsächlicher Drehung speichert er den
angewandten Zustand. Ein zweiter expliziter Drehbefehl stellt alle ursprünglichen
Werte wieder her und liest sie zurück. Fehler stellen den vorherigen Zustand
zurück. Auch eine unterbrochene eigene Teiländerung kann beim nächsten
expliziten Drehbefehl erkannt werden; fremde Änderungen werden nicht blind
überschrieben. Der Zustand ist an den Android-Neustartzähler gebunden.

## Grenzen und Prüfungen

Der lokale Debug-Zugang ist ein nachgewiesenes Merkmal dieses Gerätebuilds
(Speediance 3.15.02 / Android 13). Ein geschlossenes oder künftig
autorisierungspflichtiges Debugging führt zum Abbruch, nicht zu einem
Root-/Firmware-Fallback. Vollständige Android-Neustarts wurden anschließend
in der verlinkten Neustartprüfung untersucht; längerfristiger Standby-Betrieb
ist nicht umfassend getestet. Der bekannte Ausfall
von Touchscreen/BOYA nach Standby ist damit nicht behoben.

Gerätefreie Regressionen: 22 neue lokale Android-Prüfungen, 27 bestehende
Import-/Kontrollprüfungen sowie 254 Python-Prüfungen, davon acht mit fehlenden
optionalen Daten übersprungen. Der APK-Build prüft zusätzlich 70 Sprachfälle,
33 Trainingsregeln und zwei Kontextfälle, 18 Formulareingaben und 31
Vorschaufälle. Die neuen Tests decken unter anderem Profilwechsel,
Regionswechsel, Lastzustand, geändertes Ausgangsgewicht, fehlendes Rücklesen,
fehlgeschlagene Eingaben ohne Wiederholung und Teiländerungen der Drehung ab.

Die separate, gleich signierte Test-APK kann dekodierte Sprachbefehle durch
den produktiven Overlay-Pfad schicken. `run-overlay-control-tests.py --offline`
verlangt einen beendeten Rechner-Helfer und trennt die externe ADB-Verbindung
während der Befehle. Zeitstempel müssen vollständig in dieses getrennte
Zeitfenster fallen. Dies ersetzt keinen realen BOYA-Sprechtest.

Private Gerätetestbelege liegen unter `diagnostics/voice-0140/` und sind vom
Git ausgeschlossen. Fehlgeschlagene Versuche bleiben als Diagnose erhalten.

## Abschließender Gerätetest

Alle folgenden erfolgreichen Durchläufe fanden mit beendetem Rechner-Helfer
und während getrennter externer ADB-Verbindung statt:

- Drei direkte Folgezugriffe: Sperre erwerben, frisches natives Profil
  zuordnen, eigenen Helfer ohne Eingabe prüfen und Sperre wieder freigeben.
- Dekodierte Sprachbefehle durch das produktive Overlay: **13 → 12 → 13 kg**.
  Jeder Zielwert wurde von der eigenen Bedienungshilfe unabhängig zurückgelesen;
  Last war und blieb ausgeschaltet.
- Zweimal `Bildschirm drehen`: tatsächliche Rotation **0 → 2 → 0**
  (0° → 180° → 0°). Originalwerte `free`, `default`, `user_rotation=0`,
  `accelerometer_rotation=1` vollständig wiederhergestellt.

Die SHA-256 der installierten 0.14.0-APK stimmt mit dem lokalen Build überein.
Abschließend waren die eigene Bedienungshilfe gebunden, ILITEK-Touchscreen und
BOYA registriert, Speediance fokussiert und nur die kleine Overlay-Leiste
sichtbar. Kein Training oder Lastaktivierung. Ein echter neuer gesprochener
BOYA-Befehl, ein Familien-Profilwechsel am Gerät und ein vollständiger
Android-Neustart wurden in dieser Runde nicht getestet.
