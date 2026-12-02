# Muskelzustände und Verletzungsdaten: vertiefte Prüfung

Stand: 01.12.2026. Zielgerät: Speediance 3.14.01. Alle Geräte-/Kontenprüfungen erfolgten ohne Root und ohne Änderung von Training, Last, Einschränkungen oder Präferenzen.

## Bedeutung der Muskelcodes

Die numerischen API-Codes sind **keine Enum-Positionen**. Die installierte Herstellerbibliothek ordnet in `MuscleLoadLogic.getStatus` diese Werte zu:

| API-Code | Interner Herstellerwert | Deutsche Bedeutung im Adapter | Beobachtete DE-/EN-Beschriftung des Herstellers |
|---|---|---|---|
| 1 | `inactive` | Inaktiv | Inaktiv / Inactive |
| 2 | `inactiveWarning` | Inaktivitätswarnung | Inaktiv / Inactive; interner Warnzustand separat |
| 3 | `ready` | Bereit | Bereit / Ready |
| 4 | `optimal` | Erholung | Wiederherstellung / Recovering |
| 5 | `overload` | Überlastung | Überlastung / Overload |

Insbesondere darf der interne Name `optimal` bei Code 4 nicht in eine Empfehlung für erneutes intensives Training übersetzt werden. Die deutsche und englische Oberfläche beschreiben diesen Zustand als Erholung. Ebenso sind die inaktiven Codes 1 und 2 nicht gleichbedeutend mit vollständig erholt oder einer belegten Trainingsfreigabe.

Die eingebauten Herstellererklärungen beschreiben Code 3 als Erholung nach Training; bei längerer Trainingspause wird ein Inaktivitäts-/Enttrainierungsprozess beschrieben. Für Code 4 nennt der Hersteller eine dynamisch geschätzte Erholungsdauer aus der Trainingsbelastung. Das sind Produktdefinitionen und Schätzungen, keine von uns verifizierten physiologischen Messungen. Aus der Codetabelle allein werden weder Trainingslasten noch Kindertrainings freigegeben.

Andere Codes und fehlende Werte bleiben im Adapter unbekannt beziehungsweise fehlerhaft. Die native Oberfläche verwendet einen breiteren Inaktivitäts-Fallback; unser Adapter übernimmt diesen für unbekannte Codes ausdrücklich nicht.

## Nachweis aus der installierten App

Untersuchte `libapp.so`, SHA-256:

```text
413b2a8f54304d49ef7ef5c636cf77a435f62971c6499679115d4a87859b89cf
```

Die Untersuchung war rein offline. Ein [Dart-Snapshot-Analyser](https://github.com/ejfkdev/dae) (dae v0.1.17) wurde separat nach `/tmp` geladen, anhand seines veröffentlichten Release-SHA256 geprüft und ausschließlich auf die vorhandene Herstellerbibliothek angewendet. Er wurde nicht ins Projekt eingebunden oder auf dem Gym Monster installiert. Sein SDK-Profil für Dart 3.12.2 trägt einen Hinweis auf unvollständige Toolvalidierung. Deshalb wurden die entscheidenden Vergleiche zusätzlich mit den tatsächlichen ARM64-Instruktionen und vollständig berechneten Object-Pool-Adressen geprüft; generierter Pseudocode allein gilt nicht als Beleg.

Die wesentlichen, reproduzierbaren Anker:

- JSON-Deserialisierung ab `0x1bb5cb4`: `muscleLoadStatus` über Pool `0x2201f0`, numerischer Wert anschließend im Objektfeld `0x33`.
- Serialisierung ab `0x1bb6328`: dasselbe Feld `0x33` wird wieder unter `muscleLoadStatus` ausgegeben.
- `MuscleLoadLogic.getStatus`, `0x1ff1004`: Vergleich dieses Feldes mit 3, 2, 4 und 5; Rückgabepools `0x21fc80`, `0x21fc88`, `0x21fc90`, `0x21fc98`. Die zugehörigen Enum-Objekte heißen `ready`, `inactiveWarning`, `optimal`, `overload`. Fallbackpool `0x21fca0` heißt `inactive`.
- Enum-Positionen sind 0=ready, 1=inactiveWarning, 2=optimal, 3=overload, 4=inactive. Sie dürfen nicht mit den Servercodes verwechselt werden.
- Die DE-/EN-Sprachdatensätze verknüpfen die Schlüssel `muscle_status_1` bis `_5` mit den oben genannten UI-Bezeichnungen. Andere Sprachstände enthalten abweichende oder ältere Übersetzungen; für diese Zuordnung wurden Deutsch und Englisch herangezogen.

Herstellerbinärdateien, vollständige Disassemblierungen, Übersetzungstabellen, Toolbinärdateien und Kontendaten werden nicht mitveröffentlicht. Das Repository enthält nur den eigenen Adapter, künstliche Testdaten und die extrahierten Vertragsfakten.

## Aktualität: bisheriges Datum war kein Nachweis

Der Detailrequest der nativen App ab `0x3a9a724` erzeugt leere Query-Maps und verwendet `/mobile/muscleLoad/detail` ohne Datum. Der Live-Vergleich am zuvor serverseitig bestätigten Konto lieferte identische erfolgreiche Nutzdaten für:

- `dateStr=2026-12-01`
- `dateStr=2026-11-30`
- `dateStr=2026-11-01`
- `dateStr=2027-01-01`
- `dateStr=invalid`
- vollständig weggelassenes Datum

Gleiche Daten für mehrere Tage allein würden keine ignorierten Parameter beweisen. Die Kombination aus ungültigem Datum, Erfolg ohne Datum und dem nativen Request ohne Query liefert jedoch einen klaren Beleg, dass dieser Pfad nicht als historischer Tagesabruf verwendet werden darf. Die frühere Dokumentation, die das angefragte Datum dem Einzelmuskelzustand zugeordnet hat, ist damit korrigiert.

Die Detailantwort enthält bei unseren Konten nur Muskelkennungen und Zustandscodes. Ein Mess-/Berechnungsdatum oder Aktualisierungszeitpunkt pro Muskel fehlt. Der allgemeine Response-Zeitstempel und die eigene Abrufzeit belegen keinen Messzeitpunkt. Deshalb:

```text
time_basis = undated_server_snapshot
freshness_status = unknown
as_of = null
source_updated_at = null
planning_usable = false
```

`muscleLoadStatusTime` ist im nativen Datenmodell vorhanden, wurde aber in den Live-Detailantworten nicht geliefert. Es ist auch kein Ersatz für einen Aktualisierungszeitpunkt: Die Anzeigeroutine ab `0x1ff0f00` behandelt es als Stundenwert, verwendet die Stunden-Beschriftung und teilt Werte über 72 durch 24 für eine Tagesanzeige. Ein fehlender Wert wird im Adapter nicht zu 0 Stunden ergänzt.

Die Erholungszusammenfassung `/mobile/userHealth/recovery/detailByDate` bleibt eine **getrennte** datumsbezogene Anfrage. Ihr angefragtes Datum steht nun unter `requested_summary_date` beziehungsweise `summary_requested_date`; es wird nicht als Datum des Einzelmuskel-Snapshots exportiert. Die vorherige pauschale Eigenschaft `date` entfällt. Ein Aktualisierungstest nach tatsächlich abgeschlossenem Training wurde nicht durchgeführt; es wurde kein Training zu Diagnosezwecken gestartet.

Der korrigierte Adapter hat erneut alle vier Konten bestätigt und jeweils den Katalog und 16 Muskelzustände gelesen. Seine Rückgaben enthalten jetzt zusätzlich die interpretierte Bedeutung, behalten aber Rohcodes und die unbekannte Aktualität bei.

## Verletzungsbezogene Einschränkungen – erste Untersuchung

**Nachtrag 02.12.2026:** Die [beiden mobilen Verletzungs-Lesepfade](injury-management-api-investigation.md) sind inzwischen aus dem signaturgeprüften Client 4.25.01 rekonstruiert und für alle vier Konten bestätigt. Die folgenden Befunde beschreiben die davor begrenzte Untersuchung des Gym-Clients. Die Aktualitätsgrenzen der Muskelstatusdaten gelten weiterhin.

Der Nutzer hat den mobilen Menüpfad `More → My Library → Injury Management` bestätigt. Die gezeigte Oberfläche trennt `Motions Banned List`, `Avoid The Body Parts` und `Other Discomfort`. Eine dort sichtbare Aktualisierungszeit bezieht sich auf den Bereich `Other Discomfort`, nicht automatisch auf alle ausgeschlossenen Körperregionen. Ein Screenshot dieser Ansicht allein bestätigt nicht die zugehörige Kontokennung. Im installierten Gym-Client ist der boolesche Schlüssel `isInjuryLimit` konkret nachweisbar: Er wird zusammen mit `isPreferenceFavorite` und `isPreferenceBlacklist` vom gemeinsamen Übungsmodell verarbeitet. Das ist mehr als ein bloßes UI-Label, aber noch kein vollständiges Verletzungsprofil oder belegter Abruf sämtlicher ausgeschlossener Körperregionen.

Die Objekt-Pool-Referenzen führen bei `isInjuryLimit` zu JSON-Verarbeitung ab `0x1abba70` und `0x1c43564`. Die übrigen gefundenen `injury_management_*`-Zugriffe gehören zu Sprachdatensätzen; daraus ließ sich kein Verletzungs-Listenrequest ableiten. Im bisherigen vollständig gelesenen Übungskatalog fehlt das Verletzungsfeld. Seine Abwesenheit wird nicht als `false` interpretiert. Ein manuell blockierter Bewegungsfavorit ist außerdem nicht automatisch eine verletzungsbezogene Einschränkung.

Zusätzlich geprüft:

- Passende Schlüsselnamen im geladenen Hersteller-Präferenzcache: kein separater Verletzungs-/Muskelzustands-Datensatz gefunden. Es wurden hierbei keine beliebigen Präferenzwerte exportiert.
- Die zwei im Gym-Client konkret referenzierten allgemeinen Konfigurationskennungen: keine Verletzungs-/Muskelcodetabelle; Verweise auf eine allgemeine Konfiguration beziehungsweise Mitgliedschafts-Weboberfläche.
- Öffentlich ausgelieferte Hersteller-H5-Module: kein geeigneter Verletzungsdatenvertrag in den untersuchten Modulen.
- Öffentliche API-Schema-Adressen am bekannten Herstellerhost: keine verwendbare JSON-Spezifikation erhalten; keine Kontotokens dafür übermittelt.
- Reguläre mobile Downloadinformation des Herstellers: verweist auf die Android-App im Play Store. Die vom Herstellerclient ebenfalls referenzierte öffentliche Verteilseite bietet mobile Builds an. Der dort verlinkte Hersteller-Dateihost war hier nicht erreichbar; der normale öffentliche Download wurde auch mit normaler öffentlicher Seitensitzung mit HTTP 403 abgelehnt; anschließend abgebrochen. Keine mobile APK wurde installiert oder ausgeführt, keine Anmeldung oder Sperrumgehung versucht.

**Ergebnis dieser ersten Probe: Der Verletzungs-Lesevertrag war noch offen.** Root würde diese fehlende API-Zuordnung nicht automatisch lösen. Der nächste gezielte Ansatz ist der nun bekannte Menüpfad und die genaue Version der mobilen App und die Analyse des dazugehörigen mobilen Clients oder eines autorisierten lesenden Requests dieser Ansicht. Die bereits bestätigte Konto-ID-Zuordnung kann dann vor jeder Datenübernahme wiederverwendet werden. Es werden bis dahin keine Verletzungsdaten aus anderen Profilen übernommen und keine automatische Planungsfreigabe erteilt.

## Validierung

26 API-Tests sowie neun Profilcache- und fünf bestehende JDWP-Tests bestehen (40 insgesamt). Neu abgesichert sind die vom Enum abweichenden Wire-Codes, der Erholungszustand hinter `optimal`, unbekannte Codes, die Ablehnung eines Datums am Snapshot-Pfad und die weiterhin fehlende Planungsfreigabe selbst bei einem `ready`-Code ohne belegte Messaktualität. Live wurden alle vier bestehenden Kontositzungen erneut geprüft; Zugangsdaten blieben ausschließlich im RAM. Die Android-App wurde nicht geändert.
