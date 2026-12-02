# ChatGPT-Anbindung · 0.7.0

Der Trainingsdialog ist über einen eigenen lokalen Helfer mit dem persönlichen ChatGPT-Zugang des Kontoinhabers verbunden. Die offizielle Anmeldung wurde am 02.12.2026 abgeschlossen, die tatsächlich gewährte Plan-Nutzung geprüft und ein echter ungeprüfter Erwachsenen-Testentwurf erstellt. Die Android-App besitzt weiterhin keine Internetberechtigung; der Rechner führt die Modellanfragen aus und überträgt geprüfte Vorschauen per bestehendem ADB-Zugang.

## Bedienung

1. „Training zusammenstellen“ im Overlay öffnen und das Erwachsenenprofil wählen.
2. Dauer, Aufwärmen, Cool-down, Trainingsart, Umbaupräferenz, Pause und optionale Wünsche eingeben.
3. „Entwurf erstellen“ wählen. Bei aktiviertem PIN-Schutz mit der Kontoinhaber-PIN bestätigen. Unter „Familientraining → PIN-Schutz einstellen“ lässt sich der Schutz für Entwürfe und Elternmodus optional abschalten.
4. Die Vorschau erscheint nach Generierung und lokaler Nachprüfung als „Entwurf ansehen“. Der Ablauf zeigt Aufwärmen, Hauptteil, Cool-down, Sätze, Wiederholungen bzw. Zeit und Pausen. Es werden keine Gewichte festgelegt.

Jeder Tastendruck erzeugt eine signierte, genau an diese Anfrage gebundene Autorisierung unter dem verbundenen ChatGPT-Zugang. Bei aktiviertem PIN-Schutz ist vorher die PIN erforderlich. Sie ist **keine Trainingsfreigabe**. Ein Erwachsenen-Entwurf wird mit Status `draft` gespeichert, ein manueller Kinderentwurf weiterhin mit `pending_parent`. Es werden weder Trainingsstart, Lastaktivierung noch eine Freigabe durch Modellantworten ausgelöst.

Ohne laufenden/verknüpften Helfer bleiben Eingaben lokale Wünsche. Ältere unsignierte Wünsche lösen nach der Anmeldung keine automatischen Modellanfragen aus. Die einmalige PIN-Einrichtung nimmt der Kontoinhaber selbst am Gym Monster vor; weder Standard-PIN noch Passwortabfrage im Chat sind vorgesehen.

## Anmeldung und Betrieb am Rechner

Abhängigkeiten ausschließlich im Projekt installieren:

```sh
python3 -m venv .build-cache/ai-venv
.build-cache/ai-venv/bin/python -m pip install -r scripts/requirements-ai.txt
.build-cache/ai-venv/bin/python scripts/chatgpt_auth.py login
```

Die lokale Seite bietet „Continue with ChatGPT“ und öffnet die Anmeldung bei OpenAI. Dort wählt der Benutzer sein Konto und genehmigt die Nutzung seines ChatGPT-Plans. Ein bestehender API-Schlüssel, ChatGPT-Passwort, Browsercookie oder Codex-Token wird nicht übernommen.

```sh
.build-cache/ai-venv/bin/python scripts/chatgpt_auth.py status
.build-cache/ai-venv/bin/python scripts/chatgpt_auth.py models
python3 scripts/start-chatgpt-bridge.py start --serial DEVICE:PORT
python3 scripts/start-chatgpt-bridge.py status
python3 scripts/start-chatgpt-bridge.py stop
.build-cache/ai-venv/bin/python scripts/chatgpt_auth.py logout
```

Der Helfer läuft unabhängig vom aktuellen Chat weiter, solange der Rechner läuft und das Gym per ADB erreichbar ist. Nach einem Rechner-Neustart ist er erneut zu starten. `stop` beendet die Annahme neuer Modellaufträge; eine bereits ausdrücklich autorisierte laufende Anfrage kann noch zu Ende laufen. Abmeldung versucht die erneuerbare OpenAI-Sitzung zu widerrufen und entfernt lokale Tokens. Bei nicht bestätigtem Fernwiderruf wird dies ausdrücklich gemeldet; die App lässt sich zusätzlich in den ChatGPT-Einstellungen trennen.

Credentials, Registrierung, Prozessstatus und ausschließlich bereinigte Betriebslogs liegen unter dem ignorierten `diagnostics/chatgpt/`. Dateien erhalten 0600, das Verzeichnis 0700. Der private Familien-Freigabeschlüssel bleibt auf dem Rechner. Auf Android liegt nur das bereits gekoppelte, durch Android Keystore geschützte Signaturgeheimnis für lokale Nutzeraktionen. OpenAI-Tokens werden nicht auf das Gym übertragen.

## Offizieller Vertrag

Die Umsetzung folgt den OpenAI-Anleitungen:

- [Registrierung und Anmeldung](https://developers.openai.com/siwc/token-sharing-open-source/sign-in): stabile Host-Kennung, dynamische Erstregistrierung mit dem tatsächlichen App-Namen, wiederverwendete ausgegebene Client-ID, PKCE-S256, einmaliger State und Nonce, exakte Loopback-Rückkehradresse und ID-Token-Prüfung.
- [Accounts und Sitzungen](https://developers.openai.com/siwc/token-sharing-open-source/profiles-and-sessions): private Credentials, serialisierte rotierende Token-Erneuerung und Sitzungswiderruf.
- [Modelle und Inferenz](https://developers.openai.com/siwc/token-sharing-open-source/models-and-inference): tatsächlicher Kontokatalog, öffentlicher Responses-Endpunkt, `store=false`, `stream=true`; erst `response.completed` gilt als Erfolg.
- [Nutzung verwalten](https://chatgpt.com/settings/usage): Die App zeigt die ChatGPT-Plan-Nutzung an und bietet den Link zu den Nutzungseinstellungen.

Der eigene lokale Empfänger lauscht nur während der Anmeldung auf `127.0.0.1`. Der Hintergrundhelfer öffnet keinen öffentlichen Server. Redirects mit Zugangsdaten werden verweigert. ID-Token-Signatur, erlaubter Algorithmus, OpenAI-Issuer, Ziel-Client, Gültigkeit und Nonce werden geprüft. Identitätsanmeldung ohne tatsächlich gewährtes `chatgpt.tokens.use.direct` und `resource.invoke` aktiviert keine Modellanfragen. Bestehende ChatGPT-Unterhaltungen oder Erinnerungen werden dadurch nicht ausgelesen.

## Profil-Ausschlüsse und Entwurfssicherheit

Vor jeder Modellanfrage liest der Helfer die gebundenen Herstellerquellen erneut. Der Planer verwirft Bewegungsverbote, ausgeschlossene Haupt- **und Nebenmuskeln** und fehlende Muskelmetadaten, bevor ein Katalog ans Modell gelangt. Nichtleere unstrukturierte Beschwerden und unklare Quellen bleiben Sperren. Ein lokal als ausschließlich manuell zu prüfend markierter Kontext wird nicht durch die KI bearbeitet.

Der Modellinput enthält nur die konkreten Erwachsenenwünsche und einen begrenzten, gruppenweise ausgewählten Katalog zulässiger Übungstitel mit Zubehör-Kombinationen. Lokale Familienkennungen, Herstellerkonten, Sitzungen, PINs, Beschwerde-Rohtexte und ChatGPT-Credentials werden nicht mitgesendet. Die Zubehörkennungen stammen aus dem gelesenen Herstellerfeld `accessories`. „Wenig Umbau“ ist eine Präferenz zur Gruppierung gleicher Aufbauten, kein zugesichertes mathematisches Optimum.

Das Modell erhält keine Tools und keinen Zugriff auf Dateien, SQL, Freigaben oder Geräteaktionen. Das Antwortschema lässt nur Katalogauswahl, Phasen, Mengen, Pausen und einen Entwurfsnamen zu. Unbekannte Bewegungen, Gewichte, Freigabefelder, widersprüchliche Phasen, falsche Pausen oder ein nicht passendes Zeitbudget werden abgelehnt. Nach Inferenz werden Herstellerquellen erneut gelesen; geänderte Einschränkungen verhindern die Übernahme. Der endgültige Datenbankeintrag und die Verknüpfung zur Anfrage werden gemeinsam gespeichert, ohne vorhandene Versionen zu überschreiben.

Die Prüfung gilt für die ausdrücklich verfügbaren Katalogmetadaten und ist keine medizinische Eignungsbescheinigung. Vorgaben in Freitext ersetzen keine gespeicherten harten Ausschlüsse. Ein abgebrochener oder unvollständiger Stream liefert keinen verwendbaren Teilplan. Unterbrochene bezahlte Anfragen werden nach einem Prozessneustart nicht ungefragt wiederholt.

## Kinderprofile und Kontoinhaber

Die aktuelle SIWC-Anbindung generiert ausschließlich für Erwachsenenprofile. Die [SIWC-Bedingungen](https://openai.com/policies/sign-in-with-chatgpt-terms/) schließen die Übermittlung personenbezogener Informationen von Kindern unter 13 aus und erlauben keine Nutzung eines Kontos durch Aktivitäten anderer Nutzer. Deshalb bleiben Kinderprofile und deren Beschwerden lokal; Hinweise auf bekannte Kinderprofile im Erwachsenen-Freitext werden zusätzlich zurückgewiesen. Der Text weist darauf hin, keine Kinderinformationen einzugeben. Eine bloße Profilwahl kann keine Modellanfrage auslösen; die ausdrückliche Entwurfsanfrage ist erforderlich; bei aktiviertem Schutz zusätzlich die Kontoinhaber-PIN.

Lokale Kinderentwürfe, deren Versionen und die vorhandene Elternfreigabe bleiben unverändert. Kein Generierungsweg kann `pending_parent` in `approved` umwandeln. Kinder sehen weiterhin nur passende ausdrücklich freigegebene Pläne. Ein etwaiger späterer datensparsamer Kinderplanungsweg ist eine eigene Umsetzung; diese Anbindung behauptet keinen Kinder-Cloudbetrieb.

## Verifikation und offene Schritte

- 101 Python-Tests: OAuth-Signaturen/Scopes, feste Credential-Ziele, Token-Erneuerung, terminale Streaming-Ereignisse, Autorisierung einer konkreten Anfrage, Unicode-Normalisierung, Haupt-/Nebenmuskel-Ausschlüsse, geänderter Kontext während der Inferenz, unbekannte Bewegungen, gesperrte Kinderanfragen und fehlende automatische Freigabe.
- 41 isolierte Geräteprüfungen für PIN-/Elternregeln und getrennte Generierungs-Autorisierung; künstliche Daten gelangen dabei nicht zum Modell.
- Der normale Build prüft zusätzlich 60 Sprach-, 26 Trainings-/Kontext- und 18 Eingabefälle.
- Live: bestätigte OAuth-Plan-Nutzung, tatsächlich verfügbare Modelle, vollständig abgeschlossene Inferenz, Erwachsenen-Entwurf mit sieben Katalogübungen, null Katalogausschluss-Konflikte, keine Gewichte und keine Freigabe. Vorschau mit allen Phasen am Gerät visuell geprüft.

Bei aktiviertem PIN-Schutz benötigt eine echte Anfrage direkt am Gerät die persönliche PIN-Einrichtung und Bestätigung des Kontoinhabers. Ohne PIN-Schutz genügt der ausdrückliche Tastendruck im Trainingsdialog. Die lokale Sicherheitsprüfung und die Browseranmeldung ersetzen diesen menschlichen Schritt nicht. Trainingshistorie und allgemeiner Import in Speediance sind weiterhin offen; die Entwürfe liegen zunächst in der Companion-Ablage und Vorschau.

Die [Speediance-Importvorbereitung](speediance-import.md) erstellt inzwischen lokale Prüfbelege und Vorschauen. Der tatsächliche allgemeine Import bleibt vom späteren Gerätetest abhängig.

## Schneller 60-Minuten-Probelauf · 02.12.2026

Die Modellauswahl bevorzugt `gpt-6.2-sol`, sofern im tatsächlichen Kontokatalog verfügbar, mit `reasoning.effort=low`. Bekannte schnelle Vorgänger sind Ausweichmodelle; ein ausdrücklich gewähltes Modell muss im Katalog vorhanden sein. Vom Katalog ausgeschlossene Denktiefen werden nicht angefordert. Es gibt keine automatische Wiederholung kostenpflichtiger Anfragen. [OpenAI beschreibt die Denktiefe als Stellgröße für Geschwindigkeit](https://developers.openai.com/api/docs/guides/reasoning).

Beim Geräteablauf wird nur das ausdrücklich ausgewählte gebundene Konto vor und nach der Inferenz aktualisiert. Der Familienabgleich ohne Profilauswahl erfasst weiterhin alle Konten. Fehlende Sitzungen werden nicht durch andere Konten ersetzt. Ausschlussprüfung und Elternfreigaben bleiben erhalten.

Ein ausdrücklich beauftragter Erwachsenen-Probelauf mit 60 Minuten, Ganzkörper, Aufwärmen, Cool-down, wenig Umbau und 30 Sekunden Pause lieferte einen ungeprüften Entwurf mit zwölf Katalogübungen und null gespeicherten Ausschlusskonflikten. Vollständige Inferenz: 15,492 s; erste Textausgabe: 5,548 s; einschließlich Modellkatalog und lokaler Nachprüfung: 16,065 s. Dies ist eine Einzelmessung, keine zugesicherte Gerätelatenz. Die Herstellerquellen wurden dabei nur aus dem gespeicherten Profilstand verwendet, weil das Gym nicht erreichbar war.

Der erste Versuch wurde wegen falscher Satzpausen verworfen. Das Antwortschema schreibt nun zusätzlich zur lokalen Prüfung die gewählte Pause phasenabhängig fest; eine einzige ausdrücklich im laufenden Auftrag vorgenommene korrigierte Wiederholung war erfolgreich. Teilantworten oder nicht bestandene Prüfungen gelten weiterhin nicht als Entwurf.

Der lokale Timing-Prüfer `scripts/workout_simulation.py` zählt vorgegebene Übungszeiten und Pausen **zwischen Sätzen derselben Übung**. Für Wiederholungsübungen ohne Tempo bleibt die Gesamtdauer unbekannt. Er erfindet keine Wiederholungsdauer und schreibt keine Kalender- oder Historieneinträge. Der Probelauf enthält 41:30 Minuten Satzzeit und 9:30 Minuten Satzpausen, insgesamt 51 Minuten; die übrigen neun Minuten sind unverteilter Budgetrest für Einrichtung und Wechsel. Herstellerkonventionen, Seitenwechsel, Gewichte und reale Dauer bleiben unbestätigt.

Private Vorschau, Importwunsch, Zeitprüfung und Messwerte liegen ausschließlich unter dem ignorierten Diagnoseverzeichnis. Der Entwurf wurde nicht freigegeben, nicht übertragen und nicht im Kalender gespeichert. Der allgemeine Import ist weiterhin separat zu verifizieren; siehe [Importvorbereitung und Kalender](speediance-import.md).

Ab 0.10.3 ist neben dem PIN-Schutz auch die lokale Kinderplan-Freigabepflicht unabhängig einstellbar. Standardmäßig bleibt sie aktiv. Das hebt die bestehenden Grenzen für KI-Anfragen und Kinderinformationen nicht auf. Details: [Familieneinstellungen](parent-mode.md#optionale-kinderplan-freigabe-ab-0103).
