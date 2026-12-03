# Körperauswahl und Importaktionen · 0.12.2

## Interaktive Muskelwahl

Die auf dem Gerät vorhandenen Speediance-Grafiken zeigen Vorder- und Rückseite. Es werden keine Herstellerbilder ins Repository oder in die Companion-APK kopiert. Ein Tippen auf eine anhand ihrer SVG-Geometrie getroffene Region ändert die lokale Auswahl; beide Ansichten teilen dieselben Muskelkennungen. Weißer Umriss markiert Auswahl, der originale Belastungszustand bleibt sichtbar. Ausgeschlossene Bereiche sind abgedunkelt und geben beim Antippen eine Sperrrückmeldung. Ziehen zum Scrollen wählt keinen Muskel aus. Eine aufklappbare Liste mit Einzelstatus bietet eine Alternative für kleine oder nicht grafisch abgebildete Gruppen und für Bedienungshilfen.

Die Auswahl ist bis „Auswahl übernehmen“ lokal und verwerfbar. Zurücksetzen verändert nur diese lokale Auswahl. Die Übernahme prüft erneut das angemeldete Profil. Ein × schließt den Dialog. Eine eigene, begrenzte Fußzeile enthält genau eine Hauptaktion; Androids native Mehrfach-Buttonleiste wird dafür nicht verwendet. Lange Beschriftungen dürfen umbrechen. Der Hintergrund ist während der Muskelwahl stärker abgedunkelt.

## Importvorschau

Der zusätzliche untere Schließen-Button entfällt in der interaktiven Vorschau. Ein × oben rechts bleibt auch bei laufender Übernahme erreichbar. Unten steht eine Hauptaktion. Erst nach per Rücklesen bestätigtem Kalendereintrag heißt sie „Zum Training“. Dieser Pfad sendet keine zweite Importanfrage, startet keine Trainings-/Lastaktion und öffnet Speediance.

Die Navigation versucht anschließend über die eigene Bedienungshilfe ausschließlich einen sichtbaren, eindeutig klickbaren Eintrag mit dem exakten bestätigten Vorlagennamen zu öffnen. Duplikate, fremde Apps, Start-Schaltflächen und unpassende Namen werden nicht angeklickt. Ist der Eintrag nicht sichtbar oder die Bedienungshilfe nicht verfügbar, bleibt Speediance offen und der Vorlagenname wird als Hinweis angezeigt. Eine universelle native Route zu beliebigen Vorlagendetails wurde nicht nachgewiesen. Dieser begrenzte Navigationsweg ist daher kein garantierter direkter Deep-Link.

## Korrigierter Bauch-Ausschluss

Die Profilprüfung berücksichtigte den ausgeschlossenen Bauchmuskel anhand der Katalogkennungen. Die zusätzliche konservative Core-/Titelerkennung hing jedoch bisher vom optionalen Anfragefeld `avoid_core` ab. So konnte eine Herstellerzuordnung ohne Bauchkennung einen Eintrag passieren lassen, den die strengere Prüfung ausgeschlossen hätte.

Bei einem Bauch-Ausschluss (bestätigte Muskelkennung 11) gilt die zusätzliche Prüfung jetzt unabhängig vom Anfragefeld: bei Kandidatenwahl, Modellvorgabe, Bewertung bestehender Pläne und Import. Neue Entwürfe erhalten `avoid_core=true`; Freitext kann diese Einschränkung nicht aufheben. Eine Richtlinienkennung im Einschränkungshash macht frühere Freigaben unter dieser Bedingung erneut prüfpflichtig. Die Trainingsansicht nennt die aktive Bauch-/Core-Vorgabe. Konfliktbehaftete Vorschauen erklären die Importsperre.

Die Hersteller-Muskelmetadaten und die Titelerkennung belegen keine vollständige Abwesenheit einer Belastung oder Stabilisierung des Bauchs. Diese technische Filterung ist keine medizinische Eignungsprüfung einzelner Übungen.

Ein konkret beanstandeter Kalendereintrag wurde auf ausdrückliche Bestätigung entfernt und seine Abwesenheit zurückgelesen; die Vorlage blieb erhalten. Diese persönlichen Daten und Belege bleiben im privaten Diagnoseordner. Die Oberfläche zeigt eine solche bestätigte Entfernung als Entfernung an, nicht als noch ausstehende Buchung.

## Validierung

220 Python-Prüfungen, 18 lokale Android-Prüfungen und 115 isolierte Geräteprüfungen. Neu abgedeckt: Treffer auf Vorder-/Rückseite, leere Treffer, Ziehen ohne Auswahl, ausgeschlossene Bereiche, lokale Rücknahme, Buttonbegrenzung, Schließen oben, Navigation nach bestätigter Buchung ohne zweite Importanfrage und automatisch wirksamer Bauch-/Core-Ausschluss. Die Navigation zu einem neu importierten echten Training wurde nicht durch eine weitere Kalenderbuchung getestet. Keine neue Modellgenerierung und kein Trainingsstart für die UI-Prüfung.
