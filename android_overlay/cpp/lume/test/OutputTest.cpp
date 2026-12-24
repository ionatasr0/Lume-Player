// Teste no host do miolo da saída de áudio (sem AAudio nem aparelho).
#undef NDEBUG
#include "../output/PlaybackCore.h"
#include <cassert>
#include <cstdio>
#include <thread>

using lume::PlaybackCore;
constexpr int RATE = 48000, AHEAD = 19200, HISTORY = 72000;

template <class T> int feed(PlaybackCore& c, const std::vector<T>& pcm) {
    const int from = int(c.written());
    return c.write(int(pcm.size() / 2) - from, [&](uint8_t* d, size_t at, size_t n) {
        std::memcpy(d, reinterpret_cast<const uint8_t*>(pcm.data()) + size_t(from) * c.frameBytes() + at, n);
    });
}
template <class T> std::vector<T> play(PlaybackCore& c, const std::vector<T>& pcm, int outFrames, int block) {
    std::vector<T> out(size_t(outFrames) * 2);
    for (int i = 0; i < outFrames; i += block) {
        feed(c, pcm);
        c.render(out.data() + size_t(i) * 2, std::min(block, outFrames - i));
    }
    return out;
}
std::vector<int16_t> noise16(int frames) {
    std::vector<int16_t> v(size_t(frames) * 2);
    uint32_t x = 1;
    for (auto& s : v) { x = x * 1664525u + 1013904223u; s = int16_t(x >> 16); }
    return v;
}
std::vector<float> sine(int frames, double hz) {
    std::vector<float> v(size_t(frames) * 2);
    for (int i = 0; i < frames; i++) v[i * 2] = v[i * 2 + 1] = float(0.5 * std::sin(2 * M_PI * hz * i / RATE));
    return v;
}

int main() {
    { // Velocidade 1 e volume 1: byte a byte igual, em 16 bits e em float (com valores fora de ±1).
        auto a = noise16(200000);
        PlaybackCore c(RATE, false, AHEAD, HISTORY);
        assert(play(c, a, 200000, 777) == a);
        std::vector<float> f(400000);
        for (size_t i = 0; i < f.size(); i++) f[i] = a[i] / 20000.f;
        PlaybackCore d(RATE, true, AHEAD, HISTORY);
        assert(std::memcmp(play(d, f, 200000, 960).data(), f.data(), f.size() * 4) == 0);
        // Mexer no volume e voltar também devolve o sinal intacto.
        c.reset(); c.setVolume(.5f); play(c, a, 9600, 480); c.setVolume(1);
        auto back = play(c, a, 9600, 480);
        assert(std::memcmp(back.data() + 9600, a.data() + 2 * 9600 + 9600, 9600) == 0);
    }
    for (double speed : {1.25, 0.8, 0.5}) { // O tom acompanha a velocidade, sem ruído, e a posição também.
        auto in = sine(120000, 1000);
        PlaybackCore c(RATE, true, AHEAD, HISTORY);
        c.setSpeed(speed);
        const int n = 48000;
        auto out = play(c, in, n, 512);
        double err = 0;
        for (int i = 100; i < n; i++) err = std::max(err, std::fabs(out[i * 2] - 0.5 * std::sin(2 * M_PI * 1000 * speed * i / RATE)));
        assert(err < 1e-3);
        for (int o : {0, 1000, 47999}) assert(std::fabs(c.sourceAt(o) - o * speed) < .1);
    }
    { // Fim da música: silêncio depois, e a posição para exatamente no total escrito.
        for (double speed : {1.0, 1.25, 0.77}) {
            auto a = noise16(5000);
            PlaybackCore c(RATE, false, AHEAD, HISTORY);
            c.setSpeed(speed);
            auto out = play(c, a, 9000, 333);
            assert(out[2 * 8000] == 0 && out[2 * 8000 + 1] == 0);
            assert(c.sourceAt(8999) == 5000 && c.pending() == 0);
        }
    }
    { // Falta de dados no meio: a posição não anda no silêncio e a música segue de onde parou.
        auto a = noise16(20000);
        std::vector<int16_t> half(a.begin(), a.begin() + 20000);
        PlaybackCore c(RATE, false, AHEAD, HISTORY);
        std::vector<int16_t> out(2 * 12000);
        feed(c, half); c.render(out.data(), 12000);
        assert(c.sourceAt(10000) == 10000 && c.sourceAt(11999) == 10000);
        feed(c, a); c.render(out.data(), 1000);
        assert(std::memcmp(out.data(), a.data() + 20000, 4000) == 0);
        assert(c.sourceAt(12500) == 10500 && c.sourceAt(5000) == 5000);
    }
    { // Trocar a velocidade no meio não faz a posição saltar nem andar para trás.
        auto in = sine(100000, 440);
        PlaybackCore c(RATE, true, AHEAD, HISTORY);
        std::vector<float> out(2 * 480);
        const double speeds[] = {1, 1.25, 1, 0.6, 0.85, 1};
        for (int i = 0; i < 90; i++) { c.setSpeed(speeds[i / 15]); feed(c, in); c.render(out.data(), 480); }
        double last = 0;
        for (int o = 0; o < 90 * 480; o++) { double s = c.sourceAt(o); assert(s >= last && s - last < 1.5); last = s; }
    }
    { // Saída caiu: volta ao que estava soando e repete o trecho perdido, mesmo dando a volta no anel.
        auto a = noise16(400000);
        PlaybackCore c(RATE, false, AHEAD, HISTORY);
        play(c, a, 300000, 480);
        c.rewind(294000);
        assert(c.outFrames() == 0 && c.sourceAt(0) == 294000);
        std::vector<int16_t> out(2 * 20000);
        c.render(out.data(), 20000);
        assert(std::memcmp(out.data(), a.data() + 2 * 294000, 80000) == 0);
        assert(c.sourceAt(6000) == 300000);
    }
    { // Volume: rampa sem degrau.
        std::vector<float> one(2 * 20000, 1.f);
        PlaybackCore c(RATE, true, AHEAD, HISTORY);
        play(c, one, 1000, 500);
        c.setVolume(.2f);
        auto out = play(c, one, 4000, 500);
        for (int i = 1; i < 4000; i++) assert(std::fabs(out[i * 2] - out[i * 2 - 2]) < .0011f);
        assert(std::fabs(out.back() - .2f) < 1e-6);
    }
    { // Duas threads, como no aparelho: nada se perde e a posição nunca volta.
        auto a = noise16(2000000);
        PlaybackCore c(RATE, false, AHEAD, HISTORY);
        std::atomic<bool> done{false};
        std::thread writer([&] { while (c.written() < 2000000) if (!feed(c, a)) std::this_thread::yield(); });
        std::thread reader([&] { double last = 0; while (!done) { double s = c.sourceAt(c.outFrames()); assert(s >= last && s <= 2000000); last = s; } });
        std::vector<int16_t> got, block(2 * 480);
        while (int64_t(got.size()) < 4000000) {
            const int n = int(std::min<int64_t>(480, c.pending()));
            if (n == 0) { std::this_thread::yield(); continue; }
            c.render(block.data(), n);
            got.insert(got.end(), block.begin(), block.begin() + 2 * n);
        }
        done = true; writer.join(); reader.join();
        assert(got == a);
    }
    puts("Lume saida: bytes iguais, velocidade, posicao, queda, volume e threads OK");
}
