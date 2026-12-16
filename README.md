# EventGuard

EventGuard runs Java 21 reliability tests against isolated Spring Boot consumers, Kafka and PostgreSQL. It can kill the consumer while a transaction is pending, after the database commits, or after Kafka independently confirms the group position. It also tests equal business identifiers published at distinct offsets without killing the consumer.

A Kafka transaction alone cannot atomically commit an arbitrary JDBC debit. EventGuard evaluates the database effects and Kafka position separately. You supply the business invariant.

**Pre-alpha.** The name and Maven namespace are provisional. [Compatibility](docs/compatibility.md) · [API](docs/api.md) · [Spring](docs/spring.md) · [External validation](docs/external-validation.md) · [Benchmark](docs/benchmark.md) · [Release gates](docs/release.md)

## Quick start

With JDK 21, Maven 3.9 and Docker running, copy this from the reactor root. No published artifact or external service is required.

```sh
mvn -B -ntp clean verify '-Dit.test=CrashIT#sameCommitBoundary+bothObserversDetectDoubleCredit'
```

Expect AUTO and REFERENCE to pass with one seven-point credit. AUTO_UNSAFE and REFERENCE_UNSAFE must report INVARIANT_VIOLATION with two credits totaling 14. The JUnit controls require those exact outcomes. Each original application runs separately from JUnit. Inspect JSON under integration-tests/target/eventguard.

## Complete verification

Use JDK 21, Maven 3.9 and a running local Docker engine with Linux containers, port forwarding and access to Maven Central and Docker Hub. On macOS select the JDK with `export JAVA_HOME=$(/usr/libexec/java_home -v 21)`. Check `mvn -v` and `docker info`. Run from the repository root.

```sh
mvn clean test
mvn clean verify
jq -se -f .github/check-reports.jq integration-tests/target/eventguard/*.json
```

The first command runs unit tests only. The optional final check requires jq. The second packages the application and runs Failsafe with real containers. Docker is mandatory for verification. Repeat verify for a new suite. The CI predicate requires all sixteen reports. Save reports outside target before cleaning.

|Mode|Expected final balance|Ledger rows|Processed markers|Expected scenario result|
|---|---:|---:|---:|---|
|UNSAFE|800.00|2|0|INVARIANT_VIOLATION|
|IDEMPOTENT|900.00|1|1|PASSED|

An independent inventory application reserves 3 of 10 units and must retain 7 after replay. Two additional Docker controls require CHECKPOINT_UNREACHED for malformed inventory input and INFRASTRUCTURE_FAILURE for an incorrect commit witness. Both must stop before fault injection.

See [Phase 1 measured runs](docs/results.md). The business expectation is **900.00 and one debit in both cases**. The JUnit test requires the unsafe case to violate it in the precise way shown. A green build therefore includes a detected business failure.

## Automatic Spring integration

The [rewards service](examples/rewards/src/main/java/shop) uses a synchronous Kafka record listener and a separate transactional JDBC service. Only its [test package](examples/rewards-test) depends on eventguard-spring. The automatic path observes the commit on the listener thread. A reference listener calls the explicit hook after the same application handler. Both must observe one seven-point credit on both sides of process death and after replay.

```java
var rewards = TestApplication.spring(
        Path.of("../examples/rewards-test/target/rewards-test.jar"), new Points.Database());

guard.scenario("AUTO", rewards).publish("7")
        .afterCommit(Points::creditedOnce)
        .verify("single award", Points::creditedOnce)
        .assertPassed();
```

See [Spring setup and compatibility](docs/spring.md) for the supported model, activation and diagnostics. The full suite also exercises incompatible settings, unsuccessful injection, failed replacement, stalled group progress and a [manual Testcontainers comparison](integration-tests/src/test/java/io/github/eventguard/ManualIT.java).

## Follow the payment scenario

Start with [CrashIT](integration-tests/src/test/java/io/github/eventguard/CrashIT.java). It seeds 1000.00, waits for partition assignment and sends a single payment UUID keyed record for 100.00. [Payment](examples/payment/src/main/java/io/github/eventguard/Payment.java) runs in a separate JVM under the eventguard profile. Both modes use the same transaction and acknowledgement path. The protected mode inserts a unique consumer and payment pair within the transaction and skips the debit on conflict.

The driver inspects PostgreSQL and Kafka on both sides of SIGKILL. A replacement reports the same topic, partition, offset and payment under a fresh incarnation. Only after its group commits next offset 1 does the driver evaluate the final SQL snapshot. Null offset means no committed position was returned.

## Explicit checkpoint integration

Register `@ExtendWith(EventGuard.class)` and request an EventGuard parameter in the test method. Supply a packaged fixture, one event value, database setup and a commit witness. For example, the [inventory service](examples/inventory/src/main/java/io/github/eventguard/Inventory.java) uses the [Stock fixture](integration-tests/src/test/java/io/github/eventguard/Stock.java).

```java
guard.afterCommit("INVENTORY", Path.of("../examples/inventory/target/inventory.jar"),
                "3", new Stock(), Stock.Snapshot::committed)
        .verify("one reservation", Stock.Snapshot::committed)
        .verify("stock conserved", s -> s.available() + s.reserved() == 10)
        .assertPassed();
```

The reactor builds eventguard-core, eventguard-hook, eventguard-junit and eventguard-spring before the example applications and integration-tests. The [API guide](docs/api.md) covers local Maven installation, hook placement, fixture ownership and negative controls. No artifacts have been published.

## Scope and troubleshooting

Each trial uses a single partition, a synchronous listener, one local transaction manager and one or two controlled records. No general exactly-once guarantee follows. See [acceptance and isolation](docs/guarantees-and-limitations.md), [architecture](docs/architecture.md), [decisions](docs/adr), [competitive review](docs/competitive-analysis.md) and [backlog](docs/roadmap.md).

For startup failures check Docker capacity, image pulls, mapped ports and the Testcontainers forwarding helper. For missing checkpoints check the profile, listener assignment and host.testcontainers.internal connectivity. Inspect target/failsafe-reports inside integration-tests for runner errors. A missing JSON file can indicate failure before a trial started.

See [troubleshooting](docs/troubleshooting.md) for failure stages and evidence. Contributions should include a failing control, bounded recovery evidence and a clean verify run. Keep secrets and real payment data out of fixtures and reports. Apache 2.0. Project name and package coordinates are provisional.
