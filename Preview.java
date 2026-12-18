package local.louis.frost;
import android.app.*;
import android.content.*;
public class Preview extends Activity {
 public void onCreate(android.os.Bundle b){
  super.onCreate(b);
  try {startActivity(new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
    .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,new ComponentName(this,Mist.class)));}
  catch(ActivityNotFoundException e){startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER));}
  finish();
 }
}
