# Overlay 0.3.0

## Sprachfeedback

Nach einer erkannten Äußerung zeigt das Overlay kurz den erkannten Satz und darunter das Ergebnis. Unklare oder verneinte Befehle bleiben sichtbar, lösen aber keine Aktion aus. Das Feedback verschwindet nach etwa 6,5 Sekunden aus der kompakten Leiste; das Detailmenü zeigt die letzte Rückmeldung weiterhin. Es gibt keine dauerhafte Sprachhistorie, keine Audioablage und keine Sprachausgabe.

Medienaktionen melden ausdrücklich „angefordert“, weil das Senden einer Android-Medientaste keine Bestätigung von Spotify ist. „Keine laufende Musikwiedergabe erkannt“ verhindert einen überflüssigen Pause-Auftrag. Lautstärke meldet den ausgelesenen Wert beziehungsweise einen unveränderten Pegel. Spotify-Startfehler werden abgefangen. Ein tatsächlicher Spotify-Titel- oder Wiedergabestatus wird weiterhin nicht ausgelesen.

## Mikrofonstatus

Das Detailmenü zeigt die gewählte Quelle als verbunden oder fehlend, bei USB mit Gerätename. „Verbunden“ bedeutet, dass Android den Eingang anbietet; die Funkverbindung zwischen BOYA-Sender und Empfänger ist damit nicht überprüft. Bei fehlender Quelle zeigt das Mikrofon einen kleinen bernsteinfarbenen Punkt; Antippen erklärt das Problem. Es erfolgt kein automatischer Wechsel auf Geräte- oder Headset-Mikrofon.

Android-Audiogeräteereignisse aktualisieren die Anzeige. Eine laufende Aufnahme wird bei Entfernung der gewählten Quelle verworfen. Zusätzlich prüft die Aufnahme für jeden Audiopuffer den tatsächlich verwendeten Eingang. Ein Aufnahmefehler darf keinen eventuell zuvor erkannten Text mehr ausführen. Die nächste Aufnahme kann erst nach Abschluss der vorherigen beginnen. Fehler beim Laden des Sprachmodells geben das Mikrofon nicht als bereit frei.

Die Headset-Auswahl nennt den möglichen Mono-Wechsel. Für Stereo-Musik bleibt der BOYA die vorgesehene Quelle. Mikrofonaufnahme weiterhin nur nach Antippen und maximal zwölf Sekunden.

## Zustandsabhängige Trainingsbefehle

Zusätzlich zu „Pause überspringen“ funktionieren „Trainingspause beenden“, „Überspringe die Trainingspause“ und „Weiter mit dem Training“. Das bedeutet ausschließlich das Überspringen einer Trainingspause. Eine sichtbare, aktivierte und eindeutig beschriftete Pausentaste in der Speediance-Trainingsansicht muss vorhanden sein. Ohne diese Taste erfolgt keine Aktion; eine generische „Weiter“-Taste wird nicht betätigt. Der Zustand wird vor jeder Aktion neu aus der eigenen Bedienungshilfe gelesen, nicht aus einer früheren Ansicht übernommen.

„Trainingszustand prüfen“ liest den aktuellen Kontext und meldet, ob eine eindeutige Pausentaste vorhanden ist. Die Prüfung startet kein Training. „Pause“ allein bleibt ein Musikbefehl und „Weiter“ allein ein Titelwechsel; Trainingswünsche verlangen eine explizite Formulierung.

Gewichtssteuerung unter Last bleibt eine **zentrale, vorerst zurückgestellte offene Anforderung**. Diese Version enthält dafür keinen neuen Steuerweg und nutzt weiterhin keine GMVoice-/Monster-Remote-Komponente.

## Validierung

Der Build prüft 60 Sprachfälle einschließlich Verneinungen und Kombinationen, die Aliaszuordnungen, die Trennung von erkanntem Satz und unbestätigtem Ergebnis sowie 24 UI-Auswahlfälle und zwei Kontextanzeigen. Besonders geprüft: derselbe Fortsetzungswunsch ohne Pause, mit eindeutiger Pause, in einer anderen App, mit generischer Weiter-Taste, deaktivierter/unsichtbarer Pausentaste und mehreren Pausentasten.

Ein neuer akustischer Test über den BOYA ist noch ausstehend; der Nutzer kann aktuell nicht mitsprechen. Parser- und Oberflächentests ersetzen diesen Test nicht.

Auf dem Gym Monster zusätzlich visuell bzw. lesend geprüft:

- Detailmenü zeigt „USB-Audio - BOYA mini 2 · verbunden“.
- Im freien Training meldet die Kontextprüfung die erkannte Trainingsansicht ohne eindeutige Pausentaste.
- Auswahl des nicht verbundenen Headset-Eingangs zeigt den bernsteinfarbenen Punkt und einen Verbindungshinweis. Antippen des Mikrofons startet dabei keine Aufnahme; AudioFlinger bestätigt keinen aktiven Aufnahmeclient der Companion-App.
- Anschließend USB-Mikrofon wieder ausgewählt. Die Bedienungshilfenfreigabe bleibt beim Update bestehen.

Ein tatsächliches Abziehen des BOYA während einer Aufnahme und akustische Befehlsausführung sind noch nicht getestet. Kein Training oder Gewicht wurde durch diese Prüfung verändert.
