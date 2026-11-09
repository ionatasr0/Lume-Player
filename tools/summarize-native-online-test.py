"""Capture fixed diagnostic fields before the emulator/runner is destroyed. Never export raw logcat."""
from pathlib import Path
import json
import re
import subprocess
import xml.etree.ElementTree as ET

result = {"reports": [], "runtime": []}
pattern = re.compile(r"ONDA_ANDROID phase=([A-Za-z0-9_]+) category=([A-Za-z0-9_]+) playerError=(\d+)")
for path in Path("app/build/outputs/androidTest-results/connected").rglob("*.xml"):
    root = ET.parse(path).getroot()
    cases = []
    for case in root.iter("testcase"):
        failures = list(case.iter("failure")) + list(case.iter("error"))
        details = []
        for failure in failures:
            match = pattern.search(failure.attrib.get("message", "") + "\n" + (failure.text or ""))
            details.append({"type": re.sub(r"[^A-Za-z0-9_.$]", "_", failure.attrib.get("type", "unknown"))[:160],
                "phase": match.group(1) if match else None,
                "category": match.group(2) if match else None,
                "playerError": int(match.group(3)) if match else None})
        cases.append({"class": case.attrib.get("classname"), "name": case.attrib.get("name"),
            "skipped": case.find("skipped") is not None, "failures": details})
    result["reports"].append({"file": path.name, "tests": root.attrib.get("tests"), "cases": cases,
        "rootFailures": len(list(root.iter("failure"))) + len(list(root.iter("error")))})
try:
    process = subprocess.run(["adb", "logcat", "-d", "-v", "brief", "-s", "AndroidRuntime:E", "System.out:I", "TestRunner:I", "OndaOnline:I"],
        capture_output=True, text=True, timeout=15, check=False)
    for line in process.stdout.splitlines():
        match = pattern.search(line)
        if match:
            result["runtime"].append({"phase": match.group(1), "category": match.group(2), "playerError": int(match.group(3))})
        elif "ONDA_ANDROID_EVENT " in line:
            event = re.search(r"ONDA_ANDROID_EVENT errorCode=(\d+) index=(-?\d+) causes=([A-Za-z0-9_$|]+) http=(\d+) timeoutOperation=(\d+) streamCategory=([A-Za-z0-9_]+)", line)
            if event:
                result["runtime"].append(dict(zip(("errorCode", "index", "causes", "http", "timeoutOperation", "streamCategory"), event.groups())))
        elif "FATAL EXCEPTION" in line:
            result["runtime"].append({"fatal": True})
        elif "AndroidRuntime" in line:
            error = re.search(r"\b((?:java|android|androidx|com)\.[A-Za-z0-9_.$]*(?:Exception|Error))\b", line)
            if error:
                result["runtime"].append({"exceptionClass": error.group(1)})
except (OSError, subprocess.TimeoutExpired):
    result["logcatAvailable"] = False
Path("onda-native-diagnostics.json").write_text(json.dumps(result, indent=2))
print("ONDA_NATIVE_DIAGNOSTICS " + json.dumps(result))
