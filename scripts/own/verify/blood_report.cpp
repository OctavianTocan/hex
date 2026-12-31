// Host-native replay for the exact Blood app door. Arguments: model.bin silero.onnx firered.gguf mono-16k.wav language.
// This compares the same audio in ordinary/timestamp/report paths. The actual words need not match a gold transcript.
#include "ears_app.h"
#include <algorithm>
#include <chrono>
#include <cstring>
#include <cstdio>
#include <fstream>
#include <iterator>
#include <string>
#include <vector>
using Clock = std::chrono::steady_clock;
struct Voice {
    std::vector<float> samples; std::vector<std::string> asks, replies;
    std::vector<long long> elapsed; size_t turn=0; bool failed=false; Clock::time_point started;
};
static std::vector<uint8_t> bytes(const char* path) { std::ifstream f(path,std::ios::binary);return {std::istreambuf_iterator<char>(f),{}}; }
int main(int argc,char** argv) {
    if(argc!=6)return 2;
    auto vad=bytes(argv[2]), more=bytes(argv[3]), wav=bytes(argv[4]); Voice v;
    if(wav.size()<44||std::memcmp(wav.data(),"RIFF",4)||std::memcmp(wav.data()+8,"WAVE",4))return 3;
    auto u32 = [&](size_t i) { return uint32_t(wav[i]) | (uint32_t(wav[i+1])<<8) | (uint32_t(wav[i+2])<<16) | (uint32_t(wav[i+3])<<24); };
    size_t i=12, end=0; bool mono=false;
    while(i+8<=wav.size()) {
        const auto n=u32(i+4); const auto from=i+8;
        if(n>wav.size()-from)return 4;
        if(!std::memcmp(wav.data()+i,"fmt ",4)) mono = n>=16 && u32(from)==0x00010001 && u32(from+4)==16000 && wav[from+14]==16 && wav[from+15]==0;
        if(!std::memcmp(wav.data()+i,"data",4)) { i=from; end=from+n; break; }
        i=from+n+(n&1);
    }
    if(!mono||end<=i||(end-i)%2)return 4;
    for(;i+1<end;i+=2)v.samples.push_back(static_cast<int16_t>(static_cast<unsigned>(wav[i])|(static_cast<unsigned>(wav[i+1])<<8))/32768.f);
    const std::string lang=argv[5];
    const auto fixed=lang+"\n\n\n";
    // Same exact model, same clip, same session and decoder; alternate modes to expose metadata residue.
    v.asks={fixed+"\n",fixed+"report\n",fixed+"times\n",fixed+"times report\n", "\nen,es,ro\n\nreport\n",fixed+"\n",fixed+"report\n"};
    ears_app app{&v,[](void*x)->uint32_t{auto& v=*static_cast<Voice*>(x);if(v.turn==v.asks.size())return 0;v.started=Clock::now();return v.samples.size();},
      [](void*x,float*out,size_t n){auto& v=*static_cast<Voice*>(x);std::copy_n(v.samples.begin(),n,out);},
      [](void*x,uint8_t*out,size_t n)->uint32_t{auto& v=*static_cast<Voice*>(x);auto& s=v.asks[v.turn];auto size=std::min(n,s.size());std::memcpy(out,s.data(),size);return size;},
      [](void*x,const uint8_t*p,size_t n){auto& v=*static_cast<Voice*>(x);v.replies.emplace_back(reinterpret_cast<const char*>(p),n);v.elapsed.push_back(std::chrono::duration_cast<std::chrono::microseconds>(Clock::now()-v.started).count());++v.turn;},
      [](void*x){auto& v=*static_cast<Voice*>(x);v.failed=true;++v.turn;},[](void*)->uint32_t{return 0;}};
    int c=ears_open(&app,reinterpret_cast<const uint8_t*>(argv[1]),std::strlen(argv[1]),nullptr,0,vad.data(),vad.size(),more.data(),more.size(),1);
    if(c||v.failed||v.replies.size()!=v.asks.size())return 5;
    auto strip=[](const std::string& r){auto n=r.find('\n');if(n==std::string::npos)throw 1;return r.substr(n+1);};
    if(v.replies[0]!=strip(v.replies[1])||v.replies[2]!=strip(v.replies[3])||v.replies[0]!=v.replies[5]||v.replies[5]!=strip(v.replies[6]))return 6;
    for (size_t j : {1u,3u}) { const auto code=v.replies[j].substr(0,v.replies[j].find('\n')); if(code!=lang && !(v.replies[0].empty()&&code.empty()))return 7; }
    const std::string autoCode=v.replies[4].substr(0,v.replies[4].find('\n'));
    if(autoCode!="en"&&autoCode!="es"&&autoCode!="ro"&&autoCode!="")return 8;
    const auto selected=v.replies[1].substr(0,v.replies[1].find('\n'));
    std::printf("%s frames=%zu plain=%s; selected language=%s; exact plain/report and timed/report parity; automatic=%s; micros plain1=%lld reported1=%lld plain2=%lld reported2=%lld\n",lang.c_str(),v.samples.size(),v.replies[0].c_str(),selected.c_str(),autoCode.c_str(),v.elapsed[0],v.elapsed[1],v.elapsed[5],v.elapsed[6]);
}
