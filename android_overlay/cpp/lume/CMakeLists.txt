cmake_minimum_required(VERSION 3.22.1)
project(onda_lume LANGUAGES CXX)
file(GLOB CODECS CONFIGURE_DEPENDS decoders/*.cpp decoders/opus/*.cpp)
add_library(ondalume SHARED OndaBridge.cpp engine/Engine.cpp engine/DecoderFactory.cpp
    engine/Resampler.cpp dsp/Mdct.cpp ${CODECS}
    OutputBridge.cpp output/AAudioOut.cpp)
target_compile_features(ondalume PRIVATE cxx_std_17)
target_compile_options(ondalume PRIVATE -O3 -fvisibility=hidden)
target_link_options(ondalume PRIVATE -Wl,-z,max-page-size=16384)
# Saída de áudio (AAudio, do Android 8.0 em diante) e log.
target_link_libraries(ondalume PRIVATE aaudio log)
