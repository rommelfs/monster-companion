# Wiederholbare Befehlstests ohne Lastaktivierung

**Update 0.13.2:** Die neue [gekoppelte Overlay-Steuerung](voice-0.13.2.md) besteht Gewichtsänderungen samt Rücklesen und die tatsächliche Drehung 0°→180°→0°. Die frühere 0.13.1-Drehblockade ist damit für den neuen Overlay-Pfad behoben. Die Suite prüft Gewicht und Drehung jetzt zusätzlich über separate dekodierte Sprachsegmente durch den produktiven Overlay-Dispatcher. Der historische, reine `Settings.System`-Drehtest wird ausdrücklich ausgelassen und nicht als Beleg für den neuen Pfad verwendet. Ein echter neuer BOYA-Sprechtest steht aus.

## Bedienung

Nur lokale Prüfungen, ohne Gerätezugriff:

```sh
python3 scripts/run-command-suite.py
```

Ausdrücklich aktivierte Gerätetests erfordern eine vom Benutzer geöffnete native Free-Lift-Ansicht mit ausgeschalteter Last:

```sh
python3 scripts/run-command-suite.py --live --serial DEVICE:PORT
```

Die feste Geräteliste enthält keinen Trainingsstart und keine Lastaktivierung. Es gibt keine Option zum Freischalten dieser Befehle. `load_on` wird ausschließlich als ausgeschlossener Hardwaretest protokolliert; Parser- und Auswahlregeln dürfen den Text gerätefrei prüfen. Sicherheitsprüfungen decken auch die Ablehnung unbekannter Befehle sowie allgemeiner Start-, Neustart- und Shell-Aktionen durch die Suite ab.

Die kleinen Gewichtsprüfungen laufen ausschließlich über den getrennten eigenen [ADB-Prototyp](weight-control-3.15.02.md). Sie stellen den Ausgangswert wieder her, sofern jede vorherige Änderung tatsächlich zurückgelesen wurde. Bei unbekanntem Ausgang wird kein automatischer Korrekturversuch gesendet. Die Suite schaltet Lasttasten nicht ein oder aus. `--resume-controls --skip-local` wiederholt nur Medien-, Drehungs- und Dialogprüfungen; ein vorausgegangener Gewichts-/Kontextbericht bleibt getrennt erhalten.

## Prüfebenen

- Python: Gewichtsadapter, Signaturen, Kontozuordnung, Wiederholungsvermeidung, Abbruchbedingungen und bestehende Planungs-/Importregeln. Tests ohne erforderliche externe Testdaten bleiben ausdrücklich übersprungen.
- APK-Build: 70 Sprachbeispiele, 33 Trainingsauswahlregeln und zwei Kontextfälle, 18 Formulareingaben und 31 Vorschauanzeigen.
- Lokale Android-Laufzeit: 24 Prüfungen unter anderem für fortgesetzte Sprachsegmente, Erkennungskonfidenz, Stillefilter, Medienempfänger, ausstehende Medienwünsche und begrenzte Dialoge.
- Gerät: eigene begrenzte Gewichtsbewegungen mit tatsächlichem Rücklesen, reine Auswahlprüfung bei ausgeschalteter Last, aktuelle Spotify-Kontoprüfung, Produktionsdispatcher für Musik/Lautstärke/Drehung und eigene sichtbare Schließen-Tasten.

Ein als angefordert gemeldeter Medienbefehl reicht nicht als Wiedergabenachweis. Die Geräte-Instrumentierung liest den Spotify-Wiedergabestatus zurück. Für Weiter/Zurück prüft sie tatsächliche Änderungen von Titel oder Wiedergabeposition; nicht belegbare Änderungen bleiben `unconfirmed`. Musikzustand, Lautstärke und Dreheinstellungen werden wiederhergestellt. Musiktitel und Kontonamen werden nicht in den zusammenfassenden Bericht aufgenommen.

Die Spotify-Prüfung verwendet das aktuell bestätigte Profil. Sie wechselt keine Speediance-Familienprofile und meldet niemanden neu an. Der Rechner-Helfer muss laufen. Die Suite lässt während einer laufenden Kontoprüfung keinen zweiten Oberflächenleser arbeiten; konkurrierende UiAutomation-Verbindungen würden den Test selbst stören. Sie liest stattdessen den bestehenden Statuskanal. Ein noch aktiver Kontowechsel verhindert den Start konkurrierender Folgeprüfungen.

Instrumentierung kann den Zielprozess und damit das Mikrofon vorübergehend beenden. Nach dem Test werden die eigene Bedienungshilfe als tatsächlich gebundener Dienst geprüft und das kleine Overlay neu gestartet. Andere aktive Bedienungshilfen werden nicht deaktiviert. Test-APKs und der kurzlebige eigene Gewichtshelfer werden wieder entfernt.

## Befunde am 3. Dezember 2026

Speediance 3.15.02, Overlay 0.13.1. Die unveränderte Overlay-Sprachsteuerung verwendet den neuen Gewichtsadapter noch nicht.

| Funktion | Tatsächlicher Befund |
|---|---|
| Neuer Gewichtsadapter | 14→13 kg einzeln; anschließend 13→12→13→14→13 kg. Alle Ziele und weiterhin ausgeschaltete Last zurückgelesen. |
| Gewichts-Ausgangswert | Nach der Wiederholungsreihe wieder 13 kg. |
| Pause überspringen, keine aktive Trainingspause | Korrekte Ablehnung durch die Produktionsauswahl; kein Klick. Ein positiver Test während einer echten Pause wurde nicht erzeugt. |
| Gewicht ausschalten, Last bereits aus | Produktionsauswahl erkennt den bereits ausgeschalteten Zustand. Ausschalten aus tatsächlich aktiver Last bleibt ungetestet. |
| Lauter/leiser | Produktionsdispatcher änderte 15→16→15 von maximal 25; Ausgangslautstärke wiederhergestellt. |
| Spotify pausieren | Tatsächlicher Spotify-Zustand `paused` zurückgelesen. |
| Spotify-Kontoprüfung und Rückkehr | Nach Korrektur des Rückkehrpfads und ohne konkurrierende Oberflächenleser erfolgreich. Nur das aktuelle bestätigte Familienprofil wurde geprüft. |
| Spotify abspielen | Tatsächlicher Wiedergabestatus `playing` zurückgelesen. |
| Spotify weiter/zurück | Tatsächliche Titel-/Positionsänderungen durch den Produktionsdispatcher bestätigt. |
| Bildschirm drehen | **Fehlgeschlagen:** Android-Einstellungen wechseln auf Auto=0/User=2, tatsächliche Displayrotation bleibt 0. Zusätzlich direkt über die echte Overlay-Taste bestätigt. Originaleinstellungen wiederhergestellt. |
| Trainingsdialog schließen | Eigene Ansicht geöffnet, sichtbare Schließen-Taste per ADB berührt, anschließend Speediance wieder im Vordergrund. Kein Entwurf erzeugt. |
| Interner Touch/BOYA | Anschließend von Android registriert; das ist kein manueller Finger-/Hörtest. |
| Last einschalten | Ausdrücklich ausgeschlossen. |

Die erste Spotify-Kontoprüfung blieb unbestätigt. Dabei wurde ein echter Rückkehrfehler korrigiert: Ein leerer `--es`-Parameter ging in Androids Shell-Aufruf verloren; fehlgeschlagene Prüfungen konnten dadurch zusätzlich die Rückkehr abbrechen. Die ursprüngliche Prüfursache wird jetzt bei einem zweiten Rückkehrfehler erhalten. Die Shell-Übertragung schützt außerdem vollständige Kontonamen mit Leerzeichen und Apostrophen, wie sie in Familienkonten vorkommen. Drei gerätefreie Regressionsfälle decken diese Fehler ab. Die anschließende Live-Nachprüfung bestätigte Kontoprüfung, Abspielen, Weiter, Zurück und Pause; beide Durchläufe bleiben separat protokolliert.

Rohberichte und Protokolle liegen ausschließlich im ignorierten Verzeichnis `diagnostics/command-suite/`. `passed`, `failed`, `unconfirmed`, `not_run` und `excluded` bleiben unterscheidbar. Ein fehlgeschlagener oder nicht ausgeführter Test wird nicht als bestandene Funktion zusammengefasst.

Der Prozess liefert bei fehlgeschlagenen Funktionen Exitcode 1, bei unbestätigten oder nicht ausgeführten angeforderten Fällen Exitcode 2. Die ausdrücklich ausgelassene Gewichtsgruppe einer Kontroll-Nachprüfung und die unveränderliche Lastaktivierungs-Sperre zählen nicht als Fehler. Der damalige 0.13.1-Gerätebefund blieb wegen der ausgebliebenen Bildschirmdrehung rot; die beiden neuen 0.13.2-Overlay-Integrationstests bestehen.

Die Text-/Dispatcherprüfungen sind kein neuer Ende-zu-Ende-Hörtest über BOYA. Die zuvor vom Nutzer bestätigten zwei aufeinanderfolgenden gesprochenen Musikbefehle und die ruhige Anzeige bei Stille bleiben ein separater Nachweis. Es wurden weder echtes Training, Lastaktivierung, Kalenderübernahme noch Familienfreigaben durch diese Suite ausgelöst.
