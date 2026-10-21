#!/usr/bin/env python3
"""Only for the disposable CI emulator: installs/removes the experimental app."""
import json
from pathlib import Path
import subprocess
import sys
import time

OFFICIAL='com.interbus.ondaplayer'
LAB='com.interbus.ondaapi'
def adb(*args,check=True):
    return subprocess.run(['adb',*args],text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,check=check)
def marker(package,value):
    adb('shell','run-as',package,'mkdir','-p','files')
    # All values are fixed test literals; no user content or credentials.
    adb('shell','run-as',package,'sh','-c',f'"echo {value} > files/onda-parallel-marker"')
def read(package):
    return adb('shell','run-as',package,'cat','files/onda-parallel-marker').stdout.strip()
def launch(package):
    adb('shell','am','start','-W','-n',package+'/com.interbus.ondaplayer.MainActivity')
    time.sleep(2)
    assert adb('shell','pidof',package,check=False).stdout.strip(),package+' did not stay alive'

official_apk,lab_apk=sys.argv[1:3]
adb('install','-r',official_apk)
marker(OFFICIAL,'official-preserved')
adb('install','-r',lab_apk)
marker(LAB,'laboratory-only')
packages=adb('shell','pm','list','packages','com.interbus.').stdout.splitlines()
assert 'package:'+OFFICIAL in packages and 'package:'+LAB in packages
assert read(OFFICIAL)=='official-preserved' and read(LAB)=='laboratory-only'
cross=adb('shell','run-as',LAB,'cat','/data/user/0/'+OFFICIAL+'/files/onda-parallel-marker',check=False)
assert cross.returncode!=0,'Experimental sandbox could read the official private file'
launch(OFFICIAL)
launch(LAB)
adb('shell','am','force-stop',LAB)
launch(LAB)
assert read(OFFICIAL)=='official-preserved' and read(LAB)=='laboratory-only'
adb('install','-r',lab_apk)
assert read(OFFICIAL)=='official-preserved' and read(LAB)=='laboratory-only'
adb('uninstall',LAB)
assert read(OFFICIAL)=='official-preserved'
assert adb('shell','pm','path',OFFICIAL).stdout.strip()
adb('install',lab_apk)
launch(LAB)
assert read(OFFICIAL)=='official-preserved'
report={'status':'passed','android_api':adb('shell','getprop','ro.build.version.sdk').stdout.strip(),'official_package':OFFICIAL,'experimental_package':LAB,'checks':['simultaneous install','separate data','cross-sandbox denied','launch both','restart laboratory','reinstall laboratory preserves both markers','uninstall laboratory preserves official','fresh laboratory install preserves official']}
output=Path('build/parallel-install-smoke.json');output.parent.mkdir(parents=True,exist_ok=True)
output.write_text(json.dumps(report,indent=2)+'\n')
print(output.read_text())
