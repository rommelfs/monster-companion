package de.monstercompanion.app;

/** Input contract only; does not prescribe or generate any exercise. */
final class WorkoutOptions {
  static final String[] KINDS={"push","pull","legs","upper_body","core","full_body"};
  static final String[] LABELS={"Push","Pull","Legs","Nur Oberkörper","Nur Core","Ganzkörper","Aus Trainingshistorie vorschlagen · noch nicht verfügbar"};
  static final int[] REST={0,15,30,45,60,90,120};
  static int durationStep(int current,int direction){return Math.max(15,Math.min(180,current+15*direction));}
  static void validate(int duration,String kind,int rest,String notes){
    if(duration<15||duration>180||duration%15!=0)throw new IllegalArgumentException("Dauer bitte in 15-Minuten-Schritten wählen.");
    boolean known=false;for(String item:KINDS)if(item.equals(kind))known=true;
    if(!known)throw new IllegalArgumentException("Diese Trainingsart ist noch nicht verfügbar.");
    known=false;for(int item:REST)if(item==rest)known=true;
    if(!known)throw new IllegalArgumentException("Bitte eine angebotene Pausendauer wählen.");
    if(notes==null||notes.codePointCount(0,notes.length())>2000)throw new IllegalArgumentException("Weitere Wünsche dürfen höchstens 2000 Zeichen enthalten.");
  }
}
