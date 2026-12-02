# Mobiler Leseweg: Injury Management

## Stand und fehlender Nachweis

Untersucht wird `More → My Library → Injury Management` der mobilen Speediance-App. Die Ansicht trennt Bewegungsblacklist, ausgeschlossene Körperregionen und weitere Beschwerden. Diese drei Quellen dürfen nicht miteinander gleichgesetzt werden. Ein Aktualisierungsdatum im Beschwerdebereich gilt nicht automatisch für Körperausschlüsse. Persönliche Screenshot-Inhalte werden hier nicht veröffentlicht.

**Für Körperausschlüsse und weitere Beschwerden ist weiterhin kein verifizierter API-Lesevertrag gefunden.** Es wurden keine Endpunkte geraten und keine unbekannten Schreibmethoden mit Familienkonten ausprobiert. Der bestehende Adapter belässt diese Quellen auf `unknown` und die Planungsfreigabe auf `false`.

## Neuer Zugang zum mobilen Herstellerclient

Die öffentliche Downloadseite des Herstellers verweist auf `GET /api/app/applicationVersion/lastVersion?type=2`. Die im installierten Client belegten Versionsrouten wurden ohne Benutzersitzungen gelesen:

| Pfad auf `https://api.speediance.com/api` | Befund |
|---|---|
| `/app/applicationVersion/lastVersion?type=2` | Mobile Version 4.25.01, Weiterleitung zum Play Store |
| `/app/applicationVersion/lastVersionByType?type=2` | Erfolg, kein Datensatz für diese Anfrage |
| `/app/applicationVersion/page?type=2&pageNo=1&pageSize=200` | 46 öffentliche Versionsdatensätze; neuere mobile Versionen ohne direkte APK-Datei |
| `/app/applicationVersion/lastVersion?type=1` | Gym-Paket 3.15.02; ausschließlich offline geprüft, nicht installiert |

Die Versionsliste enthält einen direkten Hersteller-Download für die mobile Version 4.22.00:

[Originales mobiles Herstellerpaket](https://us-image.speediance.com/1790668583581.apk).

Das Paket wurde vollständig geladen und mit dem vorhandenen Android-`apksigner` erfolgreich verifiziert. Die ursprüngliche ARM64-Programmbibliothek wurde zusätzlich per ZIP-CRC geprüft und offline analysiert. Bei gezielten HTTP-Teilabrufen wurde der korrekte `Content-Range` kontrolliert. Das Paket wurde weder installiert noch ausgeführt.

Paketkennung und Version wurden mit `aapt` bestätigt: `com.speediance.speediance_mobile`, Version 4.22.00, versionCode 223.

Vertrauensanker aus diesem direkten Herstellerdownload:

```text
Original APK SHA-256:
0ee61509cd2b7c18c496dd6207f4ce59bbba72c4d80c62b1845f2719ea503098

Signer certificate SHA-256:
a5e2a31d466ea008e6c86380506cd14cbd14a36431a24018533711c95047aa7c

Signer certificate SHA-1:
d6475533d6c9e75a83d9a570cc69223c50fb8b52

Mobile 4.22.00 libapp.so SHA-256:
c555f270cb5665761b6fb9b35d7a15611e231c256d477d45978053fdbc58e299
```

Die Offline-Auswertung rekonstruierte Bibliotheken, Klassen, Funktionsreferenzen und Object-Pool-Inhalte. **In diesem älteren mobilen Client wurde keine Implementierung der gezeigten Verletzungsverwaltung identifiziert.** Es fehlen insbesondere die dazugehörigen `injury_management_*`-Bezeichner und eine entsprechende Managementklasse. Dynamisch geladene Inhalte sind durch die statische Analyse allein nicht vollständig ausgeschlossen. Aus 4.22.00 ließ sich jedenfalls kein belastbarer Datenvertrag der gezeigten Ansicht ableiten. Allgemeine Gesundheitsdaten und Körpermaße aus anderen Endpunkten sind kein Ersatz.

## Weitere geprüfte Quellen

- Der normale öffentliche Download der vom Herstellerclient referenzierten Verteilseite bleibt trotz vollständiger normaler Downloadparameter und öffentlicher Seitensitzung mit HTTP 403 abgelehnt. Keine Challenge oder Zugriffssperre wurde umgangen.
- Für die aktuelle mobile Version 4.25.01 wurde eine weitere öffentliche Paketquelle gefunden. Der Dateiabruf wird ebenfalls mit HTTP 403 abgelehnt. Die erreichbare Metadatenseite ersetzt keine Prüfung des Pakets; es wurde keine aktuelle Paketdatei analysiert oder als vertrauenswürdig bestätigt.
- Das ebenfalls direkt beim Hersteller angebotene Gym-Paket 3.15.02 wurde nur offline untersucht. Sein ARMv7-Programm enthält gemeinsame Verletzungsbeschriftungen und `isInjuryLimit`, jedoch keinen belegten vollständigen mobilen Injury-Management-Leseweg. Die Gerätefirmware wurde nicht verändert.
- Öffentlich lesbarer Quellcode eines unabhängigen API-Clients wurde als Referenz geprüft: [labatt/speediance-mcp](https://github.com/labatt/speediance-mcp). Die untersuchten API-Wrapper liefern keinen Vertrag für diese mobile Ansicht; eine dortige eigene Coaching-Erinnerung an Verletzungen ist kein Auslesen der Speediance-Verletzungsverwaltung. Keine Komponente dieses Projekts wurde installiert oder eingebunden.

## Konkreter nächster Schritt

Benötigt wird eine aktuelle **Android-APK oder XAPK der mobilen Speediance-App, möglichst 4.25.x**. Auch bei Nutzung eines iPhones genügt die Datei zur Offline-Analyse auf dem Rechner; eine Installation ist nicht erforderlich. Ein Store-Link oder Screenshot der Ansicht enthält die ausführbaren Datenverträge nicht.

Nach Erhalt des Pakets:

1. APK-Signatur und Paketkennung prüfen; die Herstellersignatur mit dem oben aus dem direkten Herstellerdownload belegten Vertrauensanker vergleichen. Abweichungen vor weiterer Verwendung klären, eine mögliche legitime Schlüsselrotation nicht still akzeptieren.
2. Die Implementierung der gezeigten Ansicht und ihrer Provider/Services rekonstruieren. Körperregionen, Beschwerdezusammenfassung, Verarbeitungsstatus und deren Aktualisierungszeiten getrennt verfolgen.
3. Die konkrete Lesemethode samt Parametern prüfen. Keine Schreib-/Lösch-/Analyseaktion als vermeintlichen Leseweg aufrufen.
4. Erst danach mit der bereits freigegebenen Sitzung eines Kontos dessen ID bestätigen und den belegten Leseweg testen. Keine Familien-Tokens an Downloadseiten oder andere externe Dienste übermitteln.
5. Profilbindung und Antwortschema prüfen; anschließend für alle vier Konten getrennt lesen. Fehlende, leere und noch in Verarbeitung befindliche Daten unterscheiden. Keine körperbezogene Einschränkung aus einem fehlenden Übungsflag ableiten.

Die vorhandene rootfreie Konto- und API-Anbindung bleibt dafür nutzbar. Es fehlt die aktuelle Implementierung dieser mobilen Funktion. In dieser Untersuchungsrunde wurden keine Familien-Sitzungstokens geladen, keine Kontoanmeldung ausgelöst und keine Gesundheits- oder Trainingsdaten verändert.
