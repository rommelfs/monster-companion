# Geräteprüfung 0.10.1

Stand 02.12.2026. Gym Monster 2, Android 13, Speediance 3.14.01. Persönliche Diagnosen, Screenshots und Trainingsdaten bleiben außerhalb des Repositorys.

## Installation

Signatur der lokalen Entwicklungs-APK geprüft und das vorhandene Paket mit Datenerhalt aktualisiert. Android bestätigt Version 0.10.1, Versionscode 19. Overlay und Trainingsansicht öffnen sich auf dem Gerät.

## Importvorschau mit historischen und offenen Gewichten

Die reale, ungeprüfte Erwachsenen-Planversion enthält 14 Übungen. Alle Anzeigen wurden gegen die private Vorschau abgeglichen: drei historische Gewichtsreferenzen mit Quelldatum und Bestätigungshinweis, sechs offene Gerätegewichte und fünf Übungen ohne Gerätegewicht. Die historischen Werte werden nicht als freigegebene Lasten ausgegeben. Offene Werte bleiben ausdrücklich offen.

Alle Übungen lassen sich durch Scrollen erreichen. „Prüfung schließen“ bleibt dabei an derselben sichtbaren Position. Kein Plan freigegeben, kein Herstellerimport oder Kalendereintrag angelegt. Die bestehenden Elternfreigaben wurden nicht geändert; Kinderplan-Freigaben waren nicht Gegenstand dieses Tests.

## Touch-Schließen und freie Speediance-Bedienung

Mit per ADB eingespeisten Touch-Ereignissen geprüft: Vorschau über „Prüfung schließen“ und Außentipp schließen; Android-Zurück schließt sie ebenfalls. Das feste × schließt anschließend die Trainingsansicht und gibt den Fokus an Speediance zurück. Die nativen Reiter „Trainingsdaten“ und „Trainingsübersicht“ nehmen danach Touch-Ereignisse an; ihr jeweiliger Auswahlzustand wurde zurückgelesen.

Nach dem Schließen bleibt kein sichtbares Companion-Dialogfenster zurück. Das Overlay verwendet `NOT_FOCUSABLE` und `NOT_TOUCH_MODAL`; es wird abschließend über den sichtbaren Minimieren-Knopf verkleinert. Ein zusätzlicher Test mit einem Finger am physischen Touchscreen steht für diese Version noch aus. ADB-Ereignisse bestätigen die Fenster- und Ereignisweiterleitung, nicht die Touchscreen-Hardware.

Kein Training gestartet und keine Trainingslast verändert.
