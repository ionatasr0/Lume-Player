/* Leitura de WMA (contêiner ASF) com o FFmpeg: abre um descritor de arquivo e entrega PCM. */
#ifndef ONDA_WMA_H
#define ONDA_WMA_H
#include <stdint.h>

typedef struct OndaWma OndaWma;

OndaWma *onda_wma_open(int fd);
void onda_wma_close(OndaWma *w);
int onda_wma_rate(const OndaWma *w);
int onda_wma_channels(const OndaWma *w);
/* 1 = PCM float de 32 bits (fonte acima de 16 bits); 0 = PCM de 16 bits. */
int onda_wma_is_float(const OndaWma *w);
int64_t onda_wma_duration_us(const OndaWma *w);
const char *onda_wma_tag(const OndaWma *w, const char *key);
/* Preenche até max bytes. Devolve quantos vieram; 0 = fim; negativo = erro. */
int onda_wma_read(OndaWma *w, uint8_t *out, int max);
int onda_wma_seek(OndaWma *w, int64_t frame);
#endif
