#include "Engine.h"
#include <chrono>
#include <thread>
namespace onda {
std::atomic<int> Engine::active{0},Engine::maximum{0},Engine::rejected{0},Engine::latestError{0};
Engine::Engine(int sampleRate,int inputChannels,int wireEncoding,bool exclusive,bool lowLatency):ring(65536),rate(sampleRate),encoding(wireEncoding),channels(inputChannels){
    if(channels<1||channels>2||rate<8000||rate>192000||encoding<1||encoding>5)throw std::runtime_error("Formato PCM 6CC não suportado");
    int expected=0;if(!active.compare_exchange_strong(expected,1)){rejected++;throw std::runtime_error("6CC recusou segunda saída AAudio");}owns=true;maximum.store(1);latestError.store(0);
    aaudio_result_t result=AAUDIO_ERROR_UNAVAILABLE;
    for(auto format:{AAUDIO_FORMAT_PCM_FLOAT,AAUDIO_FORMAT_PCM_I16}){
        for(int attempt=0;attempt<(exclusive?2:1);attempt++){
            AAudioStreamBuilder* b=nullptr;result=AAudio_createStreamBuilder(&b);
            if(result!=AAUDIO_OK)continue;
            AAudioStreamBuilder_setDirection(b,AAUDIO_DIRECTION_OUTPUT);
            AAudioStreamBuilder_setChannelCount(b,2);AAudioStreamBuilder_setSampleRate(b,rate);
            AAudioStreamBuilder_setFormat(b,format);
            AAudioStreamBuilder_setSharingMode(b,exclusive&&attempt==0?AAUDIO_SHARING_MODE_EXCLUSIVE:AAUDIO_SHARING_MODE_SHARED);
            AAudioStreamBuilder_setPerformanceMode(b,lowLatency?AAUDIO_PERFORMANCE_MODE_LOW_LATENCY:AAUDIO_PERFORMANCE_MODE_NONE);
            AAudioStreamBuilder_setDataCallback(b,callback,this);AAudioStreamBuilder_setErrorCallback(b,disconnected,this);
            result=AAudioStreamBuilder_openStream(b,&stream);AAudioStreamBuilder_delete(b);
            if(result==AAUDIO_OK && stream){
                if(AAudioStream_getSampleRate(stream)==rate && AAudioStream_getChannelCount(stream)==2 && (AAudioStream_getFormat(stream)==AAUDIO_FORMAT_PCM_FLOAT||AAudioStream_getFormat(stream)==AAUDIO_FORMAT_PCM_I16)){
                    outputFormat=AAudioStream_getFormat(stream);AAudioStream_setBufferSizeInFrames(stream,AAudioStream_getFramesPerBurst(stream)*2);return;
                }
                AAudioStream_close(stream);stream=nullptr;result=AAUDIO_ERROR_INVALID_FORMAT;
            }
        }
    }
    close();latestError.store(result);throw std::runtime_error("Não foi possível abrir AAudio: "+std::to_string(result));
}
void Engine::disconnected(AAudioStream*,void* data,aaudio_result_t result){static_cast<Engine*>(data)->error.store(result);latestError.store(result);}
aaudio_data_callback_result_t Engine::callback(AAudioStream*,void* user,void* audio,int32_t count){
    auto& e=*static_cast<Engine*>(user);
    // Fixed stack scratch; never decode, allocate, lock, log or enter JNI here.
    float pcm[256*2];size_t offset=0;const auto begin=e.submitted.load(std::memory_order_relaxed);
    while(offset<size_t(count)){
        auto n=std::min<size_t>(256,size_t(count)-offset);auto read=e.ring.pop(pcm,n);
        if(read<n && !e.eof.load(std::memory_order_relaxed))e.underruns.fetch_add(n-read,std::memory_order_relaxed);
        std::fill(pcm+read*2,pcm+n*2,0.f);
        const float target=e.target.load(std::memory_order_relaxed);
        for(size_t i=0;i<n;i++){
            e.gain+=std::clamp(target-e.gain,-1.f/128,1.f/128);
            for(size_t ch=0;ch<2;ch++){
                float v=pcm[i*2+ch]*e.gain;
                if(e.outputFormat==AAUDIO_FORMAT_PCM_FLOAT)static_cast<float*>(audio)[(offset+i)*2+ch]=v;
                else static_cast<int16_t*>(audio)[(offset+i)*2+ch]=toI16(v);
            }
        }
        e.consumed.fetch_add(read,std::memory_order_relaxed);
        if(read)e.lastDataEnd.store(begin+offset+read,std::memory_order_release);
        offset+=n;
    }
    e.submitted.fetch_add(count,std::memory_order_release);return AAUDIO_CALLBACK_RESULT_CONTINUE;
}
size_t Engine::write(const uint8_t* bytes,size_t frames){
    if(fault())throw std::runtime_error("AAudio desconectado: "+std::to_string(fault()));
    const auto n=std::min(frames,ring.room());if(n<frames)backpressure++;
    float pcm[256*2];size_t done=0;const auto stride=sampleBytes(encoding)*channels;
    while(done<n){auto chunk=std::min<size_t>(256,n-done);
        for(size_t i=0;i<chunk;i++){
            auto p=bytes+(done+i)*stride;
            pcm[i*2]=sanitize(sample(p,encoding),abnormal,peak);
            pcm[i*2+1]=channels==1?pcm[i*2]:sanitize(sample(p+sampleBytes(encoding),encoding),abnormal,peak);
        }
        ring.push(pcm,chunk);done+=chunk;
    }return n;
}
void Engine::play(){target.store(volume);auto r=AAudioStream_requestStart(stream);if(r<0){error.store(r);latestError.store(r);throw std::runtime_error("AAudio não iniciou: "+std::to_string(r));}}
void Engine::pause(){
    target.store(0);
    if(stream && AAudioStream_getState(stream)==AAUDIO_STREAM_STATE_STARTED){
        // At most 128 frames for ramp-out; this wait is on the playback thread, never callback.
        std::this_thread::sleep_for(std::chrono::milliseconds(20));
        auto r=AAudioStream_requestPause(stream);if(r<0)error.store(r);
        auto current=AAudioStream_getState(stream),next=current;
        if(current==AAUDIO_STREAM_STATE_PAUSING)AAudioStream_waitForStateChange(stream,current,&next,100000000);
    }
}
void Engine::setVolume(float v){volume=std::isfinite(v)?std::clamp(v,0.f,1.f):0.f;if(stream&&AAudioStream_getState(stream)==AAUDIO_STREAM_STATE_STARTED)target.store(volume);}
void Engine::close(){if(stream){pause();AAudioStream_requestStop(stream);AAudioStream_close(stream);stream=nullptr;}if(owns){active.store(0);owns=false;}}
uint64_t Engine::position() const{
    const auto end=lastDataEnd.load(std::memory_order_acquire),c=consumed.load(std::memory_order_acquire);
    auto read=std::max<int64_t>(0,AAudioStream_getFramesRead(stream));auto pending=end>uint64_t(read)?end-read:0;
    return c>pending?c-pending:0;
}
bool Engine::pending() const{return ring.size()>0 || (lastDataEnd.load()>uint64_t(std::max<int64_t>(0,AAudioStream_getFramesRead(stream))) && !fault());}
std::vector<int64_t> Engine::stats() const{return {rate,AAudioStream_getChannelCount(stream),AAudioStream_getFormat(stream),AAudioStream_getSharingMode(stream),AAudioStream_getPerformanceMode(stream),AAudioStream_getFramesPerBurst(stream),AAudioStream_getBufferSizeInFrames(stream),AAudioStream_getXRunCount(stream),int64_t(underruns.load()),int64_t(backpressure),int64_t(abnormal),int64_t(std::min(peak,1000000.f)*1000000),active.load(),maximum.load(),rejected.load(),fault()};}
}
