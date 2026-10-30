cmake_minimum_required(VERSION 3.22)
project(onda_flac_native LANGUAGES C CXX)

if(POLICY CMP0135)
    cmake_policy(SET CMP0135 NEW)
endif()
include(FetchContent)
# Official release, immutable content hash. This download happens at build time only.
set(BUILD_CXXLIBS OFF CACHE BOOL "" FORCE)
set(BUILD_PROGRAMS OFF CACHE BOOL "" FORCE)
set(BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(BUILD_DOCS OFF CACHE BOOL "" FORCE)
set(BUILD_UTILS OFF CACHE BOOL "" FORCE)
set(INSTALL_MANPAGES OFF CACHE BOOL "" FORCE)
set(INSTALL_PKGCONFIG_MODULES OFF CACHE BOOL "" FORCE)
set(INSTALL_CMAKE_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
set(WITH_OGG OFF CACHE BOOL "" FORCE)
set(WITH_ASM OFF CACHE BOOL "" FORCE)
set(ENABLE_MULTITHREADING OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
# xiph.org first, then the official GitHub release of the same tarball (downloads.xiph.org has failed on CI runners).
# The SHA-256 is checked for whichever URL answers, so the source is byte-identical.
FetchContent_Declare(flac
    URL https://downloads.xiph.org/releases/flac/flac-1.5.0.tar.xz
        https://github.com/xiph/flac/releases/download/1.5.0/flac-1.5.0.tar.xz
    URL_HASH SHA256=f2c1c76592a82ffff8413ba3c4a1299b6c7ab06c734dee03fd88630485c2b920
    TLS_VERIFY TRUE)
# The legacy NDK toolchain reports CMAKE_SYSTEM_VERSION=1 even at API 26.
# libFLAC's pre-24 heuristic can therefore disable a valid Bionic large-file API.
# Check the actual header/linker support and override only that false negative.
if(ANDROID)
    include(CheckSymbolExists)
    check_symbol_exists(fseeko "stdio.h" ONDA_HAVE_FSEEKO)
endif()
FetchContent_MakeAvailable(flac)
if(ANDROID AND ONDA_HAVE_FSEEKO AND NOT HAVE_FSEEKO)
    target_compile_definitions(FLAC PRIVATE HAVE_FSEEKO)
endif()

add_library(onda_flac_jni SHARED onda_flac_jni.cpp onda_flac_frames.cpp)
target_compile_features(onda_flac_jni PRIVATE cxx_std_17)
target_compile_options(onda_flac_jni PRIVATE -Wall -Wextra -Werror -fvisibility=hidden)
target_link_libraries(onda_flac_jni PRIVATE FLAC::FLAC)
# Keep the static upstream archive's symbols private to this JNI library.
if(ANDROID OR CMAKE_SYSTEM_NAME STREQUAL "Linux")
    target_link_options(onda_flac_jni PRIVATE -Wl,--exclude-libs,ALL)
endif()
if(ANDROID)
    target_link_options(onda_flac_jni PRIVATE -Wl,-z,max-page-size=16384)
else()
    # Host tests exercise this same JNI code on a real JVM; no Android stubs in the native path.
    find_path(ONDA_JNI_INCLUDE jni.h HINTS "$ENV{JAVA_HOME}/include" REQUIRED)
    find_path(ONDA_JNI_PLATFORM_INCLUDE jni_md.h HINTS "${ONDA_JNI_INCLUDE}/linux" "${ONDA_JNI_INCLUDE}/darwin" REQUIRED)
    target_include_directories(onda_flac_jni PRIVATE "${ONDA_JNI_INCLUDE}" "${ONDA_JNI_PLATFORM_INCLUDE}")
endif()
