package de.monstercompanion.nativebridge;

public final class NativeWeightProfilesTest {
 static int checks;
 static void ok(boolean value){checks++;if(!value)throw new AssertionError();}
 interface Check{void run();}
 static void rejects(Check c){boolean blocked=false;try{c.run();}catch(IllegalArgumentException e){blocked=true;}ok(blocked);}
 public static void main(String[] args){
  String a="00000000-0000-0000-0000-000000000101",b="00000000-0000-0000-0000-000000000102";
  NativeWeightProfiles p=new NativeWeightProfiles("10:101:"+a+",20:102:"+b);
  ok(p.resolve(101,10).id.equals(a));ok(p.resolve(102,20).id.equals(b));
  rejects(()->p.resolve(101,20));rejects(()->p.resolve(999,10));
  rejects(()->new NativeWeightProfiles("10:101:"+a+",10:101:"+b));
  rejects(()->new NativeWeightProfiles("10:101:"+a+",20:102:"+a));
  rejects(()->new NativeWeightProfiles("0:101:"+a));rejects(()->new NativeWeightProfiles("10:0:"+a));
  rejects(()->new NativeWeightProfiles("10:101:bad-id"));rejects(()->new NativeWeightProfiles(""));
  rejects(()->new NativeWeightProfiles("10:101:"+a+","));
  StringBuilder many=new StringBuilder();for(int i=1;i<=17;i++){if(i>1)many.append(',');many.append("10:").append(i).append(':').append(String.format("00000000-0000-0000-0000-%012d",i));}
  rejects(()->new NativeWeightProfiles(many.toString()));
  System.out.println("Native profile candidates: "+checks+" checks passed");
 }
}
