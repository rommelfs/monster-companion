# Entwurfsfortschritt · 0.10.4

Der Erstellen-Knopf wurde bisher bereits nach dem lokalen Speichern einer Anfrage wieder aktiviert. Dadurch waren weitere identische Modellaufträge möglich, bevor der erste Entwurf fertig war.

Der Knopf bleibt jetzt für das betroffene Profil gedimmt und gesperrt, solange eine signierte Anfrage auf Übertragung, Planung oder Fertigstellung wartet. Ein schmaler animierter Fortschrittsbalken steht zusammen mit dem aktuellen Status im festen Fußbereich. Er zeigt keine geschätzten Prozentwerte: Die Modellanfrage liefert keinen messbaren prozentualen Fortschritt. Die Anzeige unterscheidet Übertragung, Vorbereitung, Profilabgleich, Erstellung und Verbindungsabbruch anhand der tatsächlich vorhandenen Statusdaten.

Die ausstehende Anfrage wird aus der privaten Ausgangsdatei wiederhergestellt. Schließen und erneutes Öffnen, App-Neustart, fehlende Bestätigung oder Verbindungsverlust erlauben keine zweite Anfrage für dasselbe Profil. Auch der lokale Speicherweg lehnt eine zusätzliche Anfrage ab. Andere Profile bleiben unabhängig. Bereits vor dem Update erzeugte Mehrfachanfragen werden nicht automatisch gelöscht oder neu gestartet.

Bei bestätigtem Abschluss verschwindet der Balken und der Entwurf kann geprüft werden. Auch ein bestätigter Fehler, eine Sperre oder die Aufforderung zu einer neuen Autorisierung geben den Knopf wieder frei; eine Wiederholung erfordert einen neuen Tastendruck. Abgeschlossene Anfragekennungen bleiben lokal als abgeschlossen vermerkt, damit ein später fehlender Status sie nicht wieder als laufend erscheinen lässt. Eine Statuszeile eines anderen Profils kann keine Anfrage freigeben. Nicht lesbare lokale Anfragedaten führen zu einer erklärten Sperre.

Ein offline gespeicherter, unsignierter Wunsch löst weiterhin keine Modellanfrage aus und bekommt keinen vorgetäuschten Erstellungsfortschritt. PIN-Einstellung, Elternfreigabe, Profil-Ausschlüsse, Gewichtsbestätigung und Trainingsstart bleiben getrennte Abläufe. Der Schließen-Knopf der Ansicht bleibt erreichbar.

Der Helfer meldet `draft_ready` erst nach dem abschließenden Gewichtsabgleich. Bis dahin bleibt die Anfrage in `generating`; bei nicht verfügbaren Verlaufsgewichten werden die Werte anschließend ausdrücklich offen angezeigt.

Prüfstand: 0.10.4 installiert, 184 Python-Tests und 99 isolierte Geräteprüfungen bestanden. Künstliche Anfragen prüfen den echten Dialog einschließlich gedimmtem Knopf, animiertem Balken, Mehrfachtippen, erneutem Öffnen, fehlender Rückmeldung, Verbindungsabbruch und Freigabe nach Abschluss oder Fehler. Keine echten Modellanfragen, Freigaben oder Trainingsstarts wurden für diese Tests ausgelöst.

Ab 0.10.5 steht nur das Ergebnis der neuesten Anfrage des gewählten Profils im festen Fußbereich. Ein älterer Fehler wird nicht nochmals zwischen den Entwurfsbuttons angezeigt und überdeckt keinen neuen Erfolg.
