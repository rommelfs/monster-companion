# GMVoice: Analyse des schnellen Gewichtswegs

Stand: 3. Dezember 2026. Untersucht wurde die tatsächlich installierte APK
`com.gmvoice.advanceddongle` 1.4.30, ausschließlich zur Interoperabilitätsanalyse.
Der eigene Adapter ruft keine GMVoice-Dienste oder Steuerendpunkte auf.
Es wurden keine fremden Binaries, Offsettabellen oder Implementierungen in
die Produktions-App übernommen. Rohdateien und Disassemblierungen bleiben
privat unter `diagnostics/gmvoice-analysis/`.

**Nachfolgende eigene Untersuchung:** Ein eigener rein diagnostischer nativer
Agent wurde auf unserem Gerät inzwischen ohne Root im Speediance-Prozess
ausgeführt. Das ist ein neuer Zugang, noch kein implementierter Gewichtssollwert-
Aufruf. Details und Grenzen: [nativer Setzweg 3.15.02](native-setter-3.15.02.md).

## Zwei unterschiedliche Wege

### Direkter nativer Weg

Die DEX-Aufrufketten zeigen folgenden Aufbau:

1. `NativeCmd` unterscheidet absolute kg-Ziele und relative Änderungen sowie
   freien und kursbezogenen Kontext. `doSetKg` verwendet den nativen Weg und
   eine eigene Bewertung des gemeldeten tatsächlichen Zielwerts.
2. Der Android-Teil baut über seinen lokalen ADB-Client einen privilegierten
   Start mit `su` und `app_process` auf. Der separate `RootDaemon` lief im
   tatsächlich beobachteten Gerät als **UID 0**. Die Analyse startete ihn nicht.
3. Dieser Daemon hält das native Programm `gmcmd` als Unterprozess mit
   Ein-/Ausgabepipes und einem Bereitschaftsprotokoll offen. Dadurch muss nicht
   für jeden Gewichtsauftrag ein vollständiger neuer Steuerprozess starten.
4. `gmcmd` bestimmt Speediance-PID, Basisadresse von `libapp.so` und den
   Bibliotheks-Build. Ein Offsetprofil beschreibt native Funktionen,
   Objektklassen und Felder.
5. Die ARM64-Disassemblierung belegt Prozessspeicherzugriffe und `ptrace`-
   Operationen zum Lesen/Setzen von Registern und Speicher. `remote_call_ex`
   setzt einen entfernten Funktionsaufruf auf, setzt den Zielthread fort,
   wartet auf den Rückweg und stellt zuvor gesicherten Zustand wieder her.
   `run_engaged`, `ensure_stopped` und `cleanup_engaged` bilden die umgebende
   Thread-/Aufräumlogik. Das ist eine native Brücke innerhalb des
   Herstellerprozesses, keine öffentliche Android-Gewichts-API.
6. Die Profilschlüssel unterscheiden freie Gewichtsänderung, Hauptgewicht-
   Übernahme, UI-Benachrichtigung, Lastaktivierung und weitere Betriebsarten.
   Eine eigene Implementierung müsste den absoluten Setzweg präzise bestimmen
   und Lastaktivierungsfunktionen weiterhin ausschließen.

Dieser Aufbau erklärt, wie eine direkte Änderung unabhängig vom sichtbaren
Wählerbereich grundsätzlich möglich ist. Eine garantierte Zeit von 500 ms
ist daraus nicht ableitbar und wurde mit GMVoice nicht gemessen.

### Tasten- und Gestenpfad

`InputExecutor` enthält eine Pfeiltasten-Zuordnung. Der Gewichtspfad arbeitet
mit hoch/runter, begrenzten Impulszahlen, Rücklesen und einer Kennzeichnung,
wenn diese Eingaben keine Wirkung zeigen. Anschließend kann er auf einen
Gestenfahrer wechseln. Der Eingabe-Teil kennt sowohl einen HID-Weg als auch
einen privilegierten Eingabe-Injektor. Der Injektor verwendet Androids
`InputManager`; das native Programm besitzt außerdem uinput-/Aufweckfunktionen.

Das bedeutet nicht, dass der Native- und der Tastaturweg dieselben
Voraussetzungen oder dieselbe Zuverlässigkeit haben.

## Exakter Versionsabgleich

Die aktuelle Speediance-Bibliothek wurde erneut direkt aus der installierten
APK gelesen. SHA-256:
`233d8d31dee7fc475dd0c449eeec84ca5d3ae43b94f08565f6a87d0c84e453d8`.
Ihr Build-ID-Wert lautet `b2c4936caa7dc58726ccd67a863a8164`.

Die GMVoice-APK enthält `gmcmd` (64.336 Byte) und eine Profildatei mit Revision
22. Deren zehn Einträge reichen von 3.06.01 bis 3.13.00. Keiner passt zum
exakten Build der installierten Speediance-Version **3.15.02**. Die ohne Root
lesbare Kopie unter `/data/local/tmp` hat dieselbe Revision und ebenfalls
keinen Treffer.

Die native Profilauswahl kann auch eine Datei im privaten GMVoice-Verzeichnis
lesen. Diese Datei und ein eventuell darüber geliefertes neueres Profil wurden
nicht über Root ausgelesen. Deshalb ist die Aussage auf die untersuchten
Profildateien begrenzt; sie beweist keine allgemeine Inkompatibilität von
GMVoice mit jeder 3.15.02-Installation. Ein passender nativer Steuerweg für
unseren konkreten Build ist damit weiterhin nicht nachgewiesen.

## Eigene kontrollierte Versuche bei Last aus

Der experimentelle Wählerweg stellte **14 → 29 kg** in 12.738 ms ein; eine
separate bestätigte Rückstellung **29 → 14 kg** dauerte 12.802 ms. Alle
Zwischenschritte wurden gelesen, Last blieb aus. Ein direkt folgender Auftrag
war wegen einer zu lange gehaltenen lokalen Sperre abgewiesen worden.
Diese Mehrschrittvariante erfüllt die 500-ms-Vorgabe nicht und ist nicht Teil
des ausgelieferten Gewichtswegs. Die Sperrfreigabe selbst wurde korrigiert
und separat mit einem rein lesenden, über 13 Sekunden gehaltenen Zugriff
samt unmittelbarem Folgezugriff bestätigt.

Ein eigener einzelner Android-Pfeil-runter-Aufruf wurde über den normalen
Shell-Zugang untersucht, nach frischem Profil- und Last-aus-Abgleich. Die
Transportzeit lag bei 51–62 ms. Die Ergebnisse waren nicht zuverlässig: Im
ersten Durchlauf unterschieden sich frühes Rücklesen und spätere Kontrolle;
der Ausgangswert wurde anschließend geschützt wiederhergestellt. Im zweiten
Durchlauf blieb der Wert auch nach einem längeren Beobachtungsfenster bei
14 kg. Daraus folgt kein bestätigter schneller Gewichts-Stellweg. Es wurde
kein unbestätigter Tastatur-Burst auf ein großes Ziel geschickt.

Die Produktions-App behält ihre bewährte Prüfung sichtbarer absoluter Ziele.
Ein nicht sichtbares Ziel wird ohne Eingabe abgelehnt. Profilwechsel,
unklarer Lastzustand, andere Einheiten und fehlendes Rücklesen bleiben
Abbruchbedingungen. **6 → 34 kg innerhalb von 0,5 Sekunden ist nicht umgesetzt.**

## Konsequenz für einen eigenen schnellen Adapter

Für eine eigenständige native Brücke brauchen wir für den exakten installierten
Build die passende Setzfunktion, ihren tatsächlichen Objekt-/Threadkontext und
nachgewiesene Rückmeldungen für Zielwert, Einheit, Profil und Lastzustand.
Versionsfremde Adressen oder rohe Motor-/UART-Schreibvorgänge ersetzen diese
Klärung nicht. Der untersuchte native GMVoice-Weg setzt privilegierten
Prozesszugriff voraus. Ein unabhängiger rootfreier 500-ms-Weg ist mit den
bisherigen Befunden noch nicht nachgewiesen.

Die Analyse führte keine GMVoice-Befehle, keinen Root-Aufruf, keinen
Hersteller-Methodenaufruf und keine Prozessspeicheränderung aus. Ein bereits
vorhandener Root-Daemon wurde ausschließlich anhand seiner Prozesskennung
beobachtet. Es erfolgte kein Trainingsstart oder Einschalten der Last.
