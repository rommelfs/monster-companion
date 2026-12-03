package de.monstercompanion.app;
/** Measured visible weight wheel only. No off-screen search, relative load or motor action. */
public final class WeightWheelGeometry {
  public static Integer delta(double[] values,int[] left,int[] right,int start,int end,double target){
    if(values.length<5||values.length>64||left.length!=values.length||right.length!=values.length||end<=start)return null;
    int center=(start+end)/2,current=-1,match=-1;double step=values[1]-values[0];if(step!=.5&&step!=1)return null;
    for(int i=0;i<values.length;i++){
      if(!Double.isFinite(values[i])||left[i]<start||right[i]>end||right[i]<=left[i]||i>0&&(left[i]<right[i-1]||Math.abs(values[i]-values[i-1]-step)>.0001))return null;
      if(left[i]<=center&&right[i]>=center){if(current>=0)return null;current=i;}
      if(Math.abs(values[i]-target)<.0001){if(match>=0)return null;match=i;}
    }
    if(current<0||match<0)return null;int move=center-(left[match]+right[match])/2;
    if(center+move<=start+8||center+move>=end-8)return null;return move;
  }
}
