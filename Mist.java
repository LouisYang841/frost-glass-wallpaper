package local.louis.frost;
import android.service.wallpaper.WallpaperService;
import android.view.*;
import android.os.*;
import android.util.Log;
import android.opengl.*;
import static android.opengl.EGL14.*;
import java.util.concurrent.CountDownLatch;

public class Mist extends WallpaperService {
 public Engine onCreateEngine(){return new Window();}
 class Window extends Engine implements Runnable {
  HandlerThread thread=new HandlerThread("Forest");
  Handler h;
  EGLDisplay display;
  EGLSurface surface;
  EGLContext context;
  Forest forest;
  boolean visible,drag;
  float x,y,tx,ty,page,time;
  long last,nextSync;
  android.content.SharedPreferences prefs;
  float rain=-1,cloud,wind,night,warm;
  long lightKey=Long.MIN_VALUE;
  float[] cachedLight,shownLight;
  float[] lighting(boolean manual,int clock){
   long key=prefs.getLong("updated",0)*2000L+(manual?clock:1500);
   key=key*53+Optics.GLARE.tick(prefs);
   if(!manual)key+=System.currentTimeMillis()/60000L*100000;
   if(key!=lightKey){
    cachedLight=Sky.physical(prefs,manual,clock);lightKey=key;
   }
   return cachedLight;
  }
  void render(float dt,long now){
   int mode=prefs.getInt("mode",Sky.LIVE);
   if(mode==Sky.LIVE&&visible&&now>=nextSync){
    Sky.refresh(Mist.this,false,false);nextSync=now+30000;
   }
   float r=0,c=.25f,w=.64f,n=0,warmTarget=0;
   float[] phys=null;
   boolean customClock=!prefs.getBoolean("daylight",true);
   int clock=prefs.getInt("clock",720);
   if(mode==Sky.LOOP){
    weather.update(SystemClock.elapsedRealtime());
    r=weather.rain;c=weather.cloud;w=.64f+.65f*c;
   }else{
    if(mode==Sky.MANUAL){
     r=prefs.getInt("amount",60)*.01f;c=prefs.getInt("cover",70)*.01f;
     w=.64f+.65f*r;
    }else{
     boolean live=Sky.usable(prefs,System.currentTimeMillis())
       &&(!prefs.getBoolean("follow",true)||Sky.allowed(Mist.this,android.Manifest.permission.ACCESS_COARSE_LOCATION));
     if(live){
      r=prefs.getFloat("rain",0);c=prefs.getFloat("cloud",0);w=prefs.getFloat("wind",.64f);
      phys=lighting(customClock,clock);
      if(!customClock){n=prefs.getFloat("night",0);warmTarget=prefs.getFloat("warm",0);}
     }else if(!customClock){
      clock=Sky.minuteOfDay(System.currentTimeMillis()/1000+prefs.getInt("utcOffset",0));
      customClock=true;
     }
     if(r==0&&rain>0)rain=0;
    }
    if(mode==Sky.MANUAL||customClock){
     n=Sky.nightAt(clock);
     warmTarget=Sky.warmAt(clock,prefs.getInt("sunriseMin",360),prefs.getInt("sunsetMin",1080),c);
    }
   }
   float mix=rain<0?1:1-(float)Math.exp(-dt*2);
   rain+=(r-rain)*mix;cloud+=(c-cloud)*mix;wind+=(w-wind)*mix;night+=(n-night)*mix;warm+=(warmTarget-warm)*mix;
   float strength=Optics.TILT.read(prefs)/14f;
   forest.style(Optics.WIRE.read(prefs),Optics.FROST.read(prefs),
     Optics.GLARE.read(prefs),wind*prefs.getInt("breeze",50)*.02f,night,warm,1f);
   forest.texture(Optics.BUMP.read(prefs),Optics.SCALE.read(prefs),Optics.REFRACT.read(prefs));
   if(phys!=null){
    if(shownLight==null||dt==0)shownLight=phys.clone();
    for(int i=0;i<phys.length;i++)shownLight[i]+=(phys[i]-shownLight[i])*mix;
    float[] p=shownLight;
    forest.lighting(p[0],p[1],p[2],p[3],p[4],p[5],p[6],p[7],p[8],p[9],p[10],p[11],p[13],p[14],p[15],p[12]);
   }else shownLight=null;
   float lamp=prefs.getInt("nightLamp",45)*.01f;
   if(phys!=null)forest.nightScene(shownLight[16],lamp);
   else forest.lamp(night*lamp);
   forest.draw(time,dt,x*strength,y*strength,rain,cloud);
  }
  final Weather weather=new Weather(SystemClock.elapsedRealtime());
  long downAt,tappedAt=-1000;
  float downX,downY,tapX,tapY;
  boolean possibleTap;
  int slop,doubleSlop;
  void detectTap(int action,float u,float v,long stamp){
   if(action==MotionEvent.ACTION_DOWN){
    downX=u;downY=v;downAt=stamp;possibleTap=true;
   }
   if(action==MotionEvent.ACTION_CANCEL||action==MotionEvent.ACTION_POINTER_DOWN||
      Math.hypot(u-downX,v-downY)>slop||stamp-downAt>250)possibleTap=false;
   if(action==MotionEvent.ACTION_UP){
    if(possibleTap&&downAt-tappedAt<=ViewConfiguration.getDoubleTapTimeout()
       &&Math.hypot(u-tapX,v-tapY)<doubleSlop){
     if(prefs.getInt("mode",Sky.LIVE)==Sky.LOOP&&prefs.getBoolean("double",true))
      weather.toggle(SystemClock.elapsedRealtime());
     tappedAt=-1000;
    }else{
     tappedAt=possibleTap?stamp:-1000;tapX=u;tapY=v;
    }
    possibleTap=false;
   }
  }
  public void onCreate(SurfaceHolder holder){
   super.onCreate(holder);prefs=Sky.prefs(Mist.this);thread.start();h=new Handler(thread.getLooper());
   ViewConfiguration config=ViewConfiguration.get(Mist.this);
   slop=config.getScaledTouchSlop();doubleSlop=config.getScaledDoubleTapSlop();
   setTouchEventsEnabled(true);setOffsetNotificationsEnabled(true);
  }
  public void onSurfaceChanged(SurfaceHolder holder,int fmt,int w,int ht){
   super.onSurfaceChanged(holder,fmt,w,ht);
   h.post(()->{
    release();
    if(!holder.getSurface().isValid()||w<2||ht<2)return;
    try{
     display=eglGetDisplay(EGL_DEFAULT_DISPLAY);
     eglInitialize(display,null,0,null,0);
     EGLConfig[] cfg=new EGLConfig[1];
     int[] attr={EGL_RENDERABLE_TYPE,64,EGL_SURFACE_TYPE,EGL_WINDOW_BIT,EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_NONE};
     eglChooseConfig(display,attr,0,cfg,0,1,new int[1],0);
     context=eglCreateContext(display,cfg[0],EGL_NO_CONTEXT,new int[]{EGL_CONTEXT_CLIENT_VERSION,3,EGL_NONE},0);
     surface=eglCreateWindowSurface(display,cfg[0],holder,new int[]{EGL_NONE},0);
     if(!eglMakeCurrent(display,surface,surface,context))throw new RuntimeException("EGL "+eglGetError());
     forest=new Forest(getAssets(),w,ht);
     Log.i("MistGL","surface ready "+w+"x"+ht+" preview="+isPreview());
     last=0;run();
    }catch(Exception e){Log.e("MistGL","init",e);release();}
   });
  }
  public void onVisibilityChanged(boolean show){
   if(h!=null)h.post(()->{visible=show;nextSync=0;h.removeCallbacks(this);last=0;if(show&&forest!=null)run();else drag=false;});
  }
  public void onOffsetsChanged(float a,float b,float c,float d,int e,int f){
   if(h!=null)h.post(()->page=c>0?(a-.5f)*.38f:0);
  }
  public void onTouchEvent(MotionEvent event){
   long stamp=event.getEventTime();int action=event.getActionMasked();float px=event.getX(),py=event.getY();
   h.post(()->{
    if(forest==null)return;
    detectTap(action,px,py,stamp);
    drag=action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_MOVE;
    if(drag){
     float u=px/forest.width,v=1-py/forest.height;
     tx=(u-.5f)*1.25f;ty=(v-.5f)*1.25f;
     if(prefs.getBoolean("wipe",true))forest.mark(u,v,action==MotionEvent.ACTION_DOWN);
    }
   });
  }
  public void run(){
   if(forest==null)return;
   long now=SystemClock.uptimeMillis();
   float dt=last==0?0:Math.min(.1f,(now-last)*.001f);
   time+=dt;last=now;
   float ease=1-(float)Math.exp(-dt*(drag?8:3));
   x+=((drag?tx:page+.16f*(float)Math.sin(time*.28))-x)*ease;
   y+=((drag?ty:.105f*(float)Math.cos(time*.22))-y)*ease;
   render(dt,now);
   if(!eglSwapBuffers(display,surface)){Log.w("MistGL","swap "+eglGetError());return;}
   if(visible)h.postAtTime(this,now+33);
  }
  void release(){
   h.removeCallbacks(this);forest=null;drag=false;
   if(display==null)return;
   eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT);
   if(surface!=null)eglDestroySurface(display,surface);
   if(context!=null)eglDestroyContext(display,context);
   eglTerminate(display);display=null;surface=null;context=null;
  }
  public void onSurfaceDestroyed(SurfaceHolder holder){
   CountDownLatch done=new CountDownLatch(1);
   h.post(()->{release();done.countDown();});
   try{done.await();}catch(InterruptedException ignored){Thread.currentThread().interrupt();}
   super.onSurfaceDestroyed(holder);
  }
  public void onDestroy(){h.post(this::release);thread.quitSafely();super.onDestroy();}
 }
}
