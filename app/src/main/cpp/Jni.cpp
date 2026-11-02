#include <jni.h>
#include "Engine.h"
#include "FlacDecoder.h"
#include <android/log.h>
namespace {
void fail(JNIEnv* env,const std::exception& e){__android_log_print(ANDROID_LOG_ERROR,"Onda6CC","%s",e.what());env->ThrowNew(env->FindClass("java/lang/IllegalStateException"),e.what());}
template<class T>T* ptr(jlong h){if(!h)throw std::runtime_error("Handle 6CC encerrado");return reinterpret_cast<T*>(h);}
}
#define JNI(name) Java_com_interbus_ondaplayer_engine_sixcc_Native6cc_##name
extern "C" {
JNIEXPORT jint JNICALL JNI(latestError)(JNIEnv*,jobject){return onda::Engine::latestError.load();}
JNIEXPORT jlong JNICALL JNI(open)(JNIEnv* e,jobject,jint rate,jint channels,jint encoding,jboolean exclusive,jboolean low){try{return reinterpret_cast<jlong>(new onda::Engine(rate,channels,encoding,exclusive,low));}catch(const std::exception& ex){fail(e,ex);return 0;}}
JNIEXPORT void JNICALL JNI(close)(JNIEnv*,jobject,jlong h){delete reinterpret_cast<onda::Engine*>(h);}
JNIEXPORT void JNICALL JNI(play)(JNIEnv* e,jobject,jlong h){try{ptr<onda::Engine>(h)->play();}catch(const std::exception& ex){fail(e,ex);}}
JNIEXPORT void JNICALL JNI(pause)(JNIEnv* e,jobject,jlong h){try{ptr<onda::Engine>(h)->pause();}catch(const std::exception& ex){fail(e,ex);}}
JNIEXPORT void JNICALL JNI(volume)(JNIEnv* e,jobject,jlong h,jfloat v){try{ptr<onda::Engine>(h)->setVolume(v);}catch(const std::exception& ex){fail(e,ex);}}
JNIEXPORT jint JNICALL JNI(write)(JNIEnv* e,jobject,jlong h,jobject buffer,jint offset,jint frames,jint bytesPerFrame){try{
 auto* p=static_cast<uint8_t*>(e->GetDirectBufferAddress(buffer));auto size=e->GetDirectBufferCapacity(buffer);
 if(!p||offset<0||frames<0||bytesPerFrame!=ptr<onda::Engine>(h)->inputFrameBytes()||int64_t(offset)+int64_t(frames)*bytesPerFrame>size)throw std::runtime_error("Buffer PCM JNI inválido");
 return ptr<onda::Engine>(h)->write(p+offset,frames);
}catch(const std::exception& ex){fail(e,ex);return 0;}}
JNIEXPORT jint JNICALL JNI(fault)(JNIEnv* e,jobject,jlong h){try{return ptr<onda::Engine>(h)->fault();}catch(const std::exception& ex){fail(e,ex);return -1;}}
JNIEXPORT jboolean JNICALL JNI(pending)(JNIEnv* e,jobject,jlong h){try{return ptr<onda::Engine>(h)->pending();}catch(const std::exception& ex){fail(e,ex);return false;}}
JNIEXPORT jlong JNICALL JNI(position)(JNIEnv* e,jobject,jlong h){try{return ptr<onda::Engine>(h)->position();}catch(const std::exception& ex){fail(e,ex);return 0;}}
JNIEXPORT void JNICALL JNI(finish)(JNIEnv* e,jobject,jlong h){try{ptr<onda::Engine>(h)->finish();}catch(const std::exception& ex){fail(e,ex);}}
JNIEXPORT jlongArray JNICALL JNI(stats)(JNIEnv* e,jobject,jlong h){try{auto v=ptr<onda::Engine>(h)->stats();auto out=e->NewLongArray(v.size());e->SetLongArrayRegion(out,0,v.size(),reinterpret_cast<const jlong*>(v.data()));return out;}catch(const std::exception& ex){fail(e,ex);return nullptr;}}
JNIEXPORT jlong JNICALL JNI(decoderOpen)(JNIEnv* e,jobject,jbyteArray info){try{auto size=e->GetArrayLength(info);std::vector<uint8_t> bytes(size);e->GetByteArrayRegion(info,0,size,reinterpret_cast<jbyte*>(bytes.data()));return reinterpret_cast<jlong>(new onda::FlacDecoder(bytes.data(),bytes.size()));}catch(const std::exception& ex){fail(e,ex);return 0;}}
JNIEXPORT jint JNICALL JNI(decode)(JNIEnv* e,jobject,jlong h,jobject input,jint offset,jint length,jobject output,jboolean reset){try{
 auto* in=static_cast<uint8_t*>(e->GetDirectBufferAddress(input));auto* out=static_cast<float*>(e->GetDirectBufferAddress(output));
 if(!in||!out||offset<0||length<0||int64_t(offset)+length>e->GetDirectBufferCapacity(input))throw std::runtime_error("Frame JNI inválido");
 return ptr<onda::FlacDecoder>(h)->decode(in+offset,length,out,e->GetDirectBufferCapacity(output)/4,reset)*4;
}catch(const std::exception& ex){fail(e,ex);return 0;}}
JNIEXPORT void JNICALL JNI(decoderClose)(JNIEnv*,jobject,jlong h){delete reinterpret_cast<onda::FlacDecoder*>(h);}
}
