package de.monstercompanion.app;

import android.graphics.Path;
import android.graphics.RectF;
import java.io.IOException;

/** Synthetic geometry only; no manufacturer assets or account data. */
public final class MuscleGraphicsChecks {
  static void check(boolean value){if(!value)throw new AssertionError("Muscle region geometry");}
  public static int run()throws Exception {
    int checks=0;
    Path p=MuscleLoadView.path("M400,10 L450,10 450,60 L400,60 Z");RectF bounds=new RectF();p.computeBounds(bounds,true);check(bounds.left==400&&bounds.right==450);checks++;
    MuscleLoadView.translate(p,"translate(-300.0 0)");p.computeBounds(bounds,true);check(bounds.left==100&&bounds.right==150&&bounds.top==10);checks++;
    MuscleLoadView.translate(p,"translate(0, 20)");p.computeBounds(bounds,true);check(bounds.top==30&&bounds.bottom==80);checks++;
    p=MuscleLoadView.path("M0 0 Q10 20 20 0 L0 0 Z");check(!p.isEmpty());checks++;
    for(String invalid:new String[]{"M0 0 H10","M0 0 Q1 2 3","M0 0 scale(2)","M0 0 LNaN 2"}){try{MuscleLoadView.path(invalid);throw new AssertionError("Unsupported path accepted");}catch(IOException expected){checks++;}}
    for(String invalid:new String[]{"scale(2)","translate(NaN 0)","translate(0)","translate(0 0) rotate(90)"}){try{MuscleLoadView.translate(p,invalid);throw new AssertionError("Unsupported transform accepted");}catch(IOException expected){checks++;}}
    return checks;
  }
}
