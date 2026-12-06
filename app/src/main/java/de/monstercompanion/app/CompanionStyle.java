package de.monstercompanion.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.TextView;

final class CompanionStyle {
  static final int PAGE=0xff15171c, CARD=0xff22252c, ROW=0xff2b2f37, TEXT=0xfff0f1f5;
  static final int MUTED=0xffadb5c2, LINE=0xff373b45, MINT=0xffa4e7cf, INK=0xff14251f;

  static int dp(Context context,int size){
    return Math.round(size*context.getResources().getDisplayMetrics().density);
  }

  static GradientDrawable surface(Context context,int color,int radius,int border){
    GradientDrawable shape=new GradientDrawable();
    shape.setColor(color);
    shape.setCornerRadius(dp(context,radius));
    if(border!=0)shape.setStroke(dp(context,1),border);
    return shape;
  }

  static TextView label(Context context,String value,int size,int color){
    TextView view=new TextView(context);
    view.setText(value);
    view.setTextSize(size);
    view.setTextColor(color);
    return view;
  }

  static Button button(Context context,String title,boolean primary,Runnable action){
    Button button=new Button(context);
    button.setText(title);
    button.setAllCaps(false);
    button.setTextSize(15);
    button.setTextColor(primary?INK:TEXT);
    button.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
    button.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
    button.setMinHeight(dp(context,48));
    button.setPadding(dp(context,14),dp(context,6),dp(context,14),dp(context,6));
    button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x24ffffff),
        surface(context,primary?MINT:ROW,12,0),null));
    button.setOnClickListener(v->action.run());
    return button;
  }
}
