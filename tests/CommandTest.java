import de.monstercompanion.app.ScreenCommands;
import de.monstercompanion.app.VoiceCommands;
import de.monstercompanion.app.CommandParser;

/** Exercises both speech languages and rejects ambiguous/unrequested instructions. */
public class CommandTest {
  public static void main(String[] args) {
    String[][] cases = {
      {"Gewicht einschalten","load_on"},{"Schalte bitte das Gewicht ein","load_on"},{"Last an","load_on"},
      {"Gewicht ausschalten","load_off"},{"Schalte bitte die Last aus","load_off"},{"Last aus","load_off"},
      {"Mach bitte die Last an","load_on"},{"Gewicht ein schalten","load_on"},{"Die Last aktivieren","load_on"},
      {"Gewicht abschalten","load_off"},{"Schalte das Gewicht bitte ab","load_off"},
      {"Kannst du die Last deaktivieren","load_off"},{"Mach das Gewicht aus","load_off"},
      {"Gewicht an und aus","none"},{"Nicht die Last abschalten","none"},{"abschalten","none"},
      {"Gewicht nicht einschalten","none"},{"Gewicht einschalten und erhöhen","none"},{"Gewicht einschaltem","none"},{"einschalten","none"},
      {"Spotify öffnen", "open"},
      {"Öffne Spotify!", "open"},
      {"Musik pausieren", "pause"},
      {"MUSIK ABSPIELEN", "play"},
      {"nächstes Lied", "next"},
      {"  zurück  ", "previous"},
      {"Musik lauter", "up"},
      {"Leiser.", "down"},
      {"nicht pausieren", "none"},
      {"Gewicht erhöhen", "none"},
      {"spiele meine Trainingsplaylist", "none"},
      {"", "none"},
      {"Spotify öffnen und lauter", "none"},
      {"Bildschirm drehen", "rotate"},
      {"BILDSCHIRM DREHEN!", "rotate"},
      {"nicht bildschirm drehen", "none"},
      {"Bildschirm drehen und Musik starten", "none"},
      {"drehen", "none"},
      {"Kannst du bitte die Musik pausieren?", "pause"},
      {"Pausiere bitte die Musik", "pause"},
      {"Musik bitte kurz anhalten", "pause"},
      {"Spiel bitte die Musik ab", "play"},
      {"Mach mal die Musik wieder an", "play"},
      {"Könntest du bitte leiser", "down"},
      {"Musik pausierem", "pause"},
      {"Musik hausieren", "pause"},
      {"Musik nicht hausieren", "none"},
      {"Dreh bitte den Bildschirm", "rotate"},
      {"Bildschrim drehen", "rotate"},
      {"Pause überspringen", "skip_rest"},
      {"Überspringe Pause", "skip_rest"},
      {"Überspring bitte die Pause", "skip_rest"},
      {"Beende bitte die Pause", "skip_rest"},
      {"Weiter mit dem Training", "skip_rest"},
      {"Lass die Pause aus", "skip_rest"},
      {"Überspringe bitte die Trainingspause", "skip_rest"},
      {"Weiter mit dem Training und Musik abspielen", "none"},
      {"Weiter mit dem Training nicht", "none"},
      {"Trainingspause überspringem", "none"},
      {"überspringe nicht die Pause", "none"},
      {"Pause überspringem", "none"},
      {"Überspringe das Lied", "next"},
      {"überspringen", "none"},
      {"Pause überspringen und Gewicht erhöhen", "none"},
      {"Gewicht auf zehn Kilo", "weight_set"},
      {"Gewicht bitte einstellen auf sieben Kilo", "weight_set"},
      {"Auf sieben Kilo das Gewicht stellen", "weight_set"},
      {"Stell bitte die Last auf sieben Kilo","weight_set"},
      {"Gewicht bitte auf vier und dreißig Kilo", "weight_set"},
      {"Gewicht auf zwei und zwanzig Kilo", "weight_set"},
      {"Gewicht auf vier und dreißig Kilo und Musik abspielen", "none"},
      {"Gewicht auf vier und drei Kilo", "none"},
      {"Gewicht auf dreißig oder vierunddreißig Kilo", "none"},
      {"Gewicht einschaltem", "none"},
      {"Gewicht ausschaltem", "none"},
      {"Setze bitte das Gewicht auf 12,5 kg", "weight_set"},
      {"Gewicht auf 12.5 kg", "weight_set"},
      {"Gewicht auf fünfundzwanzig Kilogramm", "weight_set"},
      {"Gewicht auf ein hundert Kilo", "weight_set"},
      {"Gewicht auf vierund dreißig Kilo", "weight_set"},
      {"Gewicht auf zwo Kilo", "weight_set"},
      {"Gewicht in Ziffern drei vier Kilo", "weight_set"},
      {"Gewicht in Ziffern dreizehn vier Kilo", "none"},
      {"Gewicht auf drei vier Kilo", "none"},
      {"Gewicht anschalten", "load_on"},
      {"Training pausieren", "workout_pause"},
      {"Setze das Training fort", "workout_resume"},
      {"Nächster Satz", "next_set"},
      {"Vorheriger Satz", "previous_set"},
      {"Nächste Übung", "next_exercise"},
      {"wechsle zur nächsten Übung", "next_exercise"},
      {"Vorherige Übung", "previous_exercise"},
      {"eine Übung zurück", "previous_exercise"},
      {"nicht zur nächsten Übung", "none"},
      {"Übungsliste öffnen", "guided_overview"},
      {"Training beenden", "guided_end"},
      {"Pause verlängern", "extend_rest"},
      {"Satzgewicht lesen", "query_weight"},
      {"Training nicht pausieren", "none"},
      {"Stelle das Gewicht auf fünf komma fünf Kilo", "weight_set"},
      {"Gewicht auf 0 Kilo", "none"},
      {"Gewicht auf -5 Kilo", "none"},
      {"Gewicht auf 12,25 kg", "none"},
      {"Gewicht auf 150 kg", "none"},
      {"Gewicht auf 5", "none"},
      {"Gewicht auf fünf Pfund", "none"},
      {"Gewicht auf fünf oder zehn Kilo", "none"},
      {"Gewicht nicht auf zehn Kilo", "none"},
      {"Gewicht auf zehm Kilo", "none"},
      {"Erhöhe Gewicht um 5 kg", "weight_adjust"},
      {"Der Höhe das Gewicht um fünf Kilogramm", "weight_adjust"},
      {"Der Höhe das Gewicht um fünf Kilogramm und Last einschalten", "none"},
      {"Ich denke das Gewicht um fünf Kilogramm", "none"},
      {"Gewicht erhöhen um fünf Kilo","weight_adjust"},
      {"Um fünf Kilo das Gewicht senken","weight_adjust"},
      {"Fünf Kilo weniger Gewicht","weight_adjust"},
      {"Fünf Kilo mehr Gewicht","weight_adjust"},
      {"Gewicht um zwei Kilo runter","weight_adjust"},
      {"Gewicht bitte um fünf Kilo erhöhen", "weight_adjust"},
      {"Verringere das Gewicht um 2,5 kg", "weight_adjust"},
      {"Geh zwei Kilo runter", "weight_adjust"},
      {"Geh drei Kilo hoch", "weight_adjust"},
      {"Gewicht um fünf Kilo", "none"},
      {"Erhöhe Gewicht um fünf", "none"},
      {"Erhöhe Gewicht um fünf Pfund", "none"},
      {"Erhöhe Gewicht um null Kilo", "none"},
      {"Erhöhe Gewicht um 0,25 Kilo", "none"},
      {"Erhöhe Gewicht um 111 Kilo", "none"},
      {"Erhöhe Gewicht um -5 Kilo", "none"},
      {"Gewicht nicht um fünf Kilo erhöhen", "none"},
      {"Erhöhe Gewicht um fünf Kilo und schalte die Last ein", "none"},
      {"Erhöhe Gewicht auf fünf Kilo", "none"},
      {"Mach mal schwerer", "none"},
      {"zwei Kilo mehr", "none"},
      {"Gewicht auf 20 Kilo und Musik abspielen", "none"},
      {"bitte", "none"},
      {"Ich möchte kein Training starten", "none"}
    };
    for (String[] c : cases) {
      String actual = VoiceCommands.classify(c[0]);
      if (!actual.equals(c[1])) throw new AssertionError(c[0] + ": " + actual + " != " + c[1]);
    }
    if (Math.abs(
                de.monstercompanion.app.CommandParser.parse("Gewicht auf fünf komma fünf Kilo")
                        .kilograms
                    - 5.5)
            > 0.0001
        || de.monstercompanion.app.CommandParser.parse("Gewicht auf fünfundzwanzig Kilo").kilograms
            != 25d
        || de.monstercompanion.app.CommandParser.parse("Gewicht in Ziffern drei vier Kilo").kilograms
            != 34d) throw new AssertionError("Numeric target changed");
    de.monstercompanion.app.CommandParser.Command increase =
        de.monstercompanion.app.CommandParser.parse("Erhöhe Gewicht um fünf Kilo");
    de.monstercompanion.app.CommandParser.Command decrease =
        de.monstercompanion.app.CommandParser.parse("Gewicht um zwei komma fünf Kilo senken");
    if (increase.deltaKilograms != 5d || decrease.deltaKilograms != -2.5d
        || increase.kilograms != null || decrease.kilograms != null) {
      throw new AssertionError("A relative amount must never be treated as an absolute target");
    }
    for (String phrase : VoiceCommands.phrases()) {
      if (VoiceCommands.classify(phrase).equals("none"))
        throw new AssertionError("Grammar phrase has no command: " + phrase);
    }
    if (!VoiceCommands.grammarJson().contains("\"[unk]\""))
      throw new AssertionError("Unknown-speech path missing");
    String feedback = de.monstercompanion.app.CommandFeedback.format(
        "Pausiere bitte die Musik", "Musikpause angefordert · aktiver Player");
    if (!feedback.contains("„Pausiere bitte die Musik“\nMusikpause angefordert")
        || feedback.contains("pausiert"))
      throw new AssertionError("Feedback must preserve recognition and distinguish a request from success");
    if (ScreenCommands.opposite(0) != 2
        || ScreenCommands.opposite(2) != 0
        || ScreenCommands.opposite(1) != -1
        || ScreenCommands.opposite(3) != -1) throw new AssertionError("Unexpected rotation target");
    String[][] english={
      {"next exercise", "next_exercise"},{"previous exercise", "previous_exercise"},
      {"Could you open Spotify?","open"},{"Launch Spotify","open"},
      {"Play music","play"},{"Please resume the music","play"},
      {"Pause the music","pause"},{"Music pause","pause"},{"Please could you stop the music","pause"},
      {"Pause the musci","pause"},{"Next track","next"},{"Skip this song","next"},
      {"Previous song","previous"},{"Go back a track","previous"},
      {"Volume up","up"},{"Turn up the volume","up"},{"Volume down","down"},{"Make the music quieter","down"},
      {"Flip the screen","rotate"},{"Screen flip","rotate"},
      {"Skip the rest period","skip_rest"},{"Rest skip","skip_rest"},
      {"Please turn the weight on","load_on"},{"Enable the load","load_on"},
      {"Turn off the weight","load_off"},{"Disable the load","load_off"},
      {"Set the weight to thirty-four kilos","weight_set","34"},{"Weight to 34 kg","weight_set","34"},
      {"Change the weight to ten and a half kilos","weight_set","10.5"},
      {"Weight to ten point five kilograms","weight_set","10.5"},{"Weight to 10.5 kilograms","weight_set","10.5"},
      {"Increase the weight by five kilos","weight_adjust","5"},{"Add five kilograms to the weight","weight_adjust","5"},
      {"Weight reduce by two kilos","weight_adjust","-2"},{"Subtract two kilos from the load","weight_adjust","-2"},
      {"Don't turn the weight on","none"},{"Do not turn off the load","none"},{"Never turn on the load","none"},
      {"Turn on then turn off the weight","none"},{"Please turn of the weight","none"},
      {"Pause the music and turn on the weight","none"},{"Play or pause music","none"},
      {"Skip the rests","none"},{"Set weight to -5 kg","none"},{"Set weight to 12.25 kg","none"},
      {"Set weight to tenn kg","none"},{"Set weight to 111 kg","none"},{"Set weight to five pounds","none"},
      {"Add five kilos from the weight","none"},{"Decrease weight by -5 kg","none"},
      {"Start training","none"},{"Reboot the gym monster","none"},{"Gewicht einschalten","none"}
    };
    for(String[] example:english){
      CommandParser.Command parsed=CommandParser.parse(example[0],true);
      if(!parsed.action.equals(example[1]))throw new AssertionError(example[0]+": "+parsed.action+" != "+example[1]);
      if(example.length==3){
        Double amount=parsed.action.equals("weight_set")?parsed.kilograms:parsed.deltaKilograms;
        if(!Double.valueOf(example[2]).equals(amount))throw new AssertionError(example[0]+": got "+amount);
      }
    }
    if(!CommandParser.parse("Turn the weight on").action.equals("none"))throw new AssertionError("Use only the active language");
    System.out.println(cases.length + english.length + " German and English command cases passed");
  }
}
