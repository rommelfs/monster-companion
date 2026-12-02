package de.monstercompanion.app;

/** Display missing and ambiguous dosage explicitly; never invent manufacturer defaults. */
final class ImportPreviewText {
  static String phase(String phase){
    if("warm_up".equals(phase))return "Aufwärmen";
    if("main".equals(phase))return "Hauptteil";
    if("cool_down".equals(phase))return "Cool-down";
    return "Phase noch offen";
  }
  static String set(int number,Integer repetitions,Integer seconds,Integer rest){
    String dose;
    if(repetitions!=null&&seconds!=null)dose=repetitions+" Wiederholungen · "+seconds+" s · Angaben prüfen";
    else if(repetitions!=null)dose=repetitions+" Wiederholungen";
    else if(seconds!=null)dose=seconds+" Sekunden";
    else dose="Wiederholungen / Dauer noch offen";
    return "Satz "+number+" · "+dose+"\nPause: "+(rest==null?"noch offen":rest+" Sekunden");
  }
  static String approval(boolean child,boolean approved,boolean current){
    if(child)return approved&&current?"Elternfreigabe für diese Version liegt vor.":"Deine Elternfreigabe für diese Version steht noch aus.";
    return approved&&current?"Diese Version wurde geprüft und freigegeben.":"Entwurf · bitte vor der Übernahme prüfen.";
  }
}
