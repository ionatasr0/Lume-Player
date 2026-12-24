#include "output/AAudioOut.h"
#include <jni.h>

namespace {
lume::AAudioOut* get(jlong id) { return reinterpret_cast<lume::AAudioOut*>(id); }
}
#define API(name) Java_com_interbus_ondaplayer_engine_AAudioNative_##name
extern "C" JNIEXPORT jlong JNICALL API(create)(JNIEnv*, jobject, jint rate, jboolean wide, jint session, jboolean exact) {
    try {
        auto out = std::make_unique<lume::AAudioOut>(rate, wide, session, exact);
        return out->open() ? reinterpret_cast<jlong>(out.release()) : 0;
    } catch (...) { return 0; }
}
extern "C" JNIEXPORT void JNICALL API(destroy)(JNIEnv*, jobject, jlong id) { delete get(id); }
extern "C" JNIEXPORT jboolean JNICALL API(play)(JNIEnv*, jobject, jlong id, jboolean force) { return get(id)->play(force); }
extern "C" JNIEXPORT void JNICALL API(pause)(JNIEnv*, jobject, jlong id) { get(id)->pause(); }
extern "C" JNIEXPORT void JNICALL API(flush)(JNIEnv*, jobject, jlong id) { get(id)->flush(); }
extern "C" JNIEXPORT jint JNICALL API(write)(JNIEnv* env, jobject, jlong id, jbyteArray data, jint offset, jint length) {
    auto& core = get(id)->core();
    const int bytes = core.frameBytes();
    const int n = core.write(length / bytes, [&](uint8_t* dst, size_t at, size_t size) {
        env->GetByteArrayRegion(data, offset + jint(at), jint(size), reinterpret_cast<jbyte*>(dst));
    });
    return n * bytes;
}
extern "C" JNIEXPORT jlong JNICALL API(played)(JNIEnv*, jobject, jlong id) { return jlong(get(id)->played()); }
extern "C" JNIEXPORT jint JNICALL API(underruns)(JNIEnv*, jobject, jlong id) { return get(id)->underruns(); }
extern "C" JNIEXPORT void JNICALL API(setVolume)(JNIEnv*, jobject, jlong id, jfloat v) { get(id)->core().setVolume(v); }
extern "C" JNIEXPORT void JNICALL API(setSpeed)(JNIEnv*, jobject, jlong id, jfloat v) {
    try { get(id)->core().setSpeed(v); } catch (...) {}
}
extern "C" JNIEXPORT void JNICALL API(setExact)(JNIEnv*, jobject, jlong id, jboolean on) { get(id)->setExact(on); }
