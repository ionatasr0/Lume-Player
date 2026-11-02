#include "aaudio/AAudio.h"
#include "FakeAAudio.h"
#include <cassert>
#include <algorithm>
struct AAudioStreamBuilder{int rate=48000,channels=2,format=2,sharing=1,performance=10;DataCallback data=nullptr;ErrorCallback error=nullptr;void* user=nullptr;};
struct AAudioStream:AAudioStreamBuilder{int state=AAUDIO_STREAM_STATE_PAUSED;int64_t read=0;};
namespace fake {bool failAll=false,rejectFloat=false,rejectExclusive=false;int live=0,maximum=0,opens=0,latencyFrames=0;AAudioStream* current=nullptr;
void reset(){assert(live==0);failAll=rejectFloat=rejectExclusive=false;opens=maximum=latencyFrames=0;}
std::vector<float> pump(int frames){auto* s=current;assert(s);std::vector<float> out(frames*2,-99);if(s->format==AAUDIO_FORMAT_PCM_FLOAT)s->data(s,s->user,out.data(),frames);else{std::vector<int16_t> pcm(frames*2);s->data(s,s->user,pcm.data(),frames);for(size_t i=0;i<pcm.size();i++)out[i]=pcm[i]/32768.f;}s->read+=frames;return out;}
void disconnect(){assert(current);current->error(current,current->user,AAUDIO_ERROR_DISCONNECTED);}}
aaudio_result_t AAudio_createStreamBuilder(AAudioStreamBuilder** b){*b=new AAudioStreamBuilder;return 0;}
void AAudioStreamBuilder_setDirection(AAudioStreamBuilder*,int){}
#define SET(name,field) void AAudioStreamBuilder_set##name(AAudioStreamBuilder* b,int v){b->field=v;}
SET(ChannelCount,channels) SET(SampleRate,rate) SET(Format,format) SET(SharingMode,sharing) SET(PerformanceMode,performance)
void AAudioStreamBuilder_setDataCallback(AAudioStreamBuilder* b,DataCallback cb,void* user){b->data=cb;b->user=user;}
void AAudioStreamBuilder_setErrorCallback(AAudioStreamBuilder* b,ErrorCallback cb,void* user){b->error=cb;b->user=user;}
aaudio_result_t AAudioStreamBuilder_openStream(AAudioStreamBuilder* b,AAudioStream** out){fake::opens++;if(fake::failAll || (fake::rejectFloat&&b->format==2) ||(fake::rejectExclusive&&b->sharing==0))return AAUDIO_ERROR_UNAVAILABLE;*out=new AAudioStream;static_cast<AAudioStreamBuilder&>(**out)=*b;fake::current=*out;fake::live++;fake::maximum=std::max(fake::maximum,fake::live);return 0;}
aaudio_result_t AAudioStreamBuilder_delete(AAudioStreamBuilder* b){delete b;return 0;}
aaudio_result_t AAudioStream_close(AAudioStream* s){assert(s==fake::current);fake::current=nullptr;delete s;fake::live--;return 0;}
aaudio_result_t AAudioStream_requestStart(AAudioStream* s){s->state=AAUDIO_STREAM_STATE_STARTED;return 0;}
aaudio_result_t AAudioStream_requestPause(AAudioStream* s){s->state=AAUDIO_STREAM_STATE_PAUSED;return 0;}
aaudio_result_t AAudioStream_requestStop(AAudioStream* s){s->state=AAUDIO_STREAM_STATE_STOPPED;return 0;}
aaudio_result_t AAudioStream_waitForStateChange(AAudioStream* s,int,int* next,int64_t){*next=s->state;return 0;}
#define GET(name,field) int32_t AAudioStream_get##name(AAudioStream* s){return s->field;}
GET(State,state) GET(SampleRate,rate) GET(ChannelCount,channels) GET(Format,format) GET(SharingMode,sharing) GET(PerformanceMode,performance)
int32_t AAudioStream_getFramesPerBurst(AAudioStream*){return 192;}
int32_t AAudioStream_getBufferSizeInFrames(AAudioStream*){return 384;}
int32_t AAudioStream_getXRunCount(AAudioStream*){return 0;}
int64_t AAudioStream_getFramesRead(AAudioStream* s){return std::max<int64_t>(0,s->read-fake::latencyFrames);}
int32_t AAudioStream_setBufferSizeInFrames(AAudioStream*,int32_t size){return size;}
