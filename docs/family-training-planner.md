# Familienprofile und eingeschränkte Trainingsauswahl

## Implementierter Stand: 0.7.0

Der eigene Host-Adapter bindet Familienprofile dauerhaft an `(serverType, appUserId)`. Namen dienen nur der Anzeige. Die vier vorhandenen Konten wurden getrennt synchronisiert; persönliche Kennungen und Gesundheitsdaten bleiben außerhalb des Repositorys. Die Android-App zeigt über „Familientraining“ die Auswahl dieser Profile und einen [PIN-geschützten Elternmodus](parent-mode.md).

`scripts/family_planner.py` speichert Profile, Wünsche, zusätzliche Ausschlüsse, Beschwerdeprüfungen und unveränderliche Planversionen in einer privaten SQLite-Datenbank. Ein Neustart oder App-Update entfernt keine Freigaben. Der Datenbestand liegt auf dem verbundenen Rechner; die Android-App erhält eine begrenzte Planansicht mit einer ausdrücklich gekoppelten lokalen Freigabestelle für Kinderpläne.

## Regeln für Vorschläge

- Speediance-Bewegungsblacklist und ausgeschlossene Muskelkonfigurationen werden pro Konto übernommen. Zusätzliche Companion-Ausschlüsse kommen hinzu; Wünsche können Herstellerverbote nicht aufheben.
- Ein ausgeschlossener Muskel sperrt Übungen, die ihn als Haupt- **oder Nebenmuskel** ausweisen. Fehlende Muskelmetadaten gelten nicht als passende Übung. Diese Filterung hängt von den Herstellerangaben ab und beweist keine vollständige biomechanische Entlastung.
- Nichtleere Beschwerdetexte sperren automatische Vorschläge bis zur ausdrücklichen Prüfung durch den Kontoinhaber. Dieser übersetzt sie in konkrete zusätzliche Ausschlüsse oder wählt ausschließlich manuell geprüfte Pläne. Der Text wird nicht als Programm- oder Freigabeanweisung behandelt.
- Eine neue Beschwerdezusammenfassung oder ein geänderter zugehöriger Zeit-/Verarbeitungsstatus erfordert eine neue Prüfung. Unbekannte bzw. fehlende Quellen werden nicht zu leeren Ausschlusslisten.
- Nur der bisher belegte Beschwerdestatus `showInjury=1`, `updateSuccess=true` wird akzeptiert. Andere Verarbeitungssignale bleiben gesperrt.
- Nach 24 Stunden werden Quellen erneut benötigt. Diese Frist ist eine technische Cachegrenze, keine medizinische Aktualitätszusage. Eine fehlerhafte zukünftige Abrufzeit blockiert ebenfalls.
- Der Einzelmuskel-Snapshot hat weiterhin keinen belegten Messzeitpunkt. Deshalb bleibt Muskelfrische `unknown` und beeinflusst die Rangfolge nicht.

Dauer und Trainingsart werden als getrennte Profilwünsche gespeichert. Bereits freigegebene passende Pläne werden danach sortiert. Neue Übungskandidaten lassen sich nach Push/Pull/Legs filtern; das erzeugt noch keinen vollständigen Trainingsplan und wählt keine Trainingslast.

## Elternfreigaben und dauerhafte Bibliothek

Kinderprofile erhalten bei jedem neuen Plan und jeder Änderung den Zustand `pending_parent`. In ihrer Trainingsauswahl erscheinen ausschließlich freigegebene, weiterhin passende Versionen. Auch ein zweites Erwachsenenprofil kann die Freigabe nicht allein durch die Angabe eines Namens oder einer Rolle übernehmen. Am Gerät ist die eigene Eltern-PIN erforderlich.

Die Berechtigung liegt in einer privaten Datei auf dem Rechner des Kontoinhabers. Die Datenbank speichert davon nur den Hash. Jede Freigabe bindet die konkret geprüfte Planversion und die aktuellen Einschränkungen über zwei SHA-256-Werte. Ändert sich einer davon, muss erneut geprüft werden. Keine Synchronisation, Vorschlagsabfrage oder Geräteübertragung erteilt eine Freigabe.

Bereits freigegebene Versionen werden nicht überschrieben. Während eine Änderung auf Freigabe wartet, bleibt die bisherige passende Version auswählbar. Neue Ausschlüsse können ihre Auswahl verhindern; der gespeicherte Plan und die frühere Freigabe bleiben erhalten. Konflikte sind in `library` und `plan` lesbar. Ein für eine neue Beschwerde manuell zu prüfender Plan benötigt eine neue Version und Freigabe.

Kindernamen beginnen standardmäßig mit „Abenteuer-Runde“, Erwachsenennamen beschreiben Art und Dauer. Namen sind ausdrücklich anpassbar; die stabile Plan- und Profilzuordnung bleibt erhalten. Der Elternmodus ist keine hardwareseitige Kindersicherung.

## Lokaler Ablauf

Alle Befehle laufen aus dem Repository. Dateien unter `diagnostics/` sind ignoriert und privat. Für `bootstrap` ist eine lokale JSON-Datei mit expliziten Konto-Zuordnungen erforderlich:

```json
{"profiles":[
  {"server_type":10,"app_user_id":101,"display_name":"Elternteil","role":"adult","owner":true},
  {"server_type":10,"app_user_id":201,"display_name":"Kind","role":"child","age":9}
]}
```

Die Kennungen hier sind künstlich. Die echte Zuordnung muss vor der Initialisierung geprüft werden. Ein Rollenwechsel oder Austausch des Freigabeinhabers wird nicht automatisch vorgenommen.

```sh
python3 scripts/family_planner.py bootstrap diagnostics/family/bindings.json \
  --new-owner-key diagnostics/family/owner.key
python3 scripts/family_planner.py sync --serial DEVICE:PORT \
  --date YYYY-MM-DD --use-device-sessions
python3 scripts/family_planner.py profiles
python3 scripts/family_planner.py context PROFILE_ID
python3 scripts/family_planner.py suggest PROFILE_ID
python3 scripts/family_planner.py library PROFILE_ID
```

Der Sync nutzt den [eigenen GET-Reader](speediance-api-read.md), verifiziert jedes Konto und speichert keine Sitzungstokens. Die bestehende Freigabe zum RAM-Lesen vorhandener Sitzungen ist Voraussetzung für diesen Zugang. Fehlende Konten werden nicht durch andere Sitzungen ersetzt.

Zusätzliche Wünsche lassen sich über `preferences PROFILE_ID DATEI --owner-key diagnostics/family/owner.key` setzen. Die Datei enthält ausschließlich `kind`, `duration_minutes`, `excluded_muscle_ids` und/oder `excluded_movement_ids`. Teiländerungen erhalten andere Wünsche.

Bei `complaint_review_required` liest der Kontoinhaber den lokalen Kontext und prüft dessen `complaint_hash`. `review-complaint` verlangt diesen Hash, einen dokumentierten Entscheid und den privaten Schlüssel. `structured_exclusions` benötigt konkrete `--exclude-muscle`/`--exclude-movement`-Kennungen; `manual_plans_only` schaltet automatische Übungskandidaten vollständig ab. Es gibt keinen pauschalen „Beschwerden ignorieren“-Schalter.

Für einen Kinderentwurf ist die Kandidatenabfrage nur mit `suggest PROFILE_ID --prepare-child-draft --owner-key diagnostics/family/owner.key` möglich. Sie genehmigt keinen Plan. Ein expliziter Entwurf enthält beispielsweise:

```json
{"name":"Abenteuer-Runde","kind":"pull","duration_minutes":20,
 "exercises":[{"movement_id":123,"sets":2,"repetitions":6}]}
```

Auch diese Übungskennung ist nur ein Platzhalter. Sätze, Wiederholungen und optionale Lasten kommen aus dem bewusst erstellten Entwurf; sie werden nicht aus Kataloggewichten abgeleitet.

```sh
python3 scripts/family_planner.py draft PROFILE_ID diagnostics/family/draft.json
python3 scripts/family_planner.py plan PROFILE_ID PLAN_ID VERSION
# Erst nach ausdrücklicher Prüfung dieser Version und der aktuellen Einschränkungen:
python3 scripts/family_planner.py approve PROFILE_ID PLAN_ID VERSION \
  --plan-sha256 GEPRUEFTER_INHALTSHASH --constraints-sha256 GEPRUEFTER_KONTEXTHASH \
  --owner-key diagnostics/family/owner.key
```

Der bisherige Freigabeschlüssel, Hersteller-Kontokennungen und die Datenbank werden nicht an Android übertragen oder veröffentlicht. Separate authentifizierte Eltern-Prüfunterlagen enthalten inzwischen Kinderentwürfe und deren Beschwerdehinweise; nach dem Import liegen sie im privaten App-Speicher. Die normale Familienansicht enthält diese Entwürfe und Beschwerden nicht. Der Zugriff auf den privaten Schlüssel ist die lokale Berechtigungsgrenze; es gibt noch keinen öffentlich erreichbaren Freigabedienst.

## Android-Ansicht und Übertragung

```sh
python3 scripts/family_planner.py export-device diagnostics/family/family-profiles.json
adb -s DEVICE:PORT shell mkdir -p /sdcard/Android/data/de.monstercompanion.app/files
adb -s DEVICE:PORT push diagnostics/family/family-profiles.json \
  /sdcard/Android/data/de.monstercompanion.app/files/family-profiles.json.incoming
adb -s DEVICE:PORT shell mv \
  /sdcard/Android/data/de.monstercompanion.app/files/family-profiles.json.incoming \
  /sdcard/Android/data/de.monstercompanion.app/files/family-profiles.json
```

Danach „Familientraining“ in der Einrichtung oder im Detailmenü des Overlays öffnen. Die öffentliche Familienkopie enthält Anzeigenamen, lokale Profilkennungen, Einschränkungshashes, passende freigegebene Pläne und Übungsideen für Erwachsene. Kinder erhalten keine ungeprüften Entwürfe oder neuen Übungsvorschläge. Beschwerdetexte und Rohkennungen der Herstellerkonten fehlen. Der Ablaufzeitpunkt wird aus dem ursprünglichen Quellenabruf berechnet; erneutes Exportieren verlängert alte Quellen nicht.

Die Profilwahl ist derzeit eine ausdrückliche Companion-Auswahl und wechselt das Herstellerkonto nicht. Die Kinderansicht zeigt Planvorschauen und startet kein Training. Ein [geschützter Eltern-Freigabedialog](parent-mode.md) ist inzwischen implementiert. Allgemeiner Import in Speediance, automatische Synchronisierung ohne Rechner und ein eigener MCP-Dienst sind weiterhin offen. Die [ChatGPT-Anbindung](chatgpt-integration.md) erstellt inzwischen Erwachsenen-Entwürfe nach konkreter Kontoinhaber-Autorisierung; Kinderprofile bleiben lokal. Die vorhandenen Speediance-Vorlagen werden nicht automatisch in die neue lokale Bibliothek importiert.

## Prüfung

Die automatisierten Tests verwenden ausschließlich künstliche Profile und prüfen unter anderem Kontentrennung, Haupt-/Nebenmuskel-Ausschlüsse, Beschwerdeänderungen, Aktualität, unveränderliche Versionen, dauerhaft gespeicherte Freigaben, fehlende Berechtigung, geänderte Freigabehashes und den bereinigten Geräteexport. Der reale Integrationsabgleich prüfte vier getrennte Konten und die Filterung ihrer Kataloge; dabei wurde kein echter Kinderplan erstellt oder freigegeben und keine Herstellerpräferenz verändert.

## Lokale Trainingswünsche

Der [einfache Trainingsdialog](workout-dialog.md) erfasst seit 0.6.0 profilgebundene Erwachsenenwünsche einschließlich Dauer, Aufwärmen, Cool-down, Split, Umbaupräferenz, Pausen und zusätzlichem Freitext. Sie liegen getrennt von Planversionen. Per Kontoinhaber-PIN ausdrücklich autorisierte Erwachsenen-Anfragen können jetzt über die [offizielle ChatGPT-Anbindung](chatgpt-integration.md) in Entwürfe umgewandelt werden. Ältere unsignierte Wünsche starten keine Modellaufrufe. Der bestehende Elternmodus und seine Freigaben werden dadurch nicht umgangen.
