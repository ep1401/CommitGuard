# Reliability benchmark

Use an isolated Docker host, JDK 21, Maven 3.9 and Python 3. The profile is deliberately opt-in. It runs the same after-commit crash 200 times in sequential JUnit repetitions under a two-hour Failsafe process cap. Do not run it in the ordinary pull request job. Allow roughly an hour locally and monitor disk space. The targeted workload requires Docker and does not depend on application services outside the test network.

## Completed run · December 16, 2026 local time

**200 of 200 expected outcomes in 42 min 50 s.** Maven exited 0. Failsafe recorded 200 repetitions, zero failures, errors or skips. The [trial data](../benchmarks/verified-trials.csv) came from a fresh run on commit `a9ff43aab0db79f6b23d93fc37c64acdbe0d0474`. The [reactor manifest](../benchmarks/verified-manifest.json) SHA-256 was `275d8a1032c855b9d4e1c85b997fa3036bb14cfb9f548192bafd2f8b4e13c8af`.

|Observer|Protected passes|Detected violations|Missing or invalid|Elapsed median / p95 ms|Recovery median / p95 ms|
|---|---:|---:|---:|---:|---:|
|Automatic|90|10|0|12717.5 / 13297|9823.5 / 9976|
|Explicit|90|10|0|12688 / 13075|9816 / 9924|

Both paths produced 100 confirmed checkpoints, 100 matching process deaths and 100 matching replays followed by Kafka progress. Each of the 180 protected trials ended with one award worth seven. Each of the 20 unsafe trials produced two awards totaling 14 and failed its business invariant as intended. No unexpected infrastructure failures, retries or inconsistent outcomes occurred in this run. The audit found no reused trial keys, container IDs or delivery attempts across trials. After Maven exited, Docker listed no Testcontainers containers or networks, no EventGuard-owned containers and none of the four recorded anonymous database and broker volumes.

The first automatic and explicit trials took 13469 and 12916 ms. The shared services were already running when those timers started. These measurements do not establish cold-cache startup costs, an observer speed advantage, independent failure probabilities or universal exactly-once behavior.

The host was macOS arm64 with Java 21.0.2 and Testcontainers 2.0.5. Docker selected images by tag. These are the local repository digests observed during the run. Recheck the digests before comparing environments.

|Tag|SHA-256|
|---|---|
|apache/kafka:4.2.2|`1213eb3943d551e5ed1fca7a4e109001cee35770b66a02a0c37a8964efe09b69`|
|postgres:17.6|`00bc86618629af00d2937fdc5a5d63db3ff8450acf52f0636ec813c7f4902929`|
|eclipse-temurin:21-jre|`29a28010cbba870b62ada5c495c258393aef8476c9ba886059de4901024bbd6b`|
|testcontainers/sshd:1.3.0|`c50c0f59554dcdb2d9e5e705112144428ae9d04ac0af6322b365a18e24213a6a`|
|testcontainers/ryuk:0.14.0|`7c1a8a9a47c780ed0f983770a662f80deb115d95cce3e2daa3d12115b8cd28f0`|

## Reproduce the measured reactor

For the historical run use a checkout of commit `a9ff43a`. For the Phase 5 candidate use `docs/alpha/manifest.json` in the comparison below and keep its results separate. The comparison stops on changed inputs. For a new revision, retain a separate manifest and compare against it. Use a fresh output directory every time. The source manifest records the reactor POMs and module source trees. Files under target are excluded.

```sh
run=$(mktemp -d)/reactor
python3 scripts/freeze.py "$run" || exit 1
cmp benchmarks/verified-manifest.json "$run/manifest.json" || exit 1
status=0
(cd "$run" && mvn -B -ntp clean verify -Pstress -Dit.test=ReliabilityStress > run.log 2>&1) || status=$?
echo "$status" > "$run/status"
python3 scripts/stress-report.py "$run" && test "$status" -eq 0
```

Keep the Maven exit status, Failsafe XML, log, manifest, individual JSON files and trials.csv. If Maven terminates early, still run the report script. It returns nonzero on missing or invalid evidence, repeated names or IDs, a changed source file, or unexpected modes. A report pass alone cannot replace a successful Maven result or independent environment cleanup inspection.

* Even indices use Spring and odd indices explicit instrumentation. Each block of twenty ends with two unsafe controls. The intended total is 90 protected and 10 unsafe crashes per path. Each application JVM is fresh. Each scenario has its own run UUID, group, topic and event key. The extension reuses the broker, database and network. Each trial closes its application and checks the ownership label.
* Each complete observation must show the expected source, original container identity, matching record and distinct attempt under a replacement, exit 137 without OOM, offset absent or zero across death and progress to one. The seven-point witness must hold on each side. A protected trial must retain one credit. The control must report INVARIANT_VIOLATION with exactly two credits totaling 14.
* Wall durations use monotonic timestamps inside the engine, including application setup and close. Recovery spans restart through progress. Report medians and nearest-rank p95 for valid trials, including correctly detected negative controls. Count missing and failed trials separately without retries. No performance threshold was used to discard runs.
* The 200-trial profile targets after-commit replay. Non-replay semantics are checked in the ordinary suite with the position-one probe and duplicate controls. The benchmark does not make a 100-run claim for these additional paths.

## Interrupted attempt

The first [snapshot](../benchmarks/phase4-manifest.json) predated the first Git commit. Its SHA-256 was `33579417868f87f449bf658e6393a4cd2dbb61a2a5e84616c182f2dcbdac7f59`. The [build delta](../benchmarks/stress-to-verified.diff) includes compression dependency fixes and extra unit tests. Other builds overlapped this attempt.

Only 61 of 200 [trial reports](../benchmarks/interrupted-trials.csv) were recorded. There was no terminal Maven status or completed Failsafe summary. Docker was offline on resumption. The cause of interruption is unknown. All 61 reports met their expected outcome. **139 missing trials make the attempt incomplete.** The statistics below exclude those missing trials and remain separate from the new run.

|Observer|Protected passes|Detected violations|Missing|Elapsed median / p95 ms|Recovery median / p95 ms|
|---|---:|---:|---:|---:|---:|
|Automatic|28|3|69|13692 / 17778|9860 / 10504|
|Explicit|27|3|70|14019.5 / 19904|9835.5 / 11355|

Scenario cleanup completed in the 61 reports. Suite cleanup needed manual intervention. The stopped broker logs contained the first trial UUID. Its Testcontainers session label matched the exited PostgreSQL and SSH forwarding containers and the empty network. These three containers, their anonymous volumes and that network were removed by ID. After a host interruption, inspect session labels, trial identity and resource state before removing any leftovers. Never prune shared Docker resources.
