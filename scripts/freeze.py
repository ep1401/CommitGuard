"""Copy only reactor build inputs into a new directory and emit a source manifest."""
import hashlib
import json
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

dest = Path(sys.argv[1]).resolve()
dest.mkdir(parents=True, exist_ok=False)
files = [Path("pom.xml"), Path("packaging/kafka/Dockerfile"), Path("packaging/kafka/LICENSE.brotli"),
         Path("scripts/build-kafka.sh"), Path("scripts/release-tools.sh"), Path("docs/alpha/images.txt")]
if "LICENSE" in Path("pom.xml").read_text():
    files.append(Path("LICENSE"))
for module in ET.parse("pom.xml").findall(".//{*}modules/{*}module"):
    root = Path(module.text)
    files.append(root / "pom.xml")
    files.extend(f for f in (root / "src").rglob("*") if f.is_file())
manifest = {}
for path in sorted(files):
    data = path.read_bytes()
    target = dest / path
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_bytes(data)
    manifest[str(path)] = hashlib.sha256(data).hexdigest()
encoded = json.dumps(manifest, sort_keys=True, indent=2).encode()
(dest / "manifest.json").write_bytes(encoded)
print(hashlib.sha256(encoded).hexdigest())
