# Eigener API-Leseweg: Injury Management

## Ergebnis am 02.12.2026

Der Leseweg hinter `More → My Library → Injury Management` ist jetzt gefunden und auf unserem Gym Monster ohne Root praktisch geprüft. Beide Quellen antworten für alle vier bestehenden Familienkonten erfolgreich. Der eigene Adapter liest sie getrennt und prüft vorab die Konten-ID über `/app/userinfo/info`.

Ein vom Nutzer gezeigter Körperausschluss und der Aktualisierungszeitpunkt des Beschwerdebereichs wurden positiv mit dem zugehörigen Konto verglichen. Persönliche Ausschlüsse, Texte, Zeitstempel und Kontenkennungen werden nicht in diesem öffentlichen Bericht gespeichert. Ein positiver Echtvergleich eines nichtleeren Beschwerdetexts steht noch aus; die Textprojektion ist zusätzlich mit künstlichen Daten getestet.

| GET-Pfad unter `https://euapi.speediance.com/api` | Parameter | Nutzdaten |
|---|---|---|
| `/app/userInjuryMuscleLimit/list` | keine | Liste mit `muscleConfigId`, `name`, `selected` |
| `/app/userInjuryMuscleLimit/getInjuryHistoryText` | keine | `injuryHistory`, `showInjury`, `timestamp`, `updateSuccess` |

Die bereits rekonstruierte Clientkennung und GET-Signatur funktionieren auch für diese Pfade. Es sind weder eine neue Passwortanmeldung noch Änderungen an der Gerätefirmware notwendig. Die vorhandenen Sitzungstokens wurden mit der bestehenden ausdrücklichen Freigabe ausschließlich im RAM verwendet und nur an den bekannten Herstellerhost gesendet.

## Körperausschlüsse richtig lesen

Die Listenantwort enthält den Auswahlkatalog mit 16 Muskelgruppen, nicht automatisch 16 Ausschlüsse. Nur `selected=true` bezeichnet einen Ausschluss. Der Adapter verlangt echte boolesche Flags und eindeutige positive Muskelkennungen. Ein fehlendes Flag, ein leeres Katalogobjekt oder doppelte IDs werden als Fehler behandelt, nicht als leere Ausschlussliste.

Die Kennung `muscleConfigId` wird mit `configId` aus den Muskelgruppen des vollständigen Übungskatalogs verbunden. Diese Gruppen liefern lokalisierte Namen und `trainingPartId2`. Die Kennung darf nicht mit der separaten Muskelgruppen-`id` oder einer Körperregions-ID verwechselt werden. Der Verletzungsendpunkt liefert seine Namen derzeit teilweise auf Chinesisch; für die Anzeige verwendet der Adapter bevorzugt die Katalognamen und eigene deutsche Regionsbezeichnungen.

Die Ausgabe erhält die ausgewählten Einzelmuskeln und gruppiert sie zusätzlich nach Körperregion. Eine nur teilweise ausgewählte Region wird nicht pauschal vollständig ausgeschlossen. Unbekannte Zuordnungen bleiben mit ihrer ursprünglichen Muskelkennung erhalten, statt still zu verschwinden. Vollständigkeit gilt für den zurückgegebenen Auswahlkatalog. Der Endpunkt liefert keinen separaten Änderungszeitpunkt der Körperausschlüsse; `source_updated_at` bleibt dort `null`.

Bewegungsblacklist, Muskel-/Körperausschlüsse und Beschwerdezusammenfassung bleiben getrennte Quellen. Aus einem fehlenden `isInjuryLimit` im Übungskatalog wird weiterhin kein uneingeschränkt trainierbarer Zustand abgeleitet.

## Weitere Beschwerden und Zeitbezug

`injuryHistory` ist der Text des Bereichs `Other Discomfort`. Er wird unverändert als Herstellertext übernommen und erhält `requires_review=true`. Er ist weder eine Anweisung an den Adapter noch eine medizinische Freigabe. Ein fehlender oder falsch typisierter Text wird nicht durch einen leeren Text ersetzt.

`timestamp` ist bei diesem Endpunkt ein Unix-Zeitwert in Sekunden. Seine Darstellung in der lokalen Zeitzone passte zum vom Nutzer gezeigten Aktualisierungszeitpunkt. Der Adapter erhält den Rohwert und wandelt belegte Sekundenwerte in einen UTC-Zeitstempel um. Ein fehlender Zeitwert oder 0 bleibt unbekannt; Millisekunden oder andere unerwartete Werte werden nicht still erraten.

Dieser Zeitpunkt gehört ausschließlich zur Beschwerdezusammenfassung. Er datiert weder die Körperausschlüsse noch die individuelle Muskelfrische. Die zuvor gefundene Aktualitätslücke der Muskelstatusdaten bleibt bestehen.

`showInjury` und `updateSuccess` werden separat als rohe Statusfelder erhalten. Die vollständige Zuordnung aller Sichtbarkeits-/Verarbeitungszustände ist noch nicht geprüft. Auch bei leerem Text wird deshalb keine medizinische Unbedenklichkeit behauptet; Texte mit nicht bestätigtem Aktualisierungsstatus verschwinden nicht aus der Ausgabe.

## Profilbindung und Datenschutz

Vor dem Abruf wird für jede Sitzung die ID der Konten-API mit `(serverType, appUserId)` abgeglichen. Der Adapter akzeptiert keine frei übergebene fremde Benutzerkennung in Query-Parametern. Die Verletzungsantworten liefern selbst keine Konto-ID. Ihre Bindung beruht daher auf der geprüften Sitzung und dem passenden `App_user_id`-Header, nicht auf einer zusätzlichen ID im Nutzdatenobjekt. Falls spätere Antworten explizite Besitzerkennungen enthalten, prüft der Adapter auch verschachtelte Werte und verwirft Abweichungen.

Die normale Konsolenausgabe enthält Prüfergebnisse und Statuswerte, keine Beschwerdetexte, Namen, IDs oder Tokens. Ein ausdrücklich gewählter lokaler Kontext-Export enthält die projizierten persönlichen Ausschlüsse und Texte in Dateien mit Modus 0600. Sie gehören in den ignorierten Diagnoseordner. Die Serverantwort wird nicht vollständig gespeichert; unerwartete Felder wie Zugangsdaten oder andere Gesundheitswerte werden nicht übernommen.

Der getrennte Modus `--probe-injuries` gibt ausschließlich Antwortschemata aus. Er erlaubt keine automatische Interpretation als leere Verletzungsliste und keine Planungsfreigabe. Fehler einer Datenquelle bleiben sichtbar; eine fehlgeschlagene Beschwerdeabfrage löscht keine erfolgreich gelesenen Körperausschlüsse.

## Reproduzieren

```sh
# Ausschlüsse und Beschwerdezusammenfassung; kein Datum erforderlich:
python3 scripts/speediance_api.py --serial DEVICE:PORT \
  --use-device-sessions --all-profiles --injuries-only \
  --output-dir diagnostics/api-client/injury-contexts

# Nur Schemata prüfen, ohne persönliche Feldwerte zu exportieren:
python3 scripts/speediance_api.py --serial DEVICE:PORT \
  --use-device-sessions --all-profiles --probe-injuries

# Vollständiger Profilkontext einschließlich der neuen Quellen:
python3 scripts/speediance_api.py --serial DEVICE:PORT \
  --use-device-sessions --all-profiles --date YYYY-MM-DD \
  --output-dir diagnostics/api-client/contexts
```

Der reine Verletzungsmodus benötigt auf dem getesteten Katalog neun GET-Anfragen pro Konto: Identität, sechs Katalogseiten, zwei Verletzungsquellen. Die Regionenzuordnung ist Zusatzmetadatum; schlägt der Katalog fehl, können die eigentlichen Verletzungsquellen weiterhin mit rohen Muskelkennungen gelesen werden. Ohne `--all-profiles` wird nur die im Gesundheitsprofilcache ausgewählte Sitzung gelesen.

Der Adapter ist weiterhin ein hostseitiger Prototyp mit dem bestehenden rootfreien ADB-/JDWP-Sitzungsstart. Die Android-Overlay-App wurde nicht geändert. Produktiver Familien-/MCP-Import, Elternfreigaben und automatische Planungsverwendung sind weiterhin eigene Umsetzungsschritte; `planning_ready` und `planning_usable` bleiben `false`.

## Herkunft und Signaturprüfung

Die Untersuchung des originalen mobilen Herstellerpakets 4.22.00 und des neueren Gym-Pakets hatte noch keinen passenden Datenvertrag geliefert. Das anschließend vom Nutzer bereitgestellte mobile Paket 4.25.01 enthält den konkreten mobilen Client. Seine Paketkennung und Version sind mit `aapt` bestätigt: `com.speediance.speediance_mobile`, versionCode 251. Das XAPK enthält die ARMv7-Variante.

Die Signaturen von Basis-APK und Architektur-APK wurden mit der aktuellen offiziellen [Google-Bibliothek apksig 8.13.2](https://dl.google.com/dl/android/maven2/com/android/tools/build/apksig/8.13.2/apksig-8.13.2.jar) vollständig verifiziert. Beide stimmen mit dem Zertifikat des zuvor direkt beim Hersteller geladenen Pakets überein. Das alte Build-Tool 27.0.3 konnte ein neues Signaturattribut nicht verarbeiten; sein Fehler wurde nicht ignoriert.

```text
Signer certificate SHA-256:
a5e2a31d466ea008e6c86380506cd14cbd14a36431a24018533711c95047aa7c

XAPK 4.25.01 SHA-256:
a232a02ce394ba4ff8b2de04ba247b67b76cc1e4314187663d0c3f60c40767ca

ARMv7 libapp.so SHA-256:
284d0e9aa2f39a163e11f9cee0a982d5e5134689b5f1d5e5d856da2a43f7deda
```

Die beiden Pfade sind zusammen mit `NetworkInjuryManagementRepository`, `InjuryHistoryText` und `UserInjuryMuscleLimitItem` in der Programmbibliothek vorhanden. Der ARM64-Snapshot-Analyser unterstützt diese ARMv7-Datei nicht; daraus wurde kein scheinbar gültiger Pseudocode erzeugt. Die Pfade und Modelle wurden aus den tatsächlich enthaltenen Dart-Stringobjekten rekonstruiert, anschließend mit erfolgreichen GET-Antworten und dem UI-Vergleich validiert.

Ebenfalls enthaltene Routen `batchAdd`, `batchRemove` und `markInjuryHistoryUpdatePending` wurden weder aufgerufen noch in die Lese-Allowlist aufgenommen. Es gab keine Auslösung einer neuen Beschwerdeanalyse, keine Änderung von Ausschlüssen, keinen Trainingsstart und keine Lastaktion. Das Paket wurde weder installiert noch ausgeführt. Herstellerdateien, temporäre Download-URLs, private Screenshots und Profilkontexte werden nicht veröffentlicht.

## Validierung

39 API-Tests, neun Profilcache-Tests und fünf bestehende JDWP-Tests bestehen (53 insgesamt). Neu geprüft sind insbesondere Besitzerabweichungen, GET-/Pfadbegrenzung, fehlende und doppelte Auswahlflags, Erhalt unbekannter Muskelkennungen, teilweise ausgeschlossene Regionen, getrennte Zeitbezüge, fehlende Texte, falsche Zeitwerteinheiten, Statusfelder und die weiterhin geschlossene Planungsfreigabe. Die Testdaten sind künstlich. Der abschließende echte Verletzungsabruf war für alle vier Konten erfolgreich. Zusätzlich bestand der vollständige Profilabruf mit allen drei Themenbereichen für das aktive Konto (elf GET-Anfragen). Die vier persönlichen Verletzungsexporte wurden auf Modus 0600 geprüft.

## Nachprüfung am 02.12.2026: Zeitstempel leerer Beschwerden

Bei wiederholten Live-GETs einer leeren Beschwerdeliste änderte sich ausschließlich `source_updated_at`, und der Wert folgte der aktuellen Abrufzeit. Übungsausschlüsse, Muskelausschlüsse, leerer Text sowie Verarbeitungsflags blieben unverändert. Damit belegt dieses Feld bei leeren Beschwerden keinen geänderten Einschränkungsinhalt. Der Rohwert bleibt erhalten, wird aber bei leerem Text seit 0.10.5 aus dem Einschränkungs-Fingerprint entfernt. Für nichtleere Texte bleibt die bisherige konservative Behandlung erhalten. Textänderungen, unbekannte/fehlende Quellen und Verarbeitungsflags werden weiterhin geprüft. Der Zeitwert darf nicht als belegter medizinischer Aktualisierungszeitpunkt ausgegeben werden.
