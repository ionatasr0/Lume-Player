#include "onda_space.h"

#include <algorithm>
#include <cmath>
#include <cstring>

#include "api/resonance_audio_api.h"
#include "platforms/common/room_effects_utils.h"
#include "platforms/common/room_properties.h"

namespace onda {
namespace {

constexpr float kPi = 3.14159265358979f;
constexpr float kDistance = 2.0f;   // metros entre a cabeça e cada caixa virtual
constexpr float kCenterShare = 0.3f;  // quanto do "meio" vai para a caixa central

// Posições: frente é -Z, direita é +X, cima é +Y (coordenadas do Resonance).
struct Spot {
  float azimuth;    // graus, positivo para a direita
  float elevation;  // graus, positivo para cima
};
constexpr Spot kSpots[7] = {
    {0.f, 0.f},      // C
    {-30.f, 0.f},    // L
    {30.f, 0.f},     // R
    {-110.f, 0.f},   // Ls
    {110.f, 0.f},    // Rs
    {-45.f, 40.f},   // TL
    {45.f, 40.f},    // TR
};

// Atrasos do ambiente (ms): descorrelacionam o que vai para trás e para o alto.
constexpr float kDelayMs[4] = {9.f, 13.f, 17.f, 23.f};

inline float SoftClip(float x) {
  // Linear até 0,9; acima disso dobra suave até 1,0. Só age em picos raros.
  const float a = std::fabs(x);
  if (a <= 0.9f) return x;
  const float over = (a - 0.9f) / 0.1f;
  const float y = 0.9f + 0.1f * std::tanh(over);
  return x < 0.f ? -y : y;
}

}  // namespace

OndaSpace::OndaSpace(int sample_rate)
    : rate_(sample_rate),
      mix_step_(1.f / (0.06f * static_cast<float>(sample_rate))),
      // As HRTFs são de 48 kHz; acima disso o Resonance as reamostra e o ganho sobe na
      // mesma proporção (medido no onda_space_test: +6 dB em 96 kHz). Compensa aqui.
      out_gain_(sample_rate > 48000 ? 48000.f / static_cast<float>(sample_rate) : 1.f) {
  in_l_.assign(kBlock, 0.f);
  in_r_.assign(kBlock, 0.f);
  prev_l_.assign(kBlock, 0.f);
  prev_r_.assign(kBlock, 0.f);
  wet_.assign(kBlock * 2, 0.f);
  for (auto& p : planar_) p.assign(kBlock, 0.f);
  const int max_delay = static_cast<int>(std::ceil(kDelayMs[3] * 0.001f * sample_rate)) + 2;
  delay_.assign(static_cast<size_t>(max_delay), 0.f);

  api_.reset(vraudio::CreateResonanceAudioApi(2, kBlock, sample_rate));
  if (!api_) return;
  for (int i = 0; i < 7; ++i) {
    ids_[i] = api_->CreateSoundObjectSource(vraudio::RenderingMode::kBinauralHighQuality);
    const float az = kSpots[i].azimuth * kPi / 180.f;
    const float el = kSpots[i].elevation * kPi / 180.f;
    const float x = kDistance * std::cos(el) * std::sin(az);
    const float y = kDistance * std::sin(el);
    const float z = -kDistance * std::cos(el) * std::cos(az);
    api_->SetSourcePosition(ids_[i], x, y, z);
    api_->SetSourceDistanceModel(ids_[i], vraudio::DistanceRolloffModel::kNone, 0.f, 0.f);
    api_->SetSourceDistanceAttenuation(ids_[i], 1.f);
  }
  api_->SetHeadPosition(0.f, 0.f, 0.f);
  api_->EnableRoomEffects(false);
}

OndaSpace::~OndaSpace() = default;

void OndaSpace::ApplyRoom(SpaceMode mode, float intensity) {
  if (!api_) return;
  if (mode == SpaceMode::kOff) {
    api_->EnableRoomEffects(false);
    return;
  }
  vraudio::RoomProperties room;
  const bool full = mode == SpaceMode::kFull;
  // Sala de escuta: pequena e seca no Leve, um estúdio maior no Completo.
  room.dimensions[0] = full ? 6.f : 4.f;
  room.dimensions[1] = full ? 3.5f : 2.8f;
  room.dimensions[2] = full ? 7.f : 5.f;
  const vraudio::MaterialName walls = vraudio::MaterialName::kPlasterSmooth;
  room.material_names[0] = walls;  // esquerda
  room.material_names[1] = walls;  // direita
  room.material_names[2] = vraudio::MaterialName::kParquetOnConcrete;  // chão
  room.material_names[3] = vraudio::MaterialName::kAcousticCeilingTiles;  // teto
  room.material_names[4] = vraudio::MaterialName::kCurtainHeavy;  // frente
  room.material_names[5] = vraudio::MaterialName::kWoodPanel;  // fundo
  room.reflection_scalar = (full ? 0.55f : 0.4f) * intensity;
  room.reverb_gain = (full ? 0.35f : 0.18f) * intensity;
  room.reverb_time = full ? 0.9f : 0.6f;
  room.reverb_brightness = -0.2f;
  api_->SetReflectionProperties(vraudio::ComputeReflectionProperties(room));
  api_->SetReverbProperties(vraudio::ComputeReverbProperties(room));
  api_->EnableRoomEffects(true);
}

void OndaSpace::SetMode(SpaceMode mode, float intensity) {
  intensity = std::min(1.f, std::max(0.f, intensity));
  if (mode == mode_ && std::fabs(intensity - intensity_) < 1e-3f) return;
  const bool was_off = mix_ <= 0.f && target_mix_ <= 0.f;
  mode_ = mode;
  intensity_ = intensity;
  target_mix_ = mode == SpaceMode::kOff ? 0.f : 1.f;
  target_surround_ = mode == SpaceMode::kFull ? 0.75f * intensity : (mode == SpaceMode::kLight ? 0.35f * intensity : 0.f);
  target_height_ = mode == SpaceMode::kFull ? 0.55f * intensity : 0.f;
  if (mode != SpaceMode::kOff) {
    ApplyRoom(mode, intensity);
    // Voltando do seco: começa de um bloco limpo para a rampa não mostrar sobra antiga.
    if (was_off) std::fill(wet_.begin(), wet_.end(), 0.f);
  }
}

void OndaSpace::Reset() {
  std::fill(in_l_.begin(), in_l_.end(), 0.f);
  std::fill(in_r_.begin(), in_r_.end(), 0.f);
  std::fill(prev_l_.begin(), prev_l_.end(), 0.f);
  std::fill(prev_r_.begin(), prev_r_.end(), 0.f);
  std::fill(wet_.begin(), wet_.end(), 0.f);
  std::fill(delay_.begin(), delay_.end(), 0.f);
  delay_pos_ = 0;
  fill_ = 0;
  // A rampa recomeça: depois de um seek o efeito entra em 60 ms, sem estalo.
  mix_ = 0.f;
}

void OndaSpace::RenderBlock() {
  const int n = static_cast<int>(delay_.size());
  int taps[4];
  for (int k = 0; k < 4; ++k) taps[k] = static_cast<int>(kDelayMs[k] * 0.001f * rate_);
  for (int i = 0; i < kBlock; ++i) {
    surround_gain_ += (target_surround_ - surround_gain_) * 0.002f;
    height_gain_ += (target_height_ - height_gain_) * 0.002f;
    const float l = in_l_[i];
    const float r = in_r_[i];
    const float mid = 0.5f * (l + r);
    const float side = 0.5f * (l - r);
    planar_[0][i] = kCenterShare * mid * 1.41f;
    planar_[1][i] = l - kCenterShare * mid;
    planar_[2][i] = r - kCenterShare * mid;
    delay_[delay_pos_] = side;
    auto tap = [&](int k) {
      int p = delay_pos_ - taps[k];
      if (p < 0) p += n;
      return delay_[p];
    };
    planar_[3][i] = tap(0) * surround_gain_;
    planar_[4][i] = -tap(1) * surround_gain_;
    planar_[5][i] = tap(2) * height_gain_;
    planar_[6][i] = -tap(3) * height_gain_;
    if (++delay_pos_ >= n) delay_pos_ = 0;
  }
  for (int s = 0; s < 7; ++s) {
    const float* ch = planar_[s].data();
    api_->SetPlanarBuffer(ids_[s], &ch, 1, kBlock);
  }
  if (!api_->FillInterleavedOutputBuffer(2, kBlock, wet_.data())) {
    std::fill(wet_.begin(), wet_.end(), 0.f);
  }
}

void OndaSpace::Process(const float* in, float* out, int frames) {
  for (int f = 0; f < frames; ++f) {
    const float l = in[2 * f];
    const float r = in[2 * f + 1];
    // Saída do bloco anterior: seco e processado estão alinhados (mesma latência).
    const float dry_l = prev_l_[fill_];
    const float dry_r = prev_r_[fill_];
    float wet_l = dry_l, wet_r = dry_r;
    if (api_) {
      wet_l = wet_[2 * fill_] * out_gain_;
      wet_r = wet_[2 * fill_ + 1] * out_gain_;
    }
    if (mix_ < target_mix_) mix_ = std::min(target_mix_, mix_ + mix_step_);
    else if (mix_ > target_mix_) mix_ = std::max(target_mix_, mix_ - mix_step_);
    out[2 * f] = SoftClip(dry_l + (wet_l - dry_l) * mix_);
    out[2 * f + 1] = SoftClip(dry_r + (wet_r - dry_r) * mix_);

    in_l_[fill_] = std::isfinite(l) ? l : 0.f;
    in_r_[fill_] = std::isfinite(r) ? r : 0.f;
    if (++fill_ == kBlock) {
      fill_ = 0;
      // Seco: não gasta CPU com o Resonance.
      if (api_ && (mix_ > 0.f || target_mix_ > 0.f)) RenderBlock();
      in_l_.swap(prev_l_);
      in_r_.swap(prev_r_);
    }
  }
}

}  // namespace onda
