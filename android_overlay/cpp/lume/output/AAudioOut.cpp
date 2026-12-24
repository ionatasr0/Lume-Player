#include "AAudioOut.h"
#include <android/api-level.h>
#include <android/log.h>
#include <dlfcn.h>
#include <time.h>
#include <unistd.h>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "LumeOut", __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, "LumeOut", __VA_ARGS__)

namespace lume {
namespace {
constexpr int64_t kGiveUpNs = 2'500'000'000;  // sem conseguir abrir por tanto tempo: é erro
constexpr int64_t kStallNs = 3'000'000'000;   // tocando sem o sistema pedir áudio: a saída caiu
constexpr int64_t kStampWaitNs = 500'000'000; // espera pelo carimbo de tempo antes de usar a reserva
constexpr int kStreamMs = 120;                // buffer do sistema; a folga grande fica no anel
constexpr int kAheadMs = 400;
constexpr int kHistoryMs = 1500;
constexpr int kPrefillMs = 90;

int64_t now() {
    timespec t{};
    clock_gettime(CLOCK_MONOTONIC, &t);
    return int64_t(t.tv_sec) * 1'000'000'000 + t.tv_nsec;
}
int ms(int rate, int v) { return int(int64_t(rate) * v / 1000); }

// Existem só a partir do Android 9 (API 28) e o app instala no 8.0: buscadas na hora.
struct Api28 {
    void (*usage)(AAudioStreamBuilder*, int32_t);
    void (*content)(AAudioStreamBuilder*, int32_t);
    void (*session)(AAudioStreamBuilder*, int32_t);
    Api28() {
        void* lib = dlopen("libaaudio.so", RTLD_NOW);
        auto find = [&](const char* name) { return lib ? dlsym(lib, name) : nullptr; };
        usage = reinterpret_cast<decltype(usage)>(find("AAudioStreamBuilder_setUsage"));
        content = reinterpret_cast<decltype(content)>(find("AAudioStreamBuilder_setContentType"));
        session = reinterpret_cast<decltype(session)>(find("AAudioStreamBuilder_setSessionId"));
    }
    bool ok() const { return usage && content && session; }
};
const Api28& api28() { static const Api28 a; return a; }
} // namespace

AAudioOut::AAudioOut(int rate, bool wide, int sessionId, bool exact)
    : core_(rate, wide, ms(rate, kAheadMs), ms(rate, kHistoryMs)), session_(sessionId), exact_(exact) {}

AAudioOut::~AAudioOut() {
    std::lock_guard<std::mutex> g(lock_);
    closeLocked();
}

aaudio_data_callback_result_t AAudioOut::onData(AAudioStream*, void* self, void* data, int32_t frames) {
    auto* o = static_cast<AAudioOut*>(self);
    o->core_.render(data, frames);
    o->lastCallbackNs_.store(now(), std::memory_order_relaxed);
    return AAUDIO_CALLBACK_RESULT_CONTINUE;
}

// Roda numa thread do AAudio, onde fechar o fluxo é proibido: só avisa, e play() reabre.
void AAudioOut::onError(AAudioStream*, void* self, aaudio_result_t error) {
    LOGW("saida caiu: %s", AAudio_convertResultToText(error));
    static_cast<AAudioOut*>(self)->dead_.store(true);
}

bool AAudioOut::open() {
    std::lock_guard<std::mutex> g(lock_);
    return stream_ || openLocked();
}

bool AAudioOut::openLocked() {
    if (!api28().ok()) return false;
    AAudioStreamBuilder* b = nullptr;
    if (AAudio_createStreamBuilder(&b) != AAUDIO_OK) return false;
    const bool exact = exact_.load();
    const auto format = core_.wide() ? AAUDIO_FORMAT_PCM_FLOAT : AAUDIO_FORMAT_PCM_I16;
    AAudioStreamBuilder_setDirection(b, AAUDIO_DIRECTION_OUTPUT);
    AAudioStreamBuilder_setSharingMode(b, AAUDIO_SHARING_MODE_SHARED);
    AAudioStreamBuilder_setSampleRate(b, core_.rate());
    AAudioStreamBuilder_setChannelCount(b, 2);
    AAudioStreamBuilder_setFormat(b, format);
    // POWER_SAVING é o mesmo caminho que o AudioTrack de música usava (deep buffer). Também garante
    // que o fluxo nunca seja MMAP: esse atalho pula o mixer, e com ele o bit perfect do Android 14
    // e os efeitos por sessão. LOW_LATENCY aqui quebraria os dois.
    AAudioStreamBuilder_setPerformanceMode(b, AAUDIO_PERFORMANCE_MODE_POWER_SAVING);
    AAudioStreamBuilder_setBufferCapacityInFrames(b, ms(core_.rate(), kStreamMs));
    // Os mesmos atributos do pedido de bit perfect em OutputRoute.kt: o Android compara.
    api28().usage(b, AAUDIO_USAGE_MEDIA);
    api28().content(b, AAUDIO_CONTENT_TYPE_MUSIC);
    if (!exact && session_ > 0) api28().session(b, session_);
    AAudioStreamBuilder_setDataCallback(b, onData, this);
    AAudioStreamBuilder_setErrorCallback(b, onError, this);

    dead_.store(false);
    AAudioStream* s = nullptr;
    const aaudio_result_t r = AAudioStreamBuilder_openStream(b, &s);
    AAudioStreamBuilder_delete(b);
    if (r != AAUDIO_OK) {
        LOGW("nao abriu %d Hz: %s", core_.rate(), AAudio_convertResultToText(r));
        return false;
    }
    if (AAudioStream_getSampleRate(s) != core_.rate() || AAudioStream_getChannelCount(s) != 2 ||
        AAudioStream_getFormat(s) != format) {
        LOGW("o aparelho trocou o formato pedido");
        AAudioStream_close(s);
        return false;
    }
    LOGI("AAudio %d Hz %s, buffer %d, bloco %d, sessao %d%s", core_.rate(), core_.wide() ? "float" : "16 bits",
         AAudioStream_getBufferCapacityInFrames(s), AAudioStream_getFramesPerBurst(s),
         exact ? -1 : session_, exact ? " (bit perfect pedido)" : "");
    stream_ = s;
    started_ = false;
    return true;
}

void AAudioOut::closeLocked() {
    AAudioStream* s = stream_;
    if (!s) return;
    stream_ = nullptr;
    lostXruns_ += std::max(0, AAudioStream_getXRunCount(s));
    xruns_.store(lostXruns_);
    if (started_) AAudioStream_requestPause(s);
    started_ = false;
    AAudioStream_requestStop(s);
    // Até o Android 11 o callback ainda podia rodar logo depois do stop (mesma espera do Oboe).
    if (android_get_device_api_level() <= 30) usleep(10'000);
    AAudioStream_close(s);
}

bool AAudioOut::startLocked() {
    startedNs_ = now();
    lastCallbackNs_.store(startedNs_);
    const aaudio_result_t r = AAudioStream_requestStart(stream_);
    if (r != AAUDIO_OK) {
        LOGW("nao iniciou: %s", AAudio_convertResultToText(r));
        dead_.store(true);
        return false;
    }
    started_ = true;
    return true;
}

bool AAudioOut::play(bool force) {
    core_.setEnding(force);
    std::lock_guard<std::mutex> g(lock_);
    const int64_t t = now();
    if (started_ && t - lastCallbackNs_.load() > kStallNs) {
        LOGW("saida parada: reabrindo");
        dead_.store(true);
    }
    // Sempre em dia: se a saída cair, é deste ponto que a música volta.
    const double at = playedLocked();
    if (stream_ && (dead_.load() || reopen_.load())) {
        // O que o sistema tinha guardado se perdeu com o fluxo: repete a partir do que estava soando.
        closeLocked();
        core_.rewind(int64_t(at));
        held_ = at;
    }
    if (!stream_) {
        reopen_.store(false);
        if (!openLocked()) {
            if (failingSinceNs_ == 0) failingSinceNs_ = t;
            return t - failingSinceNs_ < kGiveUpNs;
        }
    }
    // Começar com o anel vazio só tocaria silêncio antes da música.
    if (!started_ && core_.pending() > 0 && (force || core_.pending() >= ms(core_.rate(), kPrefillMs)) && !startLocked()) {
        if (failingSinceNs_ == 0) failingSinceNs_ = t;
        return t - failingSinceNs_ < kGiveUpNs;
    }
    if (started_) failingSinceNs_ = 0;
    return true;
}

void AAudioOut::pause() {
    std::lock_guard<std::mutex> g(lock_);
    if (!stream_ || !started_) return;
    playedLocked();
    AAudioStream_requestPause(stream_);
    started_ = false;
}

// Fluxo novo a cada seek: zera os contadores e o que o sistema guardava, sem depender do flush do
// AAudio, que muda a contagem de quadros. Abre de novo no próximo play().
void AAudioOut::flush() {
    std::lock_guard<std::mutex> g(lock_);
    closeLocked();
    core_.reset();
    held_ = 0;
    shown_.store(0);
    failingSinceNs_ = 0;
}

double AAudioOut::played() {
    // Quem desenha a tela não espera um abre-e-fecha da saída.
    std::unique_lock<std::mutex> g(lock_, std::try_to_lock);
    if (!g.owns_lock()) return shown_.load();
    return playedLocked();
}

int AAudioOut::underruns() {
    std::unique_lock<std::mutex> g(lock_, std::try_to_lock);
    if (g.owns_lock() && stream_) xruns_.store(lostXruns_ + std::max(0, AAudioStream_getXRunCount(stream_)));
    return core_.starved() + xruns_.load();
}

double AAudioOut::playedLocked() {
    // Saída caída: os números dela não valem mais, fica o último ponto que soou.
    if (stream_ && started_ && !dead_.load()) {
        const int64_t t = now();
        int64_t frame = 0, at = 0;
        // Um carimbo de antes deste start contaria o tempo da pausa como música.
        const bool ok = AAudioStream_getTimestamp(stream_, CLOCK_MONOTONIC, &frame, &at) == AAUDIO_OK &&
                        at > startedNs_ && t - at < 1'000'000'000;
        if (ok) frame += std::max<int64_t>(0, t - at) * core_.rate() / 1'000'000'000;
        else if (t - startedNs_ > kStampWaitNs) frame = AAudioStream_getFramesRead(stream_);
        else return held_;
        held_ = std::max(held_, core_.sourceAt(std::min(frame, core_.outFrames())));
        shown_.store(held_);
    }
    return held_;
}

} // namespace lume
