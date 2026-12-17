"""Validate the 200-trial matrix even when Maven exits unsuccessfully."""
import csv
import hashlib
import json
import math
from collections import Counter
from pathlib import Path
from statistics import median
import sys

root = Path(sys.argv[1])
manifest = (root / "manifest.json").read_bytes()
revision = hashlib.sha256(manifest).hexdigest()
for path, digest in json.loads(manifest).items():
    if hashlib.sha256((root / path).read_bytes()).hexdigest() != digest:
        raise SystemExit(f"Build input changed since freeze: {path}")

def expected(i):
    return ("AUTO_" if i % 2 == 0 else "REFERENCE_") + str(i) + ("_UNSAFE" if i % 20 >= 18 else "_SAFE")

def evidence(r, i):
    e = r["evidence"]
    unsafe = i % 20 >= 18
    first, second, death = e.get("checkpoint") or {}, e.get("replay") or {}, e.get("death") or {}
    record = first.get("record", "").split("/")
    verdict = "INVARIANT_VIOLATION" if unsafe else "PASSED"
    return {
        "experiment": e["experiment"] == "AFTER_COMMIT" and e["secondDelivery"] is None
                      and r["fault"] == "SIGKILL_AFTER_DATABASE_COMMIT",
        "observer": r["observation"] == ("SPRING" if i % 2 == 0 else "EXPLICIT"),
        "checkpoint": len(record) == 4 and record[:3] == [r["scenario"], "0", "0"]
                      and bool(record[3]) and bool(first.get("instance")) and bool(first.get("attempt")),
        "death": death.get("exit") == 137 and death.get("stopped") is True
                 and death.get("oomKilled") is False and death.get("instance") == first.get("instance"),
        "replay": second.get("record") == first.get("record") and bool(second.get("instance"))
                  and second.get("instance") != first.get("instance") and bool(second.get("attempt"))
                  and second.get("attempt") != first.get("attempt"),
        "progress": r["offsets"].get("beforeKill", -1) in (None, 0)
                    and r["offsets"].get("afterKill", -1) in (None, 0) and r["offsets"].get("recovered") == 1,
        "state": e.get("beforeKill") == e.get("afterKill") == {"awards": 1, "total": 7}
                 and e.get("actual") == ({"awards": 2, "total": 14} if unsafe else {"awards": 1, "total": 7}),
        "oracle": r["result"] == e["result"] == verdict and e["checks"] == {"single award": not unsafe},
        "cleanup": r["timeline"] == e["timeline"] and bool(r["timeline"].get("COMPLETE"))
                   and bool(r["timeline"].get("CLEANING")) and e["cleanupFailure"] is None,
    }

reports = [json.loads(p.read_text()) for p in sorted((root / "integration-tests/target/eventguard").glob("*.json"))]
by_mode = {r["mode"]: r for r in reports}
if len(by_mode) != len(reports) or len(set(r["scenario"] for r in reports)) != len(reports):
    raise SystemExit("Repeated trial name or scenario ID")
if set(by_mode) - {expected(i) for i in range(200)}:
    raise SystemExit("Unexpected scenarios in stress run")

# Record keys repeat on replay, but must be fresh for each trial. Both
# deliveries must use fresh containers and attempts across the entire matrix.
def identities(r):
    for stage in ("checkpoint", "replay"):
        hit = r["evidence"].get(stage) or {}
        for field in ("instance", "attempt"):
            if hit.get(field):
                yield field, hit[field]
        if stage == "checkpoint" and hit.get("record"):
            yield "key", hit["record"].split("/")[-1]

counts = Counter(identity for r in reports for identity in identities(r))
print("sha256", revision)
rows = []
for i in range(200):
    mode = expected(i)
    r = by_mode.get(mode)
    if not r:
        rows.append([mode, "", "MISSING", "", "", "missing"])
        continue
    checks = evidence(r, i)
    checks["isolation"] = all(counts[identity] == 1 for identity in identities(r))
    e = r["evidence"]
    rows.append([mode, r["scenario"], r["result"], e["elapsedMillis"], e["recoveryMillis"],
                 ",".join(k for k, v in checks.items() if not v)])
with (root / "trials.csv").open("w", newline="") as f:
    writer = csv.writer(f, lineterminator="\n")
    writer.writerow(["mode", "scenario", "result", "elapsed_ms", "recovery_ms", "invalid_evidence"])
    writer.writerows(rows)
for offset, label in enumerate(["automatic", "explicit"]):
    subset = rows[offset::2]
    print(label, dict(Counter(r[2] for r in subset)), "invalid or missing", sum(bool(r[-1]) for r in subset))
    print("evidence", dict(Counter(k for i in range(offset, 200, 2) if expected(i) in by_mode
                                   for k, v in evidence(by_mode[expected(i)], i).items() if v)))
    for idx, metric in [(3, "elapsed"), (4, "recovery")]:
        values = sorted(r[idx] for r in subset if not r[-1])
        if values:
            print(metric, len(values), "median ms", median(values), "p95 ms", values[math.ceil(len(values)*.95)-1])
if any(row[-1] for row in rows):
    sys.exit(1)
