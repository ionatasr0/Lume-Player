#pragma once
#include <FLAC/stream_decoder.h>
#include <vector>
#include <string>
#include <cstdint>
namespace onda {
class FlacDecoder {
    FLAC__StreamDecoder* decoder=nullptr;
    const uint8_t* input=nullptr; size_t length=0, cursor=0;
    std::vector<float> pcm;
    size_t frames=0;
    unsigned channels=0, bits=0, rate=0, maxBlock=0;
    std::string error;
    static FLAC__StreamDecoderReadStatus read(const FLAC__StreamDecoder*,FLAC__byte*,size_t*,void*);
    static FLAC__StreamDecoderWriteStatus write(const FLAC__StreamDecoder*,const FLAC__Frame*,const FLAC__int32* const[],void*);
    static void failure(const FLAC__StreamDecoder*,FLAC__StreamDecoderErrorStatus,void*);
public:
    explicit FlacDecoder(const uint8_t* streamInfo,size_t bytes);
    ~FlacDecoder();
    size_t decode(const uint8_t* frame,size_t bytes,float* out,size_t capacity,bool reset);
};
}
