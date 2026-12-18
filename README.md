# EventGuard

**Would this consumer debit a customer twice if its JVM died after PostgreSQL committed but before Kafka recorded progress?** EventGuard runs that crash in a disposable application container, restarts it and checks the database and Kafka independently. It also tests a pending commit, a crash after confirmed offset progress and duplicate events at distinct offsets.

A Kafka transaction can coordinate Kafka output records and consumed offsets. A separate JDBC commit can still survive while the consumer group position remains unchanged. The replacement can then see the same input again. A test needs an independent business check, such as one debit and the expected balance. See [Kafka delivery semantics](https://kafka.apache.org/42/design/design/) and the [scenario contracts](docs/compatibility.md).

**0.1.0-alpha · unsigned local release candidate.** Publication is on hold pending [maintainer decisions](docs/alpha/maintainer-decisions.csv) and [release gates](docs/release.md). See the [verification report](docs/alpha/verification.md), [security review](docs/alpha/security.md) and [SBOM](docs/alpha/bom.json).

[Quick start](docs/alpha/quick-start.md) · [Release notes](docs/alpha/notes.md) · [Open decisions](docs/alpha/decision-summary.md)

## Supported test environment

Use an exclusive, disposable Linux VM with its own maintained Docker Engine, local Unix socket, ordinary private IPv4 bridges, no production routes or credentials, synthetic data and trusted code. The evaluated isolation profile is Ubuntu 24.04 ARM64. Restrict inbound traffic and deny external egress from both the VM and its containers during tests. See the [tested network policy and cleanup check](docs/alpha/isolation.md). Do not use a shared daemon, a remote socket proxy, a production-connected workstation or a runner processing untrusted submissions.

Docker Desktop on macOS ARM64 passed the functional suite. Its host gateway also let an application reach the cleanup port. **Desktop is outside the verified isolation profile.** Other platforms require their own checks.

Run EventGuard in a dedicated JVM before any other Testcontainers use. Copy [testcontainers.properties](validation/consumer/src/test/resources/testcontainers.properties) to your project's src/test/resources. Keep both the pinned image and non-privileged setting. Leave Ryuk enabled. The driver checks for a single running reaper, loopback publication, 128 MiB memory, half a CPU and 64 PIDs. It refuses other running workloads at setup. Only an exclusive worker prevents concurrent starts and protects unrelated Docker assets. Ryuk still holds the Docker socket.

## Install and try both controls

Use Java 21, Maven 3.9, Python 3 and jq. Preload the [four image digests](docs/alpha/images.txt) and public Maven dependencies during trusted setup. Use Bash and a containerd-backed Docker image store. Review the [local Kafka build](packaging/kafka/README.md) before provisioning. The commands below install the local libraries into a fresh cache and prepare the external receipts consumer without running scenarios. No published EventGuard artifacts are needed.

```sh
set -e
work=$(mktemp -d)
scripts/release-tools.sh "$work/tools"
source "$work/tools/env"
scripts/build-kafka.sh "$work/kafka.tar"
docker load -i "$work/kafka.tar"
mkdir "$work/receipts"
cp -R validation/consumer/src validation/consumer/pom.xml "$work/receipts/"
mvn -B -ntp -Dmaven.repo.local="$work/m2" -Prelease-files \
  -pl eventguard-core,eventguard-hook,eventguard-junit,eventguard-spring -am clean install
(cd "$work/receipts" && mvn -B -ntp -Dmaven.repo.local="$work/m2" -DskipTests clean verify)
while read -r name image; do
  if [ "$name" != kafka ]; then docker pull "$image" </dev/null; fi
  docker image inspect "$image" --format '{{.Id}}' </dev/null
done < docs/alpha/images.txt
```

Apply the worker network restrictions before the crash tests. Keep the same shell and local Maven cache.

```sh
(cd "$work/receipts" && mvn -o -B -ntp -Dmaven.repo.local="$work/m2" clean verify)
ls "$work/receipts/target/eventguard"
```

The [consumer](validation/consumer) produces one receipt totaling 25 with deduplication and two totaling 50 without it. Both JUnit cases must succeed. The unsafe case explicitly requires INVARIANT_VIOLATION. The [full installation report](docs/alpha/consumer.md) includes timings and links to the example project.

Use `io.github.ep1401.eventguard:eventguard-junit:0.1.0-alpha` in test scope and `io.github.ep1401.eventguard:eventguard-spring:0.1.0-alpha` in the dedicated test executable. Keep the adapter out of production. The explicit path uses eventguard-hook. See [API](docs/api.md), [Spring configuration](docs/spring.md) and [release identity](docs/alpha/identity.md).

## How the crash test works

JUnit creates a network, PostgreSQL, Kafka and an authenticated HTTP coordinator on the managed bridge gateway (loopback on Desktop) for each class. The Java core sequences one trial at a time. The Docker driver owns each JVM and creates a unique topic, group and event. Spring advice or an explicit hook reports the transaction boundary. The driver checks SQL and group position, kills only its original labeled container, confirms exit, starts a replacement and verifies recovery and every business invariant. Cleanup failure invalidates a result. See the [architecture diagram](docs/architecture.md).

Use one synchronous record listener, one partition and one local JDBC transaction manager. Automatic observation requires RECORD acknowledgement, disabled auto-commit and one REQUIRED transaction. Use the explicit hook for manual acknowledgement and the other boundaries. Batch, concurrent, nested, asynchronous, XA and automatic JPA observation are outside the [supported model](docs/compatibility.md). A post-offset test uses a fresh probe to establish progress. Duplicate publication requires no kill. Neither experiment requires a replay.

|Outcome|Meaning|
|---|---|
|PASSED|Required evidence, recovery and all final assertions succeeded.|
|INVARIANT_VIOLATION|The experiment completed and at least one final business check failed.|
|CHECKPOINT_UNREACHED|No valid initial checkpoint was obtained.|
|FAULT_NOT_EXECUTED|The requested kill could not be confirmed.|
|RESTART_FAILED|Replacement startup or identity validation failed.|
|RECOVERY_TIMEOUT|Required delivery or offset progress missed its deadline.|
|INFRASTRUCTURE_FAILURE|Setup, witness, evidence, verification execution or cleanup failed.|

## Compare with a manual crash test

The [manual rewards driver](integration-tests/src/test/java/io/github/eventguard/ManualIT.java) and [framework controls](integration-tests/src/test/java/io/github/eventguard/CrashIT.java) share the application and protocol. These are physical line counts including imports and blank lines. They show what was built, without treating a four-line fluent call as total setup.

|Work|EventGuard|Manual Testcontainers|
|---|---|---|
|Ordinary rewards application|Same 52 Java lines and 27-line POM|Same|
|Dedicated launcher, unsafe variant, properties and packaging|Shared 94 + 22 Java lines, 9 settings and 34-line POM|Same package, uses explicit branch|
|Database preparation and oracle|Shared 42-line Points fixture|Same|
|Build and runner|Shared 340-line reactor POM and 63-line integration POM|Same|
|Scenario orchestration|4-line automatic call inside 179-line CrashIT covering 13 tests, including imports, descriptors and registration|130-line ManualIT for one protected trial, including lifecycle, checks and teardown|
|Protocol support|Supplied by libraries|Reuses 146-line Barrier, 76-line Broker and 65-line Checkpoint helpers from this project|

Both trials use the same Docker host restrictions and two Ryuk settings. The manual driver also uses shared data types and the 95-line local Docker guard and 43-line reaper policy. These files cover overlapping work and different numbers of cases. A from-scratch manual implementation was not measured. The standalone consumer totals 221 lines including application, configuration, tests and Maven setup. The [external service comparison](docs/external-validation.md) records a different JPA integration. EventGuard packages targeted evidence checks on top of Testcontainers. Broader fault platforms address other experiments. See [competitive review](docs/competitive-analysis.md).

## Measurements

The [Phase 4 benchmark](docs/benchmark.md) alternated 100 automatic and 100 explicit after-commit trials, each path including 10 unsafe controls. All 180 protected cases passed and all 20 violations were detected. Median / nearest-rank p95 elapsed times were 12.718 / 13.297 s automatic and 12.688 / 13.075 s explicit. The broker and database were shared and JVMs were fresh. An earlier interrupted attempt had 61 completed trials and 139 missing, with manual cleanup. Those results belong to commit `a9ff43a` and the separately documented earlier snapshot. They cannot establish performance or exactly-once behavior for the alpha.

## Quick start in the reactor

With JDK 21, Maven 3.9 and Docker running, copy this from the reactor root. No published artifact or external service is required.

```sh
mvn -o -B -ntp clean verify '-Dit.test=CrashIT#sameCommitBoundary+bothObserversDetectDoubleCredit'
```

Expect AUTO and REFERENCE to pass with one seven-point credit. AUTO_UNSAFE and REFERENCE_UNSAFE must report INVARIANT_VIOLATION with two credits totaling 14. The JUnit controls require those exact outcomes. Each original application runs separately from JUnit. Inspect JSON under integration-tests/target/eventguard.

## Complete verification

Use JDK 21, Maven 3.9 and the [isolated worker](docs/alpha/isolation.md) with preloaded images and Maven dependencies. Warm the reactor cache with `mvn -B -ntp -DskipTests clean verify` during trusted provisioning. On macOS select the JDK with `export JAVA_HOME=$(/usr/libexec/java_home -v 21)`. Check `mvn -v` and `docker info`. Run from the repository root.

```sh
mvn -o clean test
mvn -o clean verify
jq -se -f .github/check-reports.jq integration-tests/target/eventguard/*.json
```

The first command runs unit tests only. The final evidence check requires jq. The second packages the application and runs Failsafe with real containers. Docker is mandatory for verification. Repeat verify for a new suite. The CI predicate requires all sixteen reports. Save reports outside target before cleaning.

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

For startup failures check Docker capacity, image pulls, mapped ports and the pinned Ryuk configuration and absence of other running containers. For missing checkpoints check the profile, listener assignment and host.testcontainers.internal connectivity. Inspect target/failsafe-reports inside integration-tests for runner errors. A missing JSON file can indicate failure before a trial started.

See [troubleshooting](docs/troubleshooting.md) for failure stages and evidence. Contributions should include a failing control, bounded recovery evidence and a clean verify run. Keep secrets and real payment data out of fixtures and reports. Apache 2.0. Project name and package coordinates are provisional.

[Contribute](CONTRIBUTING.md) · [Security](SECURITY.md) · [Conduct](CODE_OF_CONDUCT.md) · [Release notes](docs/alpha/notes.md) · [Feedback](docs/alpha/feedback.md)
