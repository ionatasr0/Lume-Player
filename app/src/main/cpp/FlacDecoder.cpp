#include "FlacDecoder.h"
#include <algorithm>
#include <cstring>
#include <stdexcept>
namespace onda {
FLAC__StreamDecoderReadStatus FlacDecoder::read(const FLAC__StreamDecoder*,FLAC__byte* dst,size_t* n,void* data){
    auto& s=*static_cast<FlacDecoder*>(data); *n=std::min(*n,s.length-s.cursor);
    if(!*n)return FLAC__STREAM_DECODER_READ_STATUS_END_OF_STREAM;
    std::memcpy(dst,s.input+s.cursor,*n);s.cursor+=*n;return FLAC__STREAM_DECODER_READ_STATUS_CONTINUE;
}
FLAC__StreamDecoderWriteStatus FlacDecoder::write(const FLAC__StreamDecoder*,const FLAC__Frame* f,const FLAC__int32* const src[],void* data){
    auto& s=*static_cast<FlacDecoder*>(data);
    if(f->header.channels!=s.channels || f->header.bits_per_sample!=s.bits || f->header.sample_rate!=s.rate || f->header.blocksize>s.maxBlock){s.error="FLAC mudou de formato ou excedeu STREAMINFO";return FLAC__STREAM_DECODER_WRITE_STATUS_ABORT;}
    const double scale=1.0/double(uint64_t(1)<<(s.bits-1));
    for(size_t i=0;i<f->header.blocksize;i++)for(unsigned ch=0;ch<s.channels;ch++)s.pcm[i*s.channels+ch]=float(src[ch][i]*scale);
    s.frames=f->header.blocksize;return FLAC__STREAM_DECODER_WRITE_STATUS_CONTINUE;
}
void FlacDecoder::failure(const FLAC__StreamDecoder*,FLAC__StreamDecoderErrorStatus e,void* data){static_cast<FlacDecoder*>(data)->error=FLAC__StreamDecoderErrorStatusString[e];}
FlacDecoder::FlacDecoder(const uint8_t* raw,size_t bytes){
    size_t off=bytes>=42 && std::memcmp(raw,"fLaC",4)==0?8:0;
    if(bytes<off+34)throw std::runtime_error("STREAMINFO incompleto");
    const auto* p=raw+off;
    maxBlock=(unsigned(p[2])<<8)|p[3];rate=(unsigned(p[10])<<12)|(unsigned(p[11])<<4)|(p[12]>>4);
    channels=((p[12]>>1)&7)+1;bits=(((p[12]&1)<<4)|(p[13]>>4))+1;
    if(channels<1 || channels>2 || bits<4 || bits>24 || maxBlock<16 || rate<8000 || rate>192000)throw std::runtime_error("FLAC 6CC requer mono/estéreo, 4–24 bits e 8–192 kHz");
    pcm.resize(size_t(maxBlock)*channels);
    std::vector<uint8_t> init={'f','L','a','C',0x80,0,0,34};init.insert(init.end(),p,p+34);
    input=init.data();length=init.size();cursor=0;
    decoder=FLAC__stream_decoder_new();if(!decoder)throw std::bad_alloc();
    FLAC__stream_decoder_set_md5_checking(decoder,false);
    if(FLAC__stream_decoder_init_stream(decoder,read,nullptr,nullptr,nullptr,nullptr,write,nullptr,failure,this)!=FLAC__STREAM_DECODER_INIT_STATUS_OK || !FLAC__stream_decoder_process_until_end_of_metadata(decoder)){
        FLAC__stream_decoder_delete(decoder);decoder=nullptr;throw std::runtime_error("Falha ao iniciar libFLAC");
    }
    input=nullptr;length=cursor=0;
}
FlacDecoder::~FlacDecoder(){if(decoder){FLAC__stream_decoder_finish(decoder);FLAC__stream_decoder_delete(decoder);}}
size_t FlacDecoder::decode(const uint8_t* frame,size_t bytes,float* out,size_t capacity,bool reset){
    if(reset && !FLAC__stream_decoder_flush(decoder))throw std::runtime_error("Falha no reset libFLAC");
    input=frame;length=bytes;cursor=0;frames=0;error.clear();
    if(!FLAC__stream_decoder_process_single(decoder) || !error.empty() || frames==0)throw std::runtime_error("Frame libFLAC inválido: "+error);
    if(capacity<frames*channels)throw std::runtime_error("PCM excedeu o buffer");
    std::memcpy(out,pcm.data(),frames*channels*sizeof(float));return frames*channels;
}
}
