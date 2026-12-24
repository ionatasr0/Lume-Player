cmake_minimum_required(VERSION 3.22.1)
project(lume LANGUAGES CXX)
file(GLOB CODECS CONFIGURE_DEPENDS decoders/*.cpp decoders/opus/*.cpp)
add_library(lume SHARED LumeBridge.cpp engine/Engine.cpp engine/DecoderFactory.cpp
    engine/Resampler.cpp dsp/Mdct.cpp ${CODECS}
    OutputBridge.cpp output/AAudioOut.cpp)
target_compile_features(lume PRIVATE cxx_std_17)
target_compile_options(lume PRIVATE -O3 -fvisibility=hidden)
target_link_options(lume PRIVATE -Wl,-z,max-page-size=16384)
# Saída de áudio (AAudio, do Android 8.0 em diante) e log.
target_link_libraries(lume PRIVATE aaudio log)
