# Elternmodus mit optionalem PIN-Schutz und optionaler Freigabepflicht · 0.10.3

Im Detailmenü des Overlays öffnet „Elternmodus öffnen“ die Elternprüfung, bei aktiviertem PIN-Schutz zunächst die PIN-Abfrage. Alternativ ist der Modus über „Familientraining“ erreichbar. Die Freigabe erfolgt am Gym Monster und macht genau diese Planversion unmittelbar in der Companion-Kinderansicht auswählbar. Trainingsstart und allgemeiner Speediance-Planimport bleiben getrennte, bislang nicht implementierte Schritte.

## Einrichtung und Bedienung

1. Der Kontoinhaber koppelt einmalig den vorhandenen lokalen Familienplaner mit der App. Dafür ist der private Freigabeschlüssel auf seinem Rechner erforderlich.
2. Bei gewünschtem PIN-Schutz werden auf dem Gerät der einmalige Einrichtungscode vom Rechner und eine selbst gewählte PIN mit 6 bis 12 Ziffern eingegeben. Es gibt keine Standard-PIN. Die PIN wird zur Bestätigung zweimal verlangt.
3. Nach dem Entsperren wählt der Elternteil das Kinderprofil. Die Ansicht zeigt ausgeschlossene Muskeln und Übungen sowie die vorhandene Beschwerdezusammenfassung. Ungeklärte Hinweise bleiben eine Sperre; sie werden nicht durch die PIN übergangen.
4. Jeder neue Entwurf wird mit Name, Version, Dauer, sämtlichen Übungen, Sätzen, Wiederholungen, Zeit, Pausen und expliziten Gewichten angezeigt. Nicht festgelegte Sätze, Wiederholungen und Gewichte werden als solche kenntlich gemacht.
5. Am Ende der Prüfung führt „Prüfung abschließen“ zu einer eigenen Bestätigung. Erst nach Ankreuzen der Prüfungserklärung wird „Für … freigeben“ bedienbar.
6. Die App speichert die Freigabe dauerhaft und sperrt den Elternmodus danach wieder. Neue oder geänderte Versionen benötigen eine eigene Prüfung. Bereits passende freigegebene Versionen bleiben erhalten.

Verlassen der Familienansicht, Hintergrundwechsel und zwei Minuten ohne Bedienung sperren den Modus. Private Dialoge werden geschlossen. Nach fünf falschen Eingaben gilt zunächst eine fünfminütige Sperrzeit; weitere Fehlversuche verlängern sie bis auf eine Stunde. Die Sperrzeit übersteht einen App-Neustart und verwendet innerhalb desselben Gerätestarts zusätzlich die monotone Uhr. Ein Wechsel des sichtbaren Familienprofils entsperrt den Elternmodus nicht.

Die PIN kann nach dem Entsperren geändert werden. Eine Wiederherstellung vergessener PINs über den Rechner ist noch nicht implementiert; es gibt keinen ungeschützten Zurücksetzen-Knopf. Die erste Einrichtung darf nicht von einem Kind übernommen werden, weshalb der Einrichtungscode ausschließlich auf dem Rechner des Kontoinhabers liegt.

## Kopplung und Abgleich

Einmalig, nach vorhandenem `bootstrap` der [Familienablage](family-training-planner.md):

```sh
python3 scripts/family_planner.py pair-parent-device \
  --owner-key diagnostics/family/owner.key \
  --setup-output diagnostics/family/parent-setup.json \
  --code-output diagnostics/family/parent-setup-code.txt
adb -s DEVICE:PORT push diagnostics/family/parent-setup.json \
  /sdcard/Android/data/de.monstercompanion.app/files/parent-setup.json
```

Die App übernimmt die Einrichtungsdatei beim Öffnen der Familienansicht in ihren privaten Speicher und entfernt die Übertragungsdatei. Der einmalige Code wird am Rechner gelesen, nicht in Repository, Chat oder Diagnoselogs ausgegeben. Nach erfolgreicher Übernahme kann die lokale Übertragungsdatei entfernt werden. Die App lehnt eine stille Neukopplung ab. Der private bisherige Freigabeschlüssel bleibt auf dem Rechner.

Danach genügt für den regulären Abgleich:

```sh
python3 scripts/sync-family-device.py --serial DEVICE:PORT \
  --owner-key diagnostics/family/owner.key --use-device-sessions
```

Der Befehl liest zuerst die aktuellen Herstellerquellen aller gebundenen Konten. Er übernimmt danach authentifizierte Gerätefreigaben mit erneutem Plan-/Kontextabgleich und überträgt die Kinder-/Erwachsenenansicht sowie neue Eltern-Prüfunterlagen. Beim nächsten Öffnen der Familienansicht übernimmt Android die privaten Unterlagen. Änderungen oder fehlende Quellen werden nicht still durch andere Konten ersetzt.

Der Abgleich ist derzeit ein bewusst gestarteter Vorgang am verbundenen Rechner. Innerhalb der begrenzten Gültigkeit bereits übertragener Unterlagen ist die Elternfreigabe am Gerät auch ohne laufenden Rechner möglich. Neue Entwürfe müssen weiterhin über den Host-Planer erstellt und übertragen werden. Die App erzeugt keine KI-Pläne und sendet keine Modellanfragen.

Die einzelnen Schritte bleiben ebenfalls verfügbar:

```sh
python3 scripts/family_planner.py export-parent-review diagnostics/family/parent-review.json \
  --owner-key diagnostics/family/owner.key
python3 scripts/family_planner.py import-parent-receipts diagnostics/family/parent-approvals.json \
  --owner-key diagnostics/family/owner.key
```

Die Android-Ausgangsdatei `parent-approvals.json` enthält nur authentifizierte Freigabeereignisse, keine PIN oder Beschwerden. Ein wiederholter Import derselben Ereignisse ist ohne zusätzliche Freigabe idempotent. Veraltete Prüfzeitfenster, falsche Geräte/Profile, geänderte Hashes und nicht passende Entwürfe werden abgelehnt. Jede Freigabe wird einzeln geprüft; ein Batch mit späterem Fehler hebt bereits gültig übernommene Ereignisse nicht wieder auf.

## Schutzgrenzen und Ablage

- PIN: zufälliger Salt und PBKDF2-HMAC-SHA256 mit 210.000 Durchläufen; keine PIN im Klartext. Eingabeprüfung läuft außerhalb des UI-Threads.
- Gerätespezifisches Kopplungsgeheimnis: nur auf dem privaten Rechner und in der App; Android speichert es mit einem Schlüssel aus Android Keystore über AES-GCM geschützt.
- Prüfunterlagen und Freigabeereignisse: HMAC-SHA256 über die exakten UTF-8-Nutzdaten. Profile, Plan-ID, unveränderliche Version, Inhaltshash, Einschränkungshash, Prüfunterlagen-ID und Zeitfenster werden verbunden. Nicht authentifizierte Dateien erzeugen keine Gerätefreigabe.
- Entwürfe und Beschwerdetexte: nach dem Import im privaten App-Speicher; die normale Kinderansicht erhält nur freigegebene, weiterhin passende Pläne. Private Dialoge blockieren Screenshots und App-Vorschaubilder über `FLAG_SECURE`.
- Vor jeder Gerätefreigabe werden zusätzlich die aktuell übertragenen öffentlichen Familienhinweise abgeglichen. Der spätere Host-Import prüft nochmals den gegenwärtigen Quellenstand. Geänderte Beschwerde- oder Verletzungssperren werden nicht durch eine frühere PIN-Eingabe aufgehoben.
- Die Berechtigungsgrenze ist die unveränderte App samt privatem Android-Speicher und der private Rechner. Dies ist keine Absicherung gegen Root, eine ersetzte App oder Zugriff auf die vertraute ADB-Verwaltung. Die App behält `allowBackup=false` und besitzt keine Internetberechtigung.

Eine fehlgeschlagene Übertragung der Abgleichkopie löscht keine bereits privat gespeicherte Freigabe. „Freigaben zum Abgleich bereitstellen“ erzeugt die Kopie erneut. App-Updates erhalten den privaten Bestand; Deinstallation oder Löschen der App-Daten ist keine PIN-Wiederherstellung.

## Validierung

77 Python-Tests bestehen, davon sechs neue Tests für Kopplung, authentifizierte Unterlagen und Rückübernahme, Manipulation, Profil-/Versionsbindung und geänderte Einschränkungen. Der normale Build prüft zusätzlich 60 Sprachfälle sowie 24 Trainingsrichtlinien und zwei Kontextfälle.

Ein getrennt gebauter Instrumentation-Test hat auf dem Gym Monster 38 Prüfungen bestanden. Er verwendet ausschließlich synthetische Pläne, einen eigenen privaten Ordner und einen getrennten Keystore-Alias. Unter anderem geprüft: falscher Einrichtungscode, PIN-Wechsel, persistierende Sperrzeit, abgelaufene Sitzung, falsche Plan-/Kontexthashes, veränderte Familienhinweise, manipulierte Prüfdateien, dauerhafte lokale Freigabe, doppelte Freigaben, der konkrete Prüf-/Bestätigungsdialog und Verriegelung beim Verlassen. Ein festes HMAC-Testprotokoll stimmt zwischen Java und Python überein. Echte Familienpläne wurden dabei weder angelegt noch freigegeben; Trainings- und Lastaktionen waren ausgeschlossen.

### Korrektur 0.5.1

Speediance verwendet auch Übungskennungen außerhalb des 32-Bit-Bereichs. Elternprüfung und lokale Freigabeansicht lesen diese nun als `long`, damit der Titelabgleich die vollständige Kennung verwendet. Der isolierte Gerätetest nutzt dafür die künstliche Kennung `900000000000123` und prüft sowohl die vollständige Entwurfsansicht als auch die Darstellung nach einer synthetischen Freigabe.

### Importvorschau 0.7.1

In der Prüfung einer Planversion öffnet „Importvorschau“ die einzelnen Satzvorgaben in einer scrollbaren Ansicht. Bei Kinderentwürfen gehört auch dieser Dialog zur Prüfsitzung, blockiert Screenshots und wird beim Sperren geschlossen. Die Vorschau verändert keine Freigabe. Die bisherige eigene Bestätigung mit Prüfungserklärung bleibt erforderlich. Die neuen Geräteprüfungen sind vorbereitet und kompiliert, aber wegen des derzeit nicht verfügbaren Gym Monster noch nicht ausgeführt. Details: [Importvorschau](speediance-import.md).

### Native Flow 0.8.0

Die private Importvorschau verwendet das gemeinsame dunkle Design mit aufklappbaren Satzdetails. Sie bleibt im selben geschützten Dialogverwalter und ändert keine Freigabe. Die erweiterte synthetische Geräteprüfung ist kompiliert, ihre Ausführung steht aus. [Details](native-flow.md).

## Optionaler PIN-Schutz ab 0.10.2

Unter „Familientraining → PIN-Schutz einstellen“ kann der Kontoinhaber „PIN-Schutz verwenden“ abschalten. Die Einstellung gilt gemeinsam für Entwurfsanfragen und den Zugang zur Elternprüfung, unabhängig vom Erwachsenen- oder Kinderprofil. Bestehende Installationen behalten zunächst den bisherigen Schutz. Ist bereits eine PIN eingerichtet, verlangt das Abschalten die aktuelle PIN; ohne eingerichtete PIN kann auf dem bereits gekoppelten Gerät direkt ohne PIN fortgefahren werden. Eine PIN wird nicht gelöscht. Beim Wiedereinschalten gilt sie sofort wieder; andernfalls bleibt die erstmalige PIN-Einrichtung erforderlich.

Ohne PIN bleibt die Elternprüfung ein bewusster eigener Schritt. Kein Kinderplan wird dadurch automatisch freigegeben: vollständige Prüfung, Erklärung, explizite Bestätigung und Bindung an genau eine aktuelle Planversion bleiben erforderlich. Jede Person am Gerät kann bei ausgeschaltetem Schutz diese Prüfung öffnen und bestätigen. Die automatische Sperre beim Verlassen und nach Inaktivität beendet auch eine Prüfsitzung ohne PIN; ein erneutes Öffnen fragt dann keine PIN ab.

Signaturen, Profilbindung, Ausschlüsse, Bestätigungslücken und bestehende Modell-Zielgruppenregeln bleiben erhalten. Die Einstellung aktiviert keine neue KI-Generierung für Kinderprofile und überträgt keine Kinderinformationen. Weder Freigabe noch PIN-Einstellung startet ein Training.

Die Version 0.10.2 wurde installiert; 75 isolierte Geräteprüfungen bestehen. Zusätzliche Fälle prüfen den gespeicherten PIN-Verzicht, Abschalten nur nach PIN bei bestehendem Schutz, Wiederaktivierung, signierte Entwurfsanfragen ohne PIN sowie den vollständigen Kinderplan-Prüf-/Bestätigungsdialog ohne PIN. Es wurden ausschließlich künstliche Testpläne verwendet; keine echten Freigaben, Modellanfragen oder Trainingsaktionen ausgelöst. Alle 177 Python-Tests und die APK-Buildprüfungen bestehen.

## Optionale Kinderplan-Freigabe ab 0.10.3

„Familientraining → PIN-Schutz einstellen“ enthält zwei unabhängige Schalter: „PIN-Schutz verwenden“ und „Neue Kinderpläne nur nach Elternfreigabe“. Die Freigabepflicht bleibt bei bestehenden und neuen Installationen zunächst eingeschaltet. PIN ausschalten verändert sie nicht. Bei eingeschalteter Freigabepflicht bleiben die ausdrückliche Prüfung, Erklärung und Bestätigung jeder neuen Kinderplanversion erforderlich.

Wird die Freigabepflicht ausdrücklich ausgeschaltet, werden geeignete Kinderentwürfe nach dem Rechner-Abgleich direkt auswählbar. Ihre Kennzeichnung lautet „ohne Elternfreigabe“; Status `pending_parent`, fehlender Freigabezeitpunkt und tatsächliche Freigabeereignisse bleiben unverändert. Es wird keine automatische Freigabe vorgetäuscht. Eine manuelle Elternprüfung ist weiterhin möglich.

Die Android-App speichert die Einstellung privat und veröffentlicht eine signierte, revisionsgebundene Richtlinie. Der Helfer und der manuelle Familienabgleich prüfen Signatur, gekoppeltes Gerät, Revision und booleschen Wert. Die lokale Auswahl ohne Freigabe wartet auf den passenden Richtlinienstand des Helfers und auf aktuelle, passende Profil-Ausschlüsse. Beim Wiedereinschalten verschwinden unfreigegebene Entwürfe sofort aus der Auswahl, auch vor dem nächsten Abgleich. Echte Freigaben bleiben erhalten.

Ausgeschlossene Bewegungen und Muskeln, veraltete Quellen, ungeklärte Beschwerden, explizit verlangte Einzelprüfung bei Beschwerden und offene Gewichte bleiben Sperren. Die Importvorschau erfindet keine Lasten; der allgemeine Herstellerimport bleibt gesperrt. Die Einstellung ändert weder die zugelassenen Modell-Zielgruppen noch die Übertragung von Kinderinformationen. Kein Training wird dadurch gestartet.

Prüfstand 0.10.3: 183 Python-Tests und 81 isolierte Geräteprüfungen bestehen. Die neue Version ist installiert; beide Schalter wurden am echten Gerät zurückgelesen, der signierte Richtlinienabgleich bis zur Geräteansicht bestätigt und die Einstellungen per Touch-Ereignis geschlossen. Der Test der ausgeschalteten Kinderplan-Freigabe verwendet ausschließlich künstliche Profile; echte Kinderentwürfe wurden dabei nicht freigegeben. [Prüfprotokoll](optional-child-approval-validation.json).
