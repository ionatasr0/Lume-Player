"""Run the existing sample checks against the actual mixed Java/Kotlin production classes."""
import os
import re
from pathlib import Path
import shutil
import subprocess
import tempfile

root = Path(__file__).resolve().parents[2]
out = Path(tempfile.mkdtemp(prefix="onda-flac-native-"))
classes = [root / "app/build/tmp/kotlin-classes/debug",
           root / "app/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes"]
gradle_home = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle"))
version = re.search(r"id ['\"]org.jetbrains.kotlin.android['\"] version ['\"]([^'\"]+)['\"]", (root / "build.gradle").read_text()).group(1)
stdlibs = sorted(gradle_home.glob(f"caches/modules-2/files-2.1/org.jetbrains.kotlin/kotlin-stdlib/{version}/*/kotlin-stdlib-{version}.jar"))[:1]
if not stdlibs or not all(p.is_dir() for p in classes):
    raise SystemExit("Compile o app com Gradle antes de executar a verificação FLAC.")
classpath = os.pathsep.join(str(p) for p in [*classes, *stdlibs])
try:
    sources = sorted((root / "tests/flac-native/stubs").rglob("*.java"))
    subprocess.run(["javac", "-nowarn", "-cp", classpath, "-d", str(out),
                    *map(str, sources), str(root / "tests/flac-native/FlacNativeCheck.java")], check=True, cwd=root)
    subprocess.run(["java", "-Dstdout.encoding=UTF-8", "-Dfile.encoding=UTF-8", "-cp",
                    str(out) + os.pathsep + classpath, "com.interbus.ondaplayer.FlacNativeCheck",
                    "tests/fixtures/flac"], check=True, cwd=root)
finally:
    shutil.rmtree(out)
