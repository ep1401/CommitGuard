# Phase 4 verification

The final clean Maven build ran December 15, 2026 local time on macOS arm64 with JDK 21 and Docker Desktop 27.3.1. It ran alongside the isolated benchmark. The SHA-256 of the final reactor source manifest was `275d8a1032c855b9d4e1c85b997fa3036bb14cfb9f548192bafd2f8b4e13c8af`. The [benchmark report](benchmark.md) separates the earlier interrupted snapshot from the run on this manifest. The README quick start also passed on this manifest in 1 min 34 s.

**74 tests passed, zero failures, errors or skips.** Total Maven time was 3 min 20 s. The CI predicate returned true over 16 JSON reports. The manual comparison, direct ownership-loss test and PostgreSQL boundary tests use Failsafe rather than scenario reports.

## Hosted verification

[GitHub Actions run 49691812610](https://github.com/ep1401/CommitGuard/actions/runs/49691812610) ran on push to commit `a9ff43aab0db79f6b23d93fc37c64acdbe0d0474` on December 16, 2026 UTC. The Ubuntu verify job completed in 3 min 55 s including setup and artifact upload. The six downloaded XML suites contained the same 74 tests with zero failures, errors or skips. The local jq evidence predicate also accepted all 16 downloaded scenario reports. The dependency review job runs only on pull requests and was skipped. This workflow excludes the opt-in stress and external application exercises.

## Suite coverage

|Suite|Tests|Evidence|
|---|---:|---|
|ScenarioTest|24|Transitions, evidence mismatches, timeouts, failed injection and fresh delivery identity|
|BarrierTest|4|Credentials, source mismatch, stale reports, blocked exchanges and wrong probe offset|
|ObserverTest|25|Preflight, activation, callback order and invalid transactions|
|CrashIT|13|16 reports and direct lost-original check|
|ManualIT|1|Hand-wired reference crash|
|PostgresBoundaryIT|7|One valid control, six unsupported paths|

## Business results

|Mode|Outcome|Trial ms|
|---|---|---:|
|Automatic safe|One award worth 7|13596|
|Explicit safe|One award worth 7|13251|
|Automatic unsafe|Two awards totaling 14, detected violation|14760|
|Explicit unsafe|Two awards totaling 14, detected violation|14208|
|Before commit|Zero visible on each side of death, one after replay|14566|
|After confirmed offset|Position one across death, probe advanced to two|13560|
|Distinct-offset duplicate safe|One award worth 7|3534|
|Distinct-offset duplicate unsafe|Two awards totaling 14, detected violation|4932|

The explicit and automatic paths are matched within each safe or unsafe pair. The negative control replaces the protected insert with an unconditional insert into a table without a uniqueness gate. It keeps the same order handler. The original payment control still produced 800 and two debits, the protected consumer 900 and one debit, and inventory retained seven units.

A known bad witness and bad Kafka configuration failed before injection. Malformed input did not reach a checkpoint. An application lost before the kill request could not count as injected. A failed replacement could not report recovery. Replay without offset advancement timed out. Expected failures are checked by JUnit and distinguished from unexpected failures.

## Real PostgreSQL transactions

The JDBC suite runs the actual CommitObserver through a Spring listener proxy and DataSourceTransactionManager against Testcontainers PostgreSQL. It isolates the observer from Kafka. The other suites exercise Kafka. Only a normal transaction produced a valid checkpoint. A nested savepoint rollback retained the outer write. REQUIRES_NEW committed the inner write despite outer rollback. Suspending the transaction produced a separate autocommit write. A full rollback persisted nothing. Two sequential commits persisted both writes. A virtual-thread handoff persisted its own transaction without a listener-thread commit. Every unsupported path threw the expected observation error with zero reported hits. Observer rejection does not reverse these committed writes.

See [external exercise](external-validation.md), [dependency review](dependencies.md) and [remaining release gates](release.md). No artifact was signed or uploaded.
