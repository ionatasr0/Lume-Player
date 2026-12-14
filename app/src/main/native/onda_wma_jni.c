#include <jni.h>
#include <stdint.h>
#include <string.h>

#include "onda_wma.h"

#define FN(name) Java_com_interbus_ondaplayer_engine_WmaNative_##name
#define W(handle) ((OndaWma *)(intptr_t)(handle))

JNIEXPORT jlong JNICALL FN(open)(JNIEnv *env, jobject self, jint fd) {
    return (jlong)(intptr_t)onda_wma_open(fd);
}

JNIEXPORT void JNICALL FN(close)(JNIEnv *env, jobject self, jlong h) { onda_wma_close(W(h)); }

/* [taxa, canais, float, duração em µs] */
JNIEXPORT jlongArray JNICALL FN(info)(JNIEnv *env, jobject self, jlong h) {
    jlong v[4] = {onda_wma_rate(W(h)), onda_wma_channels(W(h)), onda_wma_is_float(W(h)), onda_wma_duration_us(W(h))};
    jlongArray a = (*env)->NewLongArray(env, 4);
    if (a) (*env)->SetLongArrayRegion(env, a, 0, 4, v);
    return a;
}

/* Bytes em UTF-8: NewStringUTF quebraria com emoji nas tags. */
JNIEXPORT jbyteArray JNICALL FN(tag)(JNIEnv *env, jobject self, jlong h, jstring key) {
    const char *k = (*env)->GetStringUTFChars(env, key, NULL);
    if (!k) return NULL;
    const char *v = onda_wma_tag(W(h), k);
    (*env)->ReleaseStringUTFChars(env, key, k);
    if (!v) return NULL;
    jsize n = (jsize)strlen(v);
    jbyteArray a = (*env)->NewByteArray(env, n);
    if (a) (*env)->SetByteArrayRegion(env, a, 0, n, (const jbyte *)v);
    return a;
}

JNIEXPORT jint JNICALL FN(read)(JNIEnv *env, jobject self, jlong h, jbyteArray out, jint offset, jint length) {
    if (offset < 0 || length < 0 || offset + length > (*env)->GetArrayLength(env, out)) return -1;
    jbyte *data = (*env)->GetByteArrayElements(env, out, NULL);
    if (!data) return -1;
    int n = onda_wma_read(W(h), (uint8_t *)data + offset, length);
    (*env)->ReleaseByteArrayElements(env, out, data, 0);
    return n;
}

JNIEXPORT jint JNICALL FN(seek)(JNIEnv *env, jobject self, jlong h, jlong frame) { return onda_wma_seek(W(h), frame); }
