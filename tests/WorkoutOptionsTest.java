package de.monstercompanion.app;
public class WorkoutOptionsTest {
  static int checks;
  static void check(boolean value){if(!value)throw new AssertionError();checks++;}
  static void denied(int duration,String kind,int rest,String notes){try{WorkoutOptions.validate(duration,kind,rest,notes);}catch(IllegalArgumentException expected){checks++;return;}throw new AssertionError("Invalid request accepted");}
  public static void main(String[] args){
    check(WorkoutOptions.durationStep(15,-1)==15);check(WorkoutOptions.durationStep(180,1)==180);
    check(WorkoutOptions.durationStep(30,1)==45);check(WorkoutOptions.durationStep(30,-1)==15);
    for(String kind:WorkoutOptions.KINDS){WorkoutOptions.validate(30,kind,30,"Today calmer");checks++;}
    denied(0,"push",30,"");denied(20,"push",30,"");denied(195,"push",30,"");
    denied(30,"history",30,"");denied(30,"core",25,"");denied(30,"core",30,null);
    denied(30,"pull",30,new String(new char[2001]).replace('\0','x'));
    check(WorkoutOptions.REST[2]==30);
    System.out.println(checks+" workout request input checks passed (no plan generation)");
  }
}
