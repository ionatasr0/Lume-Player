#!/usr/bin/env python3
"""Run the production native scanner on JVM/SQLite; Android provider adapters are test doubles."""
from pathlib import Path
import hashlib,os,subprocess,tempfile,urllib.request
root=Path(__file__).resolve().parents[1]
cache=Path(os.environ.get('ONDA_LIBRARY_TEST_DEPS',root/'.toolchain/library-tests'))
cache.mkdir(parents=True,exist_ok=True)
artifacts=[('json.jar','org/json/json/20240303/json-20240303.jar','3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed'),('sqlite.jar','org/xerial/sqlite-jdbc/3.46.1.0/sqlite-jdbc-3.46.1.0.jar','6dc7464e3803648d3ff18a7359bab6adf079fcd8495b18991f6f5edcb8ac6e3b'),('slf4j.jar','org/slf4j/slf4j-api/2.0.13/slf4j-api-2.0.13.jar','e7c2a48e8515ba1f49fa637d57b4e2f590b3f5bd97407ac699c3aa5efb1204a9'),('slf4j-nop.jar','org/slf4j/slf4j-nop/2.0.13/slf4j-nop-2.0.13.jar','8962a107b4a8bdf80b6c17e470cd3614ad3329643833ff5cf0c60c7dce9deaac')]
for name,url,digest in artifacts:
    target=cache/name
    if not target.exists():urllib.request.urlretrieve('https://repo.maven.apache.org/maven2/'+url,target)
    if hashlib.sha256(target.read_bytes()).hexdigest()!=digest:raise RuntimeError('Test dependency checksum mismatch: '+name)
classpath=os.pathsep.join(str(cache/name) for name,_,_ in artifacts)
with tempfile.TemporaryDirectory(prefix='onda-native-library-') as folder:
    base=Path(folder);classes=base/'classes';classes.mkdir()
    sources=list((root/'tests/native-library').rglob('*.java'))+[root/'app/src/main/java/com/interbus/ondaplayer'/'LibraryEngine.java']
    # Objetivo 2: LibraryScanPolicy virou Kotlin; aqui entra o mesmo código pela ponte Java de teste (oráculo congelado).
    bridge=base/'LibraryScanPolicy.java';bridge.write_text((root/'app/src/test/java/com/interbus/ondaplayer/LibraryScanPolicyOriginal.java').read_text(encoding='utf-8').replace('LibraryScanPolicyOriginal','LibraryScanPolicy'),encoding='utf-8');sources.append(bridge)
    subprocess.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','--release','8','-encoding','UTF-8','-cp',classpath,'-d',str(classes),*[str(p) for p in sources]],check=True)
    subprocess.run(['java','-cp',str(classes)+os.pathsep+classpath,'com.interbus.ondaplayer.LibraryEngineTest',str(base/'data')],check=True)
