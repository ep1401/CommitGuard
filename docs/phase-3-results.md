# Phase 3 verification

Local macOS arm64, Docker Desktop Engine 27.3.1, JDK 21, Kafka 4.2.2, PostgreSQL 17.6, Boot 4.1.3 and the Maven reactor. These are incremental development runs with cached dependencies and images. They do not estimate rare failures.

## Integration effort

The independent example is a newly written rewards application in package shop, with a separate order listener and transactional service. It is not an external team's application. The business module has 52 source lines across three classes, no EventGuard imports or dependency and zero code edits during integration. Its jar contained only shop classes and metadata. The example deliberately uses a matching record listener contract.

* The test package adds one adapter dependency, nine profile properties and a launcher. The 50-line launcher also contains explicit, startup-failure and stalled-replay controls. Automatic startup delegates to the ordinary main method. There is no business method instrumentation in source.
* The reusable database fixture is 31 lines. The automatic trial in CrashIT has a four-line fluent call plus shared descriptor, path and extension registration. The hand-wired ManualIT is 130 lines including imports, setup, assertions and cleanup. Line counts include whitespace and represent this implementation only.
* Workspace timestamps show the plain service completed at 00:39:08 UTC and the test package, fixture and comparison were written by 00:39:35. The first successful paired verification finished at 00:41:36, **2 minutes 28 seconds** after that starting point, including diagnosis and rerun. This is agent elapsed time from a prepared workspace after implementing the adapter. It excludes framework construction and is not an estimate of developer onboarding. ManualIT was authored while the corrected comparison ran. There is no independent human time measurement.
* The first targeted automatic launch failed before publication because a lifecycle dependency started the registry ahead of validation. The driver correctly reported infrastructure failure. Resolving the registry inside early lifecycle startup fixed ordering without removing the stopped-container check. No deliberate negative controls are counted as valid crashes.

## Comparison method

The explicit reference calls the same Orders handler and inserts its barrier immediately on return. The automatic observer first requires afterCommit and committed completion on the listener thread and blocks after normal return inside advice. Both precede Spring's RECORD acknowledgement. The original manual-immediate payment and inventory examples still use the Phase 2 path.

The manual comparison independently launches and replaces application containers, checks ownership, queries the database and group on both sides of death, checks exit and replay and verifies final state. It shares the low-level HTTP barrier, explicit test hook, Broker helper and SQL fixture to hold the protocol and observations constant. It does not use the extension, DockerTrial or Scenario. A fully independent reimplementation of all helpers would have a different cost. The manual class starts its own infrastructure. Compare trial milliseconds, excluding shared infrastructure, separately from class execution time.

## Results

|Run|Build|Automatic ms|Explicit ms|Manual ms|Automatic recovery ms|Explicit recovery ms|
|---|---:|---:|---:|---:|---:|---:|
|Targeted pair after lifecycle fix|36.879 s|13004|12722|Not run|9738|9788|
|Full suite 1|1 min 57 s|12670|12635|13083|9847|9657|
|Full suite 2|2 min 02 s|12728|13105|13144|9819|9808|

After the lifecycle correction, all three pairs produced exactly one seven-point award at each SQL observation. The first and replacement attempts matched the same record, offset was absent before and after death, exit was 137 without OOM, and recovered position was one. Median trial durations were 12.728 s automatic and 12.722 s explicit. Manual trials passed twice. There is insufficient evidence for any speed advantage. Manual class times including independent infrastructure were 18.26 and 18.65 seconds.

Both full builds passed the ten-report CI predicate locally. The final build included 46 unit tests and ten Docker tests with zero failures, errors or skips. One test covers the automatic and explicit pair, another the paired payments. The direct lost-original test and manual comparison have Failsafe results only. Full suite 2 added activation and source rejection tests, one-attempt enforcement and the lost-original case.

* The unsafe payment still produced 800 and two debits. The protected account retained 900 with one debit. Inventory retained seven units. Invalid input and incorrect commit witnesses remained invalid runs.
* Enabled auto commit stopped startup before publication with the specific disable-auto-commit diagnostic. The observed replacement startup failure produced RESTART_FAILED. Replay without group progress produced RECOVERY_TIMEOUT. Removing a real application after its checkpoint and before requesting the fault produced FAULT_NOT_EXECUTED. This exercises ownership loss, not a Docker daemon outage.
* Spring unit tests exercise inactive synchronization, rollback, missing transaction, late exception, multiple begins and simulated suspension and savepoint notifications. Real nested PostgreSQL transactions remain untested.
* After final verification, Docker listed no containers carrying the EventGuard owner label, no Testcontainers-labelled containers and no Testcontainers-labelled networks. This check covers ordinary local completion only.

## Reproduction

```sh
mvn clean verify
jq -se -f .github/check-reports.jq integration-tests/target/eventguard/*.json
jq -r '[.mode,.observation,.result,.evidence.elapsedMillis,.evidence.recoveryMillis] | @tsv' integration-tests/target/eventguard/*.json
```

For just the paired test use `mvn clean verify -Dit.test=CrashIT#sameCommitBoundary`. The CI predicate expects a full run. At inspection the configured GitHub remote had no HEAD or workflow runs. No code was pushed and no hosted run was recorded.
