// Lume — a saída de áudio: um fluxo do AAudio alimentado por PlaybackCore.
//
// Quem chama: a thread de áudio do app faz tudo; volume, velocidade, posição e o pedido de reabrir
// podem vir de qualquer thread. O callback do AAudio só chama PlaybackCore::render.
#pragma once
#include "PlaybackCore.h"
#include <aaudio/AAudio.h>
#include <mutex>

namespace lume {

class AAudioOut {
public:
    AAudioOut(int rate, bool wide, int sessionId, bool exact);
    ~AAudioOut();

    bool open();
    // Garante que está tocando e reabre se a saída caiu. force: começa mesmo com pouco no buffer.
    // Falso se a saída não abre há mais de kGiveUpNs.
    bool play(bool force);
    void pause();
    void flush();
    // Bit perfect: abre sem a sessão dos efeitos do Android, que o sistema não aceita nesse modo.
    void setExact(bool on) { exact_.store(on); reopen_.store(true); }
    double played();
    // Falhas de som desde que este objeto nasceu: nossas (anel vazio) e do sistema (callback atrasado).
    int underruns();
    PlaybackCore& core() { return core_; }

private:
    static aaudio_data_callback_result_t onData(AAudioStream*, void* self, void* data, int32_t frames);
    static void onError(AAudioStream*, void* self, aaudio_result_t error);
    bool openLocked();
    void closeLocked();
    bool startLocked();
    double playedLocked();

    PlaybackCore core_;
    const int session_;
    std::mutex lock_;                 // protege stream_ e os campos abaixo
    AAudioStream* stream_ = nullptr;
    bool started_ = false;
    int64_t startedNs_ = 0;
    int64_t failingSinceNs_ = 0;
    double held_ = 0;                 // última posição conhecida
    int lostXruns_ = 0;               // dos fluxos já fechados
    std::atomic<int> xruns_{0};
    std::atomic<double> shown_{0};    // cópia para quem não pode esperar a trava
    std::atomic<bool> exact_, reopen_{false}, dead_{false};
    std::atomic<int64_t> lastCallbackNs_{0};
};

} // namespace lume
