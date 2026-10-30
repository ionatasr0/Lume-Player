#!/usr/bin/env python3
"""Build and verify the signed Media3 APK through the pinned Gradle wrapper."""
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import sys
import urllib.request
import xml.etree.ElementTree as ET
import zipfile

ROOT=Path(__file__).resolve().parent
SDK=Path(os.environ.get('ONDA_ANDROID_SDK',ROOT/'.toolchain'))
JAVA=shutil.which('java')
KEYTOOL=shutil.which('keytool')
if not JAVA or not KEYTOOL:
    sys.exit('Instale Java 17+ (JDK), com java e keytool no PATH.')

def run(*args):
    subprocess.run([str(a) for a in args],cwd=ROOT,check=True)

def package(path):
    parts=path.split(';')
    target=SDK.joinpath(*parts)
    probe=target/('android.jar' if parts[0]=='platforms' else 'lib/apksigner.jar')
    if probe.exists():return target
    print('Baixando SDK:',path,flush=True)
    xml=ET.fromstring(urllib.request.urlopen('https://dl.google.com/android/repository/repository2-3.xml',timeout=90).read())
    host={'linux':'linux','darwin':'macosx','win32':'windows'}[sys.platform]
    for entry in xml.iter('remotePackage'):
        if entry.attrib.get('path')!=path:continue
        for archive in entry.findall('./archives/archive'):
            if archive.findtext('host-os') not in (None,host):continue
            url=archive.findtext('./complete/url')
            checksum=archive.find('./complete/checksum')
            target.mkdir(parents=True,exist_ok=True)
            temporary=SDK/Path(url).name
            urllib.request.urlretrieve('https://dl.google.com/android/repository/'+url,temporary)
            if checksum is not None:
                algorithm=checksum.attrib.get('type','sha1')
                digest=hashlib.new(algorithm,temporary.read_bytes()).hexdigest()
                if digest.lower()!=checksum.text.strip().lower():raise RuntimeError('SDK: checksum inválido')
            with zipfile.ZipFile(temporary) as z:
                for member in z.infolist():
                    components=Path(member.filename).parts
                    if len(components)<2:continue
                    dest=target.joinpath(*components[1:])
                    if member.is_dir():dest.mkdir(parents=True,exist_ok=True);continue
                    dest.parent.mkdir(parents=True,exist_ok=True);dest.write_bytes(z.read(member))
                    mode=member.external_attr>>16
                    if mode and sys.platform!='win32':dest.chmod(mode)
            temporary.unlink()
            return target
    raise RuntimeError('SDK indisponível: '+path)

# Media3 is packaged by Android Gradle Plugin; the old javac/D8-only path cannot
# resolve AAR resources, manifests or transitive AndroidX dependencies.
configured=os.environ.get('ONDA_ANDROID_SDK') or os.environ.get('ANDROID_SDK_ROOT') or os.environ.get('ANDROID_HOME')
if configured:SDK=Path(configured)
platform=package('platforms;android-36')
tools=package('build-tools;36.0.0')
os.environ['ANDROID_HOME']=str(SDK.resolve())
wrapper=ROOT/('gradlew.bat' if sys.platform=='win32' else 'gradlew')
if sys.platform!='win32':wrapper.chmod(wrapper.stat().st_mode|0o111)
# Build the independent Labs variant; Gradle tasks must include the flavor name.
run(wrapper,'--no-daemon','--continue',':app:assembleLabsDebug',':app:testLabsDebugUnitTest',':app:testStandardDebugUnitTest',':app:lintLabsDebug')
built=ROOT/'app/build/outputs/apk/labs/debug/app-labs-debug.apk'
if not built.is_file():raise RuntimeError('Gradle did not generate the Labs debug APK')
def manifest_dump(apk):
    return subprocess.check_output([str(tools/('aapt2.exe' if sys.platform=='win32' else 'aapt2')),
        'dump','xmltree','--file','AndroidManifest.xml',str(apk)],text=True)
debug_manifest=manifest_dump(built)
if 'com.interbus.ondaplayer.labs' not in debug_manifest:
    raise RuntimeError('Labs application ID missing from manifest')
if 'OndaDeviceInfoActivity' not in debug_manifest:
    raise RuntimeError('Native device information Activity missing from Labs APK')
print('Labs variant verified: separate Android application ID.')
out=ROOT/'Onda-Player-Labs-1.0.3.apk'
shutil.copyfile(built,out)
run(JAVA,'-jar',tools/'lib/apksigner.jar','verify','--verbose',out)
run(tools/('zipalign.exe' if sys.platform=='win32' else 'zipalign'),'-c','4',out)
digest=hashlib.sha256(out.read_bytes()).hexdigest()
(ROOT/'SHA256SUMS.txt').write_text(digest+'  '+out.name+'\n',encoding='utf-8')
print('APK:',out,'\nSHA-256:',digest)


