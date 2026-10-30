#!/usr/bin/env python3
"""Compile the actual JNI library, then verify lossless PCM on a real JDK (Linux/macOS)."""
import concurrent.futures
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import urllib.request

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT))
from tools.bounded_process import run_command

BUILD = Path(os.environ.get('ONDA_FLAC_JNI_BUILD', ROOT / '.toolchain/flac-jni'))
BUILD.mkdir(parents=True, exist_ok=True)
DEPENDENCIES = [
    ('org/jetbrains/kotlin', 'kotlin-compiler-embeddable', '2.2.21', '9588fa696ac5507af764fd5660df6894185e12704ec1bc3f5cb772af4987f295'),
    ('org/jetbrains/kotlin', 'kotlin-stdlib', '2.2.21', '6558a3d233da56a20934b32159f9db5f86ed5816ef098f78a2c223dc6abb79dd'),
    ('org/jetbrains/kotlin', 'kotlin-script-runtime', '2.2.21', '2b1519b427b514d1536c1b425674b03fe914af637924028e9959c6625442df51'),
    ('org/jetbrains/kotlin', 'kotlin-reflect', '1.6.10', '3277ac102ae17aad10a55abec75ff5696c8d109790396434b496e75087854203'),
    ('org/jetbrains/kotlin', 'kotlin-daemon-embeddable', '2.2.21', '91c0673c22e44b054ae0314d323860ebe1f3aff3f0ebc74fff82c4733dde09be'),
    ('org/jetbrains/kotlinx', 'kotlinx-coroutines-core-jvm', '1.8.0', '9860906a1937490bf5f3b06d2f0e10ef451e65b95b269f22daf68a3d1f5065c5'),
    ('org/jetbrains', 'annotations', '13.0', 'ace2a10dc8e2d5fd34925ecac03e4988b2c0f851650c94b8cef49ba1bd111478'),
    ('junit', 'junit', '4.13.2', '8e495b634469d64fb8acfa3495a065cbacc8a0fff55ce1e31007be4c16dc57d3'),
    ('org/hamcrest', 'hamcrest-core', '1.3', '66fdef91e9739348df7a096aa384a5685f4e875584cce89386a7a47251c4d8e9'),
]

def run(*args, phase, timeout_s=120, capture=False):
    return run_command(args, cwd=ROOT, timeout_s=timeout_s, phase=phase, capture=capture,
                       record_path=BUILD / 'native-validation.jsonl')

def dependency(item):
    group, name, version, digest = item
    dest = ROOT / '.toolchain/flac-jni-maven' / f'{name}-{version}.jar'
    dest.parent.mkdir(parents=True, exist_ok=True)
    if not dest.is_file() or hashlib.sha256(dest.read_bytes()).hexdigest() != digest:
        temporary = dest.with_suffix('.download')
        with urllib.request.urlopen(f'https://repo.maven.apache.org/maven2/{group}/{name}/{version}/{name}-{version}.jar', timeout=30) as source, temporary.open('wb') as target:
            shutil.copyfileobj(source, target)
        if hashlib.sha256(temporary.read_bytes()).hexdigest() != digest:
            temporary.unlink()
            raise RuntimeError(f'Checksum mismatch: {name}')
        temporary.replace(dest)
    return dest

def main():
    for tool in ('java', 'cmake', 'ffmpeg', 'ffprobe'):
        if not shutil.which(tool):
            raise RuntimeError(f'Install {tool} before running native tests')
    if not os.environ.get('JAVA_HOME'):
        raise RuntimeError('Set JAVA_HOME to a JDK with include/jni.h')
    run(sys.executable, '-m', 'unittest', 'discover', '-s', 'tests/python', '-p', 'test_bounded_process.py',
        phase='watchdog-self-tests', timeout_s=15)
    run('cmake', '-S', ROOT / 'onda-flac-native/src/main/cpp', '-B', BUILD, '-DCMAKE_BUILD_TYPE=Release', phase='configure-jni', timeout_s=180)
    run('cmake', '--build', BUILD, '--target', 'onda_flac_jni', '-j', min(os.cpu_count() or 2, 4), phase='compile-jni', timeout_s=180)
    fixtures = BUILD / 'fixtures'
    fixtures.mkdir(exist_ok=True)
    for name, bits in [('flac-16-44100', 16), ('flac-24-48000', 24), ('flac-24-96000', 24)]:
        shutil.copyfile(ROOT / 'tests/fixtures/flac' / f'{name}.flac', fixtures / f'{name}.flac')
        run('ffmpeg', '-v', 'error', '-y', '-i', fixtures / f'{name}.flac',
            '-f', f's{bits}le', '-acodec', f'pcm_s{bits}le', fixtures / f'{name}.pcm', phase='reference-pcm-' + name, timeout_s=30)
    for name, bits, channels in [('edge16mono', 16, 1), ('edge16stereo', 16, 2),
                                 ('edge24stereo', 24, 2), ('edge24six', 24, 6), ('edge24eight', 24, 8)]:
        limit = 1 << (bits - 1)
        values = [-limit, limit-1, -1, 0, 1, 127, -128, 129, -32767, 32767]
        raw = b''.join(((values[i % len(values)] if i < 100 else
                        ((i * 104729 + 13) % (2 * limit)) - limit) & ((1 << bits) - 1))
                      .to_bytes(bits // 8, 'little') for i in range(10007 * channels))
        (fixtures / f'{name}.pcm').write_bytes(raw)
        run('ffmpeg', '-v', 'error', '-y', '-f', f's{bits}le', '-ar', '48000', '-ac', channels,
            '-i', fixtures / f'{name}.pcm', '-c:a', 'flac', '-sample_fmt',
            's16' if bits == 16 else 's32', fixtures / f'{name}.flac', phase='edge-fixture-' + name, timeout_s=30)
    for source_file in fixtures.glob('*.flac'):
        payload = run('ffprobe', '-v', 'error', '-show_packets', '-show_entries',
            'packet=pos,size,pts', '-of', 'json', source_file, phase='packet-boundaries-' + source_file.stem,
            timeout_s=30, capture=True).stdout
        packets = json.loads(payload)['packets']
        source_file.with_suffix('.frames').write_text(''.join(
            f"{p['pos']},{p['size']},{p['pts']}\n" for p in packets))
    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
        jars = list(pool.map(dependency, DEPENDENCIES))
    cp = os.pathsep.join(map(str, jars))
    classes = BUILD / 'test-classes'
    source = ROOT / 'app/src/labs/java/com/interbus/ondaplayer'
    sources = [source / name for name in ('OndaFlacStreamInfo.kt', 'OndaFlacEngine.kt', 'OndaFlacDecoder.kt', 'OndaFlacFrameDecoder.kt')]
    sources += [ROOT / 'app/src/testLabs/java/com/interbus/ondaplayer' / f'{name}.kt' for name in ('OndaFlacStreamInfoTest', 'OndaFlacEngineTest', 'OndaFlacDecoderTest')]
    sources += [ROOT / 'tests/flac-jni' / f'{name}.kt' for name in ('OndaFlacNativeTest', 'OndaFlacFrameNativeTest')]
    run('java', '-cp', cp, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
        '-jvm-target', '1.8', '-classpath', cp, '-d', classes, *sources, phase='compile-native-tests', timeout_s=120)
    run('java', '-Xcheck:jni', f'-Djava.library.path={BUILD}', f'-Donda.projectDir={ROOT}',
        f'-Donda.jni.fixtures={fixtures}', '-cp', str(classes) + os.pathsep + cp,
        'org.junit.runner.JUnitCore', 'com.interbus.ondaplayer.OndaFlacStreamInfoTest',
        'com.interbus.ondaplayer.OndaFlacEngineTest', 'com.interbus.ondaplayer.OndaFlacDecoderTest',
        'com.interbus.ondaplayer.OndaFlacNativeTest', 'com.interbus.ondaplayer.OndaFlacFrameNativeTest', phase='jni-pcm-regression', timeout_s=120)

if __name__ == '__main__':
    main()
