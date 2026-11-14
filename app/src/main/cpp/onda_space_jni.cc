// Ponte Kotlin ↔ C++ do Onda Space (com.interbus.ondaplayer.engine.OndaSpaceNative).
#include <jni.h>

#include <new>

#include "onda_space.h"

using onda::OndaSpace;
using onda::SpaceMode;

namespace {
OndaSpace* From(jlong handle) { return reinterpret_cast<OndaSpace*>(handle); }
}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_interbus_ondaplayer_engine_OndaSpaceNative_nativeCreate(JNIEnv*, jclass, jint sample_rate) {
  auto* space = new (std::nothrow) OndaSpace(sample_rate);
  if (space == nullptr) return 0;
  if (!space->ok()) {
    delete space;
    return 0;
  }
  return reinterpret_cast<jlong>(space);
}

JNIEXPORT void JNICALL
Java_com_interbus_ondaplayer_engine_OndaSpaceNative_nativeDestroy(JNIEnv*, jclass, jlong handle) {
  delete From(handle);
}

JNIEXPORT void JNICALL
Java_com_interbus_ondaplayer_engine_OndaSpaceNative_nativeSetMode(JNIEnv*, jclass, jlong handle, jint mode, jfloat intensity) {
  if (handle == 0) return;
  From(handle)->SetMode(static_cast<SpaceMode>(mode < 0 || mode > 2 ? 0 : mode), intensity);
}

JNIEXPORT void JNICALL
Java_com_interbus_ondaplayer_engine_OndaSpaceNative_nativeReset(JNIEnv*, jclass, jlong handle) {
  if (handle != 0) From(handle)->Reset();
}

JNIEXPORT jboolean JNICALL
Java_com_interbus_ondaplayer_engine_OndaSpaceNative_nativeIsDry(JNIEnv*, jclass, jlong handle) {
  return handle == 0 || From(handle)->IsDry() ? JNI_TRUE : JNI_FALSE;
}

// Processa no lugar: |samples| é estéreo intercalado, |frames| quadros.
JNIEXPORT void JNICALL
Java_com_interbus_ondaplayer_engine_OndaSpaceNative_nativeProcess(JNIEnv* env, jclass, jlong handle, jfloatArray samples, jint frames) {
  if (handle == 0 || samples == nullptr || frames <= 0) return;
  if (env->GetArrayLength(samples) < frames * 2) return;
  auto* data = static_cast<float*>(env->GetPrimitiveArrayCritical(samples, nullptr));
  if (data == nullptr) return;
  From(handle)->Process(data, data, frames);
  env->ReleasePrimitiveArrayCritical(samples, data, 0);
}

}  // extern "C"
