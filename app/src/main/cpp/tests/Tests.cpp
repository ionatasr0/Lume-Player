#include "Engine.h"
#include "FlacDecoder.h"
#include "FakeAAudio.h"
#include <cassert>
#include <fstream>
#include <iostream>
#include <thread>
#include <limits>
using namespace onda;
static std::vector<uint8_t> file(const std::string& p){std::ifstream f(p,std::ios::binary);assert(f);return {std::istreambuf_iterator<char>(f),{}};}
static uint32_t u32(const uint8_t* p){return p[0]|uint32_t(p[1])<<8|uint32_t(p[2])<<16|uint32_t(p[3])<<24;}
static float reference(const std::vector<uint8_t>& raw,size_t offset,int bits){
 assert(offset+bits/8<=raw.size());int32_t v;
 if(bits==16)v=int16_t(raw[offset]|uint16_t(raw[offset+1])<<8);
 else v=int32_t(uint32_t(raw[offset])<<8|uint32_t(raw[offset+1])<<16|uint32_t(raw[offset+2])<<24)>>8;
 return float(double(v)/double(uint64_t(1)<<(bits-1)));
}
static void flac(const std::string& dir,int rate,int bits,int channels){
 auto name=std::to_string(rate)+"-"+std::to_string(bits)+"-"+std::to_string(channels);
 auto data=file(dir+"/"+name+".frames"),raw=file(dir+"/"+name+".pcm");FlacDecoder decoder(data.data(),42);
 std::vector<float> out(65535*2);size_t cursor=46,index=0;auto count=u32(data.data()+42);std::vector<std::pair<size_t,size_t>> frames;std::vector<size_t> origins;
 for(unsigned f=0;f<count;f++){
  auto bytes=u32(data.data()+cursor);cursor+=4;frames.emplace_back(cursor,bytes);origins.push_back(index);
  auto samples=decoder.decode(data.data()+cursor,bytes,out.data(),out.size(),false);
  for(size_t i=0;i<samples;i++){
   assert(index+bits/8<=raw.size());int32_t v;
   if(bits==16){v=int16_t(raw[index]|uint16_t(raw[index+1])<<8);}else{uint32_t u=uint32_t(raw[index])<<8|uint32_t(raw[index+1])<<16|uint32_t(raw[index+2])<<24;v=int32_t(u)>>8;}
   assert(out[i]==float(double(v)/double(uint64_t(1)<<(bits-1))));assert(std::isfinite(out[i])&&std::abs(out[i])<=1);index+=bits/8;
  }cursor+=bytes;
 }
 assert(index==raw.size());assert(cursor==data.size());
 for(int i=0;i<100;i++){
  auto k=i%frames.size();auto f=frames[k];auto samples=decoder.decode(data.data()+f.first,f.second,out.data(),out.size(),true);
  const auto end=k+1<origins.size()?origins[k+1]:raw.size();assert(samples==(end-origins[k])/(bits/8));
  for(size_t j=0;j<samples;j++)assert(out[j]==reference(raw,origins[k]+j*(bits/8),bits));
 }
 auto broken=data;broken[frames[0].first+frames[0].second/2]^=0x7f;bool failed=false;
 try{decoder.decode(broken.data()+frames[0].first,frames[0].second,out.data(),out.size(),true);}catch(const std::exception&){failed=true;}assert(failed);
 std::cout<<"PASS libFLAC samples, CRC and 100 seeks "<<name<<"\n";
}
static void ringTest(){
 Ring ring(1024);constexpr size_t count=1000000;
 std::thread producer([&]{for(size_t i=0;i<count;){float a[2]={float(i%32768)/32768,-float(i%32768)/32768};if(ring.push(a,1))i++;}});
 size_t i=0;float a[2];while(i<count){if(ring.pop(a,1)){assert(a[0]==float(i%32768)/32768);assert(a[1]==-a[0]);i++;}}producer.join();assert(ring.size()==0);
 std::cout<<"PASS SPSC 1,000,000 ordered frames with wraparound\n";
}
static void engineTests(){
 fake::reset();{Engine a(44100,1,2);assert(Engine::active==1);bool failed=false;try{Engine b(48000,2,5);}catch(const std::exception&){failed=true;}assert(failed);assert(fake::live==1);}
 assert(Engine::active==0&&fake::live==0);
 fake::reset();fake::failAll=true;bool failed=false;try{Engine a(48000,2,5);}catch(const std::exception&){failed=true;}assert(failed&&Engine::active==0&&fake::live==0);
 fake::reset();{Engine a(48000,2,5);std::vector<float> pcm(256*2,.5f);a.write(reinterpret_cast<uint8_t*>(pcm.data()),256);a.play();fake::latencyFrames=64;fake::pump(256);assert(a.position()==192);assert(a.pending());fake::pump(256);assert(!a.pending());assert(a.position()==256);}
 fake::reset();fake::rejectExclusive=true;{Engine a(48000,2,5,true,true);auto s=a.stats();assert(s[3]==AAUDIO_SHARING_MODE_SHARED&&s[4]==AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);assert(fake::opens==2);}
 fake::reset();fake::rejectFloat=true;{Engine a(48000,1,2);assert(a.stats()[2]==AAUDIO_FORMAT_PCM_I16);std::vector<int16_t> pcm(256,-32768);assert(a.write(reinterpret_cast<uint8_t*>(pcm.data()),pcm.size())==256);a.play();auto out=fake::pump(256);assert(out.back()==-1&&out[out.size()-2]==-1);}
 fake::reset();{Engine a(96000,1,3);std::vector<uint8_t> pcm(256*3);for(int i=0;i<256;i++){pcm[i*3]=0;pcm[i*3+1]=0;pcm[i*3+2]=0x40;}a.write(pcm.data(),256);a.play();auto out=fake::pump(256);for(int i=0;i<256;i++){assert(out[i*2]==out[i*2+1]);assert(out[i*2]>=0&&out[i*2]<=.5f);}assert(out.back()==.5f);a.finish();assert(!a.pending());assert(a.position()==256);}
 fake::reset();{Engine a(48000,2,5);a.play();float pcm[]={std::numeric_limits<float>::quiet_NaN(),std::numeric_limits<float>::infinity(),2,-2};assert(a.write(reinterpret_cast<uint8_t*>(pcm),2)==2);auto out=fake::pump(300);for(float x:out)assert(std::isfinite(x)&&std::abs(x)<=1);assert(a.stats()[10]==4);assert(a.stats()[8]==298);fake::disconnect();assert(a.fault()==AAUDIO_ERROR_DISCONNECTED);failed=false;try{a.write(reinterpret_cast<uint8_t*>(pcm),2);}catch(const std::exception&){failed=true;}assert(failed);}
 fake::reset();{Engine a(48000,2,5);std::vector<float> pcm(65536*2,.5f);assert(a.write(reinterpret_cast<uint8_t*>(pcm.data()),65536)==65536);assert(a.write(reinterpret_cast<uint8_t*>(pcm.data()),1)==0);a.play();auto out=fake::pump(256);assert(out[0]>0&&out[0]<.5f&&out.back()==.5f);a.setVolume(0);out=fake::pump(256);assert(out[0]<.5f&&out.back()==0);assert(a.stats()[9]>0);}
 fake::reset();{Engine a(96000,2,5);a.play();auto clean=fake::pump(256);for(float v:clean)assert(v==0);assert(a.stats()[8]==256);assert(Engine::latestError==0);}
 fake::reset();for(int rate:{44100,48000,96000,44100}){Engine a(rate,2,5);a.play();for(int i=0;i<10;i++){a.pause();a.play();}auto out=fake::pump(100);for(float x:out)assert(x==0);assert(fake::maximum==1);}assert(fake::live==0&&Engine::active==0);
 std::cout<<"PASS single owner, open failure, shared/I16 retry, mono, ramps, NaN/Inf, underrun, disconnect, rate changes, pause/resume, teardown\n";
}
int main(int argc,char** argv){assert(argc==2);ringTest();for(auto r:{44100,48000,96000})for(int ch:{1,2})flac(argv[1],r,r==44100?16:24,ch);engineTests();std::cout<<"ALL 6CC DIGITAL/MOCK TESTS PASSED (no physical device)\n";}
