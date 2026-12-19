package local.louis.frost;

import android.content.*;
import android.location.*;
import android.os.*;
import static android.Manifest.permission.*;
import java.util.concurrent.*;
import java.util.*;
import java.net.*;
import java.io.*;
import org.json.*;

final class Sky {
 static final int LIVE=0,LOOP=1,MANUAL=2;
 static final long MIN=60000L,TTL=20*MIN;
 static final ExecutorService io=Executors.newSingleThreadExecutor();
 static final Set<String> pending=new HashSet<>();
 static final String URL_BASE="https://api.open-meteo.com/v1/forecast?";
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("window",0);}
 static boolean allowed(Context c,String perm){return c.checkSelfPermission(perm)==0;}
 static boolean fresh(long now,long when,long ttl){return when>0&&now>=when&&now-when<ttl;}
 static JSONObject get(String url)throws Exception{
  HttpURLConnection h=(HttpURLConnection)new URL(url).openConnection();
  h.setConnectTimeout(9000);h.setReadTimeout(12000);
  h.setRequestProperty("User-Agent","ForestGlass/1.3 Android");
  try(InputStream s=h.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
   byte[] b=new byte[4096];int n;
   while((n=s.read(b))!=-1){out.write(b,0,n);if(out.size()>262144)throw new IOException();}
   return new JSONObject(out.toString("UTF-8"));
  }finally{h.disconnect();}
 }
 static String coords(double lat,double lon){return String.format(Locale.US,"%.1f,%.1f",lat,lon);}
 static String locate(Context c)throws Exception{
  LocationManager m=c.getSystemService(LocationManager.class);
  if(!m.isLocationEnabled())return null;
  Location best=null;
  for(String provider:new String[]{"network","fused","passive"}){
   try{
    Location l=m.getLastKnownLocation(provider);
    if(l!=null&&(best==null||l.getElapsedRealtimeNanos()>best.getElapsedRealtimeNanos()))best=l;
   }catch(IllegalArgumentException|SecurityException ignored){}
  }
  long age=best==null?Long.MAX_VALUE:(SystemClock.elapsedRealtimeNanos()-best.getElapsedRealtimeNanos())/1000000;
  if(age>10*MIN&&Build.VERSION.SDK_INT>=30){
   for(String provider:new String[]{"network","fused"}){
    CancellationSignal cancel=new CancellationSignal();
    try{
     if(!m.isProviderEnabled(provider))continue;
     CompletableFuture<Location> result=new CompletableFuture<>();
     m.getCurrentLocation(provider,cancel,Runnable::run,result::complete);
     Location next=result.get(7,TimeUnit.SECONDS);
     if(next!=null){best=next;age=0;break;}
    }catch(Exception ignored){}finally{cancel.cancel();}
   }
  }
  return best!=null&&age<60*MIN?coords(best.getLatitude(),best.getLongitude()):null;
 }
 static JSONObject geocode(String name)throws Exception{
  return get("https://geocoding-api.open-meteo.com/v1/search?name="+
    URLEncoder.encode(name,"UTF-8")+"&count=1&language=zh&format=json");
 }
 static JSONObject fetchRoot(String pos)throws Exception{
  String[] xy=pos.split(",");
  return get(URL_BASE+"latitude="+xy[0]+"&longitude="+xy[1]+
    "&current=weather_code,rain,showers,cloud_cover,wind_speed_10m,is_day,shortwave_radiation,direct_normal_irradiance,diffuse_radiation"+
    "&daily=sunrise,sunset&hourly=shortwave_radiation,direct_normal_irradiance,diffuse_radiation,cloud_cover"+
    "&timezone=auto&timeformat=unixtime&forecast_days=1");
 }
 static JSONObject fetch(String pos)throws Exception{
  return fetchRoot(pos).getJSONObject("current");
 }
 static float[] map(JSONObject o)throws Exception{
  int code=o.getInt("weather_code");
  double mm=o.getDouble("rain")+o.getDouble("showers");
  boolean wet=mm>0&&(code>=51&&code<=67||code>=80&&code<=82||code>=95);
  float rain=wet?(float)Math.min(1,.24+.66*Math.sqrt(mm)):0;
  if(wet){
   float min=code>=95?.9f:(code==65||code==67||code==82)?.82f:(code==63||code==81)?.55f:(code==53)?.38f:.26f;
   rain=Math.max(rain,min);
  }
  float wind=Math.min(1.9f,.22f+(float)o.getDouble("wind_speed_10m")*.055f);
  if(code>=95)wind=Math.max(wind,1.35f);
  else if(code==65||code==82)wind=Math.max(wind,1.05f);
  return new float[]{rain,Math.max(o.getInt("cloud_cover")*.01f,rain*.8f),wind,o.getInt("is_day")==1?0:1};
 }
 static int minuteOfDay(long seconds){
  long s=((seconds%86400)+86400)%86400;return (int)(s/60);
 }
 static float warmAt(int minute,int sunrise,int sunset,float cloud){
  int m=((minute%1440)+1440)%1440;
  int r=((sunrise%1440)+1440)%1440,e=((sunset%1440)+1440)%1440;
  boolean day=r<=e?m>=r&&m<=e:m>=r||m<=e;
  float c=Math.max(0f,Math.min(1f,cloud));
  float base=day?.22f*(1f-c*.8f):0f;
  int d=((m-e+720)%1440+1440)%1440-720;
  float sun=0f;
  if(d>=-180&&d<=45){
   float x=d<=0?1f+d/180f:1f-d/45f;
   sun=smooth(x);
  }
  float glow=sun*.95f*(1f-c*.2f);
  return Math.max(0f,Math.min(1f,Math.max(base,glow)));
 }
 static float solarElevation(long utc,float lat,float lon){
  double jd=utc/86400.0+2440587.5;
  double T=(jd-2451545.0)/36525.0;
  double L0=(280.46646+T*(36000.76983+T*0.0003032))%360;if(L0<0)L0+=360;
  double M=357.52911+T*(35999.05029-0.0001537*T);
  double e=0.016708634-T*(0.000042037+0.0000001267*T);
  double C=Math.sin(Math.toRadians(M))*(1.914602-T*(0.004817+0.000014*T))
   +Math.sin(Math.toRadians(2*M))*(0.019993-0.000101*T)+Math.sin(Math.toRadians(3*M))*0.000289;
  double trueLong=L0+C;
  double omega=125.04-1934.136*T;
  double appLong=trueLong-0.00569-0.00478*Math.sin(Math.toRadians(omega));
  double meanObliq=23+(26+(21.448-T*(46.815+T*(0.00059-T*0.001813)))/60)/60;
  double obliq=meanObliq+0.00256*Math.cos(Math.toRadians(omega));
  double decl=Math.asin(Math.sin(Math.toRadians(obliq))*Math.sin(Math.toRadians(appLong)));
  double y=Math.tan(Math.toRadians(obliq/2));y*=y;
  double eq=4*Math.toDegrees(y*Math.sin(2*Math.toRadians(L0))-2*e*Math.sin(Math.toRadians(M))
   +4*e*y*Math.sin(Math.toRadians(M))*Math.cos(2*Math.toRadians(L0))
   -0.5*y*y*Math.sin(4*Math.toRadians(L0))-1.25*e*e*Math.sin(2*Math.toRadians(M)));
  double utcH=(utc%86400)/3600.0;
  double solarTime=utcH+eq/60+lon/15.0;
  double H=(solarTime-12)*15;
  double sinE=Math.sin(Math.toRadians(lat))*Math.sin(decl)
   +Math.cos(Math.toRadians(lat))*Math.cos(decl)*Math.cos(Math.toRadians(H));
  return (float)Math.toDegrees(Math.asin(Math.max(-1.0,Math.min(1.0,sinE))));
 }
 static float hourly(SharedPreferences p,String key,int minute){
  String s=p.getString(key,"");if(s.isEmpty())return -1;
  String[] a=s.split(",");if(a.length==0)return -1;
  try{
   int h=((minute/60)%24+24)%24;int i=Math.min(h,a.length-1);
   float v=Float.parseFloat(a[i]);
   if(h>=a.length-1)return v;
   float v2=Float.parseFloat(a[(i+1)%a.length]);
   return v+(v2-v)*((minute%60)/60f);
  }catch(Exception ex){return -1;}
 }
 static String hourlyCsv(JSONObject root,String key,long offset,float scale){
  JSONObject h=root.optJSONObject("hourly");if(h==null)return "";
  org.json.JSONArray a=h.optJSONArray(key),t=h.optJSONArray("time");
  if(a==null||t==null)return "";
  float[] vals=new float[24];java.util.Arrays.fill(vals,0f);
  for(int i=0;i<Math.min(a.length(),t.length());i++){
   long sec=t.optLong(i)+offset;int hour=(int)(((sec%86400)+86400)%86400/3600);
   if(hour>=0&&hour<24)vals[hour]=(float)a.optDouble(i,0)*scale;
  }
  StringBuilder sb=new StringBuilder();for(int i=0;i<24;i++){if(i>0)sb.append(',');sb.append(vals[i]);}
  return sb.toString();
 }
 static float[] physical(SharedPreferences p,boolean manual,int clock){
  float lat=p.getFloat("lat",Float.NaN),lon=p.getFloat("lon",Float.NaN);
  if(Float.isNaN(lat)||Float.isNaN(lon))return null;
  long utc;float rad,dni,dhi,cloud;
  if(manual){
   long dayStart=p.getLong("dayStart",0);if(dayStart<=0)return null;
   utc=dayStart+clock*60L;
   rad=hourly(p,"radHourly",clock);dni=hourly(p,"dniHourly",clock);dhi=hourly(p,"dhiHourly",clock);
   cloud=hourly(p,"cloudHourly",clock);
  }else{
   utc=System.currentTimeMillis()/1000;
   rad=p.getFloat("radNow",-1);dni=p.getFloat("dniNow",-1);dhi=p.getFloat("dhiNow",-1);
   cloud=p.getFloat("cloud",0);
  }
  if(rad<0||dni<0||dhi<0)return null;
  if(cloud<0)cloud=p.getFloat("cloud",0);
  if(cloud<0)cloud=0;
  return physicalAt(lat,lon,utc,rad,dni,dhi,cloud,p.getInt("glare",56)*.005f);
 }
 static float[] physicalAt(float lat,float lon,long utc,float rad,float dni,float dhi,float cloud,float glareBase){
  float elev=solarElevation(utc,lat,lon);
  float sinE=(float)Math.max(0,Math.sin(Math.toRadians(elev)));
  float directH=dni*sinE,total=directH+dhi;
  float sunFrac=total>0?directH/total:0,skyFrac=total>0?dhi/total:0;
  float brightness=Math.max(.35f,Math.min(1f,.35f+.65f*(float)Math.sqrt(total/300f)));
  double AM=1.0/(Math.max(sinE,.01)+0.50572*Math.pow(Math.max(elev+6.07995,0.01),-1.6364));
  double[] ks={.025,.07,.17};float[] sunRGB=new float[3];
  for(int i=0;i<3;i++)sunRGB[i]=(float)Math.exp(-ks[i]*(AM-1));
  float sunset=elev>=0?smooth((30-elev)/30f):smooth((elev+12)/12f);
  float c=Math.max(0,Math.min(1,cloud));
  float[] clear={.35f,.55f,1f},over={.72f,.77f,.84f},warm={1f,.55f,.30f},nightSky={.015f,.03f,.07f};
  float night=1-smooth((elev+12)/14f);
  float[] out=new float[13];
  float maxSun=Math.max(sunRGB[0],Math.max(sunRGB[1],sunRGB[2]));
  for(int i=0;i<3;i++){
   float base=clear[i]+(over[i]-clear[i])*c;
   float skyRGB=base+(warm[i]-base)*(sunset*.7f);
   out[i]=sunRGB[i]*sunFrac*brightness*2f*(1-night);
   float daySky=skyRGB*skyFrac*brightness*2f;
   out[3+i]=daySky*(1-night)+nightSky[i]*night;
   out[6+i]=out[3+i]*.9f+out[i]*.4f;
   out[9+i]=sunRGB[i]/maxSun;
  }
  out[12]=glareBase*(.15f+.85f*sunFrac)*brightness;
  return out;
 }
 static float nightAt(int minute){
  int m=((minute%1440)+1440)%1440;
  float h=m/60f;
  if(h<5)return 1;
  if(h<7)return 1-smooth((h-5)/2f);
  if(h<17)return 0;
  if(h<19)return smooth((h-17)/2f);
  return 1;
 }
 static float smooth(float x){
  x=Math.max(0,Math.min(1,x));return x*x*(3-2*x);
 }
 static String source(SharedPreferences p){return p.getBoolean("follow",true)?"auto":p.getString("cityPos","");}
 static boolean usable(SharedPreferences p,long now){
  return !source(p).isEmpty()&&p.contains("mm")&&source(p).equals(p.getString("resultFor","-"))&&fresh(now,p.getLong("updated",0),TTL);
 }
 static synchronized void refresh(Context context,boolean foreground,boolean force){
  Context c=context.getApplicationContext();SharedPreferences p=prefs(c);
  if(p.getInt("mode",LIVE)!=LIVE)return;
  String key=source(p);
  boolean auto=key.equals("auto");
  boolean permitted=allowed(c,ACCESS_COARSE_LOCATION);
  boolean locate=auto&&permitted&&(foreground||allowed(c,ACCESS_BACKGROUND_LOCATION));
  long now=System.currentTimeMillis();
  if(key.isEmpty()||auto&&!permitted||pending.contains(key))return;
  if(!p.contains("mm")&&!p.getBoolean("failed",false))force=true;
  if(!force&&key.equals(p.getString("attemptFor",""))&&
    fresh(now,p.getLong("attempt",0),p.getBoolean("failed",false)?5*MIN:15*MIN)
    &&!(locate&&!fresh(now,p.getLong("located",0),15*MIN)&&!p.getBoolean("triedLocation",false)))return;
  if(auto&&!locate&&!fresh(now,p.getLong("located",0),24*60*MIN))return;
  pending.add(key);
  p.edit().putString("busy",key).apply();
  io.execute(()->{
   String position=key;
   boolean found=false;
   SharedPreferences.Editor e=p.edit();
   String error="天气请求失败";
   try{
    if(auto){
     String current=null;
     if(locate)try{current=locate(c);}catch(Exception ignored){}
     found=current!=null;
     position=found?current:p.getString("position","");
     if(!found&&(!fresh(now,p.getLong("located",0),24*60*MIN)||position.isEmpty())){
      error="暂未获得位置，请检查系统定位或选择城市";throw new IOException();
     }
     if(!allowed(c,ACCESS_COARSE_LOCATION))return;
     if(found)e.putString("position",position).putLong("located",now);
    }
    if(!source(p).equals(key)||p.getInt("mode",LIVE)!=LIVE)return;
    JSONObject root=fetchRoot(position);
    JSONObject o=root.getJSONObject("current");
    float[] v=map(o);
    long offset=root.optLong("utc_offset_seconds",0);
    int sunrise=6*60,sunset=18*60;long dayStart=0;
    try{
     JSONObject d=root.optJSONObject("daily");
     if(d!=null){
      org.json.JSONArray rs=d.optJSONArray("sunrise"),ss=d.optJSONArray("sunset"),dt=d.optJSONArray("time");
      if(rs!=null&&ss!=null&&rs.length()>0&&ss.length()>0){
       sunrise=minuteOfDay(rs.getLong(0)+offset);sunset=minuteOfDay(ss.getLong(0)+offset);
      }
      if(dt!=null&&dt.length()>0)dayStart=dt.getLong(0);
     }
    }catch(Exception ignored){}
    int minute=minuteOfDay(o.getLong("time")+offset);
    float warm=warmAt(minute,sunrise,sunset,v[1]);
    String summary=String.format(Locale.CHINA,"%s · 云量 %d%% · 风速 %.1f km/h",
     v[0]>0?"有雨":v[1]>.8?"阴天":v[1]>.35?"多云":"晴",o.getInt("cloud_cover"),o.getDouble("wind_speed_10m"));
    e.putFloat("mm",(float)(o.getDouble("rain")+o.getDouble("showers"))).putInt("code",o.getInt("weather_code"));
    e.putFloat("rain",v[0]).putFloat("cloud",v[1]).putFloat("wind",v[2]).putFloat("night",v[3])
     .putFloat("warm",warm).putInt("sunriseMin",sunrise).putInt("sunsetMin",sunset)
     .putInt("utcOffset",(int)offset).putLong("dayStart",dayStart)
     .putFloat("lat",(float)root.optDouble("latitude",Double.NaN))
     .putFloat("lon",(float)root.optDouble("longitude",Double.NaN))
     .putFloat("radNow",(float)o.optDouble("shortwave_radiation",0))
     .putFloat("dniNow",(float)o.optDouble("direct_normal_irradiance",0))
     .putFloat("dhiNow",(float)o.optDouble("diffuse_radiation",0))
     .putString("radHourly",hourlyCsv(root,"shortwave_radiation",offset,1f))
     .putString("dniHourly",hourlyCsv(root,"direct_normal_irradiance",offset,1f))
     .putString("dhiHourly",hourlyCsv(root,"diffuse_radiation",offset,1f))
     .putString("cloudHourly",hourlyCsv(root,"cloud_cover",offset,.01f))
     .putString("summary",summary).putLong("updated",System.currentTimeMillis()).putString("resultFor",key)
     .putBoolean("failed",false).putString("error",auto&&!found?"沿用上次位置":"");
   }catch(Exception ex){e.putString("error",error).putBoolean("failed",true);}
   finally{
    synchronized(Sky.class){
     pending.remove(key);
     if(key.equals(source(p))&&p.getInt("mode",LIVE)==LIVE&&(!auto||allowed(c,ACCESS_COARSE_LOCATION)))
      e.putLong("attempt",now).putString("attemptFor",key).putBoolean("triedLocation",locate).apply();
     if(key.equals(p.getString("busy","")))p.edit().remove("busy").apply();
    }
   }
  });
 }
 static synchronized boolean busy(String key){return pending.contains(key);}
}
