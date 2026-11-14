# Bibliotecas de terceiros do Onda Space

Cópias sem modificação, para o build não depender de download.

| Pasta | Projeto | Licença | Origem |
|---|---|---|---|
| `resonance/` | Resonance Audio (Google), só o núcleo `resonance_audio/` e `platforms/common/` | Apache 2.0 (`resonance/LICENSE`) | github.com/resonance-audio/resonance-audio (último commit, 2022) |
| `resonance/third_party/SADIE_hrtf_database/` | HRTFs da base SADIE (Universidade de York), já convertidas pelo Resonance | Apache 2.0 (`LICENSE`) | mesmo repositório |
| `pffft/` | PFFFT (FFT rápida) | BSD (`pffft/LICENSE.txt`) | github.com/marton78/pffft |
| `eigen/` | Eigen 3.3.7 (só cabeçalhos) | MPL 2.0, compilado com `EIGEN_MPL2_ONLY` | github.com/eigenteam/eigen-git-mirror |

O código do Onda é `../onda_space.*` (motor) e `../onda_space_jni.cc` (ponte com o Kotlin).
`../onda_space_test.cc` roda no computador: `cmake -S app/src/main/cpp -B build && cmake --build build && ./build/onda_space_test`.
