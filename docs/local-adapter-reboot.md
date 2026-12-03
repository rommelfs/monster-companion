# Lokaler Adapter nach vollständigem Android-Neustart

Prüfung vom 3. Dezember 2026 auf Android 13 / Speediance 3.15.02.
Der Rechner-Helfer wurde vor dem ersten Neustart beendet. Vorher waren
13 kg und ausgeschaltete Last bestätigt. Kein Training oder Laststart im Test.

## Erster Durchlauf mit 0.14.0

Eine neue Kernel-Boot-ID und ein erhöhter Android-Neustartzähler bestätigen
einen vollständigen Android-Neustart. Der bestehende Debug-Port war danach
ohne Aktivierung, Neukopplung oder Änderung von System-/Firmwareeinstellungen
wieder erreichbar. ADB meldete den Neustartauftrag nicht rechtzeitig zurück;
der Auftrag wurde nicht blind wiederholt, sondern das tatsächliche Ergebnis
über Boot-ID und Zähler gelesen.

Vor jeder Test-Reparatur waren ILITEK-Touchscreen und BOYA registriert und
die eigene Bedienungshilfe automatisch gebunden. Speediance zeigte seine
Startseite mit angemeldetem Benutzer. Das Overlay lief noch nicht.

Nach Öffnen der vorhandenen App und Betätigen von „Overlay starten“ funktionierte
der lokale Zugriff. Drei direkt aufeinanderfolgende Prüfungen von Sperre,
frischer nativer Profilzuordnung und eigenem Eingabehelfer (`--check`, keine
Eingabe) bestanden bei beendetem Rechner-Helfer und getrennter externer
ADB-Verbindung. Keine erneute Profileinrichtung, Berechtigungsfreigabe,
Schlüsselübertragung oder Neuinstallation der Produktions-App war dafür nötig.

Ein dekodierter Gewichtsauftrag auf der Startseite wurde nach erfolgreichem
Profilabgleich korrekt abgelehnt: Ohne bestätigte Last-aus-Ansicht und kg-Wähler
keine Eingabe. Ein neuer privater Auftragsbeleg bestätigte den Abbruch vor
jeder Eingabe im aktuellen Android-Start. `load_state=not_confirmed` im
Testbericht bedeutet, dass die Startseite keinen Lastzustand bestätigt;
es bedeutet nicht, dass die Last eingeschaltet war.

## Gefundener Drehfehler und Korrektur 0.14.1

Auf der Startseite ließ sich 0.14.0 von 0° auf 180° drehen. Die unmittelbare
Rückstellung wurde jedoch nicht bestätigt. Der Adapter meldete den
unbestätigten Ausgang und stellte seinen Zustand vor dem zweiten Auftrag
wieder her; das Display blieb bei 180°. Kein Erfolgsbeleg wurde erfunden.

Der eigene private Drehbeleg enthielt als Original exakt: tatsächliche
Rotation 0, `user=free`, `fixed=default`, `user_rotation=0`,
`accelerometer_rotation=1`. Die bisherige Reihenfolge gab die Drehvorgaben
frei, während das Display noch auf 180° stand. Auf dieser Startseite blieb
die tatsächliche Drehung dabei hängen. Im früheren freien Training war
dasselbe Vorgehen erfolgreich gewesen.

Die Wiederherstellung setzt jetzt zuerst den gespeicherten tatsächlichen
Winkel mit vorübergehend aktivierter fester Ausrichtung und liest ihn zurück.
Erst danach folgen die ursprünglichen Einstellungen und Drehvorgaben. Dieser
Ablauf stellte in der Diagnose alle Originalwerte einschließlich tatsächlicher
Rotation 0 wieder her. Version 0.14.1 enthält diese Korrektur auch für den
Fehler-Rückweg. Profil- und Gewichts-/Lastprüfungen bleiben unverändert.
Ein neuer lokaler Regressionstest bildet das Hängenbleiben nach und prüft
die vollständige Rückstellung; insgesamt bestehen 23 lokale Adapterprüfungen.

## Wiederholung mit 0.14.1 nach erneutem vollständigen Neustart

0.14.1 wurde installiert und danach das Android-System erneut vollständig
neu gestartet. Neue Boot-ID und ein weiterer Zählerschritt bestätigen den
zweiten Neustart. Noch vor App-Start oder Test-Reparatur waren Touchscreen,
BOYA und die automatisch gebundene Bedienungshilfe wieder verfügbar.

Der Rechner-Helfer blieb beendet. Die App wurde normal geöffnet und das
Overlay über seine eigene Startschaltfläche aktiviert. Kein neuer
Profilexport oder Berechtigungsabgleich war erforderlich. Anschließend
bestanden bei jeweils getrennter externer ADB-Verbindung:

- Drei direkte Folgezugriffe auf lokalen Debug-Zugang, aktuelle native
  Profilzuordnung und eigenen APK-Eingabehelfer ohne Eingabe.
- Dekodierter Drehbefehl und direkte Rückstellung durch das produktive
  Overlay: tatsächliche Rotation **0 → 2 → 0**, vollständige Rückstellung
  von `free`, `default`, `user_rotation=0`, `accelerometer_rotation=1`.
- Gewichtsauftrag auf der Startseite: natives Profil im aktuellen
  Android-Start bestätigt, fehlende Last-aus-Ansicht erkannt und Auftrag
  nachweislich vor jeder Gewichtseingabe blockiert.
- Nachdem der Benutzer selbst „Freies Training“ mit ausgeschalteter Last
  geöffnet hatte: **13 → 12 → 13 kg** über den produktiven dekodierten
  Sprachbefehlspfad. Beide Ziele und Last aus wurden unabhängig zurückgelesen.

Die Rückstellung funktioniert damit auch auf der Startseite nach einem
vollständigen Neustart. Profil- und Last-/Gewichtsprüfungen wurden für die
Korrektur nicht verändert.

Abschließend stimmt die installierte APK mit dem gebauten 0.14.1-Artefakt
überein. Touchscreen und BOYA sind registriert, die eigene Bedienungshilfe
ist gebunden, die eigene Mikrofonaufnahme aktiv und nicht stummgeschaltet,
Speediance im Vordergrund. Alle ursprünglichen Dreheinstellungen sind
wiederhergestellt. Der zuvor laufende Rechner-Helfer wurde anschließend für
Planung und Spotify wieder gestartet; während aller Offline-Testfenster war
er beendet. Erst nach Öffnen der Trainingsansicht durch den Benutzer wurden
die zwei bestätigten Gewichtsänderungen bei Last aus ausgeführt.

## Aussagegrenzen

Die App startet das Overlay nach dem Booten weiterhin nicht automatisch.
Die vorhandene App muss geöffnet und das Overlay gestartet werden. Ein
Boot-Empfänger oder eine automatische Mikrofonfreigabe wurde nicht ergänzt.

Für den positiven Gewichtswechsel hat der Benutzer selbst die Trainingsansicht
mit ausgeschalteter Last geöffnet. Der Test navigierte nicht in ein Training.
Die Eingaben waren dekodierte Sprachbefehle durch das produktive Overlay; ein
real gesprochener BOYA-Befehl bleibt eine separate Prüfung.

Es handelt sich um vollständige Android-Neustarts, keinen Test mit getrenntem
Netzstrom. Längerfristiger Standby und der bekannte USB-Ausfall werden dadurch
nicht als behoben bewertet. Die Voraussetzungen gelten für diesen Gerätebuild;
ein künftig geschlossener/anders authentifizierter Debug-Zugang bleibt eine
Abbruchbedingung ohne Root-/Firmware-Fallback.

Die temporäre Test-APK ist von der Produktions-App getrennt und verwendet
keine exportierte Steuerfunktion in der Produktions-App. Der Test-Neustart des
App-Prozesses kann eine erneute Bindung der Bedienungshilfe erfordern; das ist
Test-Aufräumen. Der erfolgreiche automatische Bindungszustand direkt nach
dem Android-Boot wurde vorher separat erfasst. Private Rohbelege liegen in
`diagnostics/local-reboot-0140/` und `diagnostics/voice-0140/`.
