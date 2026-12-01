# Extrahierte Gym-Monster-Steuerbefehle

## Ergebnis und Beleggrenze

Die auf dem Gerät installierte Speediance-App `com.speediance.faraday` **3.14.01 (31401)** enthält die unten aufgeführten Befehlskennungen. Das ist ein statisch belegter Funktionskatalog für den Ausbau von Monster Companion, keine vollständig rekonstruierte oder vom Hersteller freigegebene externe API. Es wurden bei dieser Untersuchung keine Last-, Trainings-, Kalibrier- oder Motorbefehle ausgeführt.

Die Beschreibungen sind aus Bezeichnern, passenden Antwortkennungen und Meldungstexten abgeleitet. Sie sind keine vom Hersteller dokumentierten deutschen Sprachformulierungen. Auch Funktionen anderer Gerätemodelle können in derselben App enthalten sein. Sichtbarkeit, Berechtigung und tatsächliche Unterstützung auf diesem Gym Monster sind je Funktion noch zu prüfen.

## Befehlsliste

### Training und Ablauf

| Kennung | Funktion | Parameter / Grenzen |
|---|---|---|
| `start_training` | Training starten | Aktuelle Seite/Trainingsauswahl; Startbedingungen ungeprüft |
| `end_training` | Training beenden | Bestätigungsdialog und Speichern ungeprüft |
| `pause_or_resume` | Training pausieren oder fortsetzen | Rückmeldungen weisen auf Kursbetrieb hin |
| `start_new_exercise` | Neue Übung starten | Übung/Auswahl und Seitenkontext ungeprüft |
| `end_current_exercise` | Aktuelle Übung beenden | Seitenkontext ungeprüft |
| `switch_action_group` | Satz/Übungsgruppe wechseln | Vorheriger/nächster Satz; Kurskontext laut Rückmeldungen |
| `skip_rest` | Pause überspringen | Aktive Pause erforderlich |
| `increase_rest_time` | Pausenzeit verlängern | Zeitwert und Einheit ungeprüft |
| `set_rep_count` | Wiederholungsziel setzen | Anzahl; Gültigkeitsbereich ungeprüft |
| `set_training_time` | Trainingsdauer setzen | Zeitwert und Einheit ungeprüft |
| `reset_exercise_record` | Übungsaufzeichnung zurücksetzen | Rückmeldung: nur freies Training |

### Gewicht und Trainingsmodus

| Kennung | Funktion | Parameter / Grenzen |
|---|---|---|
| `start_weight` | Gewicht/Last einschalten | Lastaktivierung; setzt keinen sicheren Startzustand voraus |
| `end_weight` | Gewicht/Last ausschalten | Nicht als hardwareseitiger Not-Aus nachgewiesen |
| `toggle_weight` | Gewicht ein-/ausschalten | Umschaltbefehl; Zustandsprüfung erforderlich |
| `set_weight` | Gewicht absolut einstellen | Zahl; Rückmeldungen für kg/lbs sowie links/rechts/beide |
| `increase_or_decrease_weight` | Gewicht erhöhen oder verringern | Richtung/Betrag; Rückmeldungen auch für Seiten |
| `query_weight` | Aktuelles Gewicht abfragen | Links/rechts/beide in Rückmeldungen |
| `switch_weight_mode` | Trainings-/Widerstandsmodus wechseln | Zielmodus; exakte erlaubte Enumwerte ungeprüft |
| `switch_accessory_mode` | Zubehörmodus wechseln | Zubehör; Rückmeldungen nennen Einschränkungen für Rudern/Ski/Pilates |
| `set_chain_weight` | Ketten-Zusatzgewicht setzen | Betrag/Seite; Rückmeldungen setzen Kettenmodus voraus |
| `increase_or_decrease_chain_weight` | Ketten-Zusatzgewicht verändern | Richtung/Betrag; nicht bei Isokinetik/Rudern/Ski laut Rückmeldungen |
| `set_eccentric_weight` | Exzentrisches Zusatzgewicht setzen | Betrag/Seite; Exzentrikmodus erforderlich laut Rückmeldungen |
| `increase_or_decrease_eccentric_weight` | Exzentrisches Zusatzgewicht verändern | Richtung/Betrag; nicht bei Isokinetik/Rudern/Ski laut Rückmeldungen |
| `toggle_spotter` | Spotter umschalten | Rückmeldungen: freies Training, Standard-/Exzentrikmodus |
| `set_speed` | Isokinetische Geschwindigkeit setzen | Wert/Seite; Einheit und Grenzen ungeprüft |
| `increase_or_decrease_speed` | Isokinetische Geschwindigkeit verändern | Richtung/Betrag; Isokinetikmodus laut Rückmeldungen |
| `query_speed` | Geschwindigkeit abfragen | Rückmeldungen nennen beide Seiten |
| `set_gear` | Widerstandsstufe setzen | Stufe; model-/modusabhängig, Grenzen ungeprüft |
| `adjust_gear` | Widerstandsstufe verändern | Richtung/Betrag ungeprüft |
| `query_resistance` | Widerstand abfragen | Rudern/Ski-Kontext in zugehörigen Rückmeldungen |
| `toggle_resistance_mode` | Widerstandsregelung umschalten | Automatisch/manuell in Rückmeldungen; Ruderkontext |
| `adjust_spring` | Virtuelle Pilates-Federn verändern | Rückmeldungen: hinzufügen/entfernen, Anzahl und Farbe |

### Navigation und Trainingsanzeigen

| Kennung | Funktion | Parameter / Grenzen |
|---|---|---|
| `enter_training` | Trainingsbereich öffnen | Seite/Zielkontext ungeprüft |
| `enter_free_training` | Freies Training öffnen | Weitere Auswahl ungeprüft |
| `enter_all_training` | Alle Trainings öffnen | Navigation; keine Trainingsausführung belegt |
| `enter_my_templates` | Eigene Vorlagen öffnen | Navigation; Vorlagenauswahl ungeprüft |
| `open_left_action_list` | Übungsliste öffnen | Aktuelle Trainingsseite |
| `exit_action_list` | Übungsliste schließen | Aktuelle Trainingsseite |
| `enter_action_explanation` | Übungserklärung öffnen | Aktuelle Übung |
| `exit_action_explanation` | Übungserklärung schließen | Geöffnete Erklärung |
| `enter_safety_rope_setting` | Sicherheitsseillänge einstellen öffnen | Nicht bei Pilates/Rudern/Ski laut Rückmeldungen |
| `confirm_safety_rope_setting` | Sicherheitsseillänge bestätigen | Kalibrier-/Positionierungsablauf ungeprüft |
| `show_power` | Leistungsanzeige einblenden | Seiten-/Moduseinschränkungen in Rückmeldungen |
| `show_range_of_motion` | Bewegungsumfang einblenden | Seiten-/Moduseinschränkungen in Rückmeldungen |
| `exit_training_report` | Trainingsbericht verlassen | Navigation |

### Musik, Lautstärke und Display

| Kennung | Funktion | Parameter / Grenzen |
|---|---|---|
| `skip_next` | Nächster Musiktitel | Musikadapter; Spotify-Zuordnung separat |
| `skip_previous` | Vorheriger Musiktitel | Musikadapter; Spotify-Zuordnung separat |
| `set_repeat_mode` | Musik-Wiederholmodus setzen | Rückmeldung nennt Einzeltitel/Sequenz; Enumwerte ungeprüft |
| `set_shuffle_mode` | Zufallswiedergabe setzen | Wert/Enum ungeprüft |
| `set_volume` | Lautstärke absolut setzen | Rückmeldungen unterscheiden System, Hintergrundmusik, Coach und Training |
| `increase_or_decrease_volume` | Lautstärke verändern | Zielkanal/Richtung/Betrag |
| `mute_volume` | Stummschalten | Zielkanal ungeprüft |
| `set_brightness` | Displayhelligkeit setzen | Wert/Skala ungeprüft |
| `increase_or_decrease_brightness` | Displayhelligkeit verändern | Richtung/Betrag |

## Weitere Hinweise aus dem Code

- Musik starten/pausieren ist durch die Rückmeldungen `sv_music_playing` / `sv_music_paused` und den universellen Musikadapter belegt. Die dazugehörigen eigenständigen Intentkennungen wurden nicht eindeutig rekonstruiert und stehen deshalb nicht als zusätzliche Tabellenzeilen im Katalog. Spotify-Start/Pause funktioniert bereits über den eigenen Medienpfad unseres Overlays.
- Gewichtsabfragen und Rückmeldungen unterscheiden links, rechts und beide Seiten. Auch Ketten- und Exzentrikgewicht haben eigene Abfragerückmeldungen; ein separater öffentlicher Abfragebefehl ist dadurch noch nicht belegt.
- Spotter hat Rückmeldungen für an, aus, bereits an/aus und aktuellen Zustand. `toggle_spotter` allein belegt noch keine expliziten externen Ein-/Aus- oder Abfrageparameter.
- Pilates-Rückmeldungen nennen virtuelle Federn in Blau, Grün, Pink, Lila, Rot und Gelb sowie Anzahl-, Gewichts- und Verfügbarkeitsgrenzen. Die konkreten Grenzwerte sind nicht rekonstruiert.
- Zusätzliche Kennungen wie `adjust_weight`, `adjust_speed`, `adjust_training_element`, `adjust_level`, `toggle_resistance` und `toggle_speed` sind vorhanden. Ob sie eigenständige Intents, interne Hilfsfunktionen oder Aliase sind, bleibt offen; sie werden nicht zusätzlich als gesicherte Bedienfunktionen gezählt.

## Bildschirm um 180° drehen – ergänzter Steuerbefehl

**Ja: Der GMVoice-Helfer erkennt `FLIP` und erzeugt dafür die native Route `flip-screen` mit dem Zielwert `0` oder `180`.** Es geht um das Umdrehen des Bildes, nicht um den Wechsel zwischen Hoch- und Querformat.

Die belegte Aufrufkette ist `dispatchLine` → `doFlipNative` → `NativeCmd.flipTarget` / `NativeCmd.flip`. `NativeCmd.flip` akzeptiert ausschließlich 0 und 180 und erzeugt `Route("flip-screen", [Zielwinkel])`. `flipTarget` bildet die gelesenen Rotationszustände 2/3 auf Ziel 0 und andere Zustände auf Ziel 180 ab. `FLIP` ist somit eine zustandsabhängige Umschaltaktion; die interne Route verwendet dagegen einen absoluten Zielwinkel.

Bei nicht verfügbarem nativem Weg enthält der Helfer einen Rückfall auf die Speediance-Bedienoberfläche: `doFlip` / `menuFlip` suchen das Drehsymbol beziehungsweise bedienen das Menü und prüfen eine Rotationsänderung. In der Speediance-App selbst sind passend dazu `icon_navigation_flip`, `screen_rotation` und `TrainingManualRotateControl` vorhanden. Diese Bezeichner allein belegen noch keinen direkt von unserem Overlay aufrufbaren Intent.

Vorgesehene deutsche Sprachbefehle wären „Bildschirm drehen“ sowie explizit „Bildschirm normal“ / „Bildschirm umdrehen“. „Bildschirm drehen“ ist seit Overlay 0.1.2 implementiert und auf dem Gerät ohne Root getestet, direkt über die normalen Android-Systemeinstellungen. Die beiden anderen Formulierungen bleiben Vorschläge. Details: [Einrichtung und Gerätetest](screen-rotation.md). Der GMVoice-Aufrufweg wurde weiterhin nicht ausgeführt. Der Eintrag ergänzt den Katalog der 54 Speediance-Kennungen als gesondert belegter GMVoice-Steuerweg.

## Systemfunktionen außerhalb des Trainingskatalogs

Die native Android-Seite definiert Flutter-MethodChannels für `installApk`, `rebootMachine`, `shutdownDevice`, `setTimeZone`, `hasWriteSecureSettingsPermission`, `startSystemOta` und `rebootSystem`. Dazu kommen Bluetooth-Funktionen etwa für Scan, Verbindung, gekoppelte Geräte und A2DP-Modus. Diese Aufrufe sind zunächst interne Verbindungen innerhalb der Speediance-App. Unser Overlay kann sie nicht allein aufgrund ihrer Namen aufrufen.

Installieren, Updates, Neustart und Zeitzone gehören in einen gesonderten Verwaltungsumfang. Sie sind keine bereits nachgewiesenen Sprachbefehle. Es wurde nichts davon ausgeführt.

## Vorhandener GMVoice-Helfer

Die ebenfalls installierte Drittanbieter-App `com.gmvoice.advanceddongle` 1.4.30 enthält einen Textbefehlsverteiler und einen lokalen Socket-Server. Dessen Verteiler erkennt unter anderem:

| Erkannte Kennungen | Statisch erkennbarer Bezug |
|---|---|
| `SETW:`, `SETKG:`, `ADJW:`, `EXTRAKG:` | Gewicht setzen/ändern und Zusatzgewicht |
| `TURNON`, `TURNOFF` | Last-/Bedienaktion; genaue Ausführungsbedingungen offen |
| `MODE:`, `RESMODE:`, `STEP:` | Modi und schrittweise Anpassung |
| `SPOT:`, `SPOTRESET` | Spotter |
| `PR`, `PADD:`, `PCLR`, `PBAND:` | Pilates/Federn |
| `SKIP`, `SKIP:`, `SKIPN:`, `RESTP:`, `SEC15`, `CONT` | Satz-/Pausenablauf; genaue Syntax offen |
| `SAFE:`, `PLAYP:`, `SWITCH` | Weitere Trainings-/Seitenaktionen; genaue Semantik offen |
| `READ`, `STATE`, `TREE`, `LOG`, `DIAG`, `VER`, `PING` | Status-/Diagnosefunktionen |

Dieser Abschnitt dokumentiert ausschließlich den Extraktionsbefund. **Monster Companion verwendet diesen Helfer und seine Steuerprotokolle nicht.** Codepfade enthalten sowohl Bediengesten als auch native Aufrufe mit versionsabhängigen Offset-Profilen und Daemon-Abhängigkeiten. Es wurde kein Socket-Befehl gesendet und kein solcher Daemon gestartet. Rootfreiheit, erlaubte Parameter und Kompatibilität müssen für einen konkreten Integrationsweg noch geklärt werden. Zugangsdaten-/Konten-, generische Eingabe- und Verwaltungsfunktionen dieses Helfers sind kein Sprachsteuerungsumfang.

## Extraktionsmethode und nächste technische Prüfung

1. Die unveränderte installierte APK lokal gelesen; native DEX-Methoden und Flutter-AOT-Bezeichner untersucht.
2. Kurze ASCII-Snapshotkennungen anhand ihrer Längenpräfixe extrahiert, um angehängte Metadatenbytes aus normalen `strings`-Ausgaben zu vermeiden. Das Verfahren ist eine gezielte Heuristik, kein vollständiger Dart-Decompiler.
3. Kennungen mit Antworttexten und Voice-Komponenten wie `voice_intent_handler.dart`, `global_voice_intent_handler.dart`, `universal_voice_command_executor.dart` und `intent_response_map.dart` abgeglichen. Nicht jeder Tabellenpunkt hat bereits eine rekonstruierte Aufrufkette.
4. Zunächst Statuslesezugriff, Seitenkontext und einen rootfreien Aufrufweg prüfen. Danach Parameter, Einheiten, Wertebereiche, Seitenabhängigkeiten und Fehlerantworten je Befehl verifizieren. Erst dann einzelne physische Funktionen unter direkter Aufsicht testen.

Für Sprachsteuerung sollten absolute Zielwerte und explizites Ein/Aus gegenüber blindem Umschalten bevorzugt werden. Der gemeldete Gerätezustand muss vor einer Laständerung bekannt sein; Spracherkennung ersetzt keinen physischen Not-Aus.

Der maschinenlesbare Katalog mit Belegoffsets und ausdrücklich offenen Ausführungsprüfungen steht in [device-commands.json](device-commands.json). APKs, Rohdisassemblierung und private Diagnosedaten bleiben außerhalb des Git-Repositories.
