# Onda Space: Resonance Audio (Apache 2.0) + HRTF SADIE + pffft + Eigen (MPL2), tudo vendorizado.
cmake_minimum_required(VERSION 3.22.1)
project(ondaspace C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

set(TP ${CMAKE_CURRENT_SOURCE_DIR}/third_party)
set(RA ${TP}/resonance)

file(GLOB_RECURSE RA_CC ${RA}/resonance_audio/*.cc)
list(FILTER RA_CC EXCLUDE REGEX "_test\\.cc$")

add_library(ondaspace_core STATIC
    ${RA_CC}
    ${RA}/platforms/common/utils.cc
    ${RA}/platforms/common/room_effects_utils.cc
    ${RA}/third_party/SADIE_hrtf_database/generated/hrtf_assets.cc
    ${TP}/pffft/pffft.c
    ${TP}/pffft/pffft_common.c
    onda_space.cc)

target_include_directories(ondaspace_core PUBLIC
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${RA}
    ${RA}/resonance_audio
    ${TP}/pffft
    ${TP}/eigen)

# Eigen só com o código MPL2; nada de partes LGPL.
target_compile_definitions(ondaspace_core PUBLIC EIGEN_MPL2_ONLY)
if (ANDROID)
    target_compile_definitions(ondaspace_core PUBLIC PLATFORM_ANDROID)
endif ()
target_compile_options(ondaspace_core PRIVATE -O3 -Wno-deprecated-declarations -Wno-unused-parameter)

if (ANDROID)
    add_library(ondaspace SHARED onda_space_jni.cc)
    target_link_libraries(ondaspace ondaspace_core log)
    # Páginas de 16 KB (exigência da Play Store a partir de 2026).
    target_link_options(ondaspace PRIVATE "-Wl,-z,max-page-size=16384" "-Wl,-z,common-page-size=16384")
else ()
    # Teste no computador: nível, lados esquerdo/direito, NaN e custo de CPU.
    add_executable(onda_space_test onda_space_test.cc)
    target_link_libraries(onda_space_test ondaspace_core m pthread)
endif ()
