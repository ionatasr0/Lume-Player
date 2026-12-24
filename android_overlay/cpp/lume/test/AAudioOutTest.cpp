// AAudioOut contra um AAudio de mentira: abrir, pausar, seek, queda da saída e bit perfect.
#undef NDEBUG
#include "../output/AAudioOut.h"
#include "FakeAAudio.h"
#include <cassert>
#include <cstdio>

constexpr int RATE = 48000, TOTAL = 400000;
std::vector<int16_t> song;
int fed = 0;
void feed(lume::AAudioOut& o) {
    o.play(false);
    fed += o.core().write(TOTAL - fed, [&](uint8_t* d, size_t at, size_t n) { std::memcpy(d, reinterpret_cast<uint8_t*>(song.data() + fed * 2) + at, n); });
    assert(o.play(false));
}
// Toca e confere que o que saiu é a música a partir do quadro `from`, byte a byte.
void hear(lume::AAudioOut& o, int from, int frames) {
    for (int done = 0; done < frames; done += 960) {
        feed(o);
        auto got = fake.advance(960);
        assert(got.size() == 960 * 4 && std::memcmp(got.data(), song.data() + (from + done) * 2, got.size()) == 0);
    }
    assert(o.play(false)); // no app, a thread de áudio passa aqui a cada poucos milissegundos
}

int main() {
    song.resize(TOTAL * 2);
    uint32_t x = 7;
    for (auto& s : song) { x = x * 1664525u + 1013904223u; s = int16_t(x >> 16) | 1; }
    lume::AAudioOut o(RATE, false, 42, false);
    assert(o.open() && fake.session == 42);
    assert(fake.mode == AAUDIO_PERFORMANCE_MODE_POWER_SAVING && fake.usage == AAUDIO_USAGE_MEDIA && fake.content == AAUDIO_CONTENT_TYPE_MUSIC);
    o.play(false);
    assert(fake.advance(480).empty());                   // sem dados não começa
    hear(o, 0, 96000);
    assert(int64_t(o.played()) == 96000);

    o.pause();                                           // pausa: a posição fica, e o tempo parado não conta
    fake.advance(20000);
    assert(int64_t(o.played()) == 96000);
    hear(o, 96000, 9600);
    assert(int64_t(o.played()) == 105600);

    fake.disconnect();                                   // fone trocado: nada se perde nem se repete
    hear(o, 105600, 9600);
    assert(fake.opens == 2 && int64_t(o.played()) == 115200);

    o.setExact(true);                                    // bit perfect: reabre sem a sessão dos efeitos
    hear(o, 115200, 9600);
    assert(fake.opens == 3 && fake.session == -1);
    o.setExact(false);
    hear(o, 124800, 9600);
    assert(fake.opens == 4 && fake.session == 42);

    o.pause(); fake.disconnect(); fake.advance(5000);    // caiu pausada: volta no mesmo ponto
    hear(o, 134400, 9600);

    o.flush(); fed = 0;                                  // seek: tudo do zero
    assert(o.played() == 0);
    hear(o, 0, 9600);

    fake.noStamp = true;                                 // aparelho sem carimbo de tempo: usa a reserva
    hear(o, 9600, 48000);
    assert(int64_t(o.played()) == 57600);
    fake.noStamp = false;

    fake.disconnect(); fake.refuseOpen = true;           // saída some por pouco tempo: espera; por muito: erro
    assert(o.play(false)); fake.advance(48000); assert(o.play(false));
    fake.refuseOpen = false;
    hear(o, 57600, 9600);
    fake.disconnect(); fake.refuseOpen = true;
    assert(o.play(false)); fake.advance(48000 * 3); assert(!o.play(false));
    fake.refuseOpen = false;
    hear(o, 67200, 960);

    o.flush(); fed = TOTAL - 1000;                       // resto curto só toca com force, e a posição chega ao fim
    o.play(false);
    fed += o.core().write(1000, [&](uint8_t* d, size_t at, size_t n) { std::memcpy(d, reinterpret_cast<uint8_t*>(song.data() + fed * 2) + at, n); });
    assert(o.play(false) && fake.advance(480).empty());
    o.play(true); fake.advance(4800);
    assert(int64_t(o.played()) == 1000);
    assert(o.underruns() == 0);                          // nada disso foi picote: nem pausa, nem queda, nem fim

    o.flush(); fed = 0;                                  // faltou som no meio e voltou: uma falha
    hear(o, 0, 9600);
    fake.advance(48000);
    assert(o.underruns() == 0);
    feed(o); fake.advance(9600);
    assert(o.underruns() == 1);
    fake.xruns = 2;                                      // as do sistema somam, e sobrevivem à troca de fluxo
    assert(o.underruns() == 3);
    fake.disconnect(); feed(o);
    assert(o.underruns() == 3);
    puts("Lume AAudio: abrir, pausa, queda, bit perfect, seek e fim OK");
}
