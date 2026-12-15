#include "onda_dec.h"

#include <libavcodec/avcodec.h>
#include <stdlib.h>
#include <string.h>

struct OndaDec {
    AVCodecContext *ctx;
    AVPacket *pkt;
    AVFrame *frame;
    int rate, channels;
    int bad; /* pacotes estragados seguidos */
};

void onda_dec_close(OndaDec *d) {
    if (!d) return;
    av_frame_free(&d->frame);
    av_packet_free(&d->pkt);
    avcodec_free_context(&d->ctx);
    free(d);
}

OndaDec *onda_dec_open(const char *name, const uint8_t *extra, int extra_size, int rate, int channels) {
    const AVCodec *codec = avcodec_find_decoder_by_name(name);
    if (!codec || channels < 1 || channels > 2) return NULL;
    OndaDec *d = calloc(1, sizeof(*d));
    if (!d) return NULL;
    d->ctx = avcodec_alloc_context3(codec);
    d->pkt = av_packet_alloc();
    d->frame = av_frame_alloc();
    if (!d->ctx || !d->pkt || !d->frame) goto fail;
    if (extra_size > 0) {
        d->ctx->extradata = av_mallocz(extra_size + AV_INPUT_BUFFER_PADDING_SIZE);
        if (!d->ctx->extradata) goto fail;
        memcpy(d->ctx->extradata, extra, extra_size);
        d->ctx->extradata_size = extra_size;
    }
    d->ctx->sample_rate = rate;
    av_channel_layout_default(&d->ctx->ch_layout, channels);
    if (avcodec_open2(d->ctx, codec, NULL) < 0) goto fail;
    d->rate = rate;
    d->channels = channels;
    return d;
fail:
    onda_dec_close(d);
    return NULL;
}

static int16_t to_s16(float v) {
    float scaled = v * 32768.0f;
    return scaled >= 32767.0f ? 32767 : scaled <= -32768.0f ? -32768 : (int16_t)scaled;
}

int onda_dec_decode(OndaDec *d, const uint8_t *data, int size, uint8_t *out, int max) {
    if (size <= 0) return 0;
    d->pkt->data = (uint8_t *)data;
    d->pkt->size = size;
    if (avcodec_send_packet(d->ctx, d->pkt) < 0) return ++d->bad > 50 ? -1 : 0;
    int16_t *pcm = (int16_t *)out;
    int written = 0;
    while (avcodec_receive_frame(d->ctx, d->frame) == 0) {
        AVFrame *f = d->frame;
        int channels = f->ch_layout.nb_channels;
        if (channels < 1 || channels > 2) return -1;
        if (written + f->nb_samples * channels * 2 > max) return -1;
        d->rate = f->sample_rate;
        d->channels = channels;
        int planar = av_sample_fmt_is_planar(f->format);
        for (int i = 0; i < f->nb_samples; i++) {
            for (int c = 0; c < channels; c++) {
                const uint8_t *plane = f->extended_data[planar ? c : 0];
                int at = planar ? i : i * channels + c;
                switch (av_get_packed_sample_fmt(f->format)) {
                    case AV_SAMPLE_FMT_FLT: *pcm++ = to_s16(((const float *)plane)[at]); break;
                    case AV_SAMPLE_FMT_S16: *pcm++ = ((const int16_t *)plane)[at]; break;
                    default: return -1;
                }
            }
        }
        written += f->nb_samples * channels * 2;
        d->bad = 0;
    }
    return written;
}

void onda_dec_flush(OndaDec *d) {
    avcodec_flush_buffers(d->ctx);
    d->bad = 0;
}

int onda_dec_rate(const OndaDec *d) { return d->rate; }
int onda_dec_channels(const OndaDec *d) { return d->channels; }
