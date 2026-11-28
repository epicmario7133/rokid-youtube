"""Checks that the APK uses no Java methods that the glasses' Android lacks.

The glasses run Android 12 (API 32): the libraries (NewPipeExtractor, Rhino, jsoup) sometimes
use new Java methods that Android only has in later versions, and on the glasses the app stops
with "No static method ..." / "No virtual method ...".

Usage (build-apk.ps1 runs it by itself):
    python -I tools/check_api.py <apk> <sdk> [api]

Exits with 1 if it finds problems. Android calls (android.*) are not checked: Media3 guards
them with version checks. To fix a method it finds: add it to app/build.gradle.kts (class
AndroidCompat) and to app/src/main/java/it/rokidyoutube/compat/Compat.java.
"""
import glob
import os
import re
import subprocess
import sys
import tempfile
import zipfile
import xml.etree.ElementTree as ET

apk, sdk = sys.argv[1], sys.argv[2]
api = float(sys.argv[3]) if len(sys.argv) > 3 else 31

# Used only after a version check, or never used on the glasses.
ALLOWED = (
    "java/lang/Thread.threadId",          # Media3: only if SDK_INT >= 36
    "java/util/concurrent/Flow",          # desugaring library (j$)
    "java/beans/", "javax/script/", "javax/annotation/",  # Rhino/findbugs: unused parts
    "sun/misc/",                          # Guava/protobuf: looked up at runtime, with a fallback
)


def newest(path, pattern):
    files = sorted(glob.glob(os.path.join(sdk, path, pattern)))
    return files[-1] if files else None


xml_path = newest("platforms", os.path.join("*", "data", "api-versions.xml"))
dexdump = newest("build-tools", os.path.join("*", "dexdump.exe")) or newest("build-tools", os.path.join("*", "dexdump"))
if not xml_path or not dexdump:
    print("  (API check skipped: api-versions.xml or dexdump missing from the SDK)")
    sys.exit(0)


def num(v, default):
    return float(v) if v else default


classes = {}
for c in ET.parse(xml_path).getroot().iter("class"):
    since = num(c.get("since"), 1)
    methods, supers = {}, []
    for ch in c:
        if ch.tag == "method":
            methods[ch.get("name")] = num(ch.get("since"), since)
        elif ch.tag in ("extends", "implements"):
            supers.append(ch.get("name"))
    classes[c.get("name")] = (since, methods, supers)


def method_since(cls, sig, seen):
    if cls in seen or cls not in classes:
        return None
    seen.add(cls)
    since, methods, supers = classes[cls]
    if sig in methods:
        return max(since, methods[sig])
    found = [r for r in (method_since(s, sig, seen) for s in supers) if r is not None]
    return min(found) if found else None


ref = re.compile(r"invoke-\w+(?:/range)? \{[^}]*\}, L([\w/$]+);\.([\w<>$]+):(\([^)]*\)\S+)")
problems = {}
tmp = tempfile.mkdtemp()
with zipfile.ZipFile(apk) as z:
    for d in [n for n in z.namelist() if re.match(r"classes\d*\.dex$", n)]:
        z.extract(d, tmp)
        out = subprocess.run([dexdump, "-d", os.path.join(tmp, d)], capture_output=True, text=True, errors="replace").stdout
        for m in ref.finditer(out):
            target, name, sig = m.groups()
            if not target.startswith(("java/", "javax/")):
                continue
            key = f"{target}.{name}"
            if key.startswith(ALLOWED) or target.startswith(ALLOWED):
                continue
            s = method_since(target, name + sig, set())
            if s is None:
                s = classes.get(target, (None,))[0]
            if s is None or s > api:
                problems[f"{key}{sig}"] = s

if problems:
    print(f"  WARNING: the APK uses methods that Android API {api:g} lacks (on the glasses the app would stop):")
    for k, s in sorted(problems.items()):
        print(f"    - {k}  (from API {s:g})" if s else f"    - {k}  (does not exist on Android)")
    sys.exit(1)
print(f"  API check: no Java methods beyond Android API {api:g}.")
