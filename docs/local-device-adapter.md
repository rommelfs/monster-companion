# Adapter direkt auf dem Gym Monster: Machbarkeitsprüfung

Die anschließende Integration ist in [Version 0.14.0](local-control-0.14.0.md)
beschrieben. Dieses Dokument hält den vorausgehenden Machbarkeitstest fest.

Stand: 3. Dezember 2026. Speediance: 3.15.02; installiertes Overlay: 0.13.2. Dies ist ein
Machbarkeitsnachweis, keine bereits ausgelieferte rechnerunabhängige Steuerung.

## Ergebnis

Der eigene Adapter kann auf dem untersuchten Gym Monster ohne Root laufen.
Eine separate normale Android-App mit ausschließlich `INTERNET` hat über
`127.0.0.1:5555` den bereits vorhandenen Android-Debug-Dienst erreicht.
Dieser Gerätebuild akzeptiert den lokalen Verbindungsaufbau ohne einen
Schlüsselaustausch. Es wurden weder ADB-Schlüssel übertragen noch zusätzliche
Debug-, Authentifizierungs-, SELinux- oder Firmwareeinstellungen geändert.

Die Test-App lief mit einer eigenen normalen App-UID, nicht mit Shell- oder
System-UID. Sie benutzte keine `UiAutomation`, keine übernommene Shell-Identität
und keine Bedienungshilfe. Erst der bestehende lokale ADB-Dienst führte die
fest vorgegebenen Prüfkommandos als `shell` (UID 2000) aus.

## Separat geprüfte Funktionen

| Prüfung | Ergebnis |
| --- | --- |
| Lokaler ADB-Verbindungsaufbau aus normaler Android-App | Bestanden |
| Eigener Gewichts-Eingabehelfer, ausschließlich `--check` ohne Eingabe | Bestanden |
| Lokaler Zugang zum Speediance-JDWP-Endpunkt | Bestanden; ausschließlich `VirtualMachine.IDSizes` gelesen |
| Bildschirm 0° → 180° → 0°, Rechner-Helfer beendet und externe ADB-Verbindung getrennt | Bestanden |
| Ursprüngliche Dreheinstellungen nach dem Test | Vollständig wiederhergestellt und zurückgelesen |
| Vollständige lokale Profilprüfung und Gewichtsänderung aus dem Overlay | Noch nicht implementiert/getestet |
| Automatischer Start nach vollständigem Android-Neustart | Noch nicht getestet |
| Standby-/USB-Stabilität | Durch diesen Test nicht bewertet |

Die lokale Drehung fand vollständig zwischen Trennung und Wiederherstellung
der externen ADB-Verbindung statt. Der Rechner-Planungs-/Steuerhelfer war
währenddessen beendet. Ein endlicher Android-Testlauf wurde zuvor gestartet;
der Rechner löste während der Trennung keine Einzelaktion aus.

Vorher und nachher: `wm user-rotation=free`,
`wm fixed-to-user-rotation=default`, tatsächliche Rotation `0`,
`user_rotation=0`, `accelerometer_rotation=1`.
Zwischenzustand: tatsächliche Rotation `2`, `lock 2`, `enabled`.

Es gab keine Gewichtseingabe, keinen Trainingsstart und keine Lastaktivierung.
Der bereits in 0.13.2 getestete Eingabehelfer wurde in dieser Prüfung nur
initialisiert, nicht mit Bewegungskoordinaten aufgerufen. Der JDWP-Test las
weder Sitzungstokens noch Gesundheits- oder Profildaten.

## Empfohlene Umsetzung

1. Eigenen, begrenzten ADB-Client in die App übernehmen: ausschließlich
   Loopback, kurze Verbindungen, Zeitlimits und geschlossene Aktionsliste.
   Kein neuer Server und keine allgemeine Fern-Shell im Overlay.
2. Den bereits vorhandenen, rein lesenden Profil-Reader nach Java übertragen.
   Der Zugriff auf dessen Transport ist nachgewiesen; der aktuelle Probe-Test
   bestätigt noch nicht die vollständige lokale Profilzuordnung.
3. Vor jeder Gewichtsänderung frisches natives Profil und sichtbare
   Speediance-Gewichtsansicht über die eigene Bedienungshilfe prüfen.
   Last muss eindeutig ausgeschaltet sein. Erwarteten Wert, sichtbares Ziel,
   Fokus und Aktualität wie im Rechneradapter validieren.
4. Den eigenen Eingabehelfer in eine vom App-Update verwaltete lokale
   Bereitstellung aufnehmen. Ein privates App-Verzeichnis ist für UID 2000
   nicht ohne Weiteres lesbar; die Bereitstellung muss explizit geprüft werden.
   Keine Familien-/Elternschlüssel ins gemeinsam lesbare Helferverzeichnis kopieren.
5. Lokale Befehle serialisieren, vor Ausführung dauerhaft als begonnen
   markieren und danach Gewicht/Lastzustand erneut lesen. Unterbrochene oder
   unbestätigte physische Eingaben nicht automatisch wiederholen.
6. Drehzustand vor einer Änderung dauerhaft lokal sichern. Die geprüfte
   Kombination aus `user-rotation` und `fixed-to-user-rotation` benutzen und
   nach tatsächlicher Rotation verifizieren; Fehler müssen zurückstellen.
7. Lokalen Start nach Neustart gesondert testen. Der bestehende
   `persist.adb.tcp.port=5555` ist ein guter Hinweis, ersetzt diesen Test aber
   nicht. Bei nicht erreichbarem oder künftig autorisierungspflichtigem ADB
   klar abbrechen. Keine stillen Root-/Konfigurations-Fallbacks.

Die bisherige 0.13.2-App besitzt keine Internetberechtigung. Für einen TCP-Client
zu Loopback wäre diese Android-Berechtigung erforderlich; die Sprachverarbeitung
kann trotzdem vollständig lokal bleiben. Die vorhandene ChatGPT-Planung,
Kalenderübernahme und Spotify-Kontozuordnung sind eigenständige Rechnerwege
und werden durch diese Prüfung nicht automatisch rechnerunabhängig.

## Reproduzierbarer begrenzter Test

`scripts/build-local-adapter-probe.py` baut ausschließlich eine separate
Test-APK. `tests/LocalAdapterProbe.java` enthält den vollständigen Probe-Code.
Die produktive APK und ihre Berechtigungen bleiben unverändert.

Nach Installation der Test-APK kann der ausschließlich lesende Test über
`am instrument -w -e mode read de.monstercompanion.localprobe/.LocalAdapterProbe`
gestartet werden. Optionales `mode=rotation` verlangt die geprüfte normale
Portrait-Ausgangslage und stellt im `finally` sämtliche Dreheinstellungen
wieder her. Beide Modi warten zunächst acht Sekunden und enden danach selbst.
Keine beliebigen Shellkommandos oder Eingabekoordinaten können über Argumente
übergeben werden. Ein Fehler oder eine erforderliche ADB-Autorisierung führt
zum Abbruch. Es handelt sich nicht um den dauerhaft laufenden Produktadapter.

Private Nachweise liegen unter `diagnostics/local-adapter/`; die Probe-App
wird nach Abschluss deinstalliert. Rohdaten und Test-APKs gehören nicht ins Git.
