# Reliability stress protocol

Use an isolated Docker host, JDK 21, Maven 3.9 and Python 3. The profile is deliberately opt-in. It runs the same after-commit crash 200 times in sequential JUnit repetitions under a two-hour Failsafe process cap. Do not run it in the ordinary pull request job. Allow roughly an hour locally and monitor disk space. The targeted workload requires Docker and does not depend on application services outside the test network.

## Reproduce on current inputs

Run from the repository root. Use a fresh output directory every time. The source manifest records the reactor POMs and module source trees. Files under target are excluded.

```sh
run=$(mktemp -d)/reactor
python3 scripts/freeze.py "$run"
(cd "$run" && mvn -B -ntp clean verify -Pstress -Dit.test=ReliabilityStress > run.log 2>&1)
python3 scripts/stress-report.py "$run"
```

Keep the Maven exit status, Failsafe XML, log, manifest, individual JSON files and trials.csv. If Maven terminates early, still run the report script. It returns nonzero on missing or invalid evidence, repeated names or IDs, a changed source file, or unexpected modes. A report pass alone cannot replace a successful Maven result or independent environment cleanup inspection.

* Even indices use Spring and odd indices explicit instrumentation. Each block of twenty ends with two unsafe controls. The intended total is 90 protected and 10 unsafe crashes per path. Each application JVM is fresh. Each scenario has its own run UUID, group, topic and event key. The extension reuses the broker, database and network. Each trial closes its application and checks the ownership label.
* Each complete observation must show the expected source, original container identity, matching record and distinct attempt under a replacement, exit 137 without OOM, offset absent or zero across death and progress to one. The seven-point witness must hold on each side. A protected trial must retain one credit. The control must report INVARIANT_VIOLATION with exactly two credits totaling 14.
* Wall durations use monotonic timestamps inside the engine, including application setup and close. Recovery spans restart through progress. Report medians and nearest-rank p95 for valid trials, including correctly detected negative controls. Count missing and failed trials separately without retries. No performance threshold was used to discard runs.
* The 200-trial profile targets after-commit replay. Non-replay semantics are checked in the ordinary suite with the position-one probe and duplicate controls. The benchmark does not make a 100-run claim for these additional paths.
* There was no initial Git commit. The [stress manifest](../benchmarks/phase4-manifest.json) hashes to `33579417868f87f449bf658e6393a4cd2dbb61a2a5e84616c182f2dcbdac7f59`. The [verified manifest](../benchmarks/verified-manifest.json) hashes to `275d8a1032c855b9d4e1c85b997fa3036bb14cfb9f548192bafd2f8b4e13c8af`. The [build delta](../benchmarks/stress-to-verified.diff) records all changes, including dependency fixes. For new runs keep those fixes. This was a fixed input snapshot, not a signed candidate. Images were selected by tag. Other verification builds overlapped parts of this run.
