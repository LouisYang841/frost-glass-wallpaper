package local.louis.frost;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.text.method.LinkMovementMethod;
import android.text.util.Linkify;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.ViewTreeObserver;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Calendar;

public class Settings extends Activity implements SharedPreferences.OnSharedPreferenceChangeListener {
 private static final int REQ_LOCATION=41,REQ_BACKGROUND=42;
 private static final int INK=Color.rgb(33,45,36);
 private static final int SUB=Color.rgb(104,115,106);
 private static final int ACCENT=Color.rgb(45,96,71);
 private static final int ACCENT_SOFT=Color.rgb(223,236,228);
 private static final int BG=Color.rgb(245,242,235);
 final String COARSE=android.Manifest.permission.ACCESS_COARSE_LOCATION;
 final String BACKGROUND=android.Manifest.permission.ACCESS_BACKGROUND_LOCATION;
 SharedPreferences prefs;
 boolean loading;
 ScrollView scroll;
 LinearLayout content,liveGroup,loopGroup,manualGroup;
 RadioGroup modes;
 RadioButton modeLive,modeLoop,modeManual;
 Switch follow,daylight,doubleTap,wipe;
 LinearLayout clockBox; SeekBar clockBar; TextView clockValue;
 EditText city;
 Button search,refresh,preview,permForeground,permBackground;
 TextView cityInfo,locStatus,weatherStatus;
 final java.util.Map<String,SeekBar> glassBars=new java.util.LinkedHashMap<>();
 void resetGlass(){
  SharedPreferences.Editor e=prefs.edit();
  for(Optics o:Optics.values())e.putInt(o.key,(o.initial-o.min)/o.step);
  e.putInt("nightLamp",45).putInt("breeze",50).putBoolean("wipe",true).apply();
  loading=true;
  try{
   for(String key:glassBars.keySet())glassBars.get(key).setProgress(prefs.getInt(key,0));
   wipe.setChecked(true);
  }finally{loading=false;}
  Toast.makeText(this,"玻璃与动效已恢复默认",Toast.LENGTH_SHORT).show();
 }
 int lastSide=-1;

 int dp(float v){return Math.round(getResources().getDisplayMetrics().density*v);}
 TextView text(String s,float size,int color,boolean bold){
  TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
  t.setLineSpacing(0f,1.15f);if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);return t;
 }
 GradientDrawable round(int color,int radius){
  GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));return g;
 }
 LinearLayout.LayoutParams wrap(){return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,LinearLayout.LayoutParams.WRAP_CONTENT);}
 LinearLayout.LayoutParams full(){return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,LinearLayout.LayoutParams.WRAP_CONTENT);}
 LinearLayout.LayoutParams fullTop(int top){LinearLayout.LayoutParams p=full();p.topMargin=dp(top);return p;}
 Button button(String label,boolean primary){
  Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextSize(14);
  b.setTextColor(primary?Color.WHITE:ACCENT);b.setBackground(round(primary?ACCENT:ACCENT_SOFT,12));
  b.setPadding(dp(12),dp(9),dp(12),dp(9));b.setMinHeight(0);b.setMinimumHeight(0);
  b.setStateListAnimator(null);return b;
 }
 View divider(){
  View v=new View(this);v.setBackgroundColor(Color.rgb(233,229,219));
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,dp(1));
  p.topMargin=dp(10);p.bottomMargin=dp(4);v.setLayoutParams(p);return v;
 }
 LinearLayout card(String title,String desc){
  LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);c.setPadding(dp(16),dp(14),dp(16),dp(16));
  GradientDrawable g=round(Color.WHITE,18);g.setStroke(dp(1),Color.rgb(234,229,218));c.setBackground(g);
  c.addView(text(title,16,INK,true));
  if(desc!=null){TextView d=text(desc,12,SUB,false);d.setPadding(0,dp(5),0,dp(2));c.addView(d);}
  return c;
 }
 void addCard(LinearLayout c){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,LinearLayout.LayoutParams.WRAP_CONTENT);p.topMargin=dp(12);content.addView(c,p);}
 void updateColumn(){
  int w=scroll.getWidth()-scroll.getPaddingLeft()-scroll.getPaddingRight();
  if(w<=0)return;
  int side=Math.max(dp(12),(w-dp(680))/2);
  if(side==lastSide)return;lastSide=side;
  content.setPadding(side,dp(10),side,dp(28));
 }
 Switch addSwitch(LinearLayout parent,String label,String key,boolean def){
  Switch sw=new Switch(this);sw.setText(label);sw.setTextSize(15);sw.setTextColor(INK);
  sw.setChecked(prefs.getBoolean(key,def));sw.setPadding(0,dp(3),0,dp(3));
  sw.setOnCheckedChangeListener((b,checked)->{if(loading)return;prefs.edit().putBoolean(key,checked).apply();});
  parent.addView(sw);return sw;
 }
 void addSeek(LinearLayout parent,String label,String key,int def){
  addSeek(parent,label,key,def,null);
 }
 void addSeek(LinearLayout parent,String label,String key,int def,Optics opt){
  int current=opt==null?prefs.getInt(key,def):opt.tick(prefs);
  LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(0,dp(8),0,0);
  LinearLayout head=new LinearLayout(this);head.setOrientation(LinearLayout.HORIZONTAL);head.setGravity(Gravity.CENTER_VERTICAL);
  TextView name=text(label,15,INK,false);head.addView(name,new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1));
  final TextView value=text(opt==null?current+"%":opt.show(current),13,SUB,true);head.addView(value);
  box.addView(head);
  SeekBar bar=new SeekBar(this);bar.setMax(opt==null?100:opt.count());bar.setProgress(current);bar.setContentDescription(label);
  if(opt!=null||key.equals("nightLamp")||key.equals("breeze"))glassBars.put(key,bar);
  bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar s,int progress,boolean fromUser){
    value.setText(opt==null?progress+"%":opt.show(progress));if(fromUser)prefs.edit().putInt(key,progress).apply();
   }
   public void onStartTrackingTouch(SeekBar s){}
   public void onStopTrackingTouch(SeekBar s){}
  });
  box.addView(bar,full());parent.addView(box);
 }
 RadioButton radio(String label){
  RadioButton r=new RadioButton(this);r.setText(label);r.setTextSize(15);r.setTextColor(INK);
  r.setPadding(dp(2),dp(4),dp(2),dp(4));r.setId(View.generateViewId());return r;
 }
 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  prefs=Sky.prefs(this);
  scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(BG);scroll.setClipToPadding(false);
  content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setGravity(Gravity.CENTER_HORIZONTAL);
  content.setPadding(dp(16),dp(10),dp(16),dp(28));
  scroll.addView(content,new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT,ScrollView.LayoutParams.WRAP_CONTENT));
  setContentView(scroll);
  applyInsets(scroll);
  loading=true;build();loading=false;
  prefs.registerOnSharedPreferenceChangeListener(this);
  scroll.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener(){
   public void onGlobalLayout(){updateColumn();}
  });
  scroll.post(this::updateColumn);
  updateAll();
  if(prefs.getInt("mode",Sky.LIVE)==Sky.LIVE)Sky.refresh(this,true,false);
 }
 void applyInsets(final View root){
  root.setOnApplyWindowInsetsListener((v,insets)->{
   int l,t,r,b;
   if(Build.VERSION.SDK_INT>=30){
    android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()
     |WindowInsets.Type.displayCutout()|WindowInsets.Type.captionBar());
    android.graphics.Insets ime=insets.getInsets(WindowInsets.Type.ime());
    l=bars.left;t=bars.top;r=bars.right;b=Math.max(bars.bottom,ime.bottom);
   }else{
    l=insets.getSystemWindowInsetLeft();t=insets.getSystemWindowInsetTop();
    r=insets.getSystemWindowInsetRight();b=insets.getSystemWindowInsetBottom();
   }
   v.setPadding(l,t,r,b);return insets;
  });
 }
 void build(){
  LinearLayout head=new LinearLayout(this);head.setOrientation(LinearLayout.VERTICAL);head.setPadding(dp(4),dp(12),dp(4),dp(2));
  TextView title=text("林间雾窗",26,INK,true);head.addView(title);
  TextView subtitle=text("实时天气 · 位置跟随 · 玻璃细节",13,SUB,false);subtitle.setPadding(0,dp(2),0,0);head.addView(subtitle);
  content.addView(head,new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,LinearLayout.LayoutParams.WRAP_CONTENT));

  LinearLayout weather=card("天气","真实天气来自 Open-Meteo，每 15 分钟更新。没有有效数据时暂停降雨。");
  modes=new RadioGroup(this);modes.setOrientation(RadioGroup.VERTICAL);
  modeLive=radio("真实天气");modeLoop=radio("离线循环");modeManual=radio("手动控制");
  modes.addView(modeLive);modes.addView(modeLoop);modes.addView(modeManual);
  int mode=prefs.getInt("mode",Sky.LIVE);
  modes.check(mode==Sky.LIVE?modeLive.getId():mode==Sky.LOOP?modeLoop.getId():modeManual.getId());
  modes.setOnCheckedChangeListener((group,id)->{
   if(loading)return;
   int m=id==modeLive.getId()?Sky.LIVE:id==modeLoop.getId()?Sky.LOOP:Sky.MANUAL;
   prefs.edit().putInt("mode",m).apply();updateModeViews();
   if(m==Sky.LIVE)Sky.refresh(Settings.this,true,true);
  });
  weather.addView(modes);
  weather.addView(divider());

  liveGroup=new LinearLayout(this);liveGroup.setOrientation(LinearLayout.VERTICAL);
  follow=new Switch(this);follow.setText("跟随我的位置");follow.setTextSize(15);follow.setTextColor(INK);
  follow.setChecked(prefs.getBoolean("follow",true));follow.setPadding(0,dp(3),0,dp(3));
  follow.setOnCheckedChangeListener((b,checked)->{
   if(loading)return;
   prefs.edit().putBoolean("follow",checked).apply();
   if(checked&&!Sky.allowed(Settings.this,COARSE))askForeground();
   updateCity();Sky.refresh(Settings.this,true,true);
  });
  liveGroup.addView(follow);

  LinearLayout cityRow=new LinearLayout(this);cityRow.setOrientation(LinearLayout.HORIZONTAL);cityRow.setGravity(Gravity.CENTER_VERTICAL);
  city=new EditText(this);city.setHint("城市，例如 上海");city.setTextSize(15);city.setTextColor(INK);city.setHintTextColor(Color.rgb(155,162,154));
  city.setSingleLine(true);city.setImeOptions(EditorInfo.IME_ACTION_SEARCH);city.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
  city.setOnEditorActionListener((v,action,event)->{if(action==EditorInfo.IME_ACTION_SEARCH){lookupCity();return true;}return false;});
  LinearLayout.LayoutParams cityLp=new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1);cityLp.rightMargin=dp(8);
  cityRow.addView(city,cityLp);
  search=button("查询",false);search.setOnClickListener(v->lookupCity());
  cityRow.addView(search,wrap());
  liveGroup.addView(cityRow,fullTop(8));

  cityInfo=text("",12,SUB,false);cityInfo.setPadding(0,dp(6),0,0);liveGroup.addView(cityInfo);
  daylight=new Switch(this);daylight.setText("使用实时昼夜");daylight.setTextSize(15);daylight.setTextColor(INK);
  daylight.setChecked(prefs.getBoolean("daylight",true));daylight.setPadding(0,dp(3),0,dp(3));
  daylight.setOnCheckedChangeListener((b,checked)->{
   if(loading)return;
   SharedPreferences.Editor e=prefs.edit().putBoolean("daylight",checked);
   if(!checked&&!prefs.contains("clock")){
    Calendar cal=Calendar.getInstance();
    int minute=(cal.get(Calendar.HOUR_OF_DAY)*60+cal.get(Calendar.MINUTE))/15*15;
    e.putInt("clock",minute);clockBar.setProgress(minute/15);clockValue.setText(timeText(minute));
   }
   e.apply();updateClockVisibility();
  });
  liveGroup.addView(daylight);

  clockBox=new LinearLayout(this);clockBox.setOrientation(LinearLayout.VERTICAL);clockBox.setPadding(0,dp(6),0,0);
  LinearLayout clockHead=new LinearLayout(this);clockHead.setOrientation(LinearLayout.HORIZONTAL);clockHead.setGravity(Gravity.CENTER_VERTICAL);
  clockHead.addView(text("光照时间",15,INK,false),new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1));
  clockValue=text(timeText(prefs.getInt("clock",720)),13,SUB,true);clockHead.addView(clockValue);
  clockBox.addView(clockHead);
  clockBar=new SeekBar(this);clockBar.setMax(95);clockBar.setProgress(prefs.getInt("clock",720)/15);
  clockBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar bar,int progress,boolean fromUser){
    int minute=progress*15;clockValue.setText(timeText(minute));
    if(fromUser)prefs.edit().putInt("clock",minute).apply();
   }
   public void onStartTrackingTouch(SeekBar bar){}
   public void onStopTrackingTouch(SeekBar bar){}
  });
  clockBox.addView(clockBar,full());

  locStatus=text("",13,INK,false);locStatus.setPadding(0,dp(8),0,0);liveGroup.addView(locStatus);
  TextView locHint=text("「使用期间」授权时，桌面会沿用上次位置；「始终允许」才能在桌面离开设置页后自动跟随。坐标取整到约 10 公里。",12,SUB,false);
  locHint.setPadding(0,dp(3),0,dp(8));liveGroup.addView(locHint);

  LinearLayout permRow=new LinearLayout(this);permRow.setOrientation(LinearLayout.HORIZONTAL);
  permForeground=button("允许使用期间",true);permForeground.setOnClickListener(v->askForeground());
  permBackground=button("允许始终允许",false);permBackground.setOnClickListener(v->askBackground());
  LinearLayout.LayoutParams p1=new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1);p1.rightMargin=dp(4);
  LinearLayout.LayoutParams p2=new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1);p2.leftMargin=dp(4);
  permRow.addView(permForeground,p1);permRow.addView(permBackground,p2);liveGroup.addView(permRow);

  refresh=button("立即更新天气",false);refresh.setOnClickListener(v->{Sky.refresh(Settings.this,true,true);Toast.makeText(this,"正在更新天气",Toast.LENGTH_SHORT).show();updateWeather();});
  liveGroup.addView(refresh,fullTop(8));

  weatherStatus=text("",13,INK,false);weatherStatus.setPadding(0,dp(10),0,0);liveGroup.addView(weatherStatus);
  weather.addView(liveGroup);

  loopGroup=new LinearLayout(this);loopGroup.setOrientation(LinearLayout.VERTICAL);
  doubleTap=addSwitch(loopGroup,"双击桌面切换晴雨","double",true);
  TextView loopHint=text("离线循环约每 2 分钟一轮：晴天 → 降雨 → 雨后。双击是否生效取决于桌面启动器是否转发触摸。",12,SUB,false);
  loopHint.setPadding(0,dp(2),0,0);loopGroup.addView(loopHint);
  weather.addView(loopGroup);

  manualGroup=new LinearLayout(this);manualGroup.setOrientation(LinearLayout.VERTICAL);
  addSeek(manualGroup,"雨量","amount",60);
  addSeek(manualGroup,"云量","cover",70);

  weather.addView(manualGroup);
  weather.addView(clockBox);
  addCard(weather);

  LinearLayout glass=card("玻璃与动效","前七项与原教程的调节范围一致。真实天气下，高光还会随日照强度变化。");
  for(Optics o:Optics.values())addSeek(glass,o.label,o.key,0,o);
  addSeek(glass,"夜间光源亮度","nightLamp",45);
  addSeek(glass,"微风强度","breeze",50);
  wipe=addSwitch(glass,"划过时擦去雾气与雨水","wipe",true);
  TextView fpsNote=text("前台固定 30 FPS，触摸和静置一致；桌面不可见时暂停渲染。",12,SUB,false);
  fpsNote.setPadding(0,dp(8),0,0);glass.addView(fpsNote);
  Button reset=button("恢复玻璃与动效默认值",false);
  reset.setOnClickListener(v->new android.app.AlertDialog.Builder(this)
    .setTitle("恢复默认值？")
    .setMessage("将重置玻璃参数、夜间光源、微风和擦拭效果。城市、天气模式和时间设置会保留。")
    .setNegativeButton("取消",null)
    .setPositiveButton("恢复默认",(dialog,which)->resetGlass()).show());
  glass.addView(reset,fullTop(12));
  addCard(glass);

  LinearLayout about=card("关于","");
  TextView version=text("林间雾窗 1.12 · 玻璃与叶片素材来自 Hankz《夹丝磨砂玻璃》，保留原作者权利。",12,SUB,false);
  about.addView(version);
  TextView credit=text("天气数据：Open-Meteo.com · CC BY 4.0\nhttps://open-meteo.com",12,SUB,false);
  credit.setLinkTextColor(ACCENT);Linkify.addLinks(credit,Linkify.WEB_URLS);credit.setMovementMethod(LinkMovementMethod.getInstance());
  credit.setPadding(0,dp(6),0,0);about.addView(credit);
  preview=button("预览 / 设为壁纸",true);preview.setOnClickListener(v->startActivity(new Intent(this,Preview.class)));
  about.addView(preview,fullTop(12));
  addCard(about);
 }
 void lookupCity(){
  final String name=city.getText().toString().trim();
  if(name.isEmpty()){Toast.makeText(this,"请输入城市名",Toast.LENGTH_SHORT).show();return;}
  search.setEnabled(false);search.setAlpha(.5f);cityInfo.setText("正在查询城市…");
  new Thread(()->{
   String label=null,pos=null,error=null;
   try{
    JSONObject o=Sky.geocode(name);
    JSONArray results=o.optJSONArray("results");
    if(results==null||results.length()==0){error="没有找到这座城市";}
    else{
     JSONObject r=results.getJSONObject(0);
     label=r.optString("name",name);
     String admin=r.optString("admin1","");
     if(!admin.isEmpty()&&!admin.equals(label))label=label+" · "+admin;
     String country=r.optString("country","");
     if(!country.isEmpty()&&!country.equals("中国"))label=label+" · "+country;
     pos=Sky.coords(r.getDouble("latitude"),r.getDouble("longitude"));
    }
   }catch(Exception ex){error="查询失败，请检查网络";}
   final String fLabel=label,fPos=pos,fError=error;
   runOnUiThread(()->{
    search.setEnabled(true);search.setAlpha(1f);
    if(fPos!=null){
     prefs.edit().putBoolean("follow",false).putString("cityName",fLabel)
      .putString("cityPos",fPos).putString("resultFor","").apply();
     loading=true;follow.setChecked(false);loading=false;
     updateCity();updateWeather();Sky.refresh(Settings.this,true,true);
     Toast.makeText(this,"已选择 "+fLabel,Toast.LENGTH_SHORT).show();
    }else{
     updateCity();Toast.makeText(this,fError,Toast.LENGTH_SHORT).show();
    }
   });
  }).start();
 }
 void updateAll(){updateModeViews();updateClockVisibility();updateCity();updateLocation();updateWeather();}
 String timeText(int minute){minute=((minute%1440)+1440)%1440;return String.format(Locale.US,"%02d:%02d",minute/60,minute%60);}
 void updateClockVisibility(){
  int mode=prefs.getInt("mode",Sky.LIVE);
  boolean show=mode==Sky.MANUAL||(mode==Sky.LIVE&&!prefs.getBoolean("daylight",true));
  clockBox.setVisibility(show?View.VISIBLE:View.GONE);
 }
 void updateModeViews(){
  int mode=prefs.getInt("mode",Sky.LIVE);
  liveGroup.setVisibility(mode==Sky.LIVE?View.VISIBLE:View.GONE);
  loopGroup.setVisibility(mode==Sky.LOOP?View.VISIBLE:View.GONE);
  updateClockVisibility();
  manualGroup.setVisibility(mode==Sky.MANUAL?View.VISIBLE:View.GONE);
 }
 void updateCity(){
  if(prefs.getBoolean("follow",true))cityInfo.setText("位置：跟随系统大致位置（约 10 公里范围）");
  else{
   String name=prefs.getString("cityName","");
   cityInfo.setText("手动城市："+(name.isEmpty()?"未选择":name));
  }
 }
 void updateLocation(){
  boolean coarse=Sky.allowed(this,COARSE),background=Sky.allowed(this,BACKGROUND);
  boolean system=((LocationManager)getSystemService(LOCATION_SERVICE)).isLocationEnabled();
  String perm=background?"始终允许":coarse?"仅使用期间":"未授权";
  String s="定位权限："+perm;
  if(coarse)s+=" · 系统定位"+(system?"已开启":"已关闭");
  locStatus.setText(s);
  permForeground.setEnabled(!coarse);permForeground.setAlpha(coarse?.45f:1f);
  permBackground.setEnabled(coarse&&!background);permBackground.setAlpha(coarse&&!background?1f:.45f);
 }
 void updateWeather(){
  int mode=prefs.getInt("mode",Sky.LIVE);
  if(mode==Sky.LOOP){weatherStatus.setText("离线循环：约每 2 分钟一轮，晴天、降雨和雨后自动衔接。");return;}
  if(mode==Sky.MANUAL){weatherStatus.setText("手动控制：使用上面的雨量和云量，不联网。");return;}
  String key=Sky.source(prefs);
  boolean current=Sky.usable(prefs,System.currentTimeMillis())&&(!key.equals("auto")||Sky.allowed(this,COARSE));
  String summary=prefs.getString("summary","");
  String error=prefs.getString("error","");

  long updated=prefs.getLong("updated",0);
  StringBuilder s=new StringBuilder();
  if(current&&!summary.isEmpty()){
   s.append("当前天气：").append(summary);
   if(updated>0)s.append("\n上次更新：").append(new SimpleDateFormat("M月d日 HH:mm",Locale.CHINA).format(new Date(updated)));
   if(updated>0)s.append("\n日出 ").append(timeText(prefs.getInt("sunriseMin",360))).append(" · 日落 ").append(timeText(prefs.getInt("sunsetMin",1080)));
   if(updated>0)s.append("\n光照：直射 ").append(Math.round(prefs.getFloat("dniNow",0))).append(" · 散射 ").append(Math.round(prefs.getFloat("dhiNow",0))).append(" W/m²");
  }else s.append("暂无有效天气，桌面暂停降雨。");
  if(current)s.append(String.format(Locale.CHINA,"\n降雨量 %.2f mm · 天气代码 %d",prefs.getFloat("mm",0),prefs.getInt("code",0)));
  if(Sky.busy(key))s.append("\n正在更新天气…");
  if(!error.isEmpty())s.append("\n提示：").append(error);
  weatherStatus.setText(s.toString());
 }
 void askForeground(){
  if(Sky.allowed(this,COARSE))return;
  requestPermissions(new String[]{COARSE},REQ_LOCATION);
 }
 void askBackground(){
  if(!Sky.allowed(this,COARSE)){requestPermissions(new String[]{COARSE},REQ_LOCATION);return;}
  if(Sky.allowed(this,BACKGROUND))return;
  requestPermissions(new String[]{BACKGROUND},REQ_BACKGROUND);
 }
 @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] results){
  super.onRequestPermissionsResult(requestCode,permissions,results);
  updateLocation();
  if(requestCode==REQ_LOCATION){
   if(Sky.allowed(this,COARSE)){if(prefs.getBoolean("follow",true))Sky.refresh(this,true,true);}
   else Toast.makeText(this,"未授予定位权限，可稍后在系统设置中开启",Toast.LENGTH_LONG).show();
  }else if(requestCode==REQ_BACKGROUND){
   if(Sky.allowed(this,BACKGROUND)){Sky.refresh(this,false,true);Toast.makeText(this,"已允许后台跟随位置",Toast.LENGTH_SHORT).show();}
   else Toast.makeText(this,"后台跟随未开启，桌面将沿用上次位置",Toast.LENGTH_LONG).show();
  }
 }
 @Override public void onConfigurationChanged(Configuration c){
  super.onConfigurationChanged(c);
  if(scroll!=null){scroll.requestApplyInsets();scroll.post(this::updateColumn);}
 }
 @Override public void onResume(){
  super.onResume();
  if(prefs!=null){
   updateLocation();updateWeather();
   if(prefs.getInt("mode",Sky.LIVE)==Sky.LIVE)Sky.refresh(this,true,false);
  }
 }
 @Override public void onDestroy(){if(prefs!=null)prefs.unregisterOnSharedPreferenceChangeListener(this);super.onDestroy();}
 @Override public void onSharedPreferenceChanged(SharedPreferences sp,String key){
  if(key==null||key.equals("mode")||key.equals("summary")||key.equals("updated")||key.equals("error")||
     key.equals("busy")||key.equals("resultFor")||key.equals("follow")||key.equals("cityName")||key.equals("cityPos")||
     key.equals("attempt")||key.equals("triedLocation")||key.equals("located")||key.equals("position")||
     key.equals("rain")||key.equals("cloud")||key.equals("wind")||key.equals("night")){
   updateWeather();
  }
  if(key==null||key.equals("mode"))updateModeViews();
  if(key==null||key.equals("daylight"))updateClockVisibility();
  if(key==null||key.equals("follow")||key.equals("cityName")||key.equals("cityPos"))updateCity();
 }
}
