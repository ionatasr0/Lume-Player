#pragma once
#include <atomic>
#include <vector>
#include <cmath>
#include <cstring>
#include <cstdint>
#include <algorithm>
#include <stdexcept>
namespace onda {
static_assert(std::atomic<float>::is_always_lock_free, "Lock-free gain required");
static_assert(std::atomic<uint64_t>::is_always_lock_free, "64-bit lock-free atomics required");
// Future DSP implements this on the producer thread. No effect is connected in 6CC.
struct PcmProcessor { virtual ~PcmProcessor()=default; virtual void process(float*,size_t)=0; };
class Ring {
    std::vector<float> data;
    const size_t capacity;
    alignas(64) std::atomic<uint64_t> head{0};
    alignas(64) std::atomic<uint64_t> tail{0};
public:
    explicit Ring(size_t frames):data(frames*2,0),capacity(frames){}
    size_t size() const {return head.load(std::memory_order_acquire)-tail.load(std::memory_order_acquire);}
    size_t room() const {return capacity-size();}
    size_t push(const float* src,size_t frames) {
        auto h=head.load(std::memory_order_relaxed); auto t=tail.load(std::memory_order_acquire);
        auto n=std::min<size_t>(frames,capacity-(h-t));
        for(size_t i=0;i<n;i++){auto k=((h+i)%capacity)*2;data[k]=src[2*i];data[k+1]=src[2*i+1];}
        head.store(h+n,std::memory_order_release);return n;
    }
    size_t pop(float* dst,size_t frames) {
        auto t=tail.load(std::memory_order_relaxed); auto h=head.load(std::memory_order_acquire);
        auto n=std::min<size_t>(frames,h-t);
        for(size_t i=0;i<n;i++){auto k=((t+i)%capacity)*2;dst[2*i]=data[k];dst[2*i+1]=data[k+1];}
        tail.store(t+n,std::memory_order_release);return n;
    }
};
inline float sanitize(float v,uint64_t& abnormal,float& peak) {
    if(!std::isfinite(v)){abnormal++;return 0;}
    peak=std::max(peak,std::abs(v));
    if(v < -1 || v > 1){abnormal++;v=std::clamp(v,-1.f,1.f);} return v;
}
// Wire encodings: 1=u8, 2=s16le, 3=s24le, 4=s32le, 5=float32le.
inline int sampleBytes(int encoding){return encoding==1?1:encoding==2?2:encoding==3?3:4;}
inline float sample(const uint8_t* p,int encoding) {
    if(encoding==1)return (int(*p)-128)/128.f;
    if(encoding==2){int16_t v;std::memcpy(&v,p,2);return v/32768.f;}
    if(encoding==3){int32_t v=int32_t((uint32_t(p[0])<<8)|(uint32_t(p[1])<<16)|(uint32_t(p[2])<<24));return (v>>8)/8388608.f;}
    if(encoding==4){int32_t v;std::memcpy(&v,p,4);return float(double(v)/2147483648.0);}
    float v;std::memcpy(&v,p,4);return v;
}
inline int16_t toI16(float x){return static_cast<int16_t>(std::clamp(std::lround(x*32768.f),-32768L,32767L));}
}
