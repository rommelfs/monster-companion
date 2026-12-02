# Eigener profilbezogener API-Reader – Speediance 3.14.01

## Ergebnis des Gerätetests am 01.12.2026

`Invalid appid` ist behoben. Der eigene hostseitige Reader hat für alle vier lokal gespeicherten Familienkonten zunächst die Konten-API erfolgreich gelesen und deren `appUserId` mit der ausgewählten Sitzung verglichen. Anschließend wurden pro Konto alle 1.076 zurückgegebenen Katalogübungen mit ihren Blacklist-Flags und die Hersteller-Statuscodes von 16 Muskelgruppen gelesen. Alle Muskelkennungen ließen sich über den Katalog einem Namen zuordnen.

Die Kombination `(serverType, appUserId)` trennt die Daten. Andere Sitzungen werden nicht als Ersatz verwendet. Die Untersuchung verwendete ausschließlich GET-Anfragen nach ausdrücklicher Freigabe der vorhandenen Sitzungen für alle vier Konten. Keine zusätzliche Anmeldung, Root-Aktivierung, Firmwareänderung, Präferenzänderung oder Trainingsaktion war erforderlich.

**Körperausschlüsse und Beschwerdezusammenfassung sind inzwischen ebenfalls je Konto lesbar.** Der [mobile Leseweg](injury-management-api-investigation.md) ist aus dem signaturgeprüften Client 4.25.01 rekonstruiert und für alle vier Konten erfolgreich getestet. Die Muskelcode-Bedeutung ist [rekonstruiert](muscle-status-semantics.md), ihre Aktualität bleibt unbekannt. Verarbeitungssignale des Beschwerdebereichs sind noch nicht vollständig zugeordnet. `planning_ready` des Readers bleibt `false`; die getrennte [Familienauswahl](family-training-planner.md) prüft nun jede erforderliche Quelle, Beschwerdeprüfung und Planfreigabe selbst.

## Ursache und behobener Clientvertrag

Der erste Kontentest hatte den Host erreicht, aber nicht den gültigen Client-/Signaturvertrag verwendet. Ein vorhandener Kontotoken allein genügt nicht. Der öffentlich ausgelieferte [Speediance-Mitgliederclient](https://eurvip.speediance.com/memberWeb) enthält den nötigen Requestaufbau in seinem [Konfigurationschunk](https://eurvip.speediance.com/memberWeb/static/js/0.a4d10f71337af6c5ee4e.js).

Unser Reader lädt dieses öffentliche Asset vor dem Lesen von Sitzungen in den Arbeitsspeicher und akzeptiert ausschließlich den geprüften SHA-256:

```text
73802b51d956b64a39c0c4802e71544fb346c85ef3247241a1d57bfb76bf1c74
```

Die Anfrage verwendet Clientkennung, Clientversion, Zeitstempel, Nonce und die im Herstellerclient beschriebene Signatur. Signaturmaterial ist nicht im Repository enthalten und wird nicht auf Platte geschrieben. Ändert sich das Asset, bricht der Reader ab, bis der neue Vertrag geprüft wurde. Die Integritätsprüfung ersetzt keine offizielle API-Zusage des Herstellers.

Für die beobachtete Region `serverType=10` ist `https://euapi.speediance.com/api` praktisch bestätigt. Andere Regionen werden abgelehnt. Der Mitglieder-Webhost beantwortet zwar Kontenabfragen, leitet aber nicht alle Gesundheitsrouten weiter. Die datumsbezogene Erholungszusammenfassung verwendet `dateStr` und den Kontokontext mit `App_user_id`. Der Einzelmuskel-Detailpfad hat dagegen keinen belegten Datumsparameter; eine spätere Kontrollprobe und der native Request bestätigten, dass das zuvor mitgegebene `dateStr` dort kein historischer Zeitnachweis war.

## Bestätigte reine Leseverträge

| GET-Pfad unter `/api` | Parameter | Verwendete Daten |
|---|---|---|
| `/app/userinfo/info` | keine | Nur `data.appUserId` zum Abgleich mit der gewählten Sitzung |
| `/app/actionLibraryGroup/page` | `pageNo`, `pageSize` | Übungs-ID, Titel, `isPreferenceBlacklist`, Muskelkonfigurationen |
| `/mobile/muscleLoad/detail` | keine; undatierter Snapshot | `trainingPartId2`, `muscleGroupConfigId`, `muscleLoadStatus` |
| `/mobile/userHealth/recovery/detailByDate` | `dateStr=YYYY-MM-DD` | Ausschließlich `muscleLoadResp`; HRV-, Schlaf- und andere Daten werden verworfen |
| `/app/userInjuryMuscleLimit/list` | keine | Muskelkonfigurations-IDs, Namen und explizite `selected`-Flags |
| `/app/userInjuryMuscleLimit/getInjuryHistoryText` | keine | Beschwerdezusammenfassung, Statusfelder und deren Aktualisierungszeitpunkt |

Die Katalogpaginierung benötigt tatsächlich **`pageNo`**, nicht `page`, `pageNum`, `current` oder `pageIndex`. Falsche Schlüssel können still die erste Seite erneut liefern. Der Adapter fordert Seiten von maximal 200 Einträgen an und kontrolliert zurückgegebene Seitennummer, konstante Gesamtzahl, eindeutige IDs und vollständige Abdeckung. Der ursprüngliche Lauf ohne Verletzungsquellen benötigte neun Anfragen pro Konto. Der vollständige Kontext benötigt jetzt elf: Identität, sechs Katalogseiten, zwei Verletzungsquellen und zwei Muskelabfragen. Der reine Verletzungsmodus benötigt neun.

Blacklist-Flags sind im beobachteten Vertrag numerische Werte `0`/`1`. Der Adapter akzeptiert außerdem echte boolesche Werte, verweigert aber fehlende oder unbekannte Werte. „Vollständig“ gilt ausschließlich für den vom Server zurückgegebenen Katalog. Verborgene oder entfernte Übungen werden damit nicht unabhängig erfasst. Eine absichtlich neu blockierte Übung wurde für den Vergleich nicht angelegt; ein positiver UI-/API-Abgleich steht deshalb aus.

Muskel-Namen werden über `configId` der Katalog-Muskelgruppen mit `muscleGroupConfigId` der Gesundheitsantwort verbunden, nicht über die separate Muskelgruppen-`id`. Die Rohcodes bleiben erhalten und werden jetzt anhand der nativen Zahlenvergleiche und DE-/EN-Beschriftungen interpretiert: 1 inaktiv, 2 Inaktivitätswarnung, 3 bereit, 4 Erholung, 5 Überlastung. Das interne `optimal` bei Code 4 ist kein Trainingsfreigabesignal. `fetched_at` ist eine Abrufzeit; das angefragte Datum gilt ausschließlich für die getrennte Erholungszusammenfassung (`requested_summary_date`/`summary_requested_date`). Ein herstellerseitiger Aktualisierungszeitpunkt pro Muskel fehlt (`source_updated_at=null`, `as_of=null`, `freshness_status=unknown`). Die Antwort allein beweist keine aktuelle physiologische Messung oder vorhandene Trainingshistorie. Details stehen im [vertieften Befund](muscle-status-semantics.md).

Die Erholungszusammenfassung kann ein leeres Objekt sein. Das wird als `summary_status=unknown` und `summary=null` ausgegeben, nicht als voller Erholungswert. Vorhandene Zusammenfassungen werden mit der Anzahl der Einzelmuskel-Einträge verglichen; widersprüchliche Daten bleiben ein Fehler.

## Einschränkungen und Grenzen

Die installierte App enthält unter anderem `isInjuryLimit`, `CourseActionRestrictionTags` und Beschriftungen zur Verletzungsverwaltung. Diese Symbole belegen noch keinen externen Datenvertrag. Die früher untersuchten Konten-, Übungs-, Körperdaten- und Einstellungsantworten waren hierfür nicht ausreichend. Die neu belegten mobilen Verletzungsrouten ergänzen nun den Auswahlkatalog und die Beschwerdezusammenfassung, kein vollständiges medizinisches Profil. `isViolation` wird ausdrücklich nicht als Verletzungssperre interpretiert; seine fachliche Bedeutung ist ungeklärt.

`/app/userPreference` liefert allgemeine Gerätevoreinstellungen, keine vollständigen Bewegungsausschlüsse. GET auf `/app/actionPreference/preference` und `/app/userActionLibraryGroupConfig` wurde als nicht unterstützte Methode abgelehnt. Es wurden dort keine schreibenden Methoden ausprobiert. Diese Pfade gehören nicht zur Allowlist des veröffentlichten Readers.

Der API-Adapter bleibt hostseitig; der [lokale Familienplaner](family-training-planner.md) synchronisiert seine Projektionen und exportiert eine lesende Android-Ansicht. Der Sitzungsstart nutzt den vorhandenen rootfreien ADB-/JDWP-Zugang dieser Firmware. Ohne diesen Zugang oder nach einer Herstelleränderung kann dieser Startweg entfallen. Eine reguläre, dauerhaft unterstützte Anmeldung und Aktualisierung von Sitzungen ist noch offen. Die Overlay-App hat weiterhin keine Internetberechtigung; ihre neue Familienansicht erhält ausschließlich bereinigte, begrenzt gültige Ansichten vom Rechner. Der neue Modus `--injuries-only` liest ausschließlich die Verletzungsquellen samt Katalogzuordnung; `--probe-injuries` exportiert nur wertfreie Antwortschemata. Für beide wird kein `--date` verwendet.

## Datenschutz und Nutzung

`scripts/probe-profile-cache.py` bleibt der bisherige, von Zugangsdaten bereinigte Identitätsreader. Das neue `scripts/speediance_api.py` liest Sitzungen separat und nur mit explizitem `--use-device-sessions`. Tokens werden ausschließlich im RAM verwendet und weder ausgegeben noch gespeichert. Pro Kontositzung wird vor Nutzdaten die ID überprüft. Es gibt keine Kontosuche, keine Schreibmethode und keine Weiterleitung von Autorisierungsheadern bei HTTP-Redirects.

Ohne `--output-dir` werden nur Prüfergebnisse und Zähler ausgegeben. Ein optionaler lokaler Export enthält ausschließlich den projizierten Profilkontext, niemals Tokens oder rohe Kontenantworten. Die Dateien werden auf Modus 0600 gesetzt. Sie sind persönliche Gesundheits-/Präferenzdaten und gehören in den ignorierten Diagnoseordner, nicht ins öffentliche Repository. Gehashte Dateinamen anonymisieren den darin enthaltenen Kontext nicht.

```sh
python3 scripts/speediance_api.py --serial DEVICE:PORT \
  --use-device-sessions --all-profiles --date YYYY-MM-DD \
  --output-dir diagnostics/api-client/contexts

python3 -m unittest discover -s tests -p test_speediance_api.py
```

Ohne `--all-profiles` wird nur die im Gesundheitsprofilcache identifizierte Sitzung gelesen. Dieser Cache ersetzt keine frische Prüfung des aktiven Gerätekontexts vor späteren Schreibaktionen. Eine interaktive Freigabe oder Planübertragung implementiert dieses Werkzeug nicht.

Die Tests prüfen unter anderem Kontoabgleich vor Datenabruf, GET-/Pfadbegrenzung, fehlende Weiterleitung von Tokens, Signaturformat, vollständige Pagination, doppelte Seiten, strikte Blacklist-Flags, fehlende oder widersprüchliche Muskelzusammenfassungen und die gesperrte Planungsfreigabe bei unbekannten Einschränkungen. Alle Testdaten sind künstlich.

## Minimale Katalogprojektion für den Familienplaner

`ProfileApi.context(day, include_catalog=True)` ergänzt die Übungskennung, den Titel und die `configId`-Listen für Haupt-/Nebenmuskeln. Fehlende oder ungültige Zuordnungen erhalten `metadata_complete=false`. Herstellergewichte, Trainingshistorie und weitere Katalogfelder werden nicht übernommen. Der Standardaufruf exportiert den Katalog weiterhin nicht.


## Kalender-Leseprüfung vorbereitet

Der strikt lesende Adapter kennt jetzt zusätzlich die statisch belegten v4-Monats- und Tageskalender-Aufrufe der installierten Gym-Version. Ein eigener Probe wählt ein explizit gebundenes Konto und bestätigt es vor beiden GETs. Monats- und Tages-GETs wurden unter einer exakt bestätigten Kontositzung erfolgreich live geprüft; die gelesenen Antworten enthalten keine Einträge. Reservierungs- und Abschlusswerte bleiben deshalb noch ungeprüft. Alle Schreibpfade bleiben außerhalb der Allowlist. Details und genaue Grenzen stehen in der [Kalenderuntersuchung](speediance-calendar.md).
