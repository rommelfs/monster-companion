package de.monstercompanion.app;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Small vector controls, with a larger touch area than the visible glyph. */
final class ControlIcon extends View {
  final String icon;
  boolean active, unavailable;
  final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

  ControlIcon(Context c, String icon, String label) {
    super(c);
    this.icon = icon;
    setContentDescription(label);
    setClickable(true);
    setFocusable(true);
    setBackground(
        new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x24ffffff),
            null,
            new android.graphics.drawable.ColorDrawable(Color.WHITE)));
  }

  void active(boolean value) {
    active = value;
    invalidate();
  }

  void unavailable(boolean value) {
    unavailable = value;
    invalidate();
  }

  @Override
  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    canvas.save();
    canvas.translate(getWidth() / 2f, getHeight() / 2f);
    float scale = getResources().getDisplayMetrics().density;
    canvas.scale(scale, scale);
    p.setColor(!isEnabled() ? 0x607e9390 : active ? 0xff9ee3c9 : 0xffe6eceb);
    p.setStrokeWidth(1.7f);
    p.setStrokeCap(Paint.Cap.ROUND);
    p.setStrokeJoin(Paint.Join.ROUND);
    p.setStyle(Paint.Style.STROKE);
    if (icon.equals("mic")) {
      if (active) {
        p.setStyle(Paint.Style.FILL);
        canvas.drawCircle(0, 0, 15, p);
        p.setColor(0xff14251f);
        p.setStyle(Paint.Style.STROKE);
      }
      canvas.drawRoundRect(-3, -9, 3, 2, 3, 3, p);
      canvas.drawArc(-6, -5, 6, 6, 0, 180, false, p);
      canvas.drawLine(0, 6, 0, 10, p);
      canvas.drawLine(-3, 10, 3, 10, p);
      if (unavailable && !active) {
        p.setColor(0xffffce8c);
        p.setStyle(Paint.Style.FILL);
        canvas.drawCircle(9, -9, 2.5f, p);
      }
    } else if (icon.equals("home")) {
      Path path=new Path();path.moveTo(-9,-1);path.lineTo(0,-9);path.lineTo(9,-1);canvas.drawPath(path,p);canvas.drawRect(-6,-1,6,9,p);canvas.drawRect(-2,3,2,9,p);
    } else if (icon.equals("previous") || icon.equals("next")) {
      if (icon.equals("previous")) canvas.scale(-1, 1);
      Path path = new Path();
      path.moveTo(-6, -7);
      path.lineTo(3, 0);
      path.lineTo(-6, 7);
      path.close();
      canvas.drawPath(path, p);
      canvas.drawLine(6, -7, 6, 7, p);
    } else if (icon.equals("spotify_playback")) {
      p.setStyle(Paint.Style.FILL);
      p.setColor(isEnabled() ? 0xff70dda9 : 0xff37574c);
      canvas.drawCircle(0, 0, 16, p);
      p.setColor(0xff102018);
      if (active) {
        canvas.drawRoundRect(-5, -6, -2, 6, 1, 1, p);
        canvas.drawRoundRect(2, -6, 5, 6, 1, 1, p);
      } else {
        Path triangle = new Path();
        triangle.moveTo(-4, -7);
        triangle.lineTo(7, 0);
        triangle.lineTo(-4, 7);
        triangle.close();
        canvas.drawPath(triangle, p);
      }
    } else if (icon.equals("play_pause")) {
      Path path = new Path();
      path.moveTo(-8, -7);
      path.lineTo(1, 0);
      path.lineTo(-8, 7);
      path.close();
      canvas.drawPath(path, p);
      canvas.drawLine(5, -6, 5, 6, p);
      canvas.drawLine(9, -6, 9, 6, p);
    } else if (icon.equals("more")) {
      p.setStyle(Paint.Style.FILL);
      for (int y = -5; y <= 5; y += 5) canvas.drawCircle(0, y, 1.3f, p);
    } else if (icon.equals("settings")) {
      Path gear=new Path();
      for(int point=0;point<32;point++){
        double angle=(point+.5)*Math.PI/16;
        float radius=point%4<2?9:6.8f;
        float x=(float)Math.cos(angle)*radius,y=(float)Math.sin(angle)*radius;
        if(point==0)gear.moveTo(x,y);else gear.lineTo(x,y);
      }
      gear.close();
      canvas.drawPath(gear,p);
      canvas.drawCircle(0,0,2.7f,p);
    } else if (icon.equals("close")) {
      canvas.drawLine(-5, -5, 5, 5, p);
      canvas.drawLine(-5, 5, 5, -5, p);
    } else if (icon.equals("collapse")) {
      canvas.drawLine(-6, 0, 6, 0, p);
    } else if (icon.equals("grip")) {
      p.setColor(0x709aaca7);
      p.setStyle(Paint.Style.FILL);
      for (int y = -4; y <= 4; y += 4) {
        canvas.drawCircle(-2, y, 0.8f, p);
        canvas.drawCircle(2, y, 0.8f, p);
      }
    } else if (icon.equals("expand")) {
      canvas.drawLine(-3, -5, 2, 0, p);
      canvas.drawLine(2, 0, -3, 5, p);
    }
    canvas.restore();
  }
}
