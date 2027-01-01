#pragma once
#include <array>
#include <cstdint>
#include <string>
#include <string_view>
#include <vector>
namespace svbk {
constexpr int W=400,H=440;
struct Vec {float x=0,y=0,z=0;};
struct Key {float time;Vec v;};
struct Texture {int w=0,h=0;std::vector<uint8_t> rgba;};
struct Assets {
 std::array<Texture,3> image;
 std::array<std::vector<Key>,5> tracks;
 bool load(const std::string& file,std::string& error);
 Vec sample(int track,float time) const;
};
struct State {bool active=false,walking=false,carried=false,attacking=false,anchored=false;float yaw=0,stride=0,age=0,screenX=.5f,screenY=.5f,scale=1,head=0;};
bool decodeState(const uint8_t* data,size_t size,State& result,uint64_t& sequence,uint64_t& pid);
bool joinedWorldLine(std::string_view line);
struct Renderer {
 std::vector<uint32_t> pixels=std::vector<uint32_t>(W*H);
 void frame(const Assets&,const State&,double seconds);
 unsigned visible() const;
private:
 void quad(const Texture&,float x0,float y0,float x1,float y1,int u,int v,int uw,int vh,float radians=0);
 void limb(const Texture&,Vec a,Vec b,float width,int u,int v,int uw,int vh);
};
}
