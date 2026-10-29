#!/usr/bin/env python3
"""Verify that the native decoder is packaged in Labs and absent from Standard."""
from pathlib import Path
import zipfile
import struct

root = Path(__file__).resolve().parents[2]
labs = root / 'app/build/outputs/apk/labs/debug/app-labs-debug.apk'
standard = root / 'app/build/outputs/apk/standard/debug/app-standard-debug.apk'
with zipfile.ZipFile(labs) as package:
    names = set(package.namelist())
    for abi in ('arm64-v8a', 'armeabi-v7a', 'x86_64'):
        name = f'lib/{abi}/libonda_flac_jni.so'
        assert name in names, f'JNI library missing for {abi}'
        data = package.read(name)
        assert data[:4] == b'\x7fELF', f'Invalid ELF for {abi}'
        assert struct.unpack_from('<H', data, 18)[0] == {'arm64-v8a': 183, 'armeabi-v7a': 40, 'x86_64': 62}[abi]
        is64 = data[4] == 2
        offset = struct.unpack_from('<Q' if is64 else '<I', data, 32 if is64 else 28)[0]
        stride, count = struct.unpack_from('<HH', data, 54 if is64 else 42)
        headers = [struct.unpack_from('<IIQQQQQQ' if is64 else '<IIIIIIII', data, offset + i * stride)
                   for i in range(count)]
        loads = [header[7] for header in headers if header[0] == 1]
        assert loads and all(alignment >= 16384 for alignment in loads), f'ELF is not 16 KiB aligned: {abi}'

    assert 'assets/licenses/libFLAC-COPYING.Xiph' in names, 'libFLAC attribution missing'
with zipfile.ZipFile(standard) as package:
    assert not any('onda_flac_jni' in name or 'libFLAC' in name for name in package.namelist()), 'Standard contains Labs native decoder'
    for name in package.namelist():
        if name.endswith('.dex'):
            payload = package.read(name)
            for marker in (b'Lcom/interbus/ondaplayer/OndaFlacAudioRenderer;', b'Lcom/interbus/ondaplayer/OndaFlacFrameNative;'):
                assert marker not in payload, 'Standard contains Labs renderer classes'
print('APK isolation verified: JNI/libFLAC + license in Labs, absent from Standard.')
