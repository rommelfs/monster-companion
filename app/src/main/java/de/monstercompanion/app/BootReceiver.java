package de.monstercompanion.app;
import android.content.*;

/** OS boot broadcast only; existing user-granted overlay/mic permissions required. */
public final class BootReceiver extends BroadcastReceiver {
  @Override public void onReceive(Context c,Intent intent){
    if(intent==null||!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()))return;
    if(!BootStart.enabled(c)){BootStart.status(c,"disabled",null);return;}
    if(!BootStart.permissions(c)){BootStart.status(c,"permissions_missing",null);return;}
    try{
      c.startActivity(new Intent(c,BootStartActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_MULTIPLE_TASK|Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS|Intent.FLAG_ACTIVITY_NO_ANIMATION));
      BootStart.status(c,"launch_requested",null);
    }catch(RuntimeException error){BootStart.status(c,"launch_blocked",error.getClass().getSimpleName());}
  }
}
