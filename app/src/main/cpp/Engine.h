#pragma once
#include "Core.h"
#include <aaudio/AAudio.h>
namespace onda {
class Engine {
    Ring ring;
    AAudioStream* stream=nullptr;
    int rate=0, encoding=0,channels=0,outputFormat=0;
    std::atomic<int> error{0};
    std::atomic<uint64_t> consumed{0}, submitted{0}, lastDataEnd{0}, underruns{0};
    std::atomic<bool> eof{false};
    std::atomic<float> target{0};
    float gain=0, volume=1;
    uint64_t abnormal=0, backpressure=0;
    float peak=0;
    bool owns=false;
    static aaudio_data_callback_result_t callback(AAudioStream*,void*,void*,int32_t);
    static void disconnected(AAudioStream*,void*,aaudio_result_t);
    void close();
public:
    static std::atomic<int> active, maximum, rejected, latestError;
    Engine(int sampleRate,int inputChannels,int wireEncoding,bool exclusive=false,bool lowLatency=false);
    ~Engine(){close();}
    void play(); void pause(); void setVolume(float);
    size_t write(const uint8_t* bytes,size_t frames);
    void finish(){eof.store(true);}
    bool pending() const;
    uint64_t position() const;
    int inputFrameBytes() const{return channels*sampleBytes(encoding);}
    int fault() const{return error.load();}
    std::vector<int64_t> stats() const;
};
}
