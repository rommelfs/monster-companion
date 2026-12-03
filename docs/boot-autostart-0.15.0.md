# 0.15.0: Automatischer Overlay-Start

## Verhalten

Nach einem vollständigen Android-Neustart startet das Overlay auf dem Gym
Monster ohne Rechner. Die Einstellung „Nach Neustart automatisch starten“ in
der App-Einrichtung ist standardmäßig eingeschaltet und kann deaktiviert
werden. „Overlay beenden“ beendet die aktuelle Sitzung; die gesonderte
Autostart-Einstellung bestimmt das Verhalten beim nächsten Boot.

Das Overlay übernimmt die gespeicherte Mikrofonquelle und Ein-/Aus-Einstellung.
Ein zuvor ausgeschaltetes Mikrofon bleibt aus. Bei eingeschaltetem Zuhören
beginnt die lokale Aufnahme, sobald Modell und gewählte Eingangsquelle bereit
sind. Es gibt keine automatische Lastaktivierung, Trainingsnavigation,
Gewichtsänderung oder Wiederholung alter Steueraufträge beim Start.

## Umsetzung

Ein eigener, nicht exportierter `BootReceiver` verarbeitet ausschließlich den
geschützten System-Bootabschluss. Er prüft Autostart-Einstellung und die
bereits erteilten Overlay-/Mikrofonrechte. Es gibt keine automatisch geöffneten
Berechtigungsdialoge und keinen Root-/Firmwareeingriff.

`BootStartActivity` übernimmt kurzzeitig den Vordergrundstart des
Mikrofon-Dienstes. Ihre transparente Oberfläche nimmt keine Berührungen oder
Fokus an, verwendet eine eigene aus der Übersicht ausgeblendete Aufgabe und
schließt sich wieder. Die Setup- und Trainingsansichten werden dabei nicht
geöffnet. Das berücksichtigt Androids Einschränkungen für
[Mikrofon-Dienste aus dem Hintergrund](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)
und die Regeln für [erlaubte Hintergrundstarts von Activities](https://developer.android.com/guide/components/activities/secure-bal).

Im tatsächlichen Test meldete Android den Dienststart aus `PROC_STATE_TOP`
und erlaubte Mikrofonzugriff. Der gespeicherte Bootnachweis enthält nur
Startzähler, Status, Zeit, Mikrofon-Ein-/Aus-Einstellung und Quellenindex.
Es werden keine Aufnahmen, Profil- oder Kontodaten darin gespeichert.

## Tatsächliche Neustartprüfung

Der Rechner-Helfer blieb beendet. Die externe ADB-Verbindung wurde nach dem
Neustart getrennt; nach Wiederverbindung wurden ausschließlich Statuswerte
gelesen. Es gab nach dem Boot keinen manuellen App-/Dienststart und keine
Berechtigungsreparatur vor dem Nachweis.

- Erster vollständiger Neustart: kleine Overlay-Leiste automatisch sichtbar,
  Speediance fokussiert, Touchscreen/BOYA vorhanden. Das gespeicherte
  Mikrofon-Aus wurde respektiert.
- Nach regulärem Einschalten des Mikrofons ein weiterer vollständiger
  Neustart: Overlay und BOYA-Aufnahme automatisch aktiv und nicht
  stummgeschaltet; Speediance blieb fokussiert. Neue Kernel-Boot-ID und
  Android-Startzähler bestätigten den vollständigen Neustart.
- Das Overlay erschien im zweiten Test ungefähr 30 Sekunden nach dem
  Kernelstart. Eine frühe Abfrage vor Zustellung des Bootabschlusses war
  deshalb noch kein abschließendes Testergebnis.

25 lokale Android-Prüfungen bestehen, einschließlich deaktiviertem Autostart,
fehlenden Berechtigungen und dem ausschließlich eigenen Startziel ohne
Steuerauftrag. Der Build prüft zusätzlich die bestehenden Sprach-,
Trainingsregel-, Formular- und Vorschaufälle.

Profil- und Last-aus-Prüfungen des produktiven Gewichtsadapters bleiben
unverändert. Eine während der Entwicklung vermessene Mehrschrittvariante
wurde wegen der verfehlten Latenz nicht übernommen. Die gesonderte
[GMVoice-Analyse](gmvoice-native-path.md) dokumentiert die Ergebnisse und die
offene 500-ms-Anforderung.

Die lokale Bedienungssperre lässt sich jetzt auch nach über zwölf Sekunden
geordnet freigeben. Ein geräteseitiger Test hielt sie über 13 Sekunden und
prüfte direkt anschließend einen weiteren lesenden Zugriff erfolgreich.

Private Nachweise liegen unter `diagnostics/voice-0150/`. Es wurde kein
Training gestartet, keine Last eingeschaltet und keine Firmware geändert.
Der bekannte USB-/Touch-Ausfall nach längerem Standby ist durch diese Änderung
nicht als behoben nachgewiesen. Die Tests gelten für das vorhandene Android 13
und Speediance 3.15.02.
