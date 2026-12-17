// Teste no host. Sem JNI, dispositivo ou arquivos de áudio externos.
#include "../engine/Engine.h"
#include <cassert>
#include <cstdio>
#include <vector>
#include <unistd.h>

int main() {
    auto* f = tmpfile();
    assert(f);
    constexpr int frames = 19013;
    auto word = [&](unsigned v, int bytes) {
        for (int i=0;i<bytes;i++) fputc((v>>(8*i))&255,f);
    };
    fwrite("RIFF",1,4,f); word(36+frames*4,4); fwrite("WAVEfmt ",1,8,f);
    word(16,4); word(1,2); word(2,2); word(44100,4); word(44100*4,4);
    word(4,2); word(16,2); fwrite("data",1,4,f); word(frames*4,4);
    auto value = [](int i){return int16_t(197u * i + 43);};
    for(int i=0;i<2*frames;i++) word(uint16_t(value(i)),2);
    fflush(f);
    pm::Engine e;
    auto info = e.openPull(fileno(f));
    assert(info && info->channels==2 && info->sampleRate==44100 && info->totalFrames==frames);
    fclose(f); // o motor precisa ter duplicado o fd
    std::vector<float> buf(8192);
    for(int start : {0, 18999, 1024, 9033, 0}) {
        assert(e.seekPull(start));
        int pos=start;
        while(pos<frames) {
            int n=e.readPull(buf.data(),pos%2?4096:713);
            assert(n>0 && pos+n<=frames);
            for(int i=0;i<2*n;i++) assert(buf[i]==value(pos*2+i)/32768.f);
            pos+=n;
        }
        assert(e.readPull(buf.data(),1)==0);
    }
    puts("Lume pull: PCM, fd, seek, ring and EOF OK");
}
