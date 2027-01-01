#!/bin/bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
MODL_PATH="${1:-$REPO_ROOT/mqtt-sparkplug-module/build/MQTT-SparkplugB-Publisher.unsigned.modl}"

if [ ! -f "$MODL_PATH" ]; then
  echo "Missing modl: $MODL_PATH"
  exit 1
fi

python3 - "$MODL_PATH" <<'PY'
import io
import sys
import zipfile
from xml.etree import ElementTree

modl_path = sys.argv[1]
with zipfile.ZipFile(modl_path) as z:
    if "module.xml" not in z.namelist():
        print("module.xml not found")
        sys.exit(2)
    descriptor = ElementTree.fromstring(z.read("module.xml"))
    jars = sorted(name for name in z.namelist() if name.endswith(".jar"))
    if jars != sorted(entry.text for entry in descriptor.iter("jar")):
        sys.exit("Sparkplug archive and module.xml must list the same JARs")
    if any(name.startswith(("logback-", "slf4j-")) for name in jars):
        sys.exit("Ignition supplies logging. Remove logging JARs from the module.")
    for library, minimum in (("jackson-core", (2, 18, 13)), ("jackson-databind", (2, 18, 13)),
                             ("jackson-annotations", (2, 18, 13)), ("commons-lang3", (3, 18, 0))):
        versions = [name[len(library) + 1:-4] for name in jars if name.startswith(library + "-")]
        if len(versions) != 1 or tuple(map(int, versions[0].split("."))) < minimum:
            sys.exit(f"Expected one patched {library} JAR, found {versions}")
    print("Sparkplug module dependencies verified")
    jar_name = None
    for name in z.namelist():
        if name.startswith("mqtt-sparkplug-gateway") and name.endswith(".jar"):
            jar_name = name
            break
    if not jar_name:
        print("sparkplug gateway jar not found")
        sys.exit(3)
    jar_bytes = z.read(jar_name)
    with zipfile.ZipFile(io.BytesIO(jar_bytes)) as jar:
        if "mounted/sparkplug-config.js" not in jar.namelist():
            print("sparkplug-config.js missing in gateway jar")
            sys.exit(4)
    print("sparkplug-config.js found in gateway jar")
PY
