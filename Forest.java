package local.louis.frost;
import android.content.res.AssetManager;
import android.opengl.Matrix;
import static android.opengl.GLES30.*;
import java.nio.*;
import java.io.*;
import java.util.*;

final class Forest {
 final int width,height,w,h;
 final AssetManager assets;
 final int forest,leaf,blur,glass,quad,leaves,pane,instances,indexCount;
 int program;
 final int[] id=new int[1];
 final float[] proj=new float[16],model=new float[16],marks=new float[48];
 final HashMap<String,Integer> locations=new HashMap<>();
 final Target[] levels=new Target[9];
 final Target normal,output;
 int cursor;
 float oldX,oldY;
 byte[] bytes(String name)throws IOException{
  try(InputStream s=assets==null?new FileInputStream("assets/"+name):assets.open(name)){
   byte[] b=new byte[s.available()];new DataInputStream(s).readFully(b);return b;
  }
 }
 ByteBuffer data(String name)throws IOException{
  byte[] b=bytes(name);
  return (ByteBuffer)ByteBuffer.allocateDirect(b.length).order(ByteOrder.nativeOrder()).put(b).flip();
 }
 int shader(String name,int type)throws IOException{
  int s=glCreateShader(type);
  glShaderSource(s,new String(bytes(name),"UTF-8"));glCompileShader(s);
  glGetShaderiv(s,GL_COMPILE_STATUS,id,0);
  if(id[0]==0)throw new IOException(name+glGetShaderInfoLog(s));
  return s;
 }
 int link(String v,String f)throws IOException{
  int p=glCreateProgram(),a=shader(v+".vert",GL_VERTEX_SHADER),b=shader(f+".frag",GL_FRAGMENT_SHADER);
  glAttachShader(p,a);glAttachShader(p,b);glLinkProgram(p);
  glDeleteShader(a);glDeleteShader(b);
  glGetProgramiv(p,GL_LINK_STATUS,id,0);
  if(id[0]==0)throw new IOException(f+glGetProgramInfoLog(p));
  return p;
 }
 int vao(){glGenVertexArrays(1,id,0);glBindVertexArray(id[0]);return id[0];}
 void buffer(int kind,Buffer data,int size){
  glGenBuffers(1,id,0);glBindBuffer(kind,id[0]);glBufferData(kind,size,data,GL_STATIC_DRAW);
 }
 void attr(int loc,int n,int stride,int offset,int div){
  glEnableVertexAttribArray(loc);glVertexAttribPointer(loc,n,GL_FLOAT,false,stride,offset);glVertexAttribDivisor(loc,div);
 }
 void stream(String name,int loc,int n,int div)throws IOException{
  ByteBuffer b=data(name);buffer(GL_ARRAY_BUFFER,b,b.capacity());attr(loc,n,0,0,div);
 }
 int plane(float x,float y,float z){
  int v=vao();
  float[] p={-x,-y,z,0,0,x,-y,z,1,0,-x,y,z,0,1,x,y,z,1,1};
  FloatBuffer b=ByteBuffer.allocateDirect(80).order(ByteOrder.nativeOrder()).asFloatBuffer();
  b.put(p).rewind();buffer(GL_ARRAY_BUFFER,b,80);attr(0,3,20,0,0);attr(1,2,20,12,0);return v;
 }
 class Target {
  int tex,fb,x,y;
  Target(int x,int y,boolean depth,boolean repeat){
   this.x=x;this.y=y;
   glGenTextures(1,id,0);tex=id[0];glBindTexture(GL_TEXTURE_2D,tex);
   glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,x,y,0,GL_RGBA,GL_UNSIGNED_BYTE,null);
   glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
   glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
   glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,repeat?GL_REPEAT:GL_CLAMP_TO_EDGE);
   glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,repeat?GL_REPEAT:GL_CLAMP_TO_EDGE);
   glGenFramebuffers(1,id,0);fb=id[0];bind();
   glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,tex,0);
   if(depth){
    glGenRenderbuffers(1,id,0);glBindRenderbuffer(GL_RENDERBUFFER,id[0]);
    glRenderbufferStorage(GL_RENDERBUFFER,GL_DEPTH_COMPONENT16,x,y);
    glFramebufferRenderbuffer(GL_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_RENDERBUFFER,id[0]);
   }
   if(glCheckFramebufferStatus(GL_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE)throw new IllegalStateException("FBO");
  }
  void bind(){glBindFramebuffer(GL_FRAMEBUFFER,fb);glViewport(0,0,x,y);}
  void sample(String name,int unit){
   glActiveTexture(GL_TEXTURE0+unit);glBindTexture(GL_TEXTURE_2D,tex);glUniform1i(loc(name),unit);
  }
 }
 Forest(AssetManager a,int width,int height)throws IOException{
  assets=a;this.width=width;this.height=height;
  float scale=Math.min(1,1600f/Math.max(width,height));
  w=Math.max(32,Math.round(width*scale));h=Math.max(32,Math.round(height*scale));
  Matrix.perspectiveM(proj,0,44,(float)w/h,.05f,30);
  Matrix.translateM(proj,0,0,0,-2.35f);
  forest=link("forest","forest");leaf=link("leaf","leaf");blur=link("screen","blur");glass=link("glass","glass");
  quad=plane(11,7,-5.2f);pane=plane(5.25f,3.25f,0);leaves=vao();
  stream("positions",0,3,0);stream("normals",1,3,0);stream("uvs",2,2,0);
  ByteBuffer b=data("matrices");instances=b.capacity()/64;
  buffer(GL_ARRAY_BUFFER,b,b.capacity());for(int i=0;i<4;i++)attr(3+i,4,64,i*16,1);
  stream("colors",7,3,1);stream("params",8,4,1);
  b=data("indices");indexCount=b.capacity()/2;buffer(GL_ELEMENT_ARRAY_BUFFER,b,b.capacity());
  glBindVertexArray(0);
  normal=new Target(1024,1024,false,true);
  int bake=link("screen","normal");glUseProgram(bake);glDrawArrays(GL_TRIANGLES,0,3);
  glGenerateMipmap(GL_TEXTURE_2D);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR_MIPMAP_LINEAR);glDeleteProgram(bake);
  for(int i=0;i<9;i++)levels[i]=new Target(w>>((i+1)/2),h>>((i+1)/2),i==0,false);
  output=new Target(w,h,false,false);
  use(glass);f("uAspect",(float)w/h);glUniform2f(loc("uResolution"),w,h);
  glUniform3f(loc("uCameraPos"),0,0,2.35f);glUniform3f(loc("uFixedLightPos"),-.92f,.96f,3.15f);
  f("uFrost",.96f);f("uBaseFrost",.1f);f("uBumpStrength",.2f);f("uPebbleScale",3);f("uRefract",.08f);
  f("uGlare",.28f);f("uWireDensity",54);f("uWireRefract",.16f);f("uWireOpacity",.86f);f("uChromaBoost",1);
  use(leaf);f("uWind",.64f);f("uMaxDepth",2.65f);glUniform3f(loc("uLightDir"),-.269f,.281f,.921f);glUniform3f(loc("uCameraPos"),0,0,2.35f);
  f("uPhysical",0f);v3("uSunColor",.96f,1.04f,.70f);v3("uSkyColor",1f,1f,1f);
  use(forest);v3("uBackdropLight",1f,1f,1f);v3("uSkyColor",.5f,.6f,.7f);
  use(glass);v3("uFixedLightPos",-.92f,.96f,3.15f);f("uPhysical",0f);v3("uSunTint",.96f,.99f,.95f);v3("uSkyColor",1f,1f,1f);
 }
 void use(int p){glUseProgram(program=p);}
 int loc(String key){
  String k=program+key;
  Integer i=locations.get(k);if(i==null)locations.put(k,i=glGetUniformLocation(program,key));return i;
 }
 void f(String k,float v){glUniform1f(loc(k),v);}
 void v3(String k,float a,float b,float c){glUniform3f(loc(k),a,b,c);}
 void setup(int p,int v,float t){
  use(p);glBindVertexArray(v);
  glUniformMatrix4fv(loc("uProjView"),1,false,proj,0);glUniformMatrix4fv(loc("uModel"),1,false,model,0);f("uTime",t);
 }
 void mark(float x,float y,boolean start){
  float dx=(x-oldX)*w/h,dy=y-oldY;
  int n=start?1:Math.min(12,Math.max(1,(int)Math.ceil(Math.hypot(dx,dy)/.04)));
  for(int i=1;i<=n;i++){
   marks[cursor]=oldX+(x-oldX)*i/n;marks[cursor+1]=oldY+dy*i/n;marks[cursor+2]=1;
   cursor=(cursor+4)%marks.length;
  }
  oldX=x;oldY=y;
 }
 static final float[] RAD={0,1.35f,2.1f,1.75f,2.75f,2.2f,3.2f,2.65f,3.85f};
 float glare=.28f,wind=-1,warm=0,light=1;
 boolean physical;
 void texture(float bump,float scale,float refract){
  use(glass);f("uBumpStrength",bump);f("uPebbleScale",scale);f("uRefract",refract);
 }
 void style(float grid,float frost,float glare,float wind,float night,float warm,float light){
  this.glare=glare;this.wind=wind;this.warm=warm;this.light=light;this.physical=false;nightScene(0,0);
  use(leaf);v3("uLightDir",-.269f,.281f,.921f);f("uPhysical",0f);v3("uSunColor",.96f,1.04f,.70f);v3("uSkyColor",1f,1f,1f);
  use(forest);v3("uBackdropLight",1f,1f,1f);
  use(glass);f("uPhysical",0f);v3("uSunTint",.96f,.99f,.95f);v3("uSkyColor",1f,1f,1f);f("uWireOpacity",grid);f("uFrost",frost);f("uNight",night);f("uWarm",warm);f("uLight",light);
 }
 void nightScene(float blend,float level){
  use(leaf);f("uNightMix",blend);
  use(glass);f("uNightMix",blend);f("uLamp",level);
 }
 void lamp(float intensity){use(glass);f("uLamp",intensity);}
 void lighting(float sunR,float sunG,float sunB,float skyR,float skyG,float skyB,
   float backR,float backG,float backB,float tintR,float tintG,float tintB,
   float sx,float sy,float sz,float glare){
  this.glare=glare;this.physical=true;
  use(leaf);f("uPhysical",1f);v3("uSunColor",sunR,sunG,sunB);v3("uSkyColor",skyR,skyG,skyB);v3("uLightDir",sx,sy,sz);
  use(forest);v3("uBackdropLight",backR,backG,backB);v3("uSkyColor",skyR,skyG,skyB);
  use(glass);f("uPhysical",1f);v3("uSunTint",tintR,tintG,tintB);v3("uSkyColor",skyR,skyG,skyB);v3("uFixedLightPos",sx,sy,sz);f("uGlare",glare);
 }
 void draw(float t,float dt,float x,float y,float rain,float cloud){
  use(leaf);f("uWind",wind<0?.64f+.65f*cloud:wind);
  use(glass);f("uRain",rain);f("uCloud",cloud);f("uGlare",physical?glare:glare*(1-.82f*cloud));
  Matrix.setRotateM(model,0,-14*x,0,1,0);Matrix.rotateM(model,0,10.08f*y,1,0,0);
  levels[0].bind();glClearColor(.004f,.018f,.009f,1);glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);
  setup(forest,quad,t);glDrawArrays(GL_TRIANGLE_STRIP,0,4);
  glEnable(GL_DEPTH_TEST);setup(leaf,leaves,t);glDrawElementsInstanced(GL_TRIANGLES,indexCount,GL_UNSIGNED_SHORT,0,instances);
  glDisable(GL_DEPTH_TEST);glBindVertexArray(0);use(blur);
  for(int i=1;i<=8;i++){
   Target prev=levels[i-1];levels[i].bind();prev.sample("tInput",0);
   glUniform2f(loc("uTexelSize"),1f/prev.x,1f/prev.y);f("uRadius",RAD[i]);glDrawArrays(GL_TRIANGLES,0,3);
  }
  output.bind();setup(glass,pane,t);levels[0].sample("tScene",0);
  for(int i=1;i<=4;i++)levels[2*i].sample("tBlur"+i,i);
  normal.sample("tGlassNormal",5);
  for(int i=2;i<48;i+=4)marks[i]=Math.max(0,marks[i]-dt*.65f);
  glUniform4fv(loc("uWipe[0]"),12,marks,0);glDrawArrays(GL_TRIANGLE_STRIP,0,4);
  glBindFramebuffer(GL_DRAW_FRAMEBUFFER,0);
  glBlitFramebuffer(0,0,w,h,0,0,width,height,GL_COLOR_BUFFER_BIT,GL_LINEAR);
 }
}
