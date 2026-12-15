#include "onda_wma.h"

#include <errno.h>
#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>

#define IO_SIZE (32 * 1024)

struct OndaWma {
    int fd;
    int64_t pos, size;
    AVIOContext *io;
    AVFormatContext *fmt;
    AVCodecContext *dec;
    AVPacket *pkt;
    AVFrame *frame;
    int stream, rate, channels, is_float;
    int frame_at;      /* próxima amostra ainda não entregue do quadro atual */
    int has_frame;
    int draining;
    int64_t target;    /* depois de um salto: descartar até esta amostra */
    int64_t next;      /* posição (em amostras) do próximo quadro, quando não vem pts */
    int errors;
    int64_t base;      /* pts do primeiro quadro: o ASF não começa em zero */
    int counting;      /* voltou ao começo: a posição vem da contagem, não do pts */
};

static int io_read(void *opaque, uint8_t *buf, int n) {
    OndaWma *w = opaque;
    ssize_t r = pread(w->fd, buf, (size_t)n, (off_t)w->pos);
    if (r < 0) return AVERROR(errno);
    if (r == 0) return AVERROR_EOF;
    w->pos += r;
    return (int)r;
}

static int64_t io_seek(void *opaque, int64_t offset, int whence) {
    OndaWma *w = opaque;
    if (whence == AVSEEK_SIZE) return w->size;
    whence &= ~AVSEEK_FORCE;
    if (whence == SEEK_CUR) offset += w->pos;
    else if (whence == SEEK_END) offset += w->size;
    if (offset < 0) return AVERROR(EINVAL);
    return w->pos = offset;
}

static int next_frame(OndaWma *w);

static void close_stream(OndaWma *w) {
    avcodec_free_context(&w->dec);
    avformat_close_input(&w->fmt);
}

/* Abre o contêiner do zero e deixa o primeiro quadro pronto. 0 = certo. */
static int open_stream(OndaWma *w) {
    close_stream(w);
    w->io->eof_reached = 0;
    w->io->error = 0;
    if (avio_seek(w->io, 0, SEEK_SET) < 0) return -1;
    w->fmt = avformat_alloc_context();
    if (!w->fmt) return -1;
    w->fmt->pb = w->io;
    /* Só dois contêineres entram aqui: APE ("MAC ") e ASF (WMA). */
    uint8_t magic[3];
    const char *name = pread(w->fd, magic, 3, 0) == 3 && memcmp(magic, "MAC", 3) == 0 ? "ape" : "asf";
    if (avformat_open_input(&w->fmt, NULL, av_find_input_format(name), NULL) < 0) return -1;
    if (avformat_find_stream_info(w->fmt, NULL) < 0) return -1;

    w->stream = av_find_best_stream(w->fmt, AVMEDIA_TYPE_AUDIO, -1, -1, NULL, 0);
    if (w->stream < 0) return -1;
    AVCodecParameters *par = w->fmt->streams[w->stream]->codecpar;
    const AVCodec *codec = avcodec_find_decoder(par->codec_id);
    if (!codec) return -1;
    w->dec = avcodec_alloc_context3(codec);
    if (!w->dec || avcodec_parameters_to_context(w->dec, par) < 0) return -1;
    if (avcodec_open2(w->dec, codec, NULL) < 0) return -1;

    w->has_frame = 0;
    w->draining = 0;
    w->errors = 0;
    w->counting = 0;
    w->target = -1;
    if (next_frame(w) <= 0) return -1;
    w->base = w->frame->best_effort_timestamp == AV_NOPTS_VALUE ? 0 : w->frame->best_effort_timestamp;
    w->has_frame = 1;
    w->frame_at = 0;
    w->next = w->frame->nb_samples;
    return 0;
}

OndaWma *onda_wma_open(int fd) {
    struct stat st;
    if (fstat(fd, &st) != 0) return NULL;
    OndaWma *w = calloc(1, sizeof(*w));
    if (!w) return NULL;
    w->fd = fd;
    w->size = st.st_size;

    uint8_t *buffer = av_malloc(IO_SIZE);
    if (!buffer) goto fail;
    w->io = avio_alloc_context(buffer, IO_SIZE, 0, w, io_read, NULL, io_seek);
    if (!w->io) { av_free(buffer); goto fail; }
    w->pkt = av_packet_alloc();
    w->frame = av_frame_alloc();
    if (!w->pkt || !w->frame) goto fail;
    if (open_stream(w) != 0) goto fail;

    w->rate = w->dec->sample_rate;
    /* Surround: ficam os dois canais da frente. */
    w->channels = w->dec->ch_layout.nb_channels > 2 ? 2 : w->dec->ch_layout.nb_channels;
    if (w->rate <= 0 || w->channels <= 0) goto fail;
    AVCodecParameters *par = w->fmt->streams[w->stream]->codecpar;
    w->is_float = par->bits_per_coded_sample > 16 || par->bits_per_raw_sample > 16;
    return w;
fail:
    onda_wma_close(w);
    return NULL;
}

void onda_wma_close(OndaWma *w) {
    if (!w) return;
    av_frame_free(&w->frame);
    av_packet_free(&w->pkt);
    close_stream(w);
    if (w->io) {
        av_freep(&w->io->buffer);
        avio_context_free(&w->io);
    }
    free(w);
}

int onda_wma_rate(const OndaWma *w) { return w->rate; }
int onda_wma_channels(const OndaWma *w) { return w->channels; }
int onda_wma_is_float(const OndaWma *w) { return w->is_float; }

int64_t onda_wma_duration_us(const OndaWma *w) {
    return w->fmt->duration > 0 ? w->fmt->duration : 0;
}

const char *onda_wma_tag(const OndaWma *w, const char *key) {
    AVDictionaryEntry *e = av_dict_get(w->fmt->metadata, key, NULL, 0);
    return e ? e->value : NULL;
}

/* Deixa um quadro decodificado em w->frame. 1 = tem, 0 = fim, negativo = erro. */
static int next_frame(OndaWma *w) {
    for (;;) {
        int r = avcodec_receive_frame(w->dec, w->frame);
        if (r == 0) return 1;
        if (r == AVERROR_EOF) return 0;
        if (r != AVERROR(EAGAIN)) {
            if (++w->errors > 64) return r;
            continue;
        }
        if (w->draining) return 0;
        r = av_read_frame(w->fmt, w->pkt);
        if (r < 0) {
            w->draining = 1;
            avcodec_send_packet(w->dec, NULL);
            continue;
        }
        if (w->pkt->stream_index == w->stream) {
            if (avcodec_send_packet(w->dec, w->pkt) < 0 && ++w->errors > 64) {
                av_packet_unref(w->pkt);
                return AVERROR_INVALIDDATA;
            }
        }
        av_packet_unref(w->pkt);
    }
}

static float sample_at(const AVFrame *f, int channel, int index) {
    int planar = av_sample_fmt_is_planar(f->format);
    const uint8_t *data = f->extended_data[planar ? channel : 0];
    int i = planar ? index : index * f->ch_layout.nb_channels + channel;
    switch (av_get_packed_sample_fmt(f->format)) {
        case AV_SAMPLE_FMT_U8: return (data[i] - 128) / 128.0f;
        case AV_SAMPLE_FMT_S16: return ((const int16_t *)data)[i] / 32768.0f;
        case AV_SAMPLE_FMT_S32: return (float)(((const int32_t *)data)[i] / 2147483648.0);
        case AV_SAMPLE_FMT_FLT: return ((const float *)data)[i];
        default: return 0.0f;
    }
}

int onda_wma_read(OndaWma *w, uint8_t *out, int max) {
    int block = w->channels * (w->is_float ? 4 : 2);
    int written = 0;
    while (written + block <= max) {
        if (!w->has_frame) {
            int r = next_frame(w);
            if (r <= 0) return written > 0 ? written : r;
            int64_t start = w->next;
            int64_t pts = w->frame->best_effort_timestamp;
            if (w->target >= 0 && !w->counting && pts != AV_NOPTS_VALUE) {
                AVStream *s = w->fmt->streams[w->stream];
                start = av_rescale_q(pts - w->base, s->time_base, (AVRational){1, w->rate});
            }
            w->frame_at = 0;
            w->has_frame = 1;
            w->next = start + w->frame->nb_samples;
            if (w->target >= 0) {
                if (w->next <= w->target) { w->has_frame = 0; continue; }
                if (w->target > start) w->frame_at = (int)(w->target - start);
                w->target = -1;
            }
        }
        while (w->frame_at < w->frame->nb_samples && written + block <= max) {
            for (int c = 0; c < w->channels; c++) {
                float v = sample_at(w->frame, c, w->frame_at);
                if (w->is_float) {
                    memcpy(out + written, &v, 4);
                    written += 4;
                } else {
                    float scaled = v * 32768.0f;
                    int16_t s = scaled >= 32767.0f ? 32767 : scaled <= -32768.0f ? -32768 : (int16_t)scaled;
                    memcpy(out + written, &s, 2);
                    written += 2;
                }
            }
            w->frame_at++;
        }
        if (w->frame_at >= w->frame->nb_samples) w->has_frame = 0;
    }
    return written;
}

int onda_wma_seek(OndaWma *w, int64_t frame) {
    /*
     * Depois de um salto o decodificador engole os primeiros quadros. Perto do começo (repetir,
     * voltar a música) reabrimos tudo e contamos do zero, sem perder nada.
     */
    if (frame < 2LL * w->rate) {
        if (open_stream(w) != 0) return -1;
        w->counting = 1;
        w->target = frame;
        /* O primeiro quadro já está pronto: aplica o descarte nele. */
        if (w->next <= frame) w->has_frame = 0;
        else {
            w->frame_at = (int)frame;
            w->target = -1;
        }
        return 0;
    }
    AVStream *s = w->fmt->streams[w->stream];
    int64_t ts = w->base + av_rescale_q(frame, (AVRational){1, w->rate}, s->time_base);
    int r = av_seek_frame(w->fmt, w->stream, ts, AVSEEK_FLAG_BACKWARD);
    if (r < 0) return r;
    avcodec_flush_buffers(w->dec);
    w->has_frame = 0;
    w->draining = 0;
    w->errors = 0;
    w->counting = 0;
    w->target = frame;
    w->next = frame;
    return 0;
}
