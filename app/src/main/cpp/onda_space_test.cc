// Teste no computador do Onda Space (não entra no app).
//
//   onda_space_test                 → verificações automáticas (sai com erro se falhar)
//   onda_space_test in.raw out.raw rate mode intensity
//                                   → processa float32 estéreo intercalado (para ouvir)
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <random>
#include <vector>

#include "onda_space.h"

using onda::OndaSpace;
using onda::SpaceMode;

static double Rms(const std::vector<float>& v, int ch, size_t from) {
  double s = 0;
  size_t n = 0;
  for (size_t i = from * 2 + ch; i < v.size(); i += 2, ++n) s += double(v[i]) * v[i];
  return std::sqrt(s / std::max<size_t>(n, 1));
}

static std::vector<float> Run(int rate, SpaceMode mode, float intensity, const std::vector<float>& in, int chunk, double* seconds) {
  OndaSpace space(rate);
  if (!space.ok()) {
    std::fprintf(stderr, "Resonance não subiu em %d Hz\n", rate);
    std::exit(2);
  }
  space.SetMode(mode, intensity);
  std::vector<float> out(in.size());
  const int frames = int(in.size() / 2);
  auto t0 = std::chrono::steady_clock::now();
  for (int f = 0; f < frames; f += chunk) {
    const int n = std::min(chunk, frames - f);
    space.Process(in.data() + 2 * f, out.data() + 2 * f, n);
  }
  *seconds = std::chrono::duration<double>(std::chrono::steady_clock::now() - t0).count();
  return out;
}

static int Checks() {
  int failures = 0;
  auto expect = [&](bool ok, const char* what) {
    std::printf("%s %s\n", ok ? "ok  " : "FALHA", what);
    if (!ok) ++failures;
  };
  for (int rate : {44100, 48000, 88200, 96000, 192000}) {
    const int frames = rate * 6;
    std::mt19937 rng(7);
    std::normal_distribution<float> noise(0.f, 0.1f);
    // Ruído só no canal direito.
    std::vector<float> right_only(frames * 2, 0.f);
    for (int i = 0; i < frames; ++i) right_only[2 * i + 1] = noise(rng);
    // "Música" de teste: ruído no centro + tom a 440 Hz na esquerda.
    std::vector<float> music(frames * 2);
    for (int i = 0; i < frames; ++i) {
      const float c = noise(rng);
      const float t = 0.2f * std::sin(2.f * 3.14159265f * 440.f * i / rate);
      music[2 * i] = c + t;
      music[2 * i + 1] = c;
    }
    double secs = 0;
    char label[160];
    for (SpaceMode mode : {SpaceMode::kLight, SpaceMode::kFull}) {
      const char* name = mode == SpaceMode::kLight ? "Leve" : "Completo";
      auto out = Run(rate, mode, 0.8f, right_only, 333, &secs);
      bool finite = true;
      for (float x : out) finite = finite && std::isfinite(x) && std::fabs(x) <= 1.f;
      std::snprintf(label, sizeof label, "%d Hz %s: saída finita e dentro de ±1", rate, name);
      expect(finite, label);
      const double l = Rms(out, 0, rate), r = Rms(out, 1, rate);
      // Caixa virtual a 30°: o ouvido esquerdo também ouve (como caixa de som de verdade),
      // mas mais baixo e um pouco depois.
      std::snprintf(label, sizeof label, "%d Hz %s: som da direita mais forte à direita (R/L = %.2f)", rate, name, r / std::max(l, 1e-9));
      expect(r > l * 1.15, label);
      int best = 0;
      double best_c = -1e30;
      for (int lag = -60; lag <= 60; ++lag) {
        double c = 0;
        for (int i = rate; i < frames - 64; ++i) c += double(out[2 * i + 1]) * out[2 * (i + lag)];
        if (c > best_c) { best_c = c; best = lag; }
      }
      std::snprintf(label, sizeof label, "%d Hz %s: chega antes no ouvido direito (atraso do esquerdo = %d amostras)", rate, name, best);
      expect(best > 0, label);

      auto mo = Run(rate, mode, 0.8f, music, 480, &secs);
      const double in_rms = (Rms(music, 0, rate) + Rms(music, 1, rate)) / 2;
      const double out_rms = (Rms(mo, 0, rate) + Rms(mo, 1, rate)) / 2;
      const double db = 20 * std::log10(out_rms / in_rms);
      std::snprintf(label, sizeof label, "%d Hz %s: nível %.1f dB em relação ao original (aceito ±4 dB)", rate, name, db);
      expect(std::fabs(db) <= 4.0, label);
      const double realtime = secs / 6.0;
      std::snprintf(label, sizeof label, "%d Hz %s: CPU %.1f%% do tempo real neste computador", rate, name, realtime * 100);
      expect(realtime < 0.25, label);
    }
    // Desligado depois de ligado: volta ao seco atrasado de exatamente kBlock quadros.
    OndaSpace space(rate);
    space.SetMode(SpaceMode::kFull, 1.f);
    std::vector<float> out(music.size());
    space.Process(music.data(), out.data(), frames / 2);
    space.SetMode(SpaceMode::kOff, 1.f);
    space.Process(music.data() + frames, out.data() + frames, frames / 2);
    bool dry = true;
    for (int i = frames / 2 + rate / 2; i < frames; ++i) {
      for (int ch = 0; ch < 2; ++ch) {
        const float want = music[2 * (i - OndaSpace::kBlock) + ch];
        dry = dry && std::fabs(out[2 * i + ch] - want) < 1e-6f;
      }
    }
    std::snprintf(label, sizeof label, "%d Hz: desligar volta ao som original (com %d quadros de atraso)", rate, OndaSpace::kBlock);
    expect(dry && space.IsDry(), label);
  }
  return failures;
}

int main(int argc, char** argv) {
  if (argc == 1) return Checks() == 0 ? 0 : 1;
  if (argc != 6) {
    std::fprintf(stderr, "uso: %s in.raw out.raw rate mode(0-2) intensity\n", argv[0]);
    return 2;
  }
  FILE* f = std::fopen(argv[1], "rb");
  if (!f) return 2;
  std::vector<float> in;
  float buf[4096];
  size_t n;
  while ((n = std::fread(buf, sizeof(float), 4096, f)) > 0) in.insert(in.end(), buf, buf + n);
  std::fclose(f);
  in.resize(in.size() / 2 * 2);
  double secs = 0;
  auto out = Run(std::atoi(argv[3]), SpaceMode(std::atoi(argv[4])), float(std::atof(argv[5])), in, 512, &secs);
  FILE* o = std::fopen(argv[2], "wb");
  std::fwrite(out.data(), sizeof(float), out.size(), o);
  std::fclose(o);
  std::printf("%.2f s de áudio em %.3f s\n", in.size() / 2.0 / std::atoi(argv[3]), secs);
  return 0;
}
