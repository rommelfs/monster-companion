package de.monstercompanion.app;

public class ImportPreviewTextTest {
  static int checks;
  static void check(boolean value){if(!value)throw new AssertionError("Import preview case "+(checks+1));checks++;}
  public static void main(String[] args){
    check(ImportPreviewText.sides(45,null,2).contains("links 22 s / rechts 23 s"));
    check(ImportPreviewText.sides(60,null,2).contains("30 s je Seite"));
    check(ImportPreviewText.sides(null,6,2).contains("je Seite"));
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
    check(ImportPreviewText.summary(0,null,null,null,true).equals("Satzvorgaben noch offen"));
    check(ImportPreviewText.summary(1,8,null,30,true).equals("1 Satz × 8 Wiederholungen · Pause 30 s"));
    check(ImportPreviewText.summary(3,null,50,30,true).equals("3 Sätze × 50 Sekunden · Pause 30 s"));
    check(ImportPreviewText.summary(1,null,60,0,true).endsWith("Pause 0 s"));
    check(ImportPreviewText.summary(3,8,null,null,true).endsWith("Pause offen"));
    check(ImportPreviewText.summary(3,null,null,30,true).contains("Vorgaben offen"));
    check(ImportPreviewText.summary(3,8,50,30,true).contains("Angaben prüfen"));
    check(ImportPreviewText.summary(3,8,null,30,false).equals("3 Sätze · unterschiedliche Vorgaben"));
    check(!ImportPreviewText.summary(3,8,null,30,false).contains("8 Wiederholungen"));
    check(ImportPreviewText.load("history_reference",11.5,"2026-01-01").equals("11,5 kg · Verlauf 2026-01-01 · historische Referenz"));
    check(ImportPreviewText.load("confirmation_required",null,null).equals("Gewicht offen · kg ergänzen"));
    check(ImportPreviewText.load("not_required",null,null).equals("Ohne Gerätegewicht"));
    check(ImportPreviewText.load("history_reference",Double.NaN,"2026-01-01").startsWith("Gewicht offen"));
    check(ImportPreviewText.load("history_reference",11.0,null).startsWith("Gewicht offen"));
    check(!ImportPreviewText.load("confirmation_required",null,null).contains("0 kg"));
    System.out.println("PASS "+checks+" import-preview display cases");
  }
}
