package de.monstercompanion.app;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

/** Bounded companion window with a persistent escape button; never a full-screen overlay. */
public class CompanionDialogActivity extends Activity {
  int units(int value){return (int)(value*getResources().getDisplayMetrics().density);}
  @Override protected void onStart(){
    super.onStart();OverlayService.dialogVisibility(this,true);android.util.DisplayMetrics metrics=getResources().getDisplayMetrics();
    getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
    getWindow().setLayout(Math.min(units(680),(int)(metrics.widthPixels*.94)),(int)(metrics.heightPixels*.82));
    // An outside tap closes this dialog first instead of triggering a Gym control beneath it.
    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH);
    getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    setFinishOnTouchOutside(true);
  }
  @Override public boolean dispatchTouchEvent(MotionEvent event){
    if(event.getActionMasked()==MotionEvent.ACTION_OUTSIDE){finish();return true;}
    if(event.getActionMasked()==MotionEvent.ACTION_DOWN){
      View decor=getWindow().getDecorView();int[] origin=new int[2];decor.getLocationOnScreen(origin);
      float x=event.getRawX()-origin[0],y=event.getRawY()-origin[1];
      if(x<0||y<0||x>=decor.getWidth()||y>=decor.getHeight()){finish();return true;}
    }
    return super.dispatchTouchEvent(event);
  }
  @Override protected void onStop(){OverlayService.dialogVisibility(this,false);super.onStop();}
  @Override protected void onDestroy(){OverlayService.dialogVisibility(this,false);super.onDestroy();}
  void dialogContent(String title,View content){
    LinearLayout root=new LinearLayout(this);root.setOrientation(1);
    GradientDrawable background=new GradientDrawable();background.setColor(0xff11171d);background.setCornerRadius(units(16));background.setStroke(units(1),0xff43564e);root.setBackground(background);
    LinearLayout header=new LinearLayout(this);header.setPadding(units(20),units(8),units(8),0);header.setGravity(Gravity.CENTER_VERTICAL);
    TextView heading=new TextView(this);heading.setText(title);heading.setTextSize(22);heading.setTextColor(Color.WHITE);
    header.addView(heading,new LinearLayout.LayoutParams(0,units(52),1));
    Button close=new Button(this);close.setText("×");close.setTextSize(26);close.setContentDescription("Ansicht schließen");close.setOnClickListener(v->finish());
    header.addView(close,new LinearLayout.LayoutParams(units(60),units(52)));root.addView(header);
    root.addView(content,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
  }
}
