package de.monstercompanion.app;

/** Display missing and ambiguous dosage explicitly; never invent manufacturer defaults. */
final class ImportPreviewText {
  static String sides(Integer seconds,Integer reps,int count){
    if(count!=2)return "";
    if(seconds!=null)return seconds%2==0?" · "+(seconds/2)+" s je Seite":" · links "+(seconds/2)+" s / rechts "+(seconds-seconds/2)+" s";
    return reps!=null?" · je Seite":"";
  }
  static String load(String status,Double weight,String date){
    if("not_required".equals(status))return "Ohne Gerätegewicht";
    if("confirmed".equals(status)&&weight!=null&&Double.isFinite(weight)&&weight>0)return String.format(java.util.Locale.GERMAN,"%s kg · bestätigt",new java.math.BigDecimal(weight.toString()).stripTrailingZeros().toPlainString().replace('.',','));
    if("history_reference".equals(status)&&weight!=null&&Double.isFinite(weight)&&weight>0&&date!=null&&date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))
      return String.format(java.util.Locale.GERMAN,"%s kg · Verlauf %s · historische Referenz",new java.math.BigDecimal(weight.toString()).stripTrailingZeros().toPlainString().replace('.',','),date);
    return "Gewicht offen · kg ergänzen";
  }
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
  static String summary(int count,Integer repetitions,Integer seconds,Integer rest,boolean uniform){
    if(count==0)return "Satzvorgaben noch offen";
    String prefix=count+(count==1?" Satz":" Sätze");
    if(!uniform)return prefix+" · unterschiedliche Vorgaben";
    String dose;
    if(repetitions!=null&&seconds!=null)dose="Angaben prüfen";
    else if(repetitions!=null)dose=repetitions+" Wiederholungen";
    else if(seconds!=null)dose=seconds+" Sekunden";
    else dose="Vorgaben offen";
    return prefix+" × "+dose+" · "+(rest==null?"Pause offen":"Pause "+rest+" s");
  }
  static String approval(boolean child,boolean approved,boolean current){
    if(child)return approved&&current?"Elternfreigabe für diese Version liegt vor.":"Deine Elternfreigabe für diese Version steht noch aus.";
    return approved&&current?"Diese Version wurde geprüft und freigegeben.":"Entwurf · bitte vor der Übernahme prüfen.";
  }
}
