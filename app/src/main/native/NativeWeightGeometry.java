package de.monstercompanion.nativebridge;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Index mapping for the exact build's uniform and sub-10 fine weight grids.
 * Every visible index/value must match. Ambiguous target indices are rejected. */
public final class NativeWeightGeometry {
  private final List<double[]> candidates=new ArrayList<>();
  public final double min,max;
  public NativeWeightGeometry(int count,Map<Integer,Double> visible) {
    check(count>=5&&count<=221&&visible.size()>=5,"grid_metadata_invalid");
    for(Map.Entry<Integer,Double> e:visible.entrySet())
      check(e.getKey()>=0&&e.getKey()<count&&Double.isFinite(e.getValue())&&
          e.getValue()>0&&e.getValue()<=110,"grid_landmark_invalid");
    double lower=0,upper=110;
    for(int mode=0;mode<3;mode++)for(int half=1;half<=220;half++) {
      double[] grid=new double[count];grid[0]=half/2.0;
      for(int n=1;n<count;n++)grid[n]=grid[n-1]+(mode==0?0.5:mode==1?1:grid[n-1]<10?0.5:1);
      if(grid[count-1]>110)continue;
      boolean matches=true;
      for(Map.Entry<Integer,Double> e:visible.entrySet())
        if(Math.abs(grid[e.getKey()]-e.getValue())>0.00001){matches=false;break;}
      if(matches){candidates.add(grid);lower=Math.max(lower,grid[0]);upper=Math.min(upper,grid[count-1]);}
    }
    check(!candidates.isEmpty()&&lower<=upper,"native_grid_unverified");min=lower;max=upper;
  }
  public int index(double target) {
    check(Double.isFinite(target)&&target>=min&&target<=max,"target_outside_native_range");
    int agreed=-1;
    for(double[] grid:candidates) {
      int found=-1;for(int n=0;n<grid.length;n++)if(grid[n]==target){found=n;break;}
      check(found>=0,"target_not_on_native_grid");
      check(agreed<0||agreed==found,"target_index_ambiguous");agreed=found;
    }
    return agreed;
  }
  private static void check(boolean ok,String message){if(!ok)throw new IllegalArgumentException(message);}
}
