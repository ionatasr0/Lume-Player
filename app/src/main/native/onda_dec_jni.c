#include <jni.h>
#include <stdint.h>

#include "onda_dec.h"

#define FN(name) Java_com_interbus_ondaplayer_engine_DecNative_##name
#define D(handle) ((OndaDec *)(intptr_t)(handle))

JNIEXPORT jlong JNICALL FN(open)(JNIEnv *env, jobject self, jstring codec, jbyteArray extra, jint rate, jint channels) {
    const char *name = (*env)->GetStringUTFChars(env, codec, NULL);
    if (!name) return 0;
    jsize size = extra ? (*env)->GetArrayLength(env, extra) : 0;
    jbyte *bytes = size > 0 ? (*env)->GetByteArrayElements(env, extra, NULL) : NULL;
    OndaDec *d = size > 0 && !bytes ? NULL : onda_dec_open(name, (const uint8_t *)bytes, size, rate, channels);
    if (bytes) (*env)->ReleaseByteArrayElements(env, extra, bytes, JNI_ABORT);
    (*env)->ReleaseStringUTFChars(env, codec, name);
    return (jlong)(intptr_t)d;
}

JNIEXPORT void JNICALL FN(close)(JNIEnv *env, jobject self, jlong h) { onda_dec_close(D(h)); }

JNIEXPORT void JNICALL FN(flush)(JNIEnv *env, jobject self, jlong h) { onda_dec_flush(D(h)); }

/* input: pacote com 64 bytes zerados depois de size. output: buffer direto. */
JNIEXPORT jint JNICALL FN(decode)(JNIEnv *env, jobject self, jlong h, jbyteArray input, jint size, jobject output, jint max) {
    uint8_t *out = (*env)->GetDirectBufferAddress(env, output);
    if (!out || size < 0 || size + 64 > (*env)->GetArrayLength(env, input) || max > (*env)->GetDirectBufferCapacity(env, output)) return -1;
    jbyte *data = (*env)->GetByteArrayElements(env, input, NULL);
    if (!data) return -1;
    int n = onda_dec_decode(D(h), (const uint8_t *)data, size, out, max);
    (*env)->ReleaseByteArrayElements(env, input, data, JNI_ABORT);
    return n;
}

JNIEXPORT jint JNICALL FN(rate)(JNIEnv *env, jobject self, jlong h) { return onda_dec_rate(D(h)); }

JNIEXPORT jint JNICALL FN(channels)(JNIEnv *env, jobject self, jlong h) { return onda_dec_channels(D(h)); }
