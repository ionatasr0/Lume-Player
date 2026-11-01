#include <jni.h>
#include <FLAC/stream_decoder.h>
#include <FLAC/format.h>
#include <algorithm>
#include <cstdint>
#include <cstring>

namespace {
// Must match OndaFlacDecoder.Result mapping. No native pointers escape this synchronous call.
enum Status { VERIFIED = 0, NO_MD5 = 1, CANCELLED = 2, INVALID = 3, UNSUPPORTED = 4,
              ALLOCATION = 5, SAMPLE_COUNT = 6, MD5_MISMATCH = 7, SOURCE_CHANGED = 8 };

struct Session {
    JNIEnv* env;
    jobject source;
    jobject sink;
    jmethodID readArray = nullptr, readByte = nullptr, cancelledMethod = nullptr;
    jmethodID formatMethod = nullptr, pcmMethod = nullptr, errorMethod = nullptr;
    jbyteArray io = nullptr;
    FLAC__StreamDecoder* decoder = nullptr;
    bool initialized = false, metadataSeen = false, knownMd5 = false;
    unsigned rate = 0, channels = 0, bits = 0, maxBlock = 0;
    uint64_t expectedSamples = 0, samples = 0;
    size_t markerBytes = 0, headerBytes = 0;
    unsigned char metadataHeader[4] = {};
    uint64_t metadataBytes = 0, payloadRemaining = 0;
    unsigned metadataBlocks = 0;
    bool metadataDone = false, lastMetadata = false;
    int status = VERIFIED;
    const char* detail = "Invalid FLAC stream";

    Session(JNIEnv* e, jobject input, jobject callback) : env(e), source(input), sink(callback) {}
    ~Session() {
        if (decoder) {
            if (initialized) FLAC__stream_decoder_finish(decoder);
            FLAC__stream_decoder_delete(decoder);
        }
        if (io) env->DeleteLocalRef(io);
    }
    void fail(int code, const char* message) {
        if (status == VERIFIED) { status = code; detail = message; }
    }
    bool cancelled() {
        if (env->ExceptionCheck()) return true;
        if (status != VERIFIED) return true;
        if (env->CallBooleanMethod(sink, cancelledMethod)) {
            fail(CANCELLED, "Decoding cancelled"); return true;
        }
        return env->ExceptionCheck();
    }
    bool bind() {
        jclass inputClass = env->GetObjectClass(source);
        jclass sinkClass = env->GetObjectClass(sink);
        if (!inputClass || !sinkClass) return false;
        readArray = env->GetMethodID(inputClass, "read", "([BII)I");
        if (!env->ExceptionCheck()) readByte = env->GetMethodID(inputClass, "read", "()I");
        if (!env->ExceptionCheck()) cancelledMethod = env->GetMethodID(sinkClass, "isCancelled", "()Z");
        if (!env->ExceptionCheck()) formatMethod = env->GetMethodID(sinkClass, "onFormat", "(IIIJLjava/lang/String;)Z");
        if (!env->ExceptionCheck()) pcmMethod = env->GetMethodID(sinkClass, "onPcm", "([BI)Z");
        if (!env->ExceptionCheck()) errorMethod = env->GetMethodID(sinkClass, "onError", "(Ljava/lang/String;)V");
        env->DeleteLocalRef(inputClass);
        env->DeleteLocalRef(sinkClass);
        if (env->ExceptionCheck()) return false;
        io = env->NewByteArray(65536);
        return io != nullptr;
    }
};

FLAC__StreamDecoderReadStatus readSource(const FLAC__StreamDecoder*, FLAC__byte buffer[], size_t* bytes, void* opaque) {
    auto& s = *static_cast<Session*>(opaque);
    if (*bytes == 0 || s.cancelled()) { *bytes = 0; return FLAC__STREAM_DECODER_READ_STATUS_ABORT; }
    const jint wanted = static_cast<jint>(std::min<size_t>(*bytes, 65536));
    jint n = s.env->CallIntMethod(s.source, s.readArray, s.io, 0, wanted);
    if (s.env->ExceptionCheck()) { *bytes = 0; return FLAC__STREAM_DECODER_READ_STATUS_ABORT; }
    if (n == 0) {
        const jint next = s.env->CallIntMethod(s.source, s.readByte);
        if (s.env->ExceptionCheck()) { *bytes = 0; return FLAC__STREAM_DECODER_READ_STATUS_ABORT; }
        if (next == -1) n = -1;
        else if (next < 0 || next > 255) n = -2;
        else { buffer[0] = static_cast<FLAC__byte>(next); n = 1; }
    } else if (n > 0 && n <= wanted) {
        s.env->GetByteArrayRegion(s.io, 0, n, reinterpret_cast<jbyte*>(buffer));
    }
    if (s.env->ExceptionCheck() || n < -1 || n > wanted) {
        s.fail(INVALID, "Invalid InputStream read result"); *bytes = 0;
        return FLAC__STREAM_DECODER_READ_STATUS_ABORT;
    }
    if (n == -1) { *bytes = 0; return FLAC__STREAM_DECODER_READ_STATUS_END_OF_STREAM; }
    // Revalidate metadata envelopes on this exact stream before passing bytes to libFLAC.
    // Preflight opens a separate stream; a content provider could change its contents meanwhile.
    constexpr unsigned char marker[] = {'f', 'L', 'a', 'C'};
    size_t offset = 0;
    while (offset < static_cast<size_t>(n) && !s.metadataDone && s.status == VERIFIED) {
        if (s.markerBytes < 4) {
            if (buffer[offset++] != marker[s.markerBytes++]) s.fail(INVALID, "Source no longer starts with fLaC");
        } else if (s.payloadRemaining != 0) {
            const size_t count = static_cast<size_t>(std::min<uint64_t>(s.payloadRemaining, n - offset));
            offset += count; s.payloadRemaining -= count;
            if (s.payloadRemaining == 0 && s.lastMetadata) s.metadataDone = true;
        } else {
            s.metadataHeader[s.headerBytes++] = buffer[offset++];
            if (s.headerBytes == 4) {
                s.headerBytes = 0;
                const unsigned type = s.metadataHeader[0] & 0x7f;
                const unsigned length = (static_cast<unsigned>(s.metadataHeader[1]) << 16) |
                    (static_cast<unsigned>(s.metadataHeader[2]) << 8) | s.metadataHeader[3];
                s.lastMetadata = (s.metadataHeader[0] & 0x80) != 0;
                s.metadataBytes += 4ULL + length;
                if (++s.metadataBlocks > 4096 || s.metadataBytes > 64ULL * 1024 * 1024)
                    s.fail(INVALID, "Native metadata resource limit exceeded");
                else if (type == 127 || (s.metadataBlocks == 1 && (type != 0 || length != 34)) ||
                         (s.metadataBlocks > 1 && type == 0))
                    s.fail(INVALID, "Invalid native metadata envelope");
                s.payloadRemaining = length;
                if (length == 0 && s.lastMetadata) s.metadataDone = true;
            }
        }
    }
    if (s.status != VERIFIED) { *bytes = 0; return FLAC__STREAM_DECODER_READ_STATUS_ABORT; }
    *bytes = static_cast<size_t>(n);
    return FLAC__STREAM_DECODER_READ_STATUS_CONTINUE;
}

void metadata(const FLAC__StreamDecoder*, const FLAC__StreamMetadata* value, void* opaque) {
    auto& s = *static_cast<Session*>(opaque);
    if (s.cancelled()) return;
    if (value->type != FLAC__METADATA_TYPE_STREAMINFO || s.metadataSeen) {
        s.fail(INVALID, "Unexpected metadata callback"); return;
    }
    const auto& info = value->data.stream_info;
    if ((info.bits_per_sample != 16 && info.bits_per_sample != 24) ||
        info.channels < 1 || info.channels > 8 || info.sample_rate == 0 ||
        info.sample_rate > 1048575 || info.min_blocksize < 16 ||
        info.max_blocksize < info.min_blocksize || info.max_blocksize > 65535) {
        s.fail(UNSUPPORTED, "Unsupported STREAMINFO values"); return;
    }
    s.rate = info.sample_rate; s.channels = info.channels; s.bits = info.bits_per_sample;
    s.maxBlock = info.max_blocksize; s.expectedSamples = info.total_samples;
    s.metadataSeen = true;
    char md5[33] = {};
    constexpr char hex[] = "0123456789abcdef";
    for (int i = 0; i < 16; ++i) {
        md5[2 * i] = hex[info.md5sum[i] >> 4];
        md5[2 * i + 1] = hex[info.md5sum[i] & 15];
        s.knownMd5 = s.knownMd5 || info.md5sum[i] != 0;
    }
    jstring digest = s.env->NewStringUTF(md5);
    if (!digest) return;
    const bool accepted = s.env->CallBooleanMethod(s.sink, s.formatMethod,
        static_cast<jint>(s.rate), static_cast<jint>(s.channels), static_cast<jint>(s.bits),
        static_cast<jlong>(s.expectedSamples), digest);
    s.env->DeleteLocalRef(digest);
    if (!s.env->ExceptionCheck() && !accepted) s.fail(SOURCE_CHANGED, "Source changed after preflight");
}

FLAC__StreamDecoderWriteStatus writePcm(const FLAC__StreamDecoder*, const FLAC__Frame* frame,
                                      const FLAC__int32* const buffers[], void* opaque) {
    auto& s = *static_cast<Session*>(opaque);
    if (s.cancelled()) return FLAC__STREAM_DECODER_WRITE_STATUS_ABORT;
    const auto& h = frame->header;
    if (!s.metadataSeen || h.sample_rate != s.rate || h.channels != s.channels ||
        h.bits_per_sample != s.bits || h.blocksize == 0 || h.blocksize > s.maxBlock || h.blocksize > 65535) {
        s.fail(INVALID, "Frame format differs from STREAMINFO"); return FLAC__STREAM_DECODER_WRITE_STATUS_ABORT;
    }
    if (s.expectedSamples != 0 && (s.samples > s.expectedSamples || h.blocksize > s.expectedSamples - s.samples)) {
        s.fail(SAMPLE_COUNT, "Decoded sample count exceeds STREAMINFO"); return FLAC__STREAM_DECODER_WRITE_STATUS_ABORT;
    }
    const unsigned bytesPerSample = s.bits / 8;
    const jsize size = static_cast<jsize>(h.blocksize * s.channels * bytesPerSample);
    jbyteArray pcm = s.env->NewByteArray(size);
    if (!pcm) return FLAC__STREAM_DECODER_WRITE_STATUS_ABORT;
    jbyte* output = s.env->GetByteArrayElements(pcm, nullptr);
    if (!output) { s.env->DeleteLocalRef(pcm); return FLAC__STREAM_DECODER_WRITE_STATUS_ABORT; }
    size_t offset = 0;
    bool valid = true;
    const int32_t minimum = s.bits == 16 ? -32768 : -8388608;
    const int32_t maximum = s.bits == 16 ? 32767 : 8388607;
    for (unsigned i = 0; i < h.blocksize && valid; ++i) {
        for (unsigned channel = 0; channel < s.channels; ++channel) {
            const int32_t sample = buffers[channel][i];
            if (sample < minimum || sample > maximum) { valid = false; break; }
            const uint32_t value = static_cast<uint32_t>(sample);
            for (unsigned byte = 0; byte < bytesPerSample; ++byte) {
                output[offset++] = static_cast<jbyte>((value >> (byte * 8)) & 0xff);
            }
        }
    }
    s.env->ReleaseByteArrayElements(pcm, output, 0);
    if (!valid) {
        s.env->DeleteLocalRef(pcm); s.fail(INVALID, "Decoded sample outside source bit depth");
        return FLAC__STREAM_DECODER_WRITE_STATUS_ABORT;
    }
    const bool accepted = s.env->CallBooleanMethod(s.sink, s.pcmMethod, pcm, static_cast<jint>(h.blocksize));
    s.env->DeleteLocalRef(pcm);
    if (s.env->ExceptionCheck()) return FLAC__STREAM_DECODER_WRITE_STATUS_ABORT;
    s.samples += h.blocksize;
    if (!accepted) { s.fail(CANCELLED, "PCM consumer stopped decoding"); return FLAC__STREAM_DECODER_WRITE_STATUS_ABORT; }
    return FLAC__STREAM_DECODER_WRITE_STATUS_CONTINUE;
}

void decodeError(const FLAC__StreamDecoder*, FLAC__StreamDecoderErrorStatus error, void* opaque) {
    auto& s = *static_cast<Session*>(opaque);
    // Fail closed: do not emit libFLAC's concealment silence or try to resynchronize after corruption.
    s.fail(INVALID, FLAC__StreamDecoderErrorStatusString[error]);
}

jint run(JNIEnv* env, jobject source, jobject sink) {
    Session s(env, source, sink);
    if (!s.bind()) return ALLOCATION; // pending JVM exception is deliberately preserved
    s.decoder = FLAC__stream_decoder_new();
    if (!s.decoder) s.fail(ALLOCATION, "Unable to allocate libFLAC decoder");
    if (s.decoder && !s.cancelled()) {
        FLAC__stream_decoder_set_md5_checking(s.decoder, true);
        FLAC__stream_decoder_set_metadata_ignore_all(s.decoder);
        FLAC__stream_decoder_set_metadata_respond(s.decoder, FLAC__METADATA_TYPE_STREAMINFO);
        const auto init = FLAC__stream_decoder_init_stream(s.decoder, readSource, nullptr, nullptr, nullptr,
            nullptr, writePcm, metadata, decodeError, &s);
        if (init != FLAC__STREAM_DECODER_INIT_STATUS_OK) s.fail(INVALID, FLAC__StreamDecoderInitStatusString[init]);
        else {
            s.initialized = true;
            const bool ok = FLAC__stream_decoder_process_until_end_of_metadata(s.decoder);
            if (!env->ExceptionCheck() && (!ok || !s.metadataSeen)) s.fail(INVALID, "Unable to read STREAMINFO");
            while (!s.cancelled() && FLAC__stream_decoder_get_state(s.decoder) != FLAC__STREAM_DECODER_END_OF_STREAM) {
                if (!FLAC__stream_decoder_process_single(s.decoder)) {
                    s.fail(INVALID, "libFLAC aborted while decoding a frame"); break;
                }
            }
            if (!env->ExceptionCheck() && s.status == VERIFIED) {
                if (s.samples == 0 || (s.expectedSamples != 0 && s.samples != s.expectedSamples))
                    s.fail(SAMPLE_COUNT, "Decoded sample count does not match STREAMINFO");
            }
            const bool digestOk = FLAC__stream_decoder_finish(s.decoder);
            s.initialized = false;
            if (!env->ExceptionCheck() && s.status == VERIFIED && !digestOk) s.fail(MD5_MISMATCH, "PCM MD5 differs from STREAMINFO");
        }
    }
    if (env->ExceptionCheck()) return INVALID;
    if (s.status != VERIFIED && s.status != CANCELLED) {
        jstring message = env->NewStringUTF(s.detail);
        if (message) { env->CallVoidMethod(s.sink, s.errorMethod, message); env->DeleteLocalRef(message); }
    }
    return s.status == VERIFIED ? (s.knownMd5 ? VERIFIED : NO_MD5) : s.status;
}
} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_interbus_ondaplayer_OndaFlacNativeBridge_version(JNIEnv* env, jobject) {
    return env->NewStringUTF(FLAC__VERSION_STRING);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_interbus_ondaplayer_OndaFlacNativeBridge_decode(JNIEnv* env, jobject, jobject source, jobject sink) {
    if (!source || !sink) {
        jclass type = env->FindClass("java/lang/NullPointerException");
        if (type) { env->ThrowNew(type, "FLAC source and callback are required"); env->DeleteLocalRef(type); }
        return INVALID;
    }
    return run(env, source, sink);
}


// Compatibility entry points for the rewritten, isolated Kotlin engine.
// Existing Labs JNI symbols remain untouched while the old app is still available.
extern "C" JNIEXPORT jstring JNICALL
Java_com_interbus_ondaplayer_audio_engine_OndaFlacNativeBridge_version(JNIEnv* env, jobject bridge) {
    return Java_com_interbus_ondaplayer_OndaFlacNativeBridge_version(env, bridge);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_interbus_ondaplayer_audio_engine_OndaFlacNativeBridge_decode(JNIEnv* env, jobject bridge, jobject source, jobject sink) {
    return Java_com_interbus_ondaplayer_OndaFlacNativeBridge_decode(env, bridge, source, sink);
}
