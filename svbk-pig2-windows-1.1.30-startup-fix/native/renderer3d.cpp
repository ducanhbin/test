#include "core.hpp"
#include <algorithm>
#include <array>
#include <cmath>
#include <limits>
namespace svbk {
namespace {
constexpr float TAU=6.283185307f;
Vec add(Vec a,Vec b){return {a.x+b.x,a.y+b.y,a.z+b.z};}
Vec sub(Vec a,Vec b){return {a.x-b.x,a.y-b.y,a.z-b.z};}
Vec mul(Vec a,float s){return {a.x*s,a.y*s,a.z*s};}
float length(Vec a){return std::sqrt(a.x*a.x+a.y*a.y+a.z*a.z);}
Vec unit(Vec a){return mul(a,1.f/std::max(.001f,length(a)));}
Vec cross(Vec a,Vec b){return {a.y*b.z-a.z*b.y,a.z*b.x-a.x*b.z,a.x*b.y-a.y*b.x};}
float smooth(float x){x=std::clamp(x,0.f,1.f);return x*x*(3-2*x);}
struct Vertex{float x,y,z,u,v;};
struct Canvas {
 std::vector<uint32_t>& pixels;
 std::array<float,W*H> depth{};
 float pitch,cosYaw,sinYaw,scale,baseX,baseY;
 explicit Canvas(std::vector<uint32_t>& output,float angle,float zoom,float x,float y):pixels(output),pitch(0),cosYaw(std::cos(angle)),sinYaw(std::sin(angle)),scale(zoom),baseX(x),baseY(y){depth.fill(-1e6f);}
 Vertex project(Vec p,float u,float v)const{
  float xx=p.x*cosYaw+p.z*sinYaw,zz=-p.x*sinYaw+p.z*cosYaw;
  return {baseX+xx*scale,baseY+p.y*scale+zz*scale*.045f,-zz,u,v};
 }
 void tri(const Texture& texture,Vertex a,Vertex b,Vertex c,float light){
  float area=(b.x-a.x)*(c.y-a.y)-(c.x-a.x)*(b.y-a.y);
  if(std::abs(area)<.001f)return;
  int left=std::max(0,int(std::floor(std::min({a.x,b.x,c.x}))));
  int top=std::max(0,int(std::floor(std::min({a.y,b.y,c.y}))));
  int right=std::min(W-1,int(std::ceil(std::max({a.x,b.x,c.x}))));
  int bottom=std::min(H-1,int(std::ceil(std::max({a.y,b.y,c.y}))));
  float inv=1.f/area;
  float texScaleX=float(texture.w)/64.f,texScaleY=float(texture.h)/64.f;
  for(int y=top;y<=bottom;y++)for(int x=left;x<=right;x++){
   float fx=x+.5f,fy=y+.5f;
   float ab=((b.x-fx)*(c.y-fy)-(c.x-fx)*(b.y-fy))*inv;
   float bc=((c.x-fx)*(a.y-fy)-(a.x-fx)*(c.y-fy))*inv;
   float ca=1.f-ab-bc;
   if(ab<-.0001f||bc<-.0001f||ca<-.0001f)continue;
   float z=ab*a.z+bc*b.z+ca*c.z;
   size_t dest=size_t(y)*W+x;
   if(z<depth[dest])continue;
   float u=(ab*a.u+bc*b.u+ca*c.u)*texScaleX,v=(ab*a.v+bc*b.v+ca*c.v)*texScaleY;
   int sx=std::clamp(int(u),0,texture.w-1),sy=std::clamp(int(v),0,texture.h-1);
   auto index=(size_t(sy)*texture.w+sx)*4;unsigned alpha=texture.rgba[index+3];if(!alpha)continue;
   float shade=std::clamp(light,.25f,1.18f);
   unsigned red=std::min(255,int(texture.rgba[index]*shade)),green=std::min(255,int(texture.rgba[index+1]*shade)),blue=std::min(255,int(texture.rgba[index+2]*shade));
   pixels[dest]=(alpha<<24)|((red*alpha/255)<<16)|((green*alpha/255)<<8)|(blue*alpha/255);depth[dest]=z;
  }
 }
 void face(const Texture& t,Vec a,Vec b,Vec c,Vec d,float u,float v,float tw,float th,float light){
  Vertex p=project(a,u,v),q=project(b,u+tw,v),r=project(c,u+tw,v+th),s=project(d,u,v+th);
  tri(t,p,q,r,light);tri(t,p,r,s,light);
 }
 // Minecraft's 64x64 cuboid UV layout: top/bottom, left/front/right/back.
 void box(const Texture& t,Vec origin,Vec ax,Vec ay,Vec az,float width,float height,float deep,float u,float v,float texHeight=0){
  if(texHeight<=0)texHeight=height;
  auto p=[&](float x,float y,float z){return add(add(add(origin,mul(ax,x)),mul(ay,y)),mul(az,z));};
  // The front is the face at local z=0; its UV starts one depth in from u.
  face(t,p(0,0,0),p(width,0,0),p(width,height,0),p(0,height,0),u+deep,v+deep,width,texHeight,1.04f);
  face(t,p(width,0,deep),p(0,0,deep),p(0,height,deep),p(width,height,deep),u+deep*2+width,v+deep,width,texHeight,.64f);
  face(t,p(0,0,deep),p(0,0,0),p(0,height,0),p(0,height,deep),u,v+deep,deep,texHeight,.70f);
  face(t,p(width,0,0),p(width,0,deep),p(width,height,deep),p(width,height,0),u+deep+width,v+deep,deep,texHeight,.79f);
  face(t,p(0,0,deep),p(width,0,deep),p(width,0,0),p(0,0,0),u+deep,v,width,deep,1.13f);
  face(t,p(0,height,0),p(width,height,0),p(width,height,deep),p(0,height,deep),u+deep+width,v,width,deep,.53f);
 }
 void axisBox(const Texture& t,Vec low,Vec high,float u,float v){
  box(t,low,{1,0,0},{0,1,0},{0,0,1},high.x-low.x,high.y-low.y,high.z-low.z,u,v);
 }
 void segment(const Texture& tex,Vec from,Vec to,float width,float deep,float u,float v,float uvh){
  Vec up=unit(sub(to,from));float h=length(sub(to,from));
  Vec side=unit(Vec{up.y,-up.x,0});if(length(side)<.1f)side={1,0,0};
  Vec front=unit(cross(side,up));
  Vec corner=sub(sub(from,mul(side,width*.5f)),mul(front,deep*.5f));
  box(tex,corner,side,up,front,width,h,deep,u,v,uvh);
 }
};
}
void Renderer::frame(const Assets& asset,const State& s,double seconds){
 std::fill(pixels.begin(),pixels.end(),0);if(!s.active)return;
 float t=std::fmod(float(seconds),30.981f);if(t<0)t+=30.981f;
 Vec right=asset.sample(0,t),left=asset.sample(1,t),step=asset.sample(2,t),att=asset.sample(3,t),wrist=asset.sample(4,t);
 float beatPhase=(t-1.615f)*TAU/.42755f;
 float mix=smooth(t/.17f)*smooth((30.981f-t)/.2f);
 float beat=.5f+.5f*std::cos(beatPhase);beat*=beat*(.38f+.62f*smooth((t-1.16f)/.42f))*mix;
 float rock=std::sin(beatPhase*.5f)*mix,kick=smooth((t-29.27f)/.32f)*smooth((30.05f-t)/.33f);
 float gait=s.walking?1.f:0.f,walk=float(seconds)*8.f+s.stride*.45f;
 float zoom=8.3f*s.scale,offsetX=step.x*mix*.6f+rock*.55f;
 Canvas draw(pixels,.23f+std::sin(float(seconds)*.7f)*.045f+std::clamp(s.yaw,-90.f,90.f)*.0015f,zoom,200+offsetX*zoom,177+beat*9.f*s.scale-kick*14*s.scale);
 const Texture& cloth=asset.image[1];const Texture& skin=asset.image[0];
 // Articulated legs: separately shaded thigh, calf and the 5-deep shoes.
 for(int side=-1;side<=1;side+=2){
  float stepLift=std::max(0.f,step.z*side)*mix;
  float stride=std::sin(walk+(side<0?0.f:3.14159265f));
  Vec hip{side*2.f,12.4f,0};Vec foot{side*(2.03f+step.y*mix)+rock*side*1.1f+gait*stride*2.1f,23.f-stepLift-gait*std::max(0.f,stride)*2.2f-kick*(side>0?3.5f:2.3f),side*rock*1.1f-gait*stride*1.65f};
  Vec knee{(hip.x+foot.x)*.5f+side*.2f,(hip.y+foot.y)*.5f-1.f,(hip.z+foot.z)*.5f-1.15f};
  float u=side<0?0.f:17.f;
  draw.segment(cloth,hip,knee,3.88f,3.88f,u,35,12);
  draw.segment(cloth,knee,foot,3.65f,3.65f,u,35,12);
  draw.axisBox(cloth,{foot.x-2.02f,foot.y-1.1f,foot.z-3.05f},{foot.x+2.02f,foot.y+.95f,foot.z+2.02f},34,35);
 }
 // The same 64-unit atlas as the in-game Forge model, with depth, collar and rear flap.
 draw.axisBox(cloth,{-4.22f,0,-3.22f},{4.22f,13.22f,3.22f},0,0);
 draw.axisBox(cloth,{-4.01f,-.6f,2.42f},{4.01f,4.3f,5.43f},30,0);
 draw.axisBox(cloth,{-4.09f,-.74f,-3.57f},{4.09f,1.34f,3.57f},30,10);
 for(int side=-1;side<=1;side+=2){
  Vec target=side<0?right:left;
  float swing=gait*std::sin(walk+(side<0?3.14159265f:0.f));
  Vec shoulder{side*5.72f,1.56f,-.22f};
  Vec hand{std::lerp(side*7.f,target.x,mix)+swing*.5f,std::lerp(7.f,target.y,mix)-(s.attacking?1.0f:0),std::lerp(-3.f,target.z,mix)+swing*1.6f+std::clamp((side<0?wrist.x:wrist.y)*.01f,-.7f,.7f)};
  Vec elbow{(shoulder.x+hand.x)*.5f+side*1.55f,(shoulder.y+hand.y)*.5f+1.55f,(shoulder.z+hand.z)*.5f-.85f};
  draw.segment(cloth,shoulder,elbow,4.0f,4.0f,side<0?0.f:18.f,20,9);
  draw.segment(cloth,elbow,hand,3.76f,3.2f,36,20,3);
  Vec wristPos=add(hand,mul(unit(sub(hand,elbow)),.1f));
  draw.axisBox(cloth,{wristPos.x-1.8f,wristPos.y-1.45f,wristPos.z-1.72f},{wristPos.x+1.8f,wristPos.y+1.45f,wristPos.z+1.72f},50,20);
 }
 // Villager head: full six faces and its protruding nose retain original face texture.
 float tilt=att.z*mix*.008f+beat*.035f+s.head*.003f;
 Vec headBase{0,-10.f+std::sin(float(seconds)*1.7f)*.12f,0};
 Vec hside{std::cos(tilt),std::sin(tilt),0},hdown{-std::sin(tilt),std::cos(tilt),0};
 draw.box(skin,add(add(headBase,mul(hside,-4)),Vec{0,0,-4}),hside,hdown,{0,0,1},8,10,8,0,0);
 draw.box(skin,add(add(headBase,mul(hside,-1)),Vec{0,7,-6}),hside,hdown,{0,0,1},2,3,2,24,0);
 // Hood shell: crown, back, side drapes and a projecting front brim.
 // The centre of the face stays open, so both white eyes remain visible.
 draw.axisBox(skin,{-4.38f,-10.65f,-4.42f},{4.38f,-9.62f,4.48f},0,48);
 draw.axisBox(skin,{-4.34f,-10.0f,4.02f},{4.34f,.45f,4.57f},0,48);
 draw.axisBox(skin,{-4.40f,-10.0f,-4.48f},{-4.00f,-.7f,4.35f},0,48);
 draw.axisBox(skin,{4.00f,-10.0f,-4.48f},{4.40f,-.7f,4.35f},0,48);
 draw.axisBox(skin,{-4.37f,-9.74f,-4.82f},{4.37f,-9.38f,-4.25f},0,48);
 const Texture& title=asset.image[2];
 float label=std::clamp(s.scale,.65f,1.2f);
 quad(title,200-122*label,55-16*label,200+122*label,55+16*label,0,0,title.w,title.h);
}
}
