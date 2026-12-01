> Aktualisierung 0.2.1: [Tatsächlicher Lastvergleich](weight-control-investigation.md). Bei eingeschalteter Last stellt die geprüfte Speediance-Version keinen passenden UI-Gewichtsregler bereit; dieser Steuerweg kann dann keine Gewichtsänderung ausführen. Die englische Überschrift „FREE LIFT“ wird seit 0.2.1 korrekt als Trainingskontext erkannt.

# Overlay 0.2.0

## Gestaltung und Bedienung

Die bisherige große Bedienkarte wird durch eine **220 × 52 dp** große, frei verschiebbare Leiste ersetzt. Der dunkle Hintergrund hat etwa 77 % Deckkraft; Symbole und Text bleiben kontrastreich. Außerhalb der sichtbaren Leiste bleiben die Bedienelemente der Speediance-App erreichbar.

Die Leiste enthält Mikrofon, vorherigen Titel, Wiedergabe/Pause, nächsten Titel und ein Drei-Punkte-Menü. Rückmeldungen erscheinen kurz unter der Leiste und verschwinden wieder. Unter den drei Punkten stehen Mikrofonwahl, Spotify öffnen und Bildschirmdrehung bereit. Das Minus verkleinert die Leiste auf **76 × 52 dp** mit Mikrofon und Ausklappknopf. Der kleine Griff verschiebt die Leiste; Position und Mikrofonquelle bleiben gespeichert.

Die Mediensteuerung bedient weiterhin den aktiven Android-Player. Spotify muss dafür angemeldet und als Player aktiv sein. Die kombinierte Wiedergabe-/Pausetaste sendet den entsprechenden Android-Medienbefehl; das Symbol behauptet keinen ausgelesenen Spotify-Wiedergabestatus. Eine Titel- oder Coveranzeige ist nicht Bestandteil dieser Version.

## Natürliche Sprache

Die Offline-Erkennung verwendet jetzt das vollständige deutsche Vosk-Sprachmodell anstelle einer eng vorgegebenen Satzgrammatik. So bleiben Höflichkeitswörter, Verneinungen und Zahlwörter im erkannten Text erhalten. Das ist eine Änderung des Erkennungsverfahrens; die akustische Zuverlässigkeit muss unter realen Trainingsgeräuschen noch geprüft werden.

Der Parser behandelt Groß-/Kleinschreibung, Umlaute, Satzzeichen, Artikel und Wörter wie „bitte“, „mal“, „doch“ oder „jetzt“ tolerant. Mehrere Formulierungen führen zum gleichen Befehl, zum Beispiel:

| Funktion | Beispiele |
|---|---|
| Musik pausieren | „Musik pausieren“, „Pausiere bitte die Musik“, „Kannst du die Musik pausieren?“ |
| Musik fortsetzen | „Musik abspielen“, „Spiel bitte die Musik ab“, „Mach die Musik wieder an“ |
| Titel wechseln | „Nächstes Lied“, „Nächster Song“, „Überspringe das Lied“ |
| Lautstärke | „Musik lauter“, „Mach die Musik leiser“, „Erhöhe die Lautstärke“ |
| Bildschirm | „Bildschirm drehen“, „Dreh bitte den Bildschirm“, „Bildschirm umdrehen“ |
| Trainingspause | „Pause überspringen“, „Überspringe Pause“, „Überspring bitte die Pause“ |
| Zielgewicht | „Gewicht auf zehn Kilo“, „Setze das Gewicht auf 12,5 kg“, „Stelle das Gewicht auf fünf komma fünf Kilo“ |

Bei Musik und Bildschirm darf ein mehrwortiger Satz einen einzelnen Zeichenfehler enthalten, wenn daraus ein eindeutiger Befehl entsteht. Das ist begrenztes Textmatching, kein generatives Sprachmodell. Trainingsbefehle und Zahlen werden nicht unscharf korrigiert. Verneinungen und kombinierte Aufträge lösen keinen Befehl aus.

Eine unvollständige Gewichtsangabe führt zum Hinweis „Auf wie viel Kilo?“. Der Benutzer formuliert dann einen neuen vollständigen Befehl. Es gibt keine automatische Bestätigung eines vorher geratenen Werts. Akustisch erkannte Trainingsbefehle verlangen zusätzlich Vosk-Wortkonfidenzen von mindestens 0,80; ein solcher Wert ist keine kalibrierte Fehlerwahrscheinlichkeit.

## Eigenständige Trainingssteuerung

Monster Companion verwendet **keinen GMVoice- oder Monster-Remote-Helfer**, keine fremden lokalen Steuerprotokolle und keine privaten nativen Offset-Profile. Die geprüfte Zwischenlösung mit GMVoice wurde vor Installation und Veröffentlichung vollständig verworfen. Die veröffentlichte App besitzt weiterhin **keine Internetberechtigung**.

Die eigene `TrainingAccessibilityService` nutzt die reguläre Android-Bedienungshilfe. Sie ist auf das Paket `com.speediance.faraday` beschränkt und führt ausschließlich explizit angeforderte Aktionen aus. In der Einrichtung von Monster Companion öffnet „4 · Trainingssteuerung einrichten“ die Android-Bedienungshilfen. Dort Monster Companion aktivieren. „Trainingsverbindung prüfen“ im Overlay liest nur den aktuellen Bedienzustand.

Unterstützte Aktionen, sofern Speediance die passenden Bedienelemente bereitstellt:

- **Trainingspause überspringen:** eine einzige sichtbare, aktivierte und eindeutig als „Pause überspringen“ oder „Skip rest“ beschriftete Taste anklicken. Ein generisches „Weiter“ wird dafür nicht verwendet.
- **Absolutes Zielgewicht:** einen einzigen sichtbaren, aktivierten, als Gewicht in kg beschrifteten Regler über Android `ACTION_SET_PROGRESS` einstellen. Er muss einen gültigen Wertebereich anbieten, der das Zielgewicht enthält. Mehrere Regler, Links-/Rechtszuordnung, andere Einheiten oder unlesbare Elemente werden abgelehnt.

Zusätzlich muss der sichtbare Seiteninhalt eindeutig zu einer Trainingsansicht passen. Im Standby oder außerhalb von Speediance erfolgt keine Aktion. Es werden keine Koordinaten geraten, keine Bediengesten erzeugt, keine Systemschaltflächen betätigt und keine Trainingsstarts oder Lastaktivierungen ausgelöst. Die Rückmeldung „angefordert“ bedeutet, dass die UI-Aktion angenommen wurde; sie behauptet keine verifizierte tatsächliche Motorlast.

Diese erste Anbindung akzeptiert positive absolute Ziele bis 110 kg in 0,5-kg-Schritten **und zusätzlich nur innerhalb des tatsächlich ausgelesenen Reglerbereichs**. Die Parsergrenze ist keine Zusicherung der geräte-, zubehör- oder seitenspezifisch zulässigen Last. Einheiten werden explizit verlangt. Relative Angaben und getrennte linke/rechte Gewichte sind noch nicht angebunden. Bei fehlender Rückmeldung erfolgt kein automatischer Wiederholversuch.

**Gewichte während aktivierter Last:** Das funktioniert mit diesem Weg nur, wenn Speediance in diesem Zustand seinen zugänglichen Regler freigibt. Eine Bedienungshilfe hebt keine Beschränkung der Hersteller-App auf. Beim anschließenden echten Trainingsvergleich wurde festgestellt: Die installierte Speediance-Version ersetzt bei eingeschalteter Last die Zahlenleiste durch eine reine Istwertanzeige und bietet keinen passenden zugänglichen Regler. Ohne einen solchen Regler bleibt eine eigene, gesondert untersuchte Geräteschnittstelle notwendig; die App greift dafür nicht auf den zuvor gefundenen Drittanbieter-Helfer zurück.

Audio und die für die Aktion gelesene Oberfläche werden nicht gespeichert oder übertragen. Die Bedienungshilfe liest nur auf explizite Anfrage; ihre Ereignisbehandlung protokolliert oder verarbeitet keine laufenden Bildschirmereignisse.

Android-Grundlagen: [Eigene Bedienungshilfe](https://developer.android.com/guide/topics/ui/accessibility/service), [ACTION_SET_PROGRESS](https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo.AccessibilityAction#ACTION_SET_PROGRESS).

## Validierung und Gerätetests

Der Build prüft 55 Sprachfälle, die Aliaszuordnungen und seit 0.2.1 insgesamt 17 Fälle für die Auswahl der UI-Aktion. Dazu gehören andere Apps, eine ungeeignete Seite, lbs statt kg, Körpergewicht, seitenspezifische Regler, deaktivierte Regler, Werte außerhalb des Bereichs, mehrere Treffer und ein falscher „Weiter“-Knopf. Die Tests verändern keine Hardware.

Der akustische Sprechtest und eine beaufsichtigte Prüfung mit aktivierter Trainingslast stehen aus. Die Anwendung startet für diese Prüfung nicht selbstständig ein Training.


Vor dem späteren Lastvergleich am Gerät mit installierter 0.2.0 geprüft:

- Kompakte Leiste, Detailmenü und Minimieren/Zurückklappen visuell kontrolliert; Verschieben und Rückkehr zur Ausgangsposition durchgeführt.
- Deutsche Modellvorbereitung und Mikrofonbereitschaft im Overlay angezeigt; USB bleibt ausgewählt. Kein neuer akustischer Sprechtest.
- Eigene Bedienungshilfe nach ausdrücklicher Nutzerfreigabe eingerichtet. Ihr regulärer Lesecheck zeigte auf der Speediance-Startseite „Speediance lesbar · 0 Regler · 0 Pausentasten“.
- Manifest ohne Internetberechtigung und APK ohne die verworfene Helfer-Brücke, Helfer-Paketkennung oder dessen Steuerbefehle geprüft.
- Kein Training gestartet, kein Gewicht verändert und keine Trainingspause ausgelöst. Beim späteren Lastvergleich zeigte sich die oben beschriebene Grenze des aktuellen UI-Steuerwegs.

Die eigene Bedienungshilfe kann in Android unter „Bedienungshilfen → Monster Companion“ wieder ausgeschaltet werden. Bereits vorhandene Drittanbieter-Dienste wurden durch ihre Einrichtung nicht deaktiviert; Monster Companion kommuniziert nicht mit ihnen.
