"""Verify recovery package identity/signature and write reproducible provenance."""
from pathlib import Path
import hashlib
import json
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile

apk = Path(sys.argv[1])
sdk = Path(os.environ['ANDROID_HOME'])
build_tools = max((sdk / 'build-tools').iterdir(),
                  key=lambda p: tuple(int(n) for n in re.findall(r'\d+', p.name)))
cert = subprocess.check_output([str(build_tools / 'apksigner'), 'verify', '--print-certs', str(apk)], text=True)
expected_cert = '03b150ca08f99f2e61776ce7bb74737bfd63f51872f99eb68312a696a09ce8d0'
assert f'certificate SHA-256 digest: {expected_cert}' in cert, 'Recovery signing certificate changed'
badging = subprocess.check_output([str(build_tools / 'aapt'), 'dump', 'badging', str(apk)], text=True)
assert "name='com.interbus.ondaplayer' versionCode='63' versionName='2.0.11-build42-flac-jni'" in badging
with zipfile.ZipFile(apk) as package:
    libraries = [name for name in package.namelist() if name.endswith('.so')]
    expected_abis = ('arm64-v8a', 'armeabi-v7a', 'x86', 'x86_64')
    expected_jni = {f'lib/{abi}/libonda_flac_jni.so' for abi in expected_abis}
    assert expected_jni.issubset(libraries), libraries
    assert all(name in expected_jni or Path(name).name == 'libandroidx.graphics.path.so'
               for name in libraries), libraries
    assert 'assets/licenses/libFLAC.txt' in package.namelist(), 'libFLAC license missing'

counts = {key: 0 for key in ('tests', 'failures', 'errors', 'skipped')}
reports = list(Path('app/build/test-results/testDebugUnitTest').glob('TEST-*.xml'))
assert reports, 'JUnit reports missing'
for report in reports:
    root = ET.parse(report).getroot()
    for key in counts:
        counts[key] += int(root.attrib.get(key, 0))
assert counts['tests'] >= 131 and all(counts[key] == 0 for key in ('failures', 'errors', 'skipped')), counts
subprocess.run(['git', 'diff', '--quiet', 'HEAD', '--'], check=True)
sha = subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip()
base = '6967bdbe473df9f24739d65cf4934b0ec833d005'
subprocess.run(['git', 'merge-base', '--is-ancestor', base, sha], check=True)
subprocess.run(['git','diff','--exit-code',base,sha,'--','app/src/main/kotlin/com/interbus/ondaplayer/engine/FlacFrameDecoder.kt'],check=True)
digest = hashlib.sha256(apk.read_bytes()).hexdigest()
provenance = {
    'commit': sha, 'recovery_base': base,
    'branch': os.environ.get('GITHUB_REF_NAME', subprocess.check_output(['git', 'branch', '--show-current'], text=True).strip()),
    'backend': 'AudioTrackAudioOutputProvider', 'decoder': 'libFLAC JNI / Kotlin FLAC / system MediaCodec',
    'version_code': 63, 'certificate_sha256': expected_cert, 'apk_sha256': digest,
    'original_apk_sha256': 'dfa1188cc7fcfc1ead386656b770fab7e0197ab64e172ec1d09d7f20c4848b35',
    'tests': counts, 'native_libraries': libraries,
    'dsp_donor': json.loads(Path('app/src/test/resources/build42/manifest.json').read_text()),
    'figma_visual_status': 'not part of this focused historical reverb/crossfeed recovery; Resgate V2 remains incomplete',
    'physical_android_tests': 'not executed; see docs/DSP-TRANSPLANT-BUILD42.md',
    'run_url': f"https://github.com/{os.environ.get('GITHUB_REPOSITORY', 'ionatasr0/Onda-Player')}/actions/runs/{os.environ.get('GITHUB_RUN_ID', 'local')}",
}
apk.with_suffix('.provenance.json').write_text(json.dumps(provenance, indent=2) + '\n')
apk.with_suffix('.sha256').write_text(f'{digest}  {apk.name}\n')
apk.with_suffix('.certificate.txt').write_text(cert)
print(json.dumps(provenance, indent=2))
