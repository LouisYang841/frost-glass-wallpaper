package local.louis.frost;

final class Weather {
 // Phase in seconds: 0–12 onset, 12–50 showers, 50–70 drying, 70–120 clear.
 long origin,transition=-1;
 float fromRain,fromCloud,rain,cloud;
 Weather(long now){origin=now+12000;}
 static float smooth(float x){
  x=Math.max(0,Math.min(x,1));
  return x*x*(3-2*x);
 }
 float phase(long now){return Math.floorMod(now-origin,120000L)/1000f;}
 void update(long now){
  float t=phase(now);
  float cover=smooth((t<110?t+10:t-110)/12)*(1-smooth((t-50)/16));
  float wet=smooth(t/12)*(1-smooth((t-50)/20));
  float k=transition<0?1:smooth((now-transition)/1800f);
  cloud=fromCloud+(cover-fromCloud)*k;
  rain=fromRain+(wet-fromRain)*k;
 }
 void toggle(long now){
  update(now);
  fromRain=rain;fromCloud=cloud;
  origin=now-(phase(now)<50?70000:12000);
  transition=now;
 }
}
