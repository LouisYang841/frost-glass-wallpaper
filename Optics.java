package local.louis.frost;

import android.content.SharedPreferences;
import java.util.Locale;

// Integer ticks keep slider labels and GL uniforms on the same step.
enum Optics {
 FROST("磨砂雾度",10,100,1,100,"%.2f",96),
 BUMP("压花凹凸",0,45,1,100,"%.2f",20),
 SCALE("压花密度",80,300,5,100,"%.2f",300),
 REFRACT("凹凸折射",0,140,5,1000,"%.3f",80),
 GLARE("光源高光",0,100,2,100,"%.2f",28),
 TILT("倾角幅度",4,24,1,1,"%.0f°",14),
 WIRE("夹丝网格强度（0% 关闭）",0,100,5,100,"%.0f%%",0);

 final int min,max,step,scale,initial;
 final String label,key,fmt;
 Optics(String label,int min,int max,int step,int scale,String fmt,int initial){
  this.label=label;this.min=min;this.max=max;this.step=step;this.scale=scale;
  this.fmt=fmt;this.initial=initial;key="optics."+name();
 }
 int count(){return (max-min)/step;}
 float value(int tick){return (min+step*Math.max(0,Math.min(count(),tick)))/(float)scale;}
 String show(int tick){return String.format(Locale.US,fmt,value(tick)*(this==WIRE?100:1));}
 int tick(SharedPreferences p){
  if(p.contains(key))return p.getInt(key,0);
  float old=initial;
  if(this==FROST)old=p.getInt("frost",80)*1.2f;
  if(this==GLARE)old=p.getInt("glare",56)*.5f;
  if(this==TILT)old=p.getInt("tilt",75)*14f/75;
  if(this==WIRE)old=p.getInt("wire",p.getBoolean("grid",false)?86:0);
  return Math.max(0,Math.min(count(),Math.round((old-min)/step)));
 }
 float read(SharedPreferences p){return value(tick(p));}
}
