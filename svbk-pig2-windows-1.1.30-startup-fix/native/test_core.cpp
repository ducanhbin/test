#include "core.hpp"
#include <cassert>
#include <fstream>
#include <iostream>
int main(int argc,char**argv){assert(argc==2||argc==3);svbk::Assets a;std::string err;assert(a.load(argv[1],err));
 assert(svbk::joinedWorldLine("[21:15:08] [Server thread/INFO]: ducanhbin joined the game"));
 assert(!svbk::joinedWorldLine("[21:15:47] [Server thread/INFO]: ducanhbin left the game"));
 svbk::Renderer r;svbk::State s;s.active=true;r.frame(a,s,2.0);auto first=r.pixels;unsigned visible=r.visible();assert(visible>1000&&visible<svbk::W*svbk::H);
 r.frame(a,s,2.4);assert(r.pixels!=first);
 s.walking=true;r.frame(a,s,2.4);auto walking=r.pixels;assert(walking!=first);
 s.active=false;r.frame(a,s,2.4);assert(r.visible()==0);
 if(argc==3){std::ifstream realRecord(argv[2],std::ios::binary);std::vector<uint8_t> bytes((std::istreambuf_iterator<char>(realRecord)),{});svbk::State parsed;uint64_t seq=0,pid=0;
   assert(svbk::decodeState(bytes.data(),bytes.size(),parsed,seq,pid));assert(parsed.active&&seq&&pid);bytes[0]^=1;assert(!svbk::decodeState(bytes.data(),bytes.size(),parsed,seq,pid));}
 std::ofstream out("overlay-preview.ppm",std::ios::binary);out<<"P6\n"<<svbk::W<<" "<<svbk::H<<"\n255\n";for(auto c:first){char rgb[3]={char(c>>16),char(c>>8),char(c)};out.write(rgb,3);}
 std::ofstream walk("overlay-walking.ppm",std::ios::binary);walk<<"P6\n"<<svbk::W<<" "<<svbk::H<<"\n255\n";for(auto c:walking){char rgb[3]={char(c>>16),char(c>>8),char(c)};walk.write(rgb,3);}
 std::cout<<"PASS native assets, 3D animation, walking, alpha, transparent inactive; visible="<<visible<<"\n";}
