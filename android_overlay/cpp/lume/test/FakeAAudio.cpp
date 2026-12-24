// AAudio de mentira para o teste no host: um relógio de 48 kHz que o teste avança na mão.
#include "FakeAAudio.h"
#include <cassert>
#include <cstdlib>
#include <vector>

FakeAAudio fake;
struct AAudioStreamStruct {
    AAudioStream_dataCallback data; AAudioStream_errorCallback error; void* user;
    int rate, format, capacity; int64_t written = 0, played = 0; bool running = false, dead = false;
};
struct AAudioStreamBuilderStruct : AAudioStreamStruct {};
static AAudioStream* live = nullptr;

// Toca `frames` quadros: o "aparelho" consome e pede mais, como o AudioFlinger faz.
std::vector<uint8_t> FakeAAudio::advance(int frames) {
    std::vector<uint8_t> heard;
    if (!live || !live->running || live->dead) { clockNs += int64_t(frames) * 1000000000 / 48000; return heard; }
    const int fb = live->format == AAUDIO_FORMAT_PCM_FLOAT ? 8 : 4;
    for (int left = frames; left > 0;) {
        while (int(live->written - live->played) + 480 <= live->capacity) {
            const size_t at = queue.size();
            queue.resize(at + 480 * fb);
            live->data(live, live->user, queue.data() + at, 480);
            live->written += 480;
        }
        const int n = std::min(left, 240);
        heard.insert(heard.end(), queue.begin(), queue.begin() + n * fb);
        queue.erase(queue.begin(), queue.begin() + n * fb);
        live->played += n; left -= n; clockNs += int64_t(n) * 1000000000 / live->rate;
    }
    return heard;
}
void FakeAAudio::disconnect() { live->dead = true; live->error(live, live->user, AAUDIO_ERROR_DISCONNECTED); }

extern "C" {
int clock_gettime(clockid_t, timespec* t) noexcept { t->tv_sec = fake.clockNs / 1000000000; t->tv_nsec = fake.clockNs % 1000000000; return 0; }
int android_get_device_api_level() { return 34; }
int __android_log_print(int, const char*, const char*, ...) { return 0; }
const char* AAudio_convertResultToText(aaudio_result_t) { return "erro"; }
aaudio_result_t AAudio_createStreamBuilder(AAudioStreamBuilder** b) { *b = new AAudioStreamBuilderStruct(); return AAUDIO_OK; }
aaudio_result_t AAudioStreamBuilder_delete(AAudioStreamBuilder* b) { delete b; return AAUDIO_OK; }
void AAudioStreamBuilder_setDirection(AAudioStreamBuilder*, int32_t) {}
void AAudioStreamBuilder_setSharingMode(AAudioStreamBuilder*, int32_t) {}
void AAudioStreamBuilder_setChannelCount(AAudioStreamBuilder*, int32_t) {}
void AAudioStreamBuilder_setSampleRate(AAudioStreamBuilder* b, int32_t v) { b->rate = v; }
void AAudioStreamBuilder_setFormat(AAudioStreamBuilder* b, int32_t v) { b->format = v; }
void AAudioStreamBuilder_setPerformanceMode(AAudioStreamBuilder*, int32_t v) { fake.mode = v; }
void AAudioStreamBuilder_setBufferCapacityInFrames(AAudioStreamBuilder* b, int32_t v) { b->capacity = v; }
void AAudioStreamBuilder_setUsage(AAudioStreamBuilder*, int32_t v) { fake.usage = v; }
void AAudioStreamBuilder_setContentType(AAudioStreamBuilder*, int32_t v) { fake.content = v; }
void AAudioStreamBuilder_setSessionId(AAudioStreamBuilder*, int32_t v) { fake.pendingSession = v; }
void AAudioStreamBuilder_setDataCallback(AAudioStreamBuilder* b, AAudioStream_dataCallback c, void* u) { b->data = c; b->user = u; }
void AAudioStreamBuilder_setErrorCallback(AAudioStreamBuilder* b, AAudioStream_errorCallback c, void*) { b->error = c; }
aaudio_result_t AAudioStreamBuilder_openStream(AAudioStreamBuilder* b, AAudioStream** s) {
    fake.session = fake.pendingSession; fake.pendingSession = -1;
    if (fake.refuseOpen) return AAUDIO_ERROR_UNAVAILABLE;
    assert(!live); // nunca dois fluxos ao mesmo tempo
    fake.xruns = 0; fake.opens++; fake.queue.clear();
    *s = live = new AAudioStreamStruct(*b); return AAUDIO_OK;
}
aaudio_result_t AAudioStream_close(AAudioStream* s) { assert(s == live); live = nullptr; delete s; return AAUDIO_OK; }
aaudio_result_t AAudioStream_requestStart(AAudioStream* s) { if (s->dead || s->running) return AAUDIO_ERROR_INVALID_STATE; s->running = true; return AAUDIO_OK; }
aaudio_result_t AAudioStream_requestPause(AAudioStream* s) { s->running = false; return AAUDIO_OK; }
aaudio_result_t AAudioStream_requestStop(AAudioStream* s) { s->running = false; return AAUDIO_OK; }
int32_t AAudioStream_getSampleRate(AAudioStream* s) { return s->rate; }
int32_t AAudioStream_getChannelCount(AAudioStream*) { return 2; }
aaudio_format_t AAudioStream_getFormat(AAudioStream* s) { return s->format; }
int32_t AAudioStream_getBufferCapacityInFrames(AAudioStream* s) { return s->capacity; }
int32_t AAudioStream_getXRunCount(AAudioStream*) { return fake.xruns; }
int32_t AAudioStream_getFramesPerBurst(AAudioStream*) { return 480; }
int64_t AAudioStream_getFramesRead(AAudioStream* s) { return s->played; }
aaudio_result_t AAudioStream_getTimestamp(AAudioStream* s, clockid_t, int64_t* f, int64_t* t) {
    if (fake.noStamp || s->dead || !s->running) return AAUDIO_ERROR_INVALID_STATE;
    *f = s->played; *t = fake.clockNs; return AAUDIO_OK;
}
}
