// Onda Space: som "fora da cabeça" no fone, no estilo dos virtualizadores de Atmos.
//
// Estéreo → caixas de som virtuais em volta da cabeça (frente, centro, trás e alto)
// → Resonance Audio (HRTF SADIE + sala pequena) → estéreo binaural para o fone.
// Processa em blocos fixos com latência constante de kBlock quadros: cada quadro que
// entra devolve exatamente um quadro, então o player não precisa saber de nada.
#pragma once

#include <cstddef>
#include <memory>
#include <vector>

namespace vraudio {
class ResonanceAudioApi;
}

namespace onda {

enum class SpaceMode { kOff = 0, kLight = 1, kFull = 2 };

class OndaSpace {
 public:
  static constexpr int kBlock = 256;

  explicit OndaSpace(int sample_rate);
  ~OndaSpace();

  /** O Resonance subiu? Sem ele, process() só repassa o áudio (atrasado em kBlock). */
  bool ok() const { return api_ != nullptr; }

  /** Muda o modo e a intensidade (0..1). Troca com rampa, sem estalo. */
  void SetMode(SpaceMode mode, float intensity);

  /** Estéreo intercalado (L, R, L, R…), entrada e saída podem ser o mesmo buffer. */
  void Process(const float* in, float* out, int frames);

  /** Seek ou troca de música: esvazia os buffers. */
  void Reset();

  /** Já terminou a rampa de saída e está só repassando o áudio seco. */
  bool IsDry() const { return mix_ <= 0.f && target_mix_ <= 0.f; }

 private:
  void RenderBlock();
  void ApplyRoom(SpaceMode mode, float intensity);

  int rate_;
  std::unique_ptr<vraudio::ResonanceAudioApi> api_;
  int ids_[7];  // C, L, R, Ls, Rs, TL, TR

  SpaceMode mode_ = SpaceMode::kOff;
  float intensity_ = 0.7f;
  float mix_ = 0.f;          // 0 = seco, 1 = Onda Space
  float target_mix_ = 0.f;
  float mix_step_;
  float out_gain_;
  float surround_gain_ = 0.f, target_surround_ = 0.f;
  float height_gain_ = 0.f, target_height_ = 0.f;

  // Bloco que está entrando e o bloco anterior (seco, alinhado com a saída).
  std::vector<float> in_l_, in_r_, prev_l_, prev_r_;
  int fill_ = 0;
  // Saída do último bloco renderizado (intercalada).
  std::vector<float> wet_;
  std::vector<float> planar_[7];

  // Linhas de atraso para descorrelacionar o ambiente (trás e alto).
  std::vector<float> delay_;
  int delay_pos_ = 0;
};

}  // namespace onda
