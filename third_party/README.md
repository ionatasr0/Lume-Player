# libFLAC

Official source distribution: https://downloads.xiph.org/releases/flac/flac-1.4.3.tar.xz

Version: 1.4.3. SHA-256: `6c58e69cd22348f441b861092b825e591d0b822e106de6eb0ee4d05d27205b70`.

CMake extracts this local archive and verifies its hash; Android/host builds do not download decoder sources. Only static libFLAC is linked into the JNI library. Programs, examples, C++ wrappers, Ogg support and upstream tests are disabled. libFLAC's BSD license is preserved in the archive and packaged in `assets/third_party/libFLAC-LICENSE.txt`. The archive also contains upstream tools under their respective licenses, which are not shipped as programs in the APK.
