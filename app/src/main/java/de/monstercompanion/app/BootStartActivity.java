package de.monstercompanion.app;
import android.app.Activity;
import android.content.Intent;
import android.os.*;
import android.view.*;

/** Brief transparent, non-touchable foreground start for Android mic permission.
 * Own isolated task; no setup/training view, no external entry or root privileges.
 */
public final class BootStartActivity extends Activity {
  final Handler main=new Handler(Looper.getMainLooper());boolean requested;
  @Override public void onCreate(Bundle b){super.onCreate(b);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
    setContentView(new View(this));overridePendingTransition(0,0);
  }
  @Override public void onResume(){super.onResume();if(requested)return;requested=true;
    main.postDelayed(()->{
      try{
        if(BootStart.enabled(this)&&BootStart.permissions(this))startForegroundService(new Intent(this,OverlayService.class).putExtra("boot_start",true));
        else BootStart.status(this,"start_cancelled",null);
      }catch(RuntimeException e){BootStart.status(this,"service_blocked",e.getClass().getSimpleName());}
      main.postDelayed(()->{finishAndRemoveTask();overridePendingTransition(0,0);},500);
    },250);
  }
  @Override public void onDestroy(){main.removeCallbacksAndMessages(null);super.onDestroy();}
}
