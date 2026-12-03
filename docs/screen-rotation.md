# Bildschirm drehen – Overlay 0.1.2

**Aktueller Stand 0.13.2 / Speediance 3.15.02:** Der hier historisch beschriebene reine Systemeinstellungs-Weg drehte das aktuelle Display nicht mehr. Die [neue gekoppelte Overlay-Steuerung](voice-0.13.2.md) verwendet die geprüfte rootfreie Android-Displaysteuerung über den eigenen Rechner; 0°→180°→0° und vollständige Rückstellung sind bestätigt. Die folgenden Belege betreffen den früheren Build.

Der lokale Sprachbefehl **„Bildschirm drehen“** ist implementiert. Er dreht zwischen normalem und um 180° gedrehtem Hochformat. Beim zweiten Aufruf werden die vor dem ersten Aufruf gespeicherten Einstellungen für automatische Drehung und Benutzerausrichtung wiederhergestellt. Die Wiederherstellungsdaten bleiben auch über einen Prozessneustart erhalten. Wurde die Ausrichtung zwischenzeitlich extern geändert, wird der aktuelle Zustand als neuer Ausgangspunkt verwendet.

## Einrichtung und Verhalten

In Monster Companion einmal **„3 · Systemeinstellungen ändern (Bildschirmdrehung)“** öffnen und die Android-Freigabe erlauben. Die übrigen Overlay- und Mikrofonberechtigungen bleiben wie bisher erforderlich. Die Freigabe wurde auf dem Testgerät bereits über WLAN-ADB aktiviert; zur späteren Verwendung ist kein ADB nötig.

Im Overlay USB-Mikrofon auswählen, Mikrofon starten und „Bildschirm drehen“ sagen. Für das Zurückdrehen den Befehl wiederholen. Die Funktion verwendet ausschließlich `Settings.System` (`ACCELEROMETER_ROTATION`, `USER_ROTATION`) mit `WRITE_SETTINGS` und liest die tatsächliche Displayrotation. Kein Root, keine Firmwareänderung, kein Shell-Aufruf innerhalb der App, keine GMVoice-Abhängigkeit, keine Netzwerkberechtigung und kein zusätzlicher Accessibility-Dienst.

Ohne Freigabe erscheint ein Einrichtungshinweis. Im Querformat wird keine Änderung vorgenommen. Nach erfolgreichem Schreiben meldet die Oberfläche, dass die Drehung angefordert wurde; die Anzeige kann verzögert reagieren oder von einer anderen App überschrieben werden. Der Sprachbefehl steuert keine Motoren oder Trainingslasten.

## Gerätetest

Geprüft mit installierter Version 0.1.2 auf dem vorhandenen Gym Monster 2 / Android 13:

| Prüfung | Ergebnis |
|---|---|
| 18 Parserfälle plus Zuordnung aller 20 Grammatikphrasen | Bestanden; auch verneinte und kombinierte Drehbefehle werden abgelehnt |
| APK-Build und Signaturprüfung | Bestanden |
| Ohne `WRITE_SETTINGS`-Freigabe | Einrichtungshinweis, keine Änderung an Rotation oder Dreheinstellungen |
| Produktionsdispatcher mit „Bildschirm drehen“, normale App-UID 10118 | Tatsächliche Displayrotation 0 → 2 (180°) |
| Erneuter Aufruf | Displayrotation 2 → 0; automatische Drehung wieder 1, Benutzerausrichtung wieder 0 |
| Rootfreiheit | Ausführung in der normalen App-UID, über freigegebene Android-Systemeinstellungen |

Die Gerätetests verwendeten eine **separate Instrumentierungs-APK** mit derselben Entwicklungssignatur. Sie ruft den Produktionsparser und Dispatcher unter der UID der Ziel-App auf; der Testcode ist nicht Bestandteil der ausgelieferten Overlay-APK. Während der Funktionsprüfung erfolgten keine Dreh-Schreibzugriffe durch ADB: ADB startete die Instrumentierung und erteilte davor einmalig die Android-Freigabe. Ein vorausgehender Shell-Test mit UID 2000 wurde gesondert auf seinen Ausgangszustand zurückgesetzt.

Der automatische Test prüft die tatsächliche Displayrotation nach einer Wartezeit und die vollständige Wiederherstellung der beiden Systemeinstellungen. Er ersetzt keinen akustischen Sprechtest mit dem BOYA-Mikrofon. Dieser ist nach dem Update noch durch den Benutzer zu bestätigen; die bestehende Mikrofonroute wurde nicht geändert.

## Test wiederholen

```sh
python3 scripts/build.py
python3 scripts/build-rotation-test.py
adb -s DEVICE:PORT install -r dist/monster-companion-0.1.2.apk
adb -s DEVICE:PORT install -r dist/monster-companion-rotation-test.apk
adb -s DEVICE:PORT shell am instrument -w de.monstercompanion.tests/.RotationInstrumentation
adb -s DEVICE:PORT uninstall de.monstercompanion.tests
```

Der Test prüft je nach vorhandener Freigabe entweder den Fehlerpfad oder das Hin-/Zurückdrehen. Er kann die Ziel-App währenddessen beenden; anschließend das Overlay über Monster Companion wieder starten. Den Bewegungstest nur ausführen, wenn die Bildschirmdrehung gerade gewünscht ist.
