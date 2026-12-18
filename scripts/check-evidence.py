"""Require real scenario evidence and reject individual corruptions without changing the files."""
import json
from pathlib import Path
import subprocess
import sys

root = Path(__file__).resolve().parents[1]
directory = Path(sys.argv[1]) if len(sys.argv) > 1 else root / "integration-tests/target/eventguard"
reports = [json.loads(path.read_text()) for path in sorted(directory.glob("*.json"))]


def check(expected, label):
    result = subprocess.run(["jq", "-e", "-f", str(root / ".github/check-reports.jq")],
                            input=json.dumps(reports), text=True, capture_output=True, timeout=15)
    if result.returncode != int(not expected) or result.stdout.strip() != str(expected).lower():
        raise SystemExit(f"Unexpected evidence check for {label}: {result.returncode} {result.stderr}")


check(True, "original reports")
images = dict(line.split() for line in (root / "docs/alpha/images.txt").read_text().splitlines())
if any(report.get("kafkaImage") != images["kafka"] for report in reports):
    raise SystemExit("Unexpected Kafka image in scenario evidence")
trial = next(r for r in reports if r["mode"] == "AUTO")
evidence = trial["evidence"]
mutations = [
    (evidence["checkpoint"], "attempt", None),
    (evidence["replay"], "instance", ""),
    (evidence, "checks", {"test": "false"}),
    (evidence["checkpoint"], "observed", None),
    (evidence["death"], "oomKilled", True),
    (evidence["replay"], "record", "unrelated/0/0/key"),
    (trial["offsets"], "recovered", None),
    (evidence, "cleanupFailure", "failed"),
]
for fields, key, corrupt in mutations:
    original = fields[key]
    fields[key] = corrupt
    check(False, key)
    fields[key] = original
print(f"{len(reports)} reports accepted, {len(mutations)} mutations rejected")
