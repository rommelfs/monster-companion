package de.monstercompanion.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

/** Shared Native Flow surfaces; window ownership and touch handling remain with the activity. */
final class NativeFlow {
  static final int PANEL=0xff202127,FIELD=0xff2b2c33,TEXT=0xfff6f5fb,MUTED=0xffa8a8b2,
      PRIMARY=0xfff4f3fc,INK=0xff16161c,ACCENT=0xffbacf91,WARNING=0xffdfc495;
  static int dp(Context c,int n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
  static GradientDrawable background(Context c,int color,int radius){
    GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,radius));return d;
  }
  static LinearLayout column(Context c){LinearLayout v=new LinearLayout(c);v.setOrientation(1);return v;}
  static TextView text(Context c,String value,int size,int color){
    TextView t=new TextView(c);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setFontFeatureSettings("kern");return t;
  }
  static TextView heading(Context c,String value,int size){TextView t=text(c,value,size,TEXT);t.setTypeface(Typeface.create("sans-serif-medium",0));return t;}
  static void gap(LinearLayout parent,int n){parent.addView(new View(parent.getContext()),new LinearLayout.LayoutParams(1,dp(parent.getContext(),n)));}
  static void rule(LinearLayout parent){View line=new View(parent.getContext());line.setBackgroundColor(0x18ffffff);parent.addView(line,new LinearLayout.LayoutParams(-1,dp(parent.getContext(),1)));}
  static void style(Button b,boolean primary){
    Context c=b.getContext();b.setAllCaps(false);b.setTextSize(15);b.setTextColor(primary?INK:TEXT);b.setTypeface(Typeface.create("sans-serif-medium",0));
    b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(c,48));b.setMinimumHeight(dp(c,48));
    b.setPadding(dp(c,16),dp(c,10),dp(c,16),dp(c,10));
    b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22888888),background(c,primary?PRIMARY:FIELD,primary?28:12),null));
  }
  static Button button(Context c,String label,boolean primary,Runnable action){Button b=new Button(c);b.setText(label);style(b,primary);b.setOnClickListener(v->action.run());return b;}
  static void choice(Button b,boolean selected,boolean filled){
    Context c=b.getContext();b.setSelected(selected);b.setTextColor(selected&&filled?INK:TEXT);
    GradientDrawable bg=background(c,selected?(filled?PRIMARY:0xff3a3b44):FIELD,12);
    if(selected&&!filled)bg.setStroke(dp(c,1),PRIMARY);
    b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22888888),bg,null));
  }
  static Switch toggle(Context c,String label){
    Switch s=new Switch(c);s.setText(label);s.setTextSize(15);s.setTextColor(TEXT);s.setChecked(true);
    s.setPadding(dp(c,12),dp(c,8),dp(c,12),dp(c,8));s.setMinimumHeight(dp(c,52));s.setSwitchPadding(dp(c,10));s.setBackground(background(c,FIELD,12));
    s.setThumbTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{0xff22241e,PRIMARY}));
    s.setTrackTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{ACCENT,0xff656571}));return s;
  }
  static void window(CompanionDialogActivity a,View profile,View content){window(a,profile,content,null);}
  static void window(CompanionDialogActivity a,View profile,View content,View footer){
    if(content.getParent() instanceof ViewGroup)((ViewGroup)content.getParent()).removeView(content);
    LinearLayout root=column(a);root.setBackground(background(a,PANEL,24));root.setClipToOutline(true);
    LinearLayout header=new LinearLayout(a);header.setPadding(dp(a,22),dp(a,10),dp(a,12),dp(a,4));header.setGravity(Gravity.CENTER_VERTICAL);
    header.addView(profile,new LinearLayout.LayoutParams(0,-2,1));
    Button close=button(a,"×",false,()->a.finish());close.setTextSize(25);close.setBackground(background(a,PANEL,24));close.setContentDescription("Ansicht schließen");
    header.addView(close,new LinearLayout.LayoutParams(dp(a,48),dp(a,48)));root.addView(header);
    root.addView(content,new LinearLayout.LayoutParams(-1,0,1));if(footer!=null)root.addView(footer,new LinearLayout.LayoutParams(-1,-2));a.setContentView(root);
  }
  static AlertDialog.Builder builder(Activity a){return new AlertDialog.Builder(a,android.R.style.Theme_Material_Dialog_Alert);}
  static void decorate(AlertDialog dialog){
    Context c=dialog.getContext();dialog.getWindow().setBackgroundDrawable(background(c,PANEL,24));
    Button close=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
    if(close!=null){style(close,true);ViewGroup.LayoutParams lp=close.getLayoutParams();boolean multiple=dialog.getButton(AlertDialog.BUTTON_NEGATIVE)!=null&&dialog.getButton(AlertDialog.BUTTON_NEGATIVE).getVisibility()==View.VISIBLE||dialog.getButton(AlertDialog.BUTTON_NEUTRAL)!=null&&dialog.getButton(AlertDialog.BUTTON_NEUTRAL).getVisibility()==View.VISIBLE;lp.width=multiple?ViewGroup.LayoutParams.WRAP_CONTENT:ViewGroup.LayoutParams.MATCH_PARENT;lp.height=ViewGroup.LayoutParams.WRAP_CONTENT;close.setLayoutParams(lp);}
  }
}
