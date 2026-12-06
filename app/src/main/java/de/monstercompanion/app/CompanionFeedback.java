package de.monstercompanion.app;

/** Localize the displayed result while preserving the original diagnostic receipt. */
final class CompanionFeedback {
  static String english(String message){
    if(message==null)return "";
    int line=message.indexOf('\n');
    if(message.startsWith("„")&&line>0)return message.substring(0,line+1)+english(message.substring(line+1));
    switch(message){
      case "Gerätezustand wird geprüft …":return "Checking device state …";
      case "Gerätesteuerung läuft · bitte kurz warten":
      case "Vorheriger Trainingsbefehl wird noch verarbeitet · bitte kurz warten":return "Previous command still running · please wait";
      case "Ausschalten angefordert · vorherige Bedienaktion wird abgeschlossen":return "Switch-off queued · finishing previous action";
      case "Last ausschalten · Zustand wird geprüft …":return "Checking load before switching off …";
      case "Trainingspause · Zustand wird geprüft …":return "Checking the rest period …";
      case "Trainingsbefehl · Zustand wird geprüft …":return "Checking workout state …";
      case "Last an · von Speediance bestätigt":return "Load on · confirmed by Speediance";
      case "Last aus · von Speediance bestätigt":return "Load off · confirmed by Speediance";
      case "Ausschalten nicht bestätigt · Lastanzeige prüfen":return "Switch-off could not be confirmed · check the load indicator";
      case "Training pausiert · bestätigt":return "Workout paused · confirmed";
      case "Training fortgesetzt · bestätigt":return "Workout resumed · confirmed";
      case "Training ist bereits pausiert":return "Workout is already paused";
      case "Training läuft bereits":return "Workout is already running";
      case "Pausenzustand nicht eindeutig lesbar":return "Workout pause state could not be read";
      case "Bitte den geführten Satz in Speediance öffnen":return "Open the guided set in Speediance";
      case "Bitte zuerst die Last ausschalten":return "Turn off the load first";
      case "Kein weiterer Satz dieser Übung in dieser Richtung":return "No set in that direction for this exercise";
      case "Öffnen der Übungsliste angefordert":return "Exercise list requested";
      case "Beenden in Speediance bestätigen":return "Confirm ending the workout in Speediance";
      case "15 Sekunden mehr Pause angefordert":return "15 more seconds of rest requested";
      case "Keine aktive Satzpause erkannt":return "No active rest period found";
      case "Keine eindeutige Taste für 15 Sekunden mehr Pause":return "No unambiguous add-15-seconds control found";
      case "Speediance-Bedienelement nicht eindeutig · keine Aktion ausgeführt":return "Speediance control could not be identified";
      case "Geführter Satz oder Profil nicht eindeutig bestätigt":return "Guided set or profile could not be confirmed";
      case "Speediance-Befehl gesendet · Ergebnis am Gerät prüfen":return "Speediance command sent · check the device";
      case "Last ausschalten angefordert":return "Switch-off requested";
      case "Gewicht ist bereits ausgeschaltet":return "Load is already off";
      case "Gewicht ist bereits eingeschaltet":return "Load is already on";
      case "Einschalten abgebrochen · Lastanzeige prüfen":return "Activation cancelled · check the load indicator";
      case "Einschalten nicht eindeutig bestätigt · Lastanzeige prüfen":return "Activation could not be confirmed · check the load indicator";
      case "Last aus und kg-Anzeige nicht eindeutig bestätigt":return "Load off and kg display could not both be confirmed";
      case "Standardmodus oder Last aus nicht bestätigt · keine Änderung":return "Standard mode or load off could not be confirmed · no change";
      case "Gewicht wurde zwischenzeitlich geändert · keine Änderung":return "The displayed weight changed · no action taken";
      case "Gespeichertes Hauptgewicht geändert":return "Stored main weight changed";
      case "Hauptgewicht außerhalb des geprüften Bereichs":return "Main weight is outside the verified range";
      case "Speediance-Profil oder Hauptgewicht geändert":return "Speediance profile or main weight changed";
      case "Speediance-Profil nicht zugeordnet":return "Speediance profile is not linked";
      case "Kein eindeutiger sichtbarer kg-Wähler":return "No unambiguous kg selector found";
      case "Speediance meldet einen Motorfehler · keine Änderung":return "Speediance reports a motor fault · no action taken";
      case "Keine eindeutige Rückmeldung · Anzeige am Gerät prüfen":return "No clear response · check the display";
      case "Trainingsansicht nicht rechtzeitig lesbar · keine Änderung":return "Workout screen could not be read in time · no change";
      case "Steuerverbindung oder Trainingszustand nicht bestätigt":return "Control connection or workout state could not be confirmed";
      case "Lokale Steuerung nicht eingerichtet · keine Änderung":return "Local controls are not set up · no change";
      case "Bildschirm um 180° gedreht · am Gerät geprüft":return "Screen rotated by 180° · verified on the device";
      case "Vorherige Dreheinstellung wiederhergestellt · geprüft":return "Previous screen orientation restored and verified";
      case "Bildschirmdrehung nicht bestätigt":return "Screen rotation could not be confirmed";
      case "Keine sichtbare Taste zum Überspringen der Trainingspause":return "No visible control for skipping rest";
      case "Überspringen der Trainingspause angefordert":return "Skip rest requested";
      case "Bitte Speediance öffnen · kein Trainingszustand gelesen":return "Open Speediance to check workout status";
      case "Speediance geöffnet · keine eindeutige Trainingsansicht":return "Speediance is open · no workout screen identified";
      case "Trainingspause erkannt · „Pause überspringen“ verfügbar":return "Rest period detected · ‘Skip rest’ available";
      case "Trainingsansicht erkannt · keine eindeutige Pausentaste · Gewichtssteuerung unter Last offen":return "Workout screen detected · no skip-rest control identified";
      case "Zurück zu Speediance":return "Back to Speediance";
      case "Spotify-Steuerung geöffnet":return "Spotify controls opened";
      case "Spotify-Befehl angefordert":return "Spotify command requested";
      case "Spotify-Konto wird lokal geprüft …":
      case "Spotify wird direkt am Gerät geprüft …":return "Checking the Spotify account on this device …";
      case "Spotify-Konto direkt am Gerät bestätigt":return "Spotify account confirmed on this device";
      case "Spotify-Konto für diesen Speediance-Benutzer noch nicht eingerichtet":return "Set up Spotify for this Speediance profile first";
      case "Spotify-Konto nicht bestätigt · lokale Verbindung oder Spotify-Ansicht prüfen":return "Spotify account unconfirmed · check connection or open Spotify";
      default:return message.replace("App-Wert bestätigt · Last aus","App value confirmed · load off")
          .replace(" · Satzwechsel bestätigt"," · set change confirmed")
          .replace("bereits eingestellt · ","already set · ")
          .replace("Zielgewicht nicht bestätigt · zuletzt ","Target weight unconfirmed · last verified weight ")
          .replace(" kg bestätigt · Gewicht und Lastzustand am Gerät prüfen"," kg · check the displayed weight and load indicator");
    }
  }
}
