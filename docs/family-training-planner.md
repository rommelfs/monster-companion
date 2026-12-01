# Trainingsplaner für mehrere Benutzer

> Aktueller Gerätetest: Vier Hersteller-Kontenkennungen rootfrei gelesen, aktiven Profilwechsel zwischen zwei Erwachsenenkonten und Rückkehr bestätigt. Blacklist-/Einschränkungs- und Einzelmuskelwerte bleiben offen. [Befund und Leseprobe](profile-context-investigation.md).

## Gewünschtes Verhalten

Ein KI-Zugang gehört dem erwachsenen Kontoinhaber; mehrere lokale Trainingsprofile bleiben davon getrennt. Das Gym-Profil bestimmt, wem ein Plan gehört. Die KI-Anmeldung bestimmt, wer einen neuen Entwurf erzeugen darf. Es gibt keine gemeinsame ChatGPT-Anmeldung für Kinder und keine Weitergabe des Account-Passworts.

Freigegebene Trainings bleiben dauerhaft erhalten und können ohne erneuten KI-Aufruf wieder ausgewählt werden. Eine neue Generierung erzeugt einen neuen Entwurf bzw. eine neue Version. Bereits freigegebene Versionen werden nicht still überschrieben oder durch eine neue Unterhaltung ersetzt.

Das ist das vereinbarte Zielbild, **noch kein implementierter Familienmodus**. Der bisherige Gerätetest belegt nur Anlegen und Wiederlesen einer Vorlage im gerade aktiven Speediance-Profil.

## Einfacher Ablauf

1. Das Overlay zeigt das aktive Gym-Profil. Fehlende oder widersprüchliche Zuordnung verhindert das Speichern.
2. „Meine Trainings“ zeigt freigegebene passende Pläne. „Training wünschen“ bzw. „Training zusammenstellen“ fragt Dauer, Trainingsart, verfügbare Ausrüstung und Ausschlüsse ab.
3. Ein neuer Wunsch ist zunächst lokal. Im Elternmodus öffnet der Kontoinhaber ihn und startet die KI-Erstellung selbst. Die Aktivität eines anderen Familienmitglieds darf keine Anfrage unter seinem persönlichen ChatGPT-Abo auslösen.
4. Ein Erwachsener prüft den vollständigen Entwurf. Nach Freigabe und erfolgreicher Speediance-Ablage ist die neue Version auswählbar. Trainingsstart und Lastaktivierung sind kein Bestandteil der Planerstellung.

Für Einschränkungen werden konkrete Übungsausschlüsse und Grenzen gespeichert. Eine Angabe wie „kein Bauch“ muss präzisiert werden: Der Ausschluss gezielter Bauchübungen garantiert nicht, dass andere Übungen keine Rumpfbelastung verursachen. Die App diagnostiziert keine Verletzungen und erklärt einen Plan nicht allein aufgrund eines KI-Ergebnisses als medizinisch geeignet.

## Profile, Freigaben und Namen

Die spätere Datenhaltung benötigt stabile `profile_id`, `plan_id`, `version_id`, `approval_status`, Freigabezeitpunkt und Freigabe durch eine berechtigte Person. Zusätzlich sind die bestätigte Speediance-Zielprofil-ID, Vorlagen-ID und der gespeicherte Inhalt abzugleichen. Anzeigenamen allein sind keine sichere Zuordnung. Profilwechsel während der Bearbeitung macht einen erneuten Abgleich erforderlich.

Kinder sehen kurze freundliche Namen wie „Superhelden-Runde“ oder „Dschungel-Abenteuer“. Erwachsene sehen zweckmäßige Namen wie „Pull · 30 Minuten · Rücken/Bizeps“. Die Benennung ändert weder die stabile Plan-ID noch die technischen Trainingsdaten. Änderungen an einem freigegebenen Plan werden wieder als Entwurf behandelt; die vorhandene freigegebene Version bleibt auswählbar, bis sie ausdrücklich ersetzt oder zurückgezogen wird.

Freigegebene Pläne sollen App-Updates und Neustarts überstehen. Erforderlich sind eine dauerhafte lokale Datenbank und ein Wiederherstellungs-/Abgleichkonzept mit den gespeicherten Speediance-Vorlagen. Ein Gesprächsverlauf oder flüchtiger UI-Zustand ist keine Planablage. Profile, tatsächliche Familiennamen und Gesundheitsdaten gehören nicht ins öffentliche Repository.

## Persönlicher ChatGPT-Zugang

OpenAI bietet für lokale Open-Source-Apps einen offiziellen „Sign in with ChatGPT“-Weg mit optionaler Nutzung eines berechtigten ChatGPT-Plans an. Registrierung, OAuth, tatsächlich gewährte Berechtigungen und Android-/Browser-Rückkehr sind noch zu implementieren und zu testen. Identitätsanmeldung alleine erlaubt keine Modellanfragen und gibt keinen Zugriff auf frühere ChatGPT-Unterhaltungen oder Erinnerungen.

- [Offizieller Einstieg](https://developers.openai.com/siwc/quickstart)
- [Lokale Open-Source-Integration](https://developers.openai.com/cookbook/articles/sign-in-with-chatgpt)
- [Nutzungsbedingungen: Anfragen des angemeldeten Benutzers, keine Nutzung eines Abos durch andere Benutzer](https://openai.com/policies/sign-in-with-chatgpt-terms/)

Eine normale API-Anbindung bleibt eine mögliche Alternative mit getrennter API-Abrechnung. Sie wird hier nicht eingerichtet. Ein persönlicher ChatGPT-Login wird nicht als gemeinsam nutzbarer API-Schlüssel behandelt.

## Kinderprofile

Für unter 13-Jährige ist kein eigener ChatGPT-Login vorgesehen. Kinder können lokale Trainingswünsche und bereits von Erwachsenen freigegebene Pläne sehen; die eigentliche ChatGPT-Interaktion führt der erwachsene Kontoinhaber durch. Eine direkte KI-Anwendung für Kinder wäre eine getrennt zu prüfende Integration. Insbesondere dürfen personenbezogene Daten unter 13-Jähriger nicht ungeprüft an eine API übertragen werden; OpenAI verlangt dafür zuvor eingerichtete Zero Data Retention.

- [ChatGPT-Mindestalter](https://help.openai.com/en/articles/8313401-is-chatgpt-safe-for-all-ages)
- [OpenAI-Anforderungen für API-Anwendungen mit Minderjährigen](https://developers.openai.com/api/docs/guides/safety-checks/under-18-api-guidance)

Der Elternmodus ist ein Bedien- und Freigabekonzept für Companion, keine hardwareseitige Kindersicherung. Er ersetzt keine Aufsicht am Gym Monster. Die Herstellerhinweise verlangen, Kinder nicht unbeaufsichtigt an das Gerät zu lassen: [Gym-Monster-Handbuch](https://image.speediance.com/manual/Gym_Monster_Product_Manual.pdf).

## Profilkontext für MCP und Trainingsauswahl

Jede spätere Planer-Anfrage benötigt einen serverseitig bestimmten Profilkontext. Die KI darf die Profilzuordnung nicht anhand eines Namens oder einer frei angegebenen Benutzer-ID wechseln. Die Auswahl eines anderen Zielprofils ist eine ausdrückliche Bedienaktion des berechtigten Erwachsenen; die Bindung an das aktive Speediance-Profil wird vor dem Speichern erneut geprüft.

Der Kontext soll enthalten:

| Daten | Verwendung |
|---|---|
| Profilwünsche und Voreinstellungen | Dauer, Split/Trainingsart, bevorzugte Übungen, verfügbare Ausrüstung, gespeicherte Präferenzen |
| Companion-Ausschlüsse | Explizit ausgeschlossene Bewegungen und Vorgaben des Benutzers bzw. Elternmodus |
| Speediance-Blacklist | Herstellerseitig ausgeschlossene Bewegungen; mit Companion-Ausschlüssen zusammenführen |
| Speediance-Einschränkungen | Verletzungsbezogene Bewegungseinschränkungen und weitere Restriktionshinweise |
| Speediance-Muskelfrische | Muskelzustand und zugehöriger Zeitbezug; passende Übungen und freigegebene Pläne priorisieren |
| Herkunft und Aktualität | Pro Quelle Profilbindung, Lesezeit, Herstellerzeit soweit verfügbar, Status bekannt/fehlend/Fehler |

Zuerst werden Bewegungsverbote, Einschränkungen und Profilfreigaben geprüft. Erst danach werden die verbleibenden Möglichkeiten nach Wünschen und Muskelfrische sortiert. Ein hoher Frischewert darf keine Verletzungseinschränkung aufheben. Fehlende oder veraltete Werte werden nicht als frischer Muskel bzw. leere Blacklist behandelt. Unklare harte Einschränkungen verhindern eine automatische neue Empfehlung.

Auch bestehende freigegebene Pläne werden bei der Auswahl gegen aktuelle Ausschlüsse geprüft. Ein inzwischen unpassender Plan bleibt gespeichert, wird aber mit dem konkreten Konflikt gekennzeichnet und nicht still verändert. Eine inhaltliche Anpassung ist eine neue Version mit erneuter Freigabe. Muskelzustände können die Reihenfolge der heute vorgeschlagenen Pläne beeinflussen, ohne die gespeicherte Planversion umzuschreiben. Damit bleibt die Bibliothek erhalten, während neue Hinweise berücksichtigt werden.

### Lokaler Befund in Speediance 3.14.01

Die statische Herstelleranalyse enthält konkrete Bezeichner:

- Blacklist: `isBlacklisted`, `isPreferenceBlacklist`, `_toggleBlacklist`.
- Einschränkungen: `isInjuryLimit`, `CourseActionRestrictionTags`, `injury_management_avoid_body_parts`.
- Muskelzustand: `MuscleStatusSummary`, `muscleLoadStatus`, `muscleLoadStatusTime`, `muscle_status_ready`, `muscle_status_recovering`, `muscle_status_overload`, `muscle_status_inactive`.

Das belegt entsprechende Datenmodelle/Funktionen in der installierten App. **Profilbezogenes Auslesen dieser Werte und der vollständigen Bewegungs-Blacklist ist noch nicht implementiert oder am Gerät bestätigt.** Die Bezeichner allein liefern weder die aktuelle Liste noch verlässliche numerische Frischewerte. Es wurden für diese Analyse keine Einschränkungen, Favoriten oder Blacklist-Einträge verändert. Die künftige MCP-Schnittstelle muss zunächst lesend diesen Profilkontext liefern können, bevor die KI ihn für die Planung verwendet.

### Zusätzliche rein lesende UI-Prüfung

Die auf der Startseite erreichbare Muskelbereitschaft lässt sich öffnen. Im geprüften Zustand lieferte Android Accessibility dort eine allgemeine Erholungsmeldung, aber keine einzeln benannten Muskelzustände mit Zeitstempel. Ein solcher Gesamthinweis genügt nicht als vollständiger Frische-Datensatz für die Übungsauswahl. Einzeldaten, Profilkennung und Aktualität müssen daher noch über einen belegten Leseweg erschlossen werden. Es wurde kein Profil gewechselt und kein Training gestartet.
