# Kalender-Übernahmestufe · 0.11.0

Ein fertiger Companion-Entwurf ist noch kein Speediance-Kalendereintrag. Die Importvorschau zeigt das vorgesehene Konto und den aus dem Anfragezeitpunkt in Europe/Berlin abgeleiteten Tag als Kalenderziel. Bis zu einer tatsächlichen Übernahme steht ausdrücklich „Kalenderübernahme ausstehend“ dort. Eine Modellantwort kann weder eine Buchung bestätigen noch eine Last starten.

`scripts/calendar_delivery.py` bereitet eine an Profil, Konto, genaue Planversion, Inhaltshash, Einschränkungshash und Datum gebundene Buchungsabsicht vor. Der separate Buchungsschritt unterstützt die beiden gebundenen Erwachsenenprofile, statt still das Kontoinhaberkonto zu verwenden. Kinderprofile werden von dieser neuen Stufe nicht unterstützt; ihre bestehende Freigabepolitik bleibt getrennt.

Vor `POST /app/templateReservation` sind erforderlich: ausdrücklich geprüfter aktueller Erwachsenenplan, bestätigte Gewichte und vollständiger Übernahmenachweis der markierten Hersteller-Vorlage. Danach werden die passende Sitzung, Hersteller-Einschränkungen, aktuelle Vorlagenrevision, Übungsreihenfolge, Satzvorgaben, Abschlussmodus, Pausen und kg-Werte erneut gelesen und verglichen. Unklare Seitenvorgaben werden abgewiesen. Fehlende Gewichte oder ein bloßer Editor-Standardwert können keinen Eintrag erzeugen.

Die Buchung verwendet ausschließlich den bereits beobachteten Reservierungsweg mit `status=1`, bestätigtem `templateCode`, genauem `thatDay` und `deviceType=1`. Die Monatsansicht muss anschließend exakt die aktuelle Vorlage am richtigen Datum als nicht abgeschlossenes geplantes Training zurückliefern. Ein bereits vorhandener passender Eintrag wird zurückgelesen statt doppelt gebucht. Nur ein erfolgreicher Abgleich erzeugt einen privaten Kalenderbeleg. Die Vorschau zeigt eine solche Bestätigung mit Prüfzeitpunkt; geänderte Planinhalte oder Einschränkungen verwerfen den Anzeige-Beleg. Nach einem unklaren Versuch verhindert ein vor dem Netzaufruf geschriebener Marker blindes Wiederholen. Trainingsstart und Laststeuerung sind nicht Teil dieses Moduls.

## Einbindung ab 0.11.0

Die [Gewichtsbestätigung in der Importvorschau](automatic-import.md) erzeugt eine signierte, dauerhaft gespeicherte Übernahmeanfrage. Der Helfer legt daraus eine bestätigte Planversion und neue Hersteller-Vorlage an, prüft sie vollständig und ruft anschließend diese Kalenderstufe auf. Die ursprüngliche Offline-Intent-Vorbereitung wird nicht ungeprüft ausgeführt.

Die Erwachsenenkonten bleiben getrennt. Kinderimporte sowie andere Widerstandsmetriken sind von diesem neuen Weg ausgeschlossen. Vor der Bestätigung echter Gewichte werden keine persönlichen Entwürfe automatisch übernommen. Bei Tageswechsel wird kein neuer Eintrag für ein inzwischen vergangenes Datum ohne neue Prüfung angelegt; ein bereits vorhandener Eintrag kann weiterhin zurückgelesen werden.
