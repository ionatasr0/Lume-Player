#!/usr/bin/env python3
"""Build the test APK with Google's SDK and Java 17+, without Gradle dependencies."""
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

platform=package('platforms;android-36')
tools=package('build-tools;36.0.0')
build=ROOT/'build'
if build.exists():shutil.rmtree(build)
for directory in ['compiled','generated','classes','dex']:(build/directory).mkdir(parents=True)
source=ROOT/'app/src/main'
manifest=build/'AndroidManifest.xml'
manifest.write_text((source/'AndroidManifest.xml').read_text(encoding='utf-8').replace('<manifest ', '<manifest package="com.interbus.ondaplayer" ',1),encoding='utf-8')
suffix='.exe' if sys.platform=='win32' else ''
run(tools/('aapt2'+suffix),'compile','--dir',source/'res','-o',build/'compiled')
compiled=sorted((build/'compiled').glob('*.flat'))
run(tools/('aapt2'+suffix),'link','-o',build/'resources.apk','-I',platform/'android.jar','--manifest',manifest,'--java',build/'generated','--auto-add-overlay',*compiled)
java_sources=sorted((source/'java').rglob('*.java'))+sorted((build/'generated').rglob('*.java'))
run(JAVA,'-m','jdk.compiler/com.sun.tools.javac.Main','--release','8','-encoding','UTF-8','-classpath',platform/'android.jar','-d',build/'classes',*java_sources)
with zipfile.ZipFile(build/'classes.jar','w') as z:
    for f in sorted((build/'classes').rglob('*.class')):z.write(f,f.relative_to(build/'classes'))
run(JAVA,'-cp',tools/'lib/d8.jar','com.android.tools.r8.D8','--lib',platform/'android.jar','--min-api','26','--output',build/'dex',build/'classes.jar')
shutil.copy(build/'resources.apk',build/'unsigned.apk')
with zipfile.ZipFile(build/'unsigned.apk','a',compression=zipfile.ZIP_STORED) as z:
    for f in sorted((build/'dex').glob('*.dex')):z.write(f,f.name)
    for f in sorted((source/'assets').rglob('*')):
        if f.is_file():z.write(f,'assets/'+f.relative_to(source/'assets').as_posix())
run(tools/('zipalign'+suffix),'-f','-p','4',build/'unsigned.apk',build/'aligned.apk')
key=ROOT/'signing/onda-test.keystore'
key.parent.mkdir(exist_ok=True)
if not key.exists():
    run(KEYTOOL,'-genkeypair','-keystore',key,'-storepass','android','-keypass','android','-alias','androiddebugkey','-dname','CN=Onda Player Test, O=InterBus, C=BR','-keyalg','RSA','-keysize','2048','-validity','10000','-storetype','JKS')
out=ROOT/'Onda-Player-0.14.2.1-alpha.apk'
run(JAVA,'-jar',tools/'lib/apksigner.jar','sign','--ks',key,'--ks-key-alias','androiddebugkey','--ks-pass','pass:android','--key-pass','pass:android','--out',out,build/'aligned.apk')
run(JAVA,'-jar',tools/'lib/apksigner.jar','verify','--verbose',out)
run(tools/('zipalign'+suffix),'-c','4',out)
digest=hashlib.sha256(out.read_bytes()).hexdigest()
(ROOT/'SHA256SUMS.txt').write_text(digest+'  '+out.name+'\n',encoding='utf-8')
print('APK:',out,'\nSHA-256:',digest)
