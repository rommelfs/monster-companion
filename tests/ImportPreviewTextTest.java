package de.monstercompanion.app;

public class ImportPreviewTextTest {
  static int checks;
  static void check(boolean value){if(!value)throw new AssertionError("Import preview case "+(checks+1));checks++;}
  public static void main(String[] args){
    check(ImportPreviewText.phase("warm_up").equals("Aufwärmen"));
    check(ImportPreviewText.phase("cool_down").equals("Cool-down"));
    check(ImportPreviewText.phase(null).equals("Phase noch offen"));
    check(ImportPreviewText.phase("unverified").equals("Phase noch offen"));
    check(ImportPreviewText.set(2,8,null,30).equals("Satz 2 · 8 Wiederholungen\nPause: 30 Sekunden"));
    check(ImportPreviewText.set(1,null,60,0).equals("Satz 1 · 60 Sekunden\nPause: 0 Sekunden"));
    check(ImportPreviewText.set(1,null,null,null).contains("Wiederholungen / Dauer noch offen"));
    check(ImportPreviewText.set(1,8,null,null).contains("Pause: noch offen"));
    check(ImportPreviewText.set(1,8,60,30).contains("Angaben prüfen"));
    check(ImportPreviewText.approval(true,false,true).contains("steht noch aus"));
    check(ImportPreviewText.approval(true,true,false).contains("steht noch aus"));
    check(ImportPreviewText.approval(true,true,true).contains("liegt vor"));
    check(ImportPreviewText.approval(false,false,true).startsWith("Entwurf"));
    System.out.println("PASS "+checks+" import-preview display cases");
  }
}
