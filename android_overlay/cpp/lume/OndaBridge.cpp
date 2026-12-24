#include "engine/Engine.h"
#include <jni.h>
#include <cmath>
#include <array>

namespace {
struct Stream {
    pm::Engine engine;
    const pm::StreamInfo* info = nullptr;
    std::array<float,8192> work;
    std::array<int16_t,8192> narrow;
};
Stream* get(jlong id) { return reinterpret_cast<Stream*>(id); }
}
#define API(name) Java_com_interbus_ondaplayer_engine_LumeNative_##name
extern "C" JNIEXPORT jlong JNICALL API(open)(JNIEnv*, jobject, jint fd) {
    try {
        auto s = std::make_unique<Stream>();
        s->info = s->engine.openPull(fd);
        if (!s->info || s->info->totalFrames <= 0) return 0;
        return reinterpret_cast<jlong>(s.release());
    } catch (...) { return 0; }
}
extern "C" JNIEXPORT void JNICALL API(close)(JNIEnv*, jobject, jlong id) { delete get(id); }
extern "C" JNIEXPORT jstring JNICALL API(codec)(JNIEnv* env, jobject, jlong id) {
    return env->NewStringUTF(get(id)->info->codec.c_str());
}
extern "C" JNIEXPORT jlongArray JNICALL API(info)(JNIEnv* env, jobject, jlong id) {
    const auto& i = *get(id)->info;
    jlong data[] = {i.sampleRate,i.channels,i.bitsPerSample,i.totalFrames,i.bitrateKbps};
    auto a = env->NewLongArray(5);
    if (a) env->SetLongArrayRegion(a,0,5,data);
    return a;
}
extern "C" JNIEXPORT jboolean JNICALL API(seek)(JNIEnv*, jobject, jlong id, jlong frame) {
    try { return get(id)->engine.seekPull(frame); } catch (...) { return false; }
}
extern "C" JNIEXPORT jint JNICALL API(read)(JNIEnv* env, jobject, jlong id, jbyteArray out, jboolean wide) {
    try {
        auto& s = *get(id);
        int bytes = wide ? 8 : 4;
        int n = s.engine.readPull(s.work.data(),std::min(4096,int(env->GetArrayLength(out))/bytes));
        if (n <= 0) return n;
        for (int i=0; i<n*2; ++i) {
            float x = s.work[i];
            if (!std::isfinite(x)) return -1;
            if (!wide) s.narrow[i] = int16_t(std::lrintf(std::clamp(x,-1.f,32767.f/32768)*32768.f));
        }
        const void* buffer = wide ? static_cast<void*>(s.work.data()) : static_cast<void*>(s.narrow.data());
        env->SetByteArrayRegion(out,0,n*bytes,static_cast<const jbyte*>(buffer));
        return n*bytes;
    } catch (...) { return -1; }
}
