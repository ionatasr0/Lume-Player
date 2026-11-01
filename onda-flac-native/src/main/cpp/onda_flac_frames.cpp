#include <jni.h>
#include <FLAC/stream_decoder.h>
#include <algorithm>
#include <cstdint>
#include <cstring>
#include <memory>
#include <new>

namespace {
struct FrameDecoder {
    FLAC__StreamDecoder* decoder = nullptr;
    const uint8_t* input = nullptr;
    size_t inputSize = 0, cursor = 0;
    uint8_t* output = nullptr;
    size_t capacity = 0, written = 0;
    unsigned rate = 0, bits = 0, channels = 0, maxBlock = 0;
    uint64_t firstSample = 0;
    bool haveInfo = false;
    const char* error = nullptr;
    ~FrameDecoder() {
        if (decoder) { FLAC__stream_decoder_finish(decoder); FLAC__stream_decoder_delete(decoder); }
    }
};
void throwError(JNIEnv* env, const char* message) {
    jclass klass = env->FindClass("java/io/IOException");
    if (klass) { env->ThrowNew(klass, message); env->DeleteLocalRef(klass); }
}
FLAC__StreamDecoderReadStatus readFrame(const FLAC__StreamDecoder*, FLAC__byte buffer[], size_t* bytes, void* data) {
    auto& s = *static_cast<FrameDecoder*>(data);
    if (s.error || *bytes == 0) { *bytes = 0; return FLAC__STREAM_DECODER_READ_STATUS_ABORT; }
    const size_t n = std::min(*bytes, s.inputSize - s.cursor);
    *bytes = n;
    if (n == 0) return FLAC__STREAM_DECODER_READ_STATUS_END_OF_STREAM;
    std::memcpy(buffer, s.input + s.cursor, n); s.cursor += n;
    return FLAC__STREAM_DECODER_READ_STATUS_CONTINUE;
}
void streamInfo(const FLAC__StreamDecoder*, const FLAC__StreamMetadata* value, void* data) {
    auto& s = *static_cast<FrameDecoder*>(data);
    if (value->type != FLAC__METADATA_TYPE_STREAMINFO || s.haveInfo) { s.error = "Invalid STREAMINFO"; return; }
    const auto& info = value->data.stream_info;
    if ((info.bits_per_sample != 16 && info.bits_per_sample != 24) || info.channels < 1 || info.channels > 8 ||
        info.sample_rate == 0 || info.min_blocksize < 16 || info.max_blocksize < info.min_blocksize || info.max_blocksize > 65535) {
        s.error = "Unsupported frame format"; return;
    }
    s.rate = info.sample_rate; s.bits = info.bits_per_sample; s.channels = info.channels;
    s.maxBlock = info.max_blocksize; s.haveInfo = true;
}
void corruption(const FLAC__StreamDecoder*, FLAC__StreamDecoderErrorStatus code, void* data) {
    auto& s = *static_cast<FrameDecoder*>(data);
    if (!s.error) s.error = FLAC__StreamDecoderErrorStatusString[code];
}
FLAC__StreamDecoderWriteStatus writeFrame(const FLAC__StreamDecoder*, const FLAC__Frame* frame,
                                        const FLAC__int32* const buffers[], void* data) {
    auto& s = *static_cast<FrameDecoder*>(data);
    const auto& h = frame->header;
    const unsigned width = s.bits == 24 ? 4 : 2;
    const size_t size = static_cast<size_t>(h.blocksize) * s.channels * width;
    if (s.error || !s.haveInfo || s.written != 0 || h.sample_rate != s.rate || h.channels != s.channels ||
        h.bits_per_sample != s.bits || h.blocksize == 0 || h.blocksize > s.maxBlock || size > s.capacity || !s.output ||
        h.number_type != FLAC__FRAME_NUMBER_TYPE_SAMPLE_NUMBER) {
        if (!s.error) s.error = "Invalid PCM frame or output capacity";
        return FLAC__STREAM_DECODER_WRITE_STATUS_ABORT;
    }
    s.firstSample = h.number.sample_number;
    size_t at = 0;
    const int32_t min = s.bits == 24 ? -8388608 : -32768;
    const int32_t max = s.bits == 24 ? 8388607 : 32767;
    for (unsigned i = 0; i < h.blocksize; ++i) for (unsigned c = 0; c < s.channels; ++c) {
        const int32_t sample = buffers[c][i];
        if (sample < min || sample > max) { s.error = "PCM sample out of range"; return FLAC__STREAM_DECODER_WRITE_STATUS_ABORT; }
        uint32_t word;
        if (s.bits == 24) {
            // Every signed 24-bit integer and this binary scaling are exactly representable in IEEE float32.
            const float value = static_cast<float>(sample) * (1.0f / 8388608.0f);
            static_assert(sizeof(value) == 4, "IEEE float32 required");
            std::memcpy(&word, &value, 4);
        } else word = static_cast<uint32_t>(sample);
        for (unsigned b = 0; b < width; ++b) s.output[at++] = static_cast<uint8_t>((word >> (8 * b)) & 0xff);
    }
    s.written = size;
    return FLAC__STREAM_DECODER_WRITE_STATUS_CONTINUE;
}
FrameDecoder* pointer(jlong handle) { return reinterpret_cast<FrameDecoder*>(static_cast<intptr_t>(handle)); }
} // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_interbus_ondaplayer_OndaFlacFrameNative_create(JNIEnv* env, jobject, jbyteArray header) {
    if (!header || env->GetArrayLength(header) != 42) { throwError(env, "Invalid FLAC frame initialization"); return 0; }
    uint8_t bytes[42];
    env->GetByteArrayRegion(header, 0, 42, reinterpret_cast<jbyte*>(bytes));
    if (env->ExceptionCheck()) return 0;
    if (std::memcmp(bytes, "fLaC", 4) || bytes[4] != 0x80 || bytes[5] != 0 || bytes[6] != 0 || bytes[7] != 34) {
        throwError(env, "Expected one complete STREAMINFO block"); return 0;
    }
    std::unique_ptr<FrameDecoder> s(new (std::nothrow) FrameDecoder());
    if (!s) { throwError(env, "Native allocation failed"); return 0; }
    s->decoder = FLAC__stream_decoder_new();
    if (!s->decoder) { throwError(env, "Decoder allocation failed"); return 0; }
    s->input = bytes; s->inputSize = 42;
    // Frame playback supports arbitrary seeks; whole-file MD5 remains in the stage-2 verification API.
    FLAC__stream_decoder_set_md5_checking(s->decoder, false);
    const auto result = FLAC__stream_decoder_init_stream(s->decoder, readFrame, nullptr, nullptr, nullptr, nullptr,
        writeFrame, streamInfo, corruption, s.get());
    if (result != FLAC__STREAM_DECODER_INIT_STATUS_OK || !FLAC__stream_decoder_process_until_end_of_metadata(s->decoder) ||
        !s->haveInfo || s->error) { throwError(env, s->error ? s->error : "Unable to initialize STREAMINFO"); return 0; }
    s->input = nullptr; s->inputSize = 0; s->cursor = 0;
    return static_cast<jlong>(reinterpret_cast<intptr_t>(s.release()));
}

extern "C" JNIEXPORT jint JNICALL
Java_com_interbus_ondaplayer_OndaFlacFrameNative_decode(JNIEnv* env, jobject, jlong handle, jobject input,
                                                      jint offset, jint length, jobject output, jint capacity) {
    auto* s = pointer(handle);
    if (!s || !input || !output || offset < 0 || length <= 0 || length > 4 * 1024 * 1024 || capacity <= 0) {
        throwError(env, "Invalid frame decode request"); return 0;
    }
    auto* src = static_cast<uint8_t*>(env->GetDirectBufferAddress(input));
    auto* dst = static_cast<uint8_t*>(env->GetDirectBufferAddress(output));
    const jlong inputCapacity = env->GetDirectBufferCapacity(input), outputCapacity = env->GetDirectBufferCapacity(output);
    if (!src || !dst || static_cast<jlong>(offset) + length > inputCapacity || capacity > outputCapacity) {
        throwError(env, "Invalid direct buffer bounds"); return 0;
    }
    s->input = src + offset; s->inputSize = static_cast<size_t>(length); s->cursor = 0;
    s->output = dst; s->capacity = capacity; s->written = 0; s->error = nullptr;
    const bool ok = FLAC__stream_decoder_flush(s->decoder) && FLAC__stream_decoder_process_single(s->decoder);
    // No pointer into Java-owned memory survives this synchronous call.
    s->input = nullptr; s->output = nullptr; s->inputSize = 0; s->cursor = 0;
    if (!ok || s->error || s->written == 0) { throwError(env, s->error ? s->error : "Incomplete FLAC frame"); return 0; }
    return static_cast<jint>(s->written);
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_interbus_ondaplayer_OndaFlacFrameNative_sampleIndex(JNIEnv*, jobject, jlong handle) {
    auto* s = pointer(handle); return s ? static_cast<jlong>(s->firstSample) : -1;
}
extern "C" JNIEXPORT void JNICALL
Java_com_interbus_ondaplayer_OndaFlacFrameNative_release(JNIEnv*, jobject, jlong handle) { delete pointer(handle); }


// JNI aliases for the isolated Kotlin audio-engine package; the legacy symbols still work.
extern "C" JNIEXPORT jlong JNICALL
Java_com_interbus_ondaplayer_audio_engine_OndaFlacFrameNative_create(JNIEnv* env, jobject bridge, jbyteArray header) {
    return Java_com_interbus_ondaplayer_OndaFlacFrameNative_create(env, bridge, header);
}
extern "C" JNIEXPORT jint JNICALL
Java_com_interbus_ondaplayer_audio_engine_OndaFlacFrameNative_decode(JNIEnv* env, jobject bridge, jlong handle, jobject input,
                                                                     jint offset, jint length, jobject output, jint capacity) {
    return Java_com_interbus_ondaplayer_OndaFlacFrameNative_decode(env, bridge, handle, input, offset, length, output, capacity);
}
extern "C" JNIEXPORT jlong JNICALL
Java_com_interbus_ondaplayer_audio_engine_OndaFlacFrameNative_sampleIndex(JNIEnv* env, jobject bridge, jlong handle) {
    return Java_com_interbus_ondaplayer_OndaFlacFrameNative_sampleIndex(env, bridge, handle);
}
extern "C" JNIEXPORT void JNICALL
Java_com_interbus_ondaplayer_audio_engine_OndaFlacFrameNative_release(JNIEnv* env, jobject bridge, jlong handle) {
    Java_com_interbus_ondaplayer_OndaFlacFrameNative_release(env, bridge, handle);
}
