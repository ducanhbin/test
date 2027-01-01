#include "core.hpp"
#include <algorithm>
#include <cmath>
#include <cstring>
#include <fstream>
#include <iterator>
namespace svbk {
static uint32_t read32(const std::vector<uint8_t>& b,size_t& o) {uint32_t v=0;for(int k=0;k<4;k++)v|=uint32_t(b[o++])<<(k*8);return v;}
static float readf(const std::vector<uint8_t>& b,size_t& o){uint32_t v=read32(b,o);float f;std::memcpy(&f,&v,4);return f;}
bool Assets::load(const std::string& file,std::string& error){
 std::ifstream in(file,std::ios::binary);if(!in){error="Missing svbk-assets.bin";return false;}
 std::vector<uint8_t> b((std::istreambuf_iterator<char>(in)),{});size_t o=8;
 if(b.size()<8||b.size()>8*1024*1024||std::memcmp(b.data(),"SVBKAS01",8)){error="Invalid asset header or size";return false;}
 auto need=[&](size_t n){return n<=b.size()-o;};
 for(auto& im:image){if(!need(12)){error="Truncated texture header";return false;}
  uint32_t w=read32(b,o),h=read32(b,o),bytes=read32(b,o);
  if(!w||!h||w>1024||h>1024||bytes!=w*h*4||!need(bytes)){error="Invalid texture dimensions";return false;}
  im.w=int(w);im.h=int(h);im.rgba.assign(b.begin()+o,b.begin()+o+bytes);o+=bytes;
 }
 for(auto& track:tracks){if(!need(4)){error="Truncated track";return false;}uint32_t n=read32(b,o);
  if(n<2||n>4096||!need(size_t(n)*16)){error="Invalid key count";return false;}
  track.clear();for(uint32_t i=0;i<n;i++){Key k{readf(b,o),{readf(b,o),readf(b,o),readf(b,o)}};
   if(!std::isfinite(k.time)||!std::isfinite(k.v.x)||!std::isfinite(k.v.y)||!std::isfinite(k.v.z)||(i&&k.time<=track.back().time)){error="Invalid animation key";return false;}track.push_back(k);}
  if(std::abs(track.back().time-30.981f)>.005f){error="Incomplete animation";return false;}
 }
 if(o!=b.size()){error="Unexpected asset data";return false;}return true;
}
Vec Assets::sample(int n,float t)const{const auto& k=tracks.at(n);auto it=std::lower_bound(k.begin(),k.end(),t,[](const Key& x,float t){return x.time<t;});
 if(it==k.begin())return it->v;if(it==k.end())return k.back().v;
 auto prev=it-1;float f=(t-prev->time)/(it->time-prev->time);f*=.28f+.72f*f*(3-2*f);
 return {std::lerp(prev->v.x,it->v.x,f),std::lerp(prev->v.y,it->v.y,f),std::lerp(prev->v.z,it->v.z,f)};}
static uint32_t word(const uint8_t* b){return uint32_t(b[0])|(uint32_t(b[1])<<8)|(uint32_t(b[2])<<16)|(uint32_t(b[3])<<24);}
static uint64_t wide(const uint8_t* b){return uint64_t(word(b))|(uint64_t(word(b+4))<<32);}
static float real(const uint8_t* b){uint32_t raw=word(b);float v;std::memcpy(&v,&raw,4);return v;}
bool decodeState(const uint8_t* b,size_t size,State& result,uint64_t& sequence,uint64_t& pid){
 if(!b||size!=80||word(b)!=0x4b425653||word(b+4)!=2||word(b+20)!=0||word(b+16)>31||wide(b+8)!=wide(b+72)||wide(b+24)==0)return false;
 float yaw=real(b+40),stride=real(b+44),age=real(b+48),phase=real(b+52);
 float x=real(b+56),y=real(b+60),scale=real(b+64),head=real(b+68);
 if(!std::isfinite(yaw)||!std::isfinite(stride)||!std::isfinite(age)||!std::isfinite(phase)||!std::isfinite(x)||!std::isfinite(y)||!std::isfinite(scale)||!std::isfinite(head))return false;
 if(x<-.25f||x>1.25f||y<-.25f||y>1.25f||scale<.25f||scale>1.4f)return false;
 uint32_t flags=word(b+16);result={bool(flags&1),bool(flags&2),bool(flags&4),bool(flags&8),bool(flags&16),yaw,stride,age,x,y,scale,head};
 sequence=wide(b+8);pid=wide(b+24);return true;
}
bool joinedWorldLine(std::string_view line){
 return line.find("[Server thread/INFO]")!=line.npos&&line.find(" joined the game")!=line.npos;
}
void Renderer::quad(const Texture& tex,float x0,float y0,float x1,float y1,int u,int v,int uw,int vh,float a){
 float cx=(x0+x1)*.5f,cy=(y0+y1)*.5f,hw=(x1-x0)*.5f,hh=(y1-y0)*.5f;
 float ca=std::cos(a),sa=std::sin(a),rad=std::abs(hw*ca)+std::abs(hh*sa),rady=std::abs(hw*sa)+std::abs(hh*ca);
 for(int py=std::max(0,int(cy-rady)-1);py<std::min(H,int(cy+rady)+2);++py)for(int px=std::max(0,int(cx-rad)-1);px<std::min(W,int(cx+rad)+2);++px){
  float dx=(px+.5f-cx)*ca+(py+.5f-cy)*sa,dy=-(px+.5f-cx)*sa+(py+.5f-cy)*ca;
  if(std::abs(dx)>hw||std::abs(dy)>hh||hw<.01f||hh<.01f)continue;
  int sx=std::clamp(int(u+(dx/hw*.5f+.5f)*uw),0,tex.w-1),sy=std::clamp(int(v+(dy/hh*.5f+.5f)*vh),0,tex.h-1);
  auto at=(size_t(sy)*tex.w+sx)*4;uint32_t A=tex.rgba[at+3];if(!A)continue;
  uint32_t R=tex.rgba[at],G=tex.rgba[at+1],B=tex.rgba[at+2];auto& dst=pixels[py*W+px];
  uint32_t da=dst>>24,dr=(dst>>16)&255,dg=(dst>>8)&255,db=dst&255,inv=255-A;
  dst=((A+da*inv/255)<<24)|((R*A/255+dr*inv/255)<<16)|((G*A/255+dg*inv/255)<<8)|(B*A/255+db*inv/255);
 }
}
void Renderer::limb(const Texture& tex,Vec a,Vec b,float width,int u,int v,int uw,int vh){
 float dx=b.x-a.x,dy=b.y-a.y,len=std::hypot(dx,dy);if(len<1)return;
 quad(tex,(a.x+b.x-width)*.5f,(a.y+b.y-len)*.5f,(a.x+b.x+width)*.5f,(a.y+b.y+len)*.5f,u,v,uw,vh,std::atan2(-dx,dy));
}
unsigned Renderer::visible()const{unsigned n=0;for(uint32_t c:pixels)if(c>>24)n++;return n;}
}
