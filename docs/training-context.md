# Kompakter Planer und Trainingskontext · 0.9.0

## Fester Fußbereich

„Entwurf erstellen“ steht jetzt zusammen mit Verbindungs-/PIN-Hinweis und dem Zugang zu den Nutzungseinstellungen außerhalb des Formular-Scrollbereichs. Profilwahl und Schließen bleiben oben fest. Bei fehlender Verbindung speichert dieselbe Haupttaste weiterhin einen lokalen Wunsch. Die PIN-Autorisierung einer verbundenen Anfrage ist unverändert.

Die Überschrift und Abstände sind kleiner, die Fokusflächen haben eine Zeile, wenig Umbau und Satzpause stehen auf ausreichend breiten Displays nebeneinander. Weitere Wünsche bleiben ausklappbar. Nur die Felder und die gespeicherten Entwürfe scrollen. Fehler können den festen Fußbereich um höchstens zwei Statuszeilen erweitern.

Lokal mit den echten kompilierten Android-Klassen geprüft: identische Position der Haupttaste vor/nach Scrollen, nach dem Aufklappen der Zusatzwünsche sowie Sichtbarkeit in einem verkleinerten Fenster. Der physische Tastatur-/Touchtest am Gym bleibt ausstehend.

## Letzte Trainings je Profil

Der API-Reader besitzt einen zusätzlichen begrenzten GET-Leseweg. Vor dem Lesen bleibt der serverseitige Vergleich der Kontokennung verbindlich. Die Zuordnung zum Familienprofil wird nochmals beim Speichern des Snapshots geprüft.

Offline im vorhandenen 3.14.01-Client bestätigt:

- `GET /app/v3/report/userTrainingDataRecord`, Referenz `0x3bf017c` im Request ab `0x3bf007c`.
- Query-Schlüssel `startDate`, `endDate`, `trainTypes`, Serialisierung ab `0x26790f4`.
- Datensatzfelder unter anderem `id`, `title`, `startTimestamp`, `endTimestamp`, `trainingTime`, `type`, `trainingDayType`.
- **Nicht als Leseweg verwendet:** `/app/report/userTrainingRecord` gehört im untersuchten Request zur Methode `DELETE`. Dieser Pfad bleibt außerhalb der Allowlist.

Der vorläufige Adapter fragt ein Fenster mit höchstens 30 Tagen Datumsabstand ab. Er akzeptiert ausschließlich die unterstützte Listenform, eindeutige Datensatzkennungen und plausible Start-/Endzeitpunkte in Epoch-Millisekunden. Einträge ohne Endzeit werden nicht als beendetes Training angezeigt. Es werden höchstens die drei neuesten beendeten gespeicherten Einträge übernommen. Entwürfe, Vorlagen und Freigaben aus Companion zählen niemals als absolviertes Training.

**Noch kein neuer Live-Nachweis:** Erfolgreicher Herstellerabruf, konkrete Antwortstruktur, Datums-/Filterwerte und Zeitstempeleinheit dieses neuen Pfades müssen beim nächsten Kontenabgleich bestätigt werden. Die statisch belegten Feldnamen reichen dafür nicht aus. Abweichende Antworten liefern „Verlauf nicht verfügbar“, keine erfundene leere Historie. Auch eine erfolgreiche leere Antwort gilt nur für das abgefragte Fenster, nicht für die gesamte Kontohistorie.

Push/Pull/Legs und weitere Trainingsarten werden derzeit aus eindeutigen Schlüsselwörtern im Trainingsnamen abgeleitet und als solche gekennzeichnet. Die unbekannte Bedeutung numerischer Hersteller-Typcodes wird nicht geraten. Mehrdeutige Titel wie „Push Pull Mix“ oder „Freies Training“ behalten „Typ offen“.

Bei mindestens zwei eindeutigen, ausreichend jungen Push/Pull/Legs-Hinweisen kann die Anzeige eine **Verlaufsrotation** zum ausdrücklichen Übernehmen anbieten. Dafür muss ein nach den aktuellen Ausschlüssen zulässiger Übungskandidat vorhanden sein. Ungeprüfte Beschwerden, manuelle Prüfpflicht, veralteter Kontext oder alte/unklare Trainings verhindern den Vorschlag. Das ist eine Orientierung zur Abwechslung, keine Behauptung über die medizinisch beste Trainingswahl oder die Erholung.

Die Kontoinhaber-autorisierte Erwachsenen-Planung erhält ausschließlich die generischen Typ-Hinweise. Persönliche Trainingsnamen, Datensatzkennungen, Zeitstempel und rohe Muskelwerte werden dafür nicht ans Modell gesendet. Kinderprofile werden nicht in die KI-Auswahl aufgenommen und erhalten auch keine öffentlichen Verlaufs-/Muskelprojektionen in der neuen Planeransicht.

## Original-Muskelgrafik von Speediance

Die Ansicht lädt Vorder-/Rückseite, Status-Texturen und Muskelregionen aus dem **bereits installierten Herstellerpaket** `com.speediance.faraday`, ohne Root. Grundlage sind die Assets unter `flutter_assets/packages/speediance_health_satellite/assets/muscle_load/muscle_man_v2/`:

- `front_base.webp`, `back_base.webp` und die zugehörigen Grün-/Gelb-/Rot-Texturen;
- `front_paths.svg` und `back_paths.svg` mit `data-muscle-codes` für die Identitätszuordnung;
- die expliziten Pfad-Translationen der Rückseite werden berücksichtigt. Rohkoordinaten ohne diese Verschiebungen würden falsche bzw. unsichtbare Bereiche erzeugen.

Der eigene Canvas-Renderer unterstützt nur den hier belegten absoluten SVG-Befehlssatz M/L/Q/Z und einfache `translate(x y)`-Transformationen. Unbekannte Syntax oder nicht passende Ressourcen werden abgelehnt. Die Hersteller-Assets werden weder in die Companion-APK noch ins öffentliche Repository kopiert. Für die Paketabfrage wird nur ein Package-Visibility-Eintrag ergänzt, keine Internet- oder Rootberechtigung.

Die Figur ist eine schematische männliche Herstelleransicht; daraus werden weder Geschlecht noch Eignung des gewählten Profils abgeleitet. Durch Antippen öffnet sich die größere Grafik mit den einzelnen Herstellerzuständen. Ohne gelesene Statuswerte bleibt sie neutral; fehlen die Hersteller-Assets, weist die Ansicht darauf hin.

Die vorhandenen bestätigten Wire-Codes bleiben: 1/2 inaktiv bzw. Inaktivitätswarnung, 3 bereit, 4 Erholung, 5 Überlastung. Andere Werte bleiben unbekannt. Die Farben werden nur auf genau passende Muskelkennungen angewendet. Grau kann sowohl inaktiv als auch fehlend/unbekannt bedeuten; die Detailansicht unterscheidet die Bezeichnungen.

**Messaktualität bleibt unbekannt.** Der Zeitpunkt des Kontenabrufs ist kein Muskel-Messzeitpunkt. Die Anzeige nennt diese Grenze ausdrücklich. Kein Muskelstatus erzeugt eine automatische Trainingsfreigabe; er wird bei fehlendem Messdatum nicht zur Belastungsoptimierung verwendet. Die bestehende Elternfreigabe wird dadurch nicht verändert.

## Datenübernahme und Auslieferung

`scripts/sync-family-device.py` bzw. der neu gestartete ChatGPT-Helfer lesen beim nächsten autorisierten Geräte-/Kontenabgleich den erweiterten Kontext und übertragen ihn im bestehenden Familienformat. Alte Snapshots ohne diese Felder zeigen ausdrücklich fehlenden Verlauf und fehlende Muskelwerte. Daten anderer Profile werden beim Wechsel entfernt.

APK `dist/monster-companion-0.9.0.apk` gebaut und signaturgeprüft, noch nicht installiert. 129 Python-Tests bestehen. Der Build prüft zusätzlich die bisherigen Sprach-/Trainings-/Eingabefälle und 22 Vorschau-Darstellungsfälle. Zwölf synthetische Geometrieprüfungen sowie die feste Fußtaste, Zusatzwünsche, verkleinerter Viewport und Profilwechsel wurden im lokalen Android-Native-Rendering erfolgreich geprüft. Die isolierte Geräte-Instrumentierung wurde erweitert und kompiliert; ihre Ausführung und der Konten-/Assetzugriff auf dem Gym Monster folgen später.

### Überschrift 0.9.1

Der Dialog heißt jetzt „Training planen“. Der darunter angezeigte Rückblick und die Muskelgrafik liefern Kontext für die folgenden Planungsfelder. Die feste Fußtaste bleibt unverändert. APK gebaut und lokal gerendert; der Gerätetest bleibt ausstehend.

### Einklappbare Muskelhinweise 0.9.2

Unter der Grafik bleiben nur die kurze farbige Legende (Bereit / Erholung / Überlastung) und „Messzeitpunkt unbekannt“ sichtbar. Bei fehlenden Werten steht dort stattdessen der neutrale Verfügbarkeitsstatus. Die Zeile „Hinweise“ klappt Herkunft, Bedeutung der grauen Bereiche, Grenzen der Aktualität und den Zugang zu den Einzelwerten auf. Antippen der Figur öffnet weiterhin die vergrößerte Ansicht. Beim Profilwechsel sind die Hinweise wieder eingeklappt. Ausschluss- und Elternfreigaben bleiben unverändert; die feste Entwurf-Taste liegt weiterhin außerhalb des Scrollbereichs.
