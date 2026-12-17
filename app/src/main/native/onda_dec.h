/* Motor Lume para os formatos com perdas: recebe os pacotes que o Media3 separou e devolve PCM 16. */
#ifndef ONDA_DEC_H
#define ONDA_DEC_H
#include <stdint.h>

typedef struct OndaDec OndaDec;

OndaDec *onda_dec_open(const char *codec, const uint8_t *extra, int extra_size, int rate, int channels);
void onda_dec_close(OndaDec *d);
/*
 * Decodifica um pacote em até max bytes. Devolve os bytes escritos (0 = ainda nada, ou pacote
 * estragado, que é pulado) e -1 se o decodificador não serve para este arquivo.
 * O pacote precisa de 64 bytes zerados depois de size.
 */
int onda_dec_decode(OndaDec *d, const uint8_t *data, int size, uint8_t *out, int max);
void onda_dec_flush(OndaDec *d);
/* Do último áudio entregue: o HE-AAC, por exemplo, sai com o dobro da taxa anunciada. */
int onda_dec_rate(const OndaDec *d);
int onda_dec_channels(const OndaDec *d);
#endif
