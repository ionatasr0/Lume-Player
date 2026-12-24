// Lume — o miolo da saída de áudio, sem nada de Android (testado no host em test/OutputTest.cpp).
//
// Um lado escreve PCM estéreo (16 bits ou float), o outro (o callback do AAudio) pede quadros.
// No meio: velocidade (muda junto o tom, como fita), volume com rampa e o mapa que diz qual quadro
// da música corresponde a cada quadro entregue à saída. Com velocidade 1 e volume 1 os bytes saem
// iguais aos que entraram: é disso que o bit perfect depende.
#pragma once
#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <map>
#include <memory>
#include <vector>

namespace lume {

class PlaybackCore {
public:
    // aheadFrames: quanto quem escreve pode andar à frente. O resto do anel guarda o que já foi
    // entregue, para repetir o trecho que se perde quando a saída cai (fone trocado, por exemplo).
    PlaybackCore(int rate, bool wide, int aheadFrames, int historyFrames)
        : rate_(rate), wide_(wide), frameBytes_(wide ? 8 : 4), ahead_(aheadFrames),
          cap_(aheadFrames + historyFrames), ring_(size_t(cap_) * frameBytes_) {
        kernel_.store(kernelFor(1.0));
    }

    int rate() const { return rate_; }
    bool wide() const { return wide_; }
    int frameBytes() const { return frameBytes_; }
    int64_t written() const { return written_.load(std::memory_order_acquire); }
    int64_t pending() const { return written() - readPos_.load(std::memory_order_acquire); }
    int64_t outFrames() const { return out_.load(std::memory_order_acquire); }

    // ── Quem escreve ──

    // copy(destino, deslocamento em bytes, bytes). Devolve quantos quadros couberam.
    template <class Copy> int write(int frames, Copy copy) {
        const int64_t w = written_.load(std::memory_order_relaxed);
        const int n = int(std::clamp<int64_t>(ahead_ - (w - readPos_.load(std::memory_order_acquire)), 0, frames));
        for (int i = 0; i < n;) {
            const int at = int((w + i) % cap_);
            const int run = std::min(n - i, cap_ - at);
            copy(ring_.data() + size_t(at) * frameBytes_, size_t(i) * frameBytes_, size_t(run) * frameBytes_);
            i += run;
        }
        written_.store(w + n, std::memory_order_release);
        return n;
    }

    void setVolume(float v) { volume_.store(std::clamp(v, 0.f, 1.f), std::memory_order_relaxed); }

    // Uma thread de controle por vez. As tabelas ficam guardadas: o callback pode estar lendo uma.
    void setSpeed(double s) {
        s = std::clamp(s, 0.25, 2.0);
        kernel_.store(kernelFor(s), std::memory_order_release);
        speed_.store(s, std::memory_order_release);
    }

    // A música acabou ou vai trocar de saída: ficar sem dados agora não é falha.
    void setEnding(bool on) { ending_.store(on, std::memory_order_relaxed); }

    // Vezes em que o som parou por falta de dados e depois voltou (picote).
    int starved() const { return starved_.load(std::memory_order_relaxed); }

    // ── Só com o callback parado (saída fechada) ──

    void reset() {
        written_.store(0);
        rewind(0);
    }

    // Saída nova: o próximo quadro entregue será `frame` (ou o mais antigo que ainda está no anel).
    void rewind(int64_t frame) {
        const int64_t w = written();
        frame = std::clamp(frame, std::max<int64_t>(0, w - cap_ + kHalf), std::max<int64_t>(0, w));
        src_ = double(frame);
        readPos_.store(frame, std::memory_order_release);
        out_.store(0);
        marks_.store(0);
        snapGain_ = true;
        flowing_ = dry_ = false;
    }

    // ── O callback: não trava, não aloca ──

    void render(void* dst, int frames) {
        const int64_t w = written_.load(std::memory_order_acquire);
        const double speed = speed_.load(std::memory_order_acquire);
        const int64_t out = out_.load(std::memory_order_relaxed);
        int made;
        if (speed == 1.0) {
            const int64_t from = int64_t(src_);
            made = int(std::clamp<int64_t>(w - from, 0, frames));
            if (made > 0) mark(out, double(from), 1.0);
            for (int i = 0; i < made;) {
                const int at = int((from + i) % cap_);
                const int run = std::min(made - i, cap_ - at);
                std::memcpy(static_cast<uint8_t*>(dst) + size_t(i) * frameBytes_,
                            ring_.data() + size_t(at) * frameBytes_, size_t(run) * frameBytes_);
                i += run;
            }
            src_ = double(from + made);
        } else {
            if (src_ < double(w)) mark(out, src_, speed);
            made = wide_ ? resample(static_cast<float*>(dst), frames, w, speed)
                         : resample(static_cast<int16_t*>(dst), frames, w, speed);
        }
        if (made > 0) {
            if (wide_) applyGain(static_cast<float*>(dst), made); else applyGain(static_cast<int16_t*>(dst), made);
        }
        if (made > 0) {
            if (dry_) starved_.fetch_add(1, std::memory_order_relaxed);
            dry_ = false;
            flowing_ = true;
        }
        if (made < frames) {
            if (flowing_ && !ending_.load(std::memory_order_relaxed)) dry_ = true;
            flowing_ = false;
            std::memset(static_cast<uint8_t*>(dst) + size_t(made) * frameBytes_, 0, size_t(frames - made) * frameBytes_);
            mark(out + made, src_, 0.0);
        }
        readPos_.store(int64_t(src_), std::memory_order_release);
        out_.store(out + frames, std::memory_order_release);
    }

    // ── Posição ──

    // O quadro da música que corresponde ao quadro `outFrame` da saída atual.
    double sourceAt(int64_t outFrame) const {
        for (int attempt = 0; attempt < 4; attempt++) {
            const int64_t total = marks_.load(std::memory_order_acquire);
            if (total == 0) return double(readPos_.load(std::memory_order_acquire));
            const int64_t oldest = std::max<int64_t>(0, total - kMarks + 2);
            double next = -1, result = -1;
            for (int64_t i = total - 1; i >= oldest; i--) {
                const Mark& m = map_[size_t(i % kMarks)];
                const int64_t at = m.out.load(std::memory_order_relaxed);
                const double src = m.src.load(std::memory_order_relaxed);
                if (at <= outFrame) {
                    result = src + double(outFrame - at) * m.step.load(std::memory_order_relaxed);
                    if (next >= 0) result = std::min(result, next);
                    break;
                }
                next = src;
            }
            if (result < 0) result = std::max(0.0, next);
            std::atomic_thread_fence(std::memory_order_acquire);
            // As marcas lidas podem ter sido reescritas no meio da leitura: nesse caso, lê de novo.
            if (marks_.load(std::memory_order_relaxed) <= oldest + kMarks - 1) return result;
        }
        return double(readPos_.load(std::memory_order_acquire));
    }

private:
    static constexpr int kHalf = 16;    // metade dos pontos do filtro
    static constexpr int kTaps = 2 * kHalf;
    static constexpr int kPhases = 256;
    static constexpr int kMarks = 256;
    using Kernel = std::vector<float>;
    struct Mark { std::atomic<int64_t> out{0}; std::atomic<double> src{0}, step{0}; };

    static double besselI0(double x) {
        double sum = 1, term = 1;
        for (int k = 1; k < 30; k++) { term *= (x / (2.0 * k)) * (x / (2.0 * k)); sum += term; }
        return sum;
    }

    // Sinc com janela Kaiser. Acelerar pede corte mais baixo; desacelerar usa sempre a mesma tabela.
    const Kernel* kernelFor(double speed) {
        const int key = int(std::lround(std::max(1.0, speed) * 1000));
        auto& slot = kernels_[key];
        if (slot) return slot.get();
        auto table = std::make_unique<Kernel>(size_t(kPhases + 1) * kTaps);
        const double cutoff = 1000.0 / key * 0.94, beta = 8.6, norm0 = besselI0(beta);
        for (int p = 0; p <= kPhases; p++) {
            float* row = table->data() + size_t(p) * kTaps;
            double sum = 0;
            for (int t = 0; t < kTaps; t++) {
                const double x = (t - kHalf + 1) - double(p) / kPhases;
                const double s = x == 0 ? cutoff : std::sin(M_PI * x * cutoff) / (M_PI * x);
                const double r = x / kHalf;
                const double v = std::fabs(r) >= 1 ? 0 : s * besselI0(beta * std::sqrt(1 - r * r)) / norm0;
                row[t] = float(v);
                sum += v;
            }
            for (int t = 0; t < kTaps; t++) row[t] = float(row[t] / sum);
        }
        slot = std::move(table);
        return slot.get();
    }

    static void put(float x, float& d) { d = x; }
    static void put(float x, int16_t& d) { d = int16_t(std::lrintf(std::clamp(x, -32768.f, 32767.f))); }

    template <class T> int resample(T* dst, int frames, int64_t w, double speed) {
        const Kernel& k = *kernel_.load(std::memory_order_acquire);
        const T* ring = reinterpret_cast<const T*>(ring_.data());
        int made = 0;
        while (made < frames && src_ < double(w)) {
            const int64_t ip = int64_t(src_);
            const double fp = (src_ - double(ip)) * kPhases;
            const int ph = int(fp);
            const float a = float(fp - ph);
            const float* c0 = k.data() + size_t(ph) * kTaps;
            const float* c1 = c0 + kTaps;
            float l = 0, r = 0;
            int64_t f = ip - kHalf + 1;
            // Antes do começo e depois do fim da música só há silêncio.
            const int first = f < 0 ? int(-f) : 0;
            const int last = int(std::min<int64_t>(kTaps, w - f));
            int at = int((f + first) % cap_);
            for (int t = first; t < last; t++) {
                const float c = c0[t] + (c1[t] - c0[t]) * a;
                l += float(ring[size_t(at) * 2]) * c;
                r += float(ring[size_t(at) * 2 + 1]) * c;
                if (++at == cap_) at = 0;
            }
            put(l, dst[made * 2]);
            put(r, dst[made * 2 + 1]);
            made++;
            src_ += speed;
        }
        src_ = std::min(src_, double(w));
        return made;
    }

    template <class T> void applyGain(T* d, int frames) {
        const float target = volume_.load(std::memory_order_relaxed);
        if (snapGain_) { gain_ = target; snapGain_ = false; }
        if (gain_ == 1.f && target == 1.f) return;      // intocado
        const float step = 1.f / (0.02f * float(rate_)); // 0 → 1 em 20 ms
        for (int i = 0; i < frames; i++) {
            if (gain_ < target) gain_ = std::min(target, gain_ + step);
            else if (gain_ > target) gain_ = std::max(target, gain_ - step);
            put(float(d[i * 2]) * gain_, d[i * 2]);
            put(float(d[i * 2 + 1]) * gain_, d[i * 2 + 1]);
        }
    }

    // Só guarda quando algo muda (velocidade, falta de dados): em reprodução normal é uma marca só.
    void mark(int64_t out, double src, double step) {
        const int64_t total = marks_.load(std::memory_order_relaxed);
        if (total > 0) {
            const Mark& m = map_[size_t((total - 1) % kMarks)];
            if (m.step.load(std::memory_order_relaxed) == step &&
                std::fabs(m.src.load(std::memory_order_relaxed) + double(out - m.out.load(std::memory_order_relaxed)) * step - src) < 0.01) return;
        }
        Mark& m = map_[size_t(total % kMarks)];
        std::atomic_thread_fence(std::memory_order_release);
        m.out.store(out, std::memory_order_relaxed);
        m.src.store(src, std::memory_order_relaxed);
        m.step.store(step, std::memory_order_relaxed);
        marks_.store(total + 1, std::memory_order_release);
    }

    const int rate_;
    const bool wide_;
    const int frameBytes_;
    const int ahead_, cap_;
    std::vector<uint8_t> ring_;
    std::atomic<int64_t> written_{0}, readPos_{0}, out_{0}, marks_{0};
    std::array<Mark, kMarks> map_;
    std::atomic<float> volume_{1.f};
    std::atomic<double> speed_{1.0};
    std::atomic<const Kernel*> kernel_{nullptr};
    std::map<int, std::unique_ptr<Kernel>> kernels_;
    std::atomic<bool> ending_{false};
    std::atomic<int> starved_{0};
    // Só o callback mexe (ou rewind, com ele parado).
    double src_ = 0;
    float gain_ = 1.f;
    bool snapGain_ = true;
    bool flowing_ = false, dry_ = false;
};

} // namespace lume
