package local.louis.frost;
import android.opengl.*;
import static android.opengl.EGL14.*;
import static android.opengl.GLES30.*;
import android.graphics.Bitmap;
import java.io.*;
import java.nio.*;
class Test {
 public static void main(String[] args)throws Exception{
  for(String sample:new String[]{"0,0","0,0.2","61,0"}){
   String[] fields=sample.split(",");
   if(Sky.map(new org.json.JSONObject("{weather_code:"+fields[0]+",rain:"+fields[1]+",showers:0,cloud_cover:9,wind_speed_10m:8,is_day:1}"))[0]!=0)throw new AssertionError(sample);
  }
  float[] wet=Sky.map(new org.json.JSONObject("{weather_code:61,rain:1,showers:0,cloud_cover:95,wind_speed_10m:14,is_day:0}"));
  if(wet[0]<.8f||wet[3]!=1)throw new AssertionError();
  if(args.length>0){
   org.json.JSONObject o=Sky.fetch("31.2,121.5");
   System.out.println("sample weather "+java.util.Arrays.toString(Sky.map(o)));
   org.json.JSONObject root=Sky.fetchRoot("31.2,121.5");
   long off=root.optLong("utc_offset_seconds",0);
   org.json.JSONObject daily=root.getJSONObject("daily");
   int sunrise=Sky.minuteOfDay(daily.getJSONArray("sunrise").getLong(0)+off);
   int sunset=Sky.minuteOfDay(daily.getJSONArray("sunset").getLong(0)+off);
   int nowMinute=Sky.minuteOfDay(root.getJSONObject("current").getLong("time")+off);
   System.out.println("sun "+sunrise+"-"+sunset+" now "+nowMinute+" warm "+Sky.warmAt(nowMinute,sunrise,sunset,0.2f));
   String csv=Sky.hourlyCsv(root,"shortwave_radiation_instant",off,1f);
   if(csv.split(",").length!=24)throw new AssertionError("hourly csv");
   System.out.println("hourly "+csv.split(",")[16]);
   org.json.JSONObject g=Sky.geocode("上海");
   org.json.JSONObject r=g.getJSONArray("results").getJSONObject(0);
   System.out.println("city "+r.getString("name")+" "+Sky.coords(r.getDouble("latitude"),r.getDouble("longitude")));
  }
  if(Math.abs(Sky.solarElevation(1797584400L,30.6f,104.1f)-11.15f)>.5f)throw new AssertionError("sun elev");
  float[] phys=Sky.physicalAt(30.6f,104.1f,1797584400L,120f,82.8f,97f,.95f,.28f);
  if(phys[12]<=0||phys[13]<=0)throw new AssertionError("afternoon");
  float[] morning=Sky.physicalAt(30.7f,104.1f,1797609600L+9*3600,89,119.5f,66.2f,.1f,.28f);
  if(morning[13]>=0)throw new AssertionError("morning");
  float[] night=Sky.physicalAt(30.7f,104.1f,1797609600L+21*3600,120,100,20,0,.28f);
  if(night[16]!=1||morning[16]!=0||night[0]!=0||night[12]!=0)throw new AssertionError("night glare");
  float[] overcast=Sky.physicalAt(30.7f,104.1f,1797609600L+13*3600,90,0,90,1,.28f);
  if(overcast[12]!=0||overcast[3]<=0)throw new AssertionError("diffuse");
  for(Optics o:Optics.values()){
   if(Math.abs(o.value(0)*o.scale-o.min)>.0001||Math.abs(o.value(o.count())*o.scale-o.max)>.0001)throw new AssertionError(o);
   System.out.println(o.label+" "+o.show(0)+" - "+o.show(o.count()));
  }
  if(Sky.nightAt(12*60)!=0||Sky.nightAt(23*60)!=1)throw new AssertionError("nightAt");
  if(Sky.nightAt(6*60)<=0||Sky.nightAt(6*60)>=1)throw new AssertionError("dusk");
  if(Sky.warmAt(12*60,6*60,18*60,.1f)<.1f)throw new AssertionError("warm day");
  if(Sky.warmAt(18*60,6*60,18*60,.1f)<.7f)throw new AssertionError("warm sunset");
  if(Sky.warmAt(23*60,6*60,18*60,0f)!=0)throw new AssertionError("warm night");
  Weather weather=new Weather(0);
  for(long now:new long[]{0,12000,18000,24000,62000,72000,82000,132000,144000}){
   weather.update(now);
   System.out.println(now+" rain="+weather.rain+" cloud="+weather.cloud);
  }
  weather.toggle(150000);weather.update(152000);
  if(weather.rain!=0)throw new AssertionError();
  weather.toggle(152000);weather.update(154000);
  if(weather.rain!=1)throw new AssertionError();
  EGLDisplay d=eglGetDisplay(0);eglInitialize(d,null,0,null,0);
  EGLConfig[] cfg=new EGLConfig[1];eglChooseConfig(d,new int[]{EGL_RENDERABLE_TYPE,64,EGL_SURFACE_TYPE,EGL_PBUFFER_BIT,EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_NONE},0,cfg,0,1,new int[1],0);
  EGLContext c=eglCreateContext(d,cfg[0],EGL_NO_CONTEXT,new int[]{EGL_CONTEXT_CLIENT_VERSION,3,EGL_NONE},0);
  for(int w:new int[]{840,594}){
   int h=1434-w;
   EGLSurface s=eglCreatePbufferSurface(d,cfg[0],new int[]{EGL_WIDTH,w,EGL_HEIGHT,h,EGL_NONE},0);
   eglMakeCurrent(d,s,s,c);
   Forest f=new Forest(null,w,h);
   for(int i=0;i<12;i++){
    if(i==1){f.mark(.34f,.45f,true);f.mark(.65f,.58f,false);}
    f.style(i==5?1:i==10?.5f:0,.96f,.28f,.8f,i==6?1:0,i==8?.54f:i==7?.9f:0,1f);
    f.draw(1,i==2?2:0,.04f,0,i==3||i==7||i==8||i==9?0:i==4?.5f:1,i==3?0:i==4?.3f:i==8||i==9?.99f:i==7?.1f:1);
    glBindFramebuffer(GL_READ_FRAMEBUFFER,0);
    ByteBuffer b=ByteBuffer.allocateDirect(w*h*4);
    glReadPixels(0,0,w,h,GL_RGBA,GL_UNSIGNED_BYTE,b);
    if(glGetError()!=0)throw new AssertionError("GL");
    Bitmap bm=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
    bm.copyPixelsFromBuffer(b);android.graphics.Matrix m=new android.graphics.Matrix();m.setScale(1,-1);
    Bitmap.createBitmap(bm,0,0,w,h,m,false).compress(Bitmap.CompressFormat.PNG,100,new FileOutputStream("build/"+w+i+".png"));
   }
  }
 }
}
