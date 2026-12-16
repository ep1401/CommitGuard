# Phase 2 local verification

Three clean Maven verification builds on December 15, 2026, using Java 21, macOS arm64 and Docker Desktop Engine 27.3.1. Each build started fresh Kafka 4.2.2 and PostgreSQL 17.6 containers and ran the application jars in Temurin 21 containers. The build used the local dependency and image caches.

|Run|Build s|CrashIT s|Unsafe ms|Idempotent ms|Inventory ms|Invalid input ms|Bad witness ms|
|---|---:|---:|---:|---:|---:|---:|---:|
|1|56.785|52.51|12838|12875|13261|3239|2826|
|2|54.699|50.26|13243|12531|13073|2876|3030|
|3|55.921|51.38|12600|12868|13646|2879|3301|

Build times come from Maven and class times from Failsafe. Trial durations use the engine's monotonic clock through cleanup and exclude shared setup and JSON writing. Each of the five modes had the expected result on all three runs. The 15 scenario UUIDs were distinct. This is an incremental verification sample. Run 2 added diagnostic and cancellation checks and preserved failed witness snapshots. Run 3 also queried Docker for remaining owned application containers on close. Only the final run exercised that additional check.

* **9/9 intended crashes** reached the barrier and produced confirmed death, no early offset progress, identical database observations on both sides of death, matching replay from a different process and next offset one. Median crash trial 12.875 s, maximum 13.646 s. Median recovery 9.794 s, maximum 10.023 s. Recovery includes replacing the application through observed group progress. With nine samples the nearest-rank p95 is the maximum.
* **Payment** produced three intentional violations with 800.00, two entries and no marker. The protected control passed three times with 900.00, one entry and one marker.
* **Inventory** passed three times with seven available, three reserved and one reservation.
* **Six intentional aborts** stopped before injection. Malformed input produced CHECKPOINT_UNREACHED. A witness requiring six available when seven were visible produced INFRASTRUCTURE_FAILURE at BEFORE_KILL. None evaluated a final business check.
* No unexpected outcomes or skipped tests. The final run passed 18 engine tests, two HTTP tests and four Docker tests. One Docker test runs the paired payment controls. Failed kill evidence, failed restart, cancellation and recovery expiry are covered with controlled core adapters. They were not induced against Docker.

## Integration effort

Source line counts include imports, comments and whitespace. Payment uses 62 application lines and 54 lines for its SQL fixture. Inventory uses 56 application lines and 49 fixture lines. Each has nine Spring configuration lines. The shared test class is 61 lines including the two abort controls. Both apps require one explicit hook call between transaction return and acknowledgement, attempt identity and a fatal error path. Each adds a dependency on the test hook and packages an executable jar. Inventory required no domain branch in the engine. These counts measure the included examples. No external team's integration time has been measured.

## Recheck

Run from the repository root with Docker available. Save reports before the next clean build.

```sh
mvn clean verify
jq -se -f .github/check-reports.jq integration-tests/target/eventguard/*.json
jq -r '[.mode,.result,.evidence.elapsedMillis,.evidence.recoveryMillis] | @tsv' integration-tests/target/eventguard/*.json
```

The CI evidence check returned true locally for all three sets. GitHub-hosted execution and cold-cache performance remain unmeasured. Three runs cannot estimate rare failures or establish correctness outside the documented listener model.
