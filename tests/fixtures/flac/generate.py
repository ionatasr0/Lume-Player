"""Onda — Operação FLAC nativo: arquivos de teste reais (3 s cada).

Conteúdo: 2 s de tons de 440/1000 Hz em -12 dBFS e, no último segundo, só um tom de 3 kHz em
-110 dBFS (como a cauda de um fade). Em 24 bits a cauda existe; em 16 bits ela fica abaixo de 1 degrau
de quantização (~-96 dBFS) e o truncamento a troca por um degrau de 1 bit (distorção). O tom de -110 dBFS também está por baixo dos 2 s iniciais.
Gerado com numpy + ffmpeg.
"""
import subprocess, numpy as np, wave, os, sys
here = os.path.dirname(os.path.abspath(__file__))
def signal(rate, seconds=3.0):
    t = np.arange(int(rate * seconds)) / rate
    main = 10 ** (-12 / 20) * (0.6 * np.sin(2 * np.pi * 440 * t) + 0.4 * np.sin(2 * np.pi * 1000 * t)) * (t < 2.0)
    tiny = 10 ** (-110 / 20) * np.sin(2 * np.pi * 3000 * t)
    left, right = main + tiny, main * 0.9 + tiny
    return np.stack([left, right], axis=1)
def write(name, rate, bits):
    x = signal(rate)
    full = 2 ** (bits - 1)
    ints = np.clip(np.round(x * full), -full, full - 1).astype(np.int32)
    raw = os.path.join(here, name + '.wav')
    with wave.open(raw, 'wb') as w:
        w.setnchannels(2); w.setsampwidth(bits // 8); w.setframerate(rate)
        if bits == 16: w.writeframes(ints.astype('<i2').tobytes())
        else:
            b = ints.astype('<i4').tobytes(); w.writeframes(b''.join(b[i:i + 3] for i in range(0, len(b), 4)))
    return raw
def run(*args): subprocess.run(['ffmpeg', '-hide_banner', '-loglevel', 'error', '-y', *args], check=True)
for name, rate, bits in [('flac-16-44100', 44100, 16), ('flac-24-48000', 48000, 24), ('flac-24-96000', 96000, 24)]:
    raw = write(name, rate, bits)
    run('-i', raw, '-c:a', 'flac', '-compression_level', '8', os.path.join(here, name + '.flac'))
    if name == 'flac-16-44100':
        run('-i', raw, '-c:a', 'libmp3lame', '-b:a', '192k', os.path.join(here, 'mp3-44100.mp3'))
        run('-i', raw, '-c:a', 'aac', '-b:a', '192k', os.path.join(here, 'aac-44100.m4a'))
    os.remove(raw)
print('ok')
