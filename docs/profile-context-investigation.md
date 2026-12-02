# Speediance-Profile und profilbezogene Lesedaten – Gerätetest 3.14.01

## Ergebnis

**Vier unterschiedliche Speediance-Konten konnten ohne Root anhand echter `appUserId`-Kennungen zugeordnet werden.** Der Profilcache enthält zusätzlich `serverType`; die Kombination `(serverType, appUserId)` ist unser vorgeschlagener Herstellerschlüssel, nicht der Anzeigename oder die veränderliche E-Mail-Adresse.

Die aktive Profilzuordnung wurde praktisch verglichen: Beim normalen Wechsel zwischen zwei gespeicherten Erwachsenenkonten wechselte auch `HealthUserInfo.appUserId` passend zum sichtbaren Benutzer. Anschließend wurde das Ausgangskonto wiederhergestellt und dessen ursprüngliche Kennung erneut gelesen. Für das erste Konto stimmt außerdem die vollständig sichtbare E-Mail-Adresse der Kontoverwaltung mit dem Gesundheitsprofilcache überein. Kinderkonten wurden für diesen Vergleich nicht aktiviert.

**Aktualisierung: `Invalid appid` ist behoben.** Der [eigene API-Reader](speediance-api-read.md) hat inzwischen alle vier Konten serverseitig anhand passender IDs bestätigt, den vollständigen zurückgegebenen Übungskatalog samt Blacklist-Flags und die Rohzustände von jeweils 16 Muskelgruppen gelesen. Die Verletzungsquellen sind inzwischen [je Konto gelesen](injury-management-api-investigation.md). Die Aktualität der Muskelzustände bleibt offen; ihre Code-Bedeutung ist [rekonstruiert](muscle-status-semantics.md). Fehlende Daten dürfen weder als leere Ausschlussliste noch als vollständig erholte Muskeln an die Planung weitergegeben werden. Die folgenden älteren API-Proben sind als Untersuchungsgeschichte dokumentiert.

| Bereich | Tatsächlich bestätigt | Grenze |
|---|---|---|
| Konten | Vier unterschiedliche `appUserId`-Werte, jeweils mit `serverType` | Nur lokal gespeicherte Konten; keine globale Kontensuche |
| Aktiver Benutzer | ID folgt dem getesteten Erwachsenen-Profilwechsel und dem Rückwechsel | Cache ist kein atomarer Live-Kontext für spätere Schreibaktionen |
| Kontoverwaltung | Vollständige E-Mail-Adresse des ersten aktiven Kontos lesbar | E-Mail kann sich ändern; nicht unser dauerhafter Primärschlüssel |
| Blacklist | Alle Seiten des aktuellen Katalogs samt `isPreferenceBlacklist` für alle vier Konten gelesen | Verborgene/entfernte Übungen und positiver UI-Abgleich nicht geprüft |
| Einschränkungen | Muskel-/Körperausschlüsse und Beschwerdezusammenfassung für vier Konten gelesen | Kein vollständiges medizinisches Profil; Verarbeitungsflags noch nicht vollständig zugeordnet |
| Muskelfrische | Je Konto 16 Muskelzustände mit Katalog-Namen als undatierter Snapshot gelesen | Codedeutung rekonstruiert; Messaktualität ungeklärt, Zusammenfassung kann fehlen |
| Konten-API | EU-Host mit korrektem Clientvertrag: `code=0`, ID-Abgleich für alle vier Konten | Noch Host-Prototyp mit bestehendem ADB-/JDWP-Sitzungsstart |

## Eigener rootfreier Leseweg

Die aktuelle Hersteller-/Entwicklungsfirmware bietet den bereits vertrauten Speediance-JDWP-Endpunkt über ADB an. Das neue Werkzeug folgt ausschließlich bekannten Framework-Referenzen:

```text
ContextImpl.sSharedPrefsCache
  → com.speediance.faraday
  → FlutterSharedPreferences.xml
  → geladene mMap
  → flutter.users / flutter.HealthUserInfo
```

Zusätzlich werden nur die nicht geheimen Konfigurationsschlüssel `flutter.urlType` und `flutter.healthUrlType` gelesen. Die beobachtete Regionskennung lautet `10`; daraus allein wird noch keine verifizierte Zuordnung zu einem HTTP-Host abgeleitet.

Das Werkzeug verwendet den bestehenden ADB-Shell-Zugang mit UID 2000, schaltet Root oder Debugging nicht ein und ruft keine Hersteller-/VM-Methoden auf. Es erzeugt keine VM-Objekte, hält keine Threads an, schreibt keine Felder und erstellt keinen Heap-Dump. Seine temporäre ADB-Weiterleitung wird anschließend entfernt. Der bisherige, enger auf Metadaten begrenzte native Diagnoseprobe bleibt unverändert.

Wichtig für die spätere Architektur: Das ist ein **hostseitiger, an den vorhandenen ADB-/Debug-Zugang gebundener Prototyp**. Eine normale Overlay-App erhält dadurch keinen direkten Zugriff auf die privaten Daten der Hersteller-App. Unterstützung nach Firmwareänderungen oder auf anderen Android-Produktionsgeräten ist nicht belegt. Ein gewöhnlicher eigener Kontenadapter mit regulärer Anmeldung bleibt der bevorzugte Weg, um diese Debug-Abhängigkeit später zu vermeiden.

## Datenschutz und Export

`flutter.users` ist ein serialisierter Herstellerdatensatz, der auch Sitzungsfelder enthalten kann. Er muss für die Projektion im Arbeitsspeicher decodiert werden. Der veröffentlichte Reader exportiert daraus ausschließlich:

- `appUserId`
- `serverType`, falls im Datensatz vorhanden
- `username`
- `email`

Andere persönliche Angaben, Gesundheitswerte, verschachtelte Medaillen-/Mitgliedsdaten und Zugangsdaten werden verworfen. Direkte Preferences wie `flutter.token`, `flutter.lastToken` oder `flutter.healthToken` gehören nicht zur Leseauswahl. Der Reader druckt nur Feldschemata, Prüfergebnisse und technische Metadaten, keine Identitätswerte. Ein optionaler Identitätsexport erfolgt in eine lokale Datei mit Modus 0600; bestehende Dateirechte werden ebenfalls auf 0600 gesetzt. Keine Namen, E-Mail-Adressen, IDs, Tokens oder Roh-Snapshots gehören ins öffentliche Repository.

Die anfängliche gesonderte, begrenzte API-Probe verwendete die bestehende Sitzung des ersten Erwachsenenkontos nur im Speicher für eine lesende Anfrage. Es gab keine zusätzliche Passwortanmeldung und keine Weiterleitung von Autorisierungsheadern auf andere Hosts. Sitzungsdaten wurden nicht gespeichert oder veröffentlicht. Die Probe ist kein Bestandteil des veröffentlichten Cache-Readers.

## API- und UI-Befunde für die übrigen Daten

Aus längenpräfix-geprüften Pfadstrings der installierten `libapp.so` stammen unter anderem:

| Pfadkandidat | Vermuteter Bezug, noch kein verifizierter API-Vertrag |
|---|---|
| `/app/userinfo/info` | Kontoinformation |
| `/app/userPreference` | Benutzervoreinstellungen |
| `/app/actionPreference/preference` | Bewegungspräferenzen |
| `/mobile/userHealth/recovery/detailByDate` | Datumsbezogene Erholungsdaten |
| `/app/userDataStat/trainingMuscle` | Muskelbezogene Trainingsstatistik, nicht automatisch Frische |
| `/app/userDataStat/trainingMuscleDetail` | Detailstatistik, nicht automatisch Frische |

Herstellerbezeichner `isBlacklisted`, `isPreferenceBlacklist`, `isInjuryLimit`, `CourseActionRestrictionTags`, `muscleLoadStatus`, `muscleLoadStatusTime` und `MuscleStatusSummary` sind ebenfalls vorhanden. Statische Namen beweisen weder die Parameter noch Aktualität oder erfolgreiche Antwort einer externen API.

Die **anfängliche, inzwischen überholte** eng begrenzte HTTP-Probe `GET https://euapi.speediance.com/api/app/userinfo/info` erhielt HTTP 200, aber ausschließlich `code=1002` und `message=Invalid appid`. Der Account wurde durch diese Antwort **nicht** serverseitig bestätigt. Getestet wurde ein bekannter Hostkandidat; weder die korrekte Clientkennung noch der vollständige Header-/Regionsvertrag sind damit rekonstruiert. Die identische Anfrage wurde einmal zur Erfassung der bereinigten Fehlermeldung wiederholt. Weitere authentifizierte Datenpfade wurden in dieser ersten Probe nicht ausprobiert; die anschließend erfolgreiche Untersuchung steht im [API-Bericht](speediance-api-read.md). Es wurde keine Clientkennung geraten, keine fremde App-Komponente verwendet und keine Passwortanmeldung ausgelöst.

Zur Einordnung wurden öffentlich verfügbare Implementierungen nur als Referenz gelesen, nicht installiert oder eingebunden: [älterer unabhängiger API-Client](https://github.com/hbui3/UnofficialSpeedianceWorkoutManager/blob/main/api_client.py). Dessen Projekt weist selbst auf Änderungen an der API-Infrastruktur hin. Das ersetzt keine aktuelle Herstellerdokumentation oder eine erfolgreiche Antwort auf unserem Gerät.

Auf dem Gym wurden zusätzlich diese Ansichten rein lesend geprüft:

- Profilmenü → persönliches Zentrum → Zahnrad → Kontoverwaltung: E-Mail sichtbar, keine explizite `appUserId`-Beschriftung.
- Persönliches Profil und Trainingseinstellungen: keine vollständige Blacklist bzw. Verletzungsliste gefunden.
- Erholung → „Mehr anzeigen“: QR-Verweis auf die mobile Speediance-App ab Version 4.18.00, keine Einzelmuskelwerte in der Accessibility-Ansicht.
- Übungssammlung → Übungsdetail → Bizeps-/Verbotssymbol: nach Nutzerklärung die Bestätigungsabfrage gelesen. Der Text beschreibt, dass blockierte Übungen bei zukünftigen Planvorschlägen nicht empfohlen werden. Mit „Später“ geschlossen; **keine Blockierung bestätigt**. Eine vollständige Präferenzliste bietet dieser Dialog nicht.

Damit ist ein pauschales Auslesen aller Daten nur aus den bisher geprüften Gym-Bedienelementen nicht nachgewiesen. Der anschließend rekonstruierte API-Lesevertrag ergänzt diese UI-Befunde; der mobile Verletzungsdatenzugang ist inzwischen gesondert bestätigt. Zusätzliche Kontopasswörter allein erklären oder beheben den Fehler `Invalid appid` nicht.

## Reproduzieren und nächste Schritte

```sh
python3 scripts/probe-profile-cache.py --serial DEVICE:PORT
python3 scripts/probe-profile-cache.py --serial DEVICE:PORT \
  --private-output diagnostics/profiles/identities.json
python3 -m unittest discover -s tests -p test_profile_cache.py -v
```

Die neun neuen Tests prüfen die Beschränkung auf echte Kontoobjekte, das Entfernen von Zugangsdaten und Gesundheitsdaten, das Ausblenden von Werten im Schema, Größenlimits, regionale ID-Namensräume, doppelte/fehlende Zuordnungen, nicht passende Gesundheitsprofil-IDs und die Ablehnung von Schreib-, Ausführungs-, Suspend- und Heap-Scan-Befehlen vor dem Senden. Die fünf bestehenden JDWP-Tests bestehen ebenfalls.

Für die weitere Umsetzung:

1. Companion-Profile dauerhaft an `(serverType, appUserId)` binden; Anzeigenamen nur für die Oberfläche verwenden. Eine Namensänderung darf keine neue Planbibliothek erzeugen. Das Verhalten bei Kontolöschung, Servermigration oder E-Mail-Änderung ist noch nicht praktisch geprüft.
2. Vor künftigen schreibenden Planaktionen den aktiven Gerätekontext frisch prüfen. `HealthUserInfo` ist ein Cache und darf nicht still als aktueller Benutzer einer beliebigen Oberfläche angenommen werden. Der Reader meldet deshalb ausdrücklich `live_ui_verified_by_probe=false`.
3. Den nun bestätigten API-Reader mit regulärem Sitzungsmanagement weiterentwickeln; Aktualität der Muskelzustände und übrige Beschwerde-Verarbeitungszustände verifizieren; Muskelcodes und die zwei Verletzungsquellen sind rekonstruiert. Blacklist-Flags und Muskel-Rohzustände sind inzwischen lesbar, automatische Planungsfreigabe bleibt geschlossen.
4. Jede Datenquelle getrennt mit `available`, `unknown` oder `error` behandeln. Fehlende Daten nicht durch leere Listen ersetzen und persönliche Beschränkungen nicht zwischen Familienprofilen übernehmen.

Kein Training, keine Last und keine Blockierung wurde durch die Untersuchung betätigt. Das Ausgangskonto wurde nach dem Vergleich wiederhergestellt. Der neue API-Reader exportiert optional lokale Profilkontexte. Eine produktive Befüllung der Familien-/MCP-Profile mit verifizierten Einschränkungs- und interpretierten Muskelwerten ist noch nicht erfolgt.
