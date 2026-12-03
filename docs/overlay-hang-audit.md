# Hänger-Audit · 3. Dezember 2026

## Ergebnis und Beweisgrenze

**Ja: Companion kann eine scheinbar eingefrorene Bedienoberfläche verursachen. Ein vollständiger Gerätehänger samt ausgefallener ADB-Verbindung ist durch die Codeprüfung nicht bewiesen.** Ein modaler Trainingsdialog empfängt Eingaben; blockiert der gemeinsame App-Hauptthread, reagieren auch Schließen und die darunterliegende Speediance-Oberfläche nicht wie erwartet. Die kleinere Overlay-Leiste allein belegt diesen Effekt nicht.

Geprüft wurden Service/Fenster, Dialog-Lebenszyklen, Audio/Vosk, Bedienungshilfe, lokale Dateiabgleiche, Rotation und Rechner-Helfer. Das Gerät ist beim Audit laut Nutzer nicht erreichbar. Es liegen keine aktuellen ANR-, Kernel-, InputReader- oder Speicherdaten dieses Vorfalls vor. Die neue APK wurde deshalb nicht installiert; eine Behebung dieses konkreten Vorfalls wird nicht behauptet.

## Befunde und Änderungen in 0.11.1

| Befund | Auswirkung und Einordnung | Änderung |
| --- | --- | --- |
| Bedienungshilfe leitete native UI-Baum-Abfragen in den gemeinsamen Hauptthread. Der wartende Aufrufer hatte zwar 2 Sekunden Timeout, eine bereits laufende Hauptthread-Abfrage lief jedoch weiter. | Konkreter Pfad zu blockierten eigenen Fenstern bei langsamer/nicht antwortender Speediance-UI. Tritt auf ausdrückliche Befehle/Zustandsprüfung auf, keine permanente Baumabfrage. | Eigener einzelner Worker mit begrenzter Warteschlange statt Hauptthread; abgelaufene wartende Aufgaben werden verworfen. Baumlesen hat zusätzlich Knoten-, Tiefen- und ein kooperatives Zeitbudget. Vor Bedienaktionen werden Budget und Unterbrechung geprüft. |
| Der Baumleser sammelte höchstens 700 Knoten, lief aber weitere Kinder weiter ab und holte sie jeweils über die native Schnittstelle. | Die ursprüngliche Knotenzahl begrenzte nicht zuverlässig die Zahl weiterer Kindabfragen. | Elternschleife stoppt ebenfalls an der Grenze. Unvollständige Bäume dürfen keine Bedienaktion auslösen. Bereits erhaltene Knoten werden auch bei Laufzeitfehlern freigegeben. |
| Planungs- und Importvorschau exportierten unveränderte Outbox-Dateien wiederholt synchron auf dem UI-Thread. AtomicFile schließt dabei einen synchronen Dateiabgleich ein. | Vermeidbare Schreib-/Sync-Last alle 2 Sekunden, im Import teils zusätzlich beim Tippen. Auf langsamer oder gestörter Speicherung kann dies die UI verzögern. Kein Nachweis eines Kernelhanges. | Identische Exportinhalte werden nicht erneut geschrieben. Ein fehlender oder veränderter Export wird weiterhin wiederhergestellt. |
| Die neue Importvorschau fragte auch bei pausierter Activity weiter ab. | Hintergrundzugriffe und unnötige UI-/Dateiarbeit; allein keine belegte systemweite Blockade. | Polling bei Pause entfernen, bei Resume genau eine Schleife starten, bei Schließen endgültig entfernen. |
| AudioRecord.read verwendete blockierendes Lesen; das 12-Sekunden-Zeitlimit wurde erst nach Rückkehr aus read geprüft. | Bei nicht lieferndem USB-/Audiotreiber kann die Aufnahme trotz Zeitlimit hängen. Das betrifft zunächst den Audio-Worker, nicht direkt den UI-Thread. Modellfreigabe wartete ebenfalls hinter diesem Worker. | Nicht blockierendes Lesen mit kurzer Wartezeit bei fehlenden Daten. Abbruch und Zeitlimit werden dadurch erneut geprüft. Android-Treiberaufrufe wie Öffnen/Stop/Release sind damit nicht generell interruptierbar. |
| Gleiche Erkennungsteilergebnisse wurden mehrfach an den Hauptthread gemeldet; Statusmeldungen forderten auch unveränderte WindowManager-Positionen erneut an. | Unnötige UI-/Fenstertransaktionen während Spracheingabe; keine dauerhafte Idle-Schleife. | Gleiche Teilergebnisse entfallen, geänderte höchstens alle 250 ms; Layout-Updates nur bei geänderten Koordinaten/Breite. |

Die API-Aufrufe der Bedienungshilfe können selbst weiterhin in Android/Binder warten. Das kooperative 150-ms-Budget unterbricht keinen bereits laufenden Binder-Aufruf. Die Verlagerung verhindert, dass diese Wartezeit den Companion-Hauptthread belegt. Ein bereits an Speediance abgeschickter nativer Bedienaufruf kann nicht zurückgenommen werden.

## Andere mögliche Ursachen und verbleibende Punkte

- **Früherer USB-Ausfall ist separat belegt:** Eine vorhandene Input-Diagnose listet keinen Touchscreen. Der frühere OTG-Test dokumentiert, dass ein Hersteller-Schalter den internen USB-Touchscreen abmeldete; die Rückstellung stellte ihn wieder her. Das ist eine historische Beobachtung und kein Beweis für den heutigen Vorfall. Companion setzt diesen OTG-Schalter nicht. Siehe [USB-Diagnose](usb-otg-check.md).
- Die Overlay-Leiste verwendet eine begrenzte Breite und `WRAP_CONTENT`, kein bildschirmfüllendes Overlay-Fenster. Trainingsdialoge sind normale begrenzte Activity-Fenster; sie konsumieren Außentipps absichtlich zum Schließen. Hängt der UI-Thread, hilft dieser Schließenpfad jedoch nicht. Einen eigenständigen systemweiten Touch-Interceptor enthält der geprüfte Code nicht.
- Die Bedienungshilfe empfängt nur Speediance-Ereignisse; ihr Event-Callback verarbeitet sie nicht fortlaufend. Die App hat keinen Boot-Receiver, keinen WakeLock, keinen Root-/Shell-/USB-Reset-Pfad und keine Internetberechtigung. Der Overlay-Service verwendet `START_NOT_STICKY`.
- Vosk bleibt bei laufendem Overlay im Speicher. Muskelbilder werden derzeit beim Öffnen synchron geladen; lokale JSON-Dateien werden weiterhin synchron, mit Größenobergrenze, gelesen. Auch Keystore/Signieren und erforderliche neue Speichervorgänge können noch kurz den UI-Thread beanspruchen. Diese Restpunkte sind kein Nachweis eines Lecks oder Hängers und benötigen Messungen am Gerät.
- Der Rechner-Helfer prüfte bislang alle 3 Sekunden mehrere ADB-Dateien und veröffentlichte Statusdaten. Während der Offline-Diagnose wurde er gestoppt. Er ist nicht Teil der APK; dadurch bleibt die automatische Planung/Übernahme bis zum erneuten Start ausgesetzt.
- Eine nicht erreichbare WLAN-Debug-Schnittstelle allein unterscheidet Suspend/WLAN/ADB-Probleme nicht von einem vollständigen Systemhänger. Ein reines blockiertes Companion-Fenster erklärt den Netzwerkausfall nicht hinreichend.

## Nächster Gerätetest

Vor dem erneuten Overlay-Start zuerst Input-Geräte/USB, Fensterfokus, Prozess-/Speicherzustand, ANR- und Systemlogs lesen. Danach separat vergleichen: Speediance ohne Companion/Helfer; kleine Leiste ohne Aufnahme; Trainingsdialog öffnen/schließen; zuletzt BOYA-Aufnahme. Ein Basistest ohne externen Hub hilft, einen USB-Fehler abzugrenzen. Kein Training starten und keine Last aktivieren. Wenn Touch erneut ausfällt, vor einem Neustart nach Möglichkeit Input-/USB- und ANR-Daten sichern und erst dann Companion gezielt beenden. Verschwindet der Touchscreen aus dem InputReader, ist das ein anderer Befund als ein blockiertes Fenster.

## Lokale Prüfung

Der zugehörige [Prüfbeleg](overlay-hang-audit-validation.json) nennt den endgültigen Teststand. Die Tests verwenden künstliche Profile und Android-13-Robolectric. Sie prüfen echte Widgets/Dateipfade, Pause/Resume/Schließen sowie die begrenzte Bedienungshilfe-Warteschlange und verworfene Timeout-Aufgaben. USB-Treiber, native Vosk-Aufnahme und Langzeitstabilität sind damit nicht am echten Gym Monster getestet.

## Nachfolgender Gerätetest

Nach Wiedererreichbarkeit wurden die Logs vor dem Update gesichert und 0.11.1 installiert. Der aktuelle Stand und die wichtige Trennung zwischen ADB-Touch und fehlendem physischem Touchscreen stehen im [Geräteprüfbericht](device-validation-0.11.1.md).
