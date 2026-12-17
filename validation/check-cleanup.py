"""Opt-in abrupt-exit control for a dedicated, offline Linux worker. Run from the checkout root."""
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import time

if sys.platform != "linux" or len(sys.argv) != 2:
    raise SystemExit("Use python3 validation/check-cleanup.py /path/to/preloaded/maven-cache on Linux")
cache = Path(sys.argv[1]).resolve()
with tempfile.TemporaryDirectory() as tmp:
    root = Path(tmp) / "probe"
    ids = Path(tmp) / "ids"
    subprocess.run([sys.executable, "scripts/freeze.py", root], check=True, timeout=30)
    shutil.copy("validation/ReaperProbeIT.java", root / "integration-tests/src/test/java/io/github/eventguard")
    run = subprocess.run(["mvn", "-o", "-B", "-ntp", f"-Dmaven.repo.local={cache}",
                          "-Dit.test=ReaperProbeIT", "-DforkCount=1", "clean", "verify"],
                         cwd=root, env=dict(os.environ, EVENTGUARD_PROBE_IDS=str(ids)),
                         stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, timeout=300)
    if run.returncode != 1 or "Process Exit Code: 23" not in run.stdout or not ids.exists():
        print(run.stdout[-4000:], file=sys.stderr)
        raise SystemExit("Expected an intentional Failsafe fork exit after successful isolation checks")
    resources = list(zip(["container", "network", "container"], ids.read_text().splitlines(), strict=True))
    deadline = time.monotonic() + 60
    for kind, identifier in resources:
        if not re.fullmatch("[0-9a-f]{64}", identifier):
            raise SystemExit("Invalid Docker ID")
        while True:
            check = subprocess.run(["docker", kind, "inspect", "--format", "{{.Id}}", identifier],
                                   timeout=5, capture_output=True, text=True)
            if check.returncode:
                error = check.stderr.lower()
                if identifier not in error or ("no such" not in error and "not found" not in error):
                    raise SystemExit(check.stderr)
                break
            if time.monotonic() >= deadline:
                raise SystemExit(f"Leaked {kind} {identifier}")
            time.sleep(0.25)
    print("Isolation controls passed. Exit 23 confirmed. Owned container, network and reaper absent.")
