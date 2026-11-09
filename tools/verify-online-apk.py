"""Verify the Online build package, signer and link-parser tests."""
import hashlib
import os
from pathlib import Path
import re
import subprocess
import sys
import zipfile
import xml.etree.ElementTree as ET

apk = Path(sys.argv[1])
sdk = Path(os.environ["ANDROID_HOME"])
build_tools = max((sdk / "build-tools").iterdir(),
                  key=lambda path: tuple(map(int, re.findall(r"\d+", path.name))))
cert = subprocess.check_output([str(build_tools / "apksigner"), "verify", "--print-certs", str(apk)], text=True)
expected = "03b150ca08f99f2e61776ce7bb74737bfd63f51872f99eb68312a696a09ce8d0"
assert f"certificate SHA-256 digest: {expected}" in cert, "Onda signer changed"
badging = subprocess.check_output([str(build_tools / "aapt"), "dump", "badging", str(apk)], text=True)
assert "name='com.interbus.ondaplayer.online' versionCode='2' versionName='0.2.0-catalog'" in badging, badging
assert "launchable-activity: name='com.interbus.ondaplayer.online.OnlineActivity'" in badging, badging
assert "uses-permission: name='android.permission.INTERNET'" in badging, badging
with zipfile.ZipFile(apk) as package:
    for license_name in ("InnerTubeX-GPL-3.0.txt", "QuackJS-GPL-3.0.txt", "sources.txt"):
        assert f"assets/licenses/{license_name}" in package.namelist(), license_name
report = Path("app/build/test-results/testDebugUnitTest/TEST-com.interbus.ondaplayer.online.YouTubeSelectionTest.xml")
tests = ET.parse(report).getroot().attrib
assert int(tests["tests"]) == 4 and all(int(tests[key]) == 0 for key in ("failures", "errors", "skipped")), tests
apk.with_suffix(".sha256").write_text(f"{hashlib.sha256(apk.read_bytes()).hexdigest()}  {apk.name}\n")
apk.with_suffix(".certificate.txt").write_text(cert)
print(f"Verified {apk.name} and {tests['tests']} link parser tests")
