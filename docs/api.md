# Scenario API

Use JDK 21. Follow the [isolated installation](alpha/consumer.md) to install the parent and four libraries. Coordinates are provisional. No Central publication has occurred. Use JUnit Jupiter 5.14.5 in your test project and put the extension on the test classpath.

```xml
<dependency>
  <groupId>io.github.ep1401.eventguard</groupId>
  <artifactId>eventguard-junit</artifactId>
  <version>0.1.0-alpha</version>
  <scope>test</scope>
</dependency>
```

## Reusable application descriptors

For new tests create a TestApplication using spring or explicit with the packaged jar path and a stateless SQL fixture. Reuse it across sequential trials. The [Spring guide](spring.md) includes a complete test.

```java
var app = TestApplication.explicit(Path.of("../examples/inventory/target/inventory.jar"), new Stock());
var result = guard.scenario("INVENTORY", app)
        .publish("3")
        .afterCommit(Stock.Snapshot::committed)
        .recoveryWithin(Duration.ofSeconds(30))
        .verify("stock conserved", s -> s.available() + s.reserved() == 10)
        .verify("one reservation", Stock.Snapshot::committed)
        .assertPassed();
```

1. The application selects the checkpoint source. The scenario identifier also supplies MODE for fixtures that distinguish variants. Each publication gets a fresh UUID key, topic and group.
2. afterCommit requires a commit witness on both sides of death. The framework alone checks process identity, exit evidence, unchanged offsets and replay identity. Inspect result.death(), checkpoint() and replay() for that evidence.
3. recoveryWithin optionally tightens the group progress deadline after replay, up to 45 seconds. Replay has its own wait. Neither condition can be disabled. All callbacks remain subject to the overall execution deadline.
4. verify supplies named assertions over the recovered state. Use expect only for an intentional control. An unexpected outcome identifies the stage, failure class, checks, diagnostics and report file.

## Choosing a fault or workload

The default afterCommit method keeps the Phase 2 and 3 contract. Use at with Scenario.Experiment for the other [supported paths](compatibility.md). This example uses the supplied rewards test jar.

```java
var app = TestApplication.explicit(Path.of("../examples/rewards-test/target/rewards-test.jar"),
        new Points.Database());
guard.scenario("PENDING", app).publish("7")
        .at(Scenario.Experiment.BEFORE_COMMIT, state -> state.equals(new Points(0, 0)))
        .verify("one credit after rollback", Points::creditedOnce).assertPassed();
```

BEFORE_COMMIT needs an explicit Checkpoint.beforeCommit inside the transaction after a verified mutation. The replay path uses Checkpoint.afterCommit. AFTER_OFFSET and DUPLICATE require the explicit post-commit hook and a fixture capable of handling two inputs. The driver supplies EVENTGUARD_BOUNDARY. The first record has key K and offset zero. The next record has offset one with either K for duplicate or a fresh probe key for post-offset. Ensure the value format allows a different business key for probes. This adapter cannot rewrite IDs embedded inside arbitrary payloads.

The witness checks both sides of the kill, or the first effect before duplicate publication. The latter observation uses the existing beforeKill report field. DUPLICATE has no death or replay, AFTER_OFFSET has death without replay. Both provide secondDelivery. Their final group position must equal two. The low-level Scenario.Sequence contract requires a trusted adapter that verifies these publication and position semantics. The report gained experiment and secondDelivery. Rebuild clients that construct reports or implement the earlier functional builder interface.

## JUnit 5 legacy shorthand

Run the application as an executable Spring Boot jar. The jar must exist before Failsafe starts. A complete example lives in [CrashIT](../integration-tests/src/test/java/io/github/eventguard/CrashIT.java). With the [Stock fixture](../integration-tests/src/test/java/io/github/eventguard/Stock.java) available, the test body is compact.

```java
@ExtendWith(EventGuard.class)
class ReservationIT {
    @Test
    void replay(EventGuard guard) throws Exception {
        guard.afterCommit("INVENTORY", Path.of("../examples/inventory/target/inventory.jar"),
                        "3", new Stock(), Stock.Snapshot::committed)
                .limits(Duration.ofMinutes(3), Duration.ofSeconds(20))
                .verify("one reservation", Stock.Snapshot::committed)
                .verify("stock conserved", s -> s.available() + s.reserved() == 10)
                .assertPassed();
    }
}
```

* The mode is a nonsecret label and the MODE environment value. The string payload goes to one newly created Kafka record. Its key is an event UUID. RUN_ID identifies the group, topic and business namespace.
* Implement EventGuard.Fixture with seed and read. Use the supplied connection only during the call. Seed must tolerate existing tables and isolate rows by run. Read returns an immutable, Jackson-serializable snapshot with no credentials or private data. All observations use fresh connections.
* The last afterCommit argument must independently confirm the expected transaction effect before and after death. A failed witness invalidates the experiment. Final invariants must return false for business violations. Throwing indicates a broken check. Each check gets the same final snapshot.
* assertPassed fails JUnit for every unexpected outcome. For a negative control use expect with a specific Scenario.Outcome and assert the exact evidence too. Compare the payment example's 800 balance and two entries. Reports go to target/eventguard under the test module. A serialization error fails the test.
* Tests within the same extension must run sequentially. The extension owns shared services for one class. Each trial owns its app instances. Use a dedicated Docker test host. The supplied adapter accepts no broker, database or external container target.

## Application hook

Include io.github.ep1401.eventguard:eventguard-hook at the same version only in the dedicated test executable. Copy the [listener configuration](../examples/inventory/src/main/resources/application-eventguard.properties) and enable the eventguard profile only in that executable. On the synchronous listener thread use the following ordering inside the fixture's fatal-error handler.

```java
UUID attempt = UUID.randomUUID();
transaction.executeWithoutResult(status -> applyBusinessChange(record));
Checkpoint.afterCommit(record.topic(), record.partition(), record.offset(), record.key(), attempt);
ack.acknowledge();
```

A hook failure must prevent acknowledgement and listener error recovery. The examples halt only their own disposable JVM with code 70. Never include that handler in production. The controller injects the control URL, role, token, incarnation, JDBC and broker settings. Keep Spring startup logging enabled for readiness.

## Core without JUnit

Depend on eventguard-core alone. Implement Scenario.Trial<T> using fresh resources per invocation and compose the following contracts. Adapters are trusted evidence providers. The core cannot independently inspect an arbitrary process.

|Contract|Obligation|
|---|---|
|Application|Start and return a unique managed process identity. Publish once and return canonical record identity. Restart with a new process. Close even partially started resources.|
|Checkpoints|Return an authenticated Hit for the current process and record with a distinct attempt and timestamp. Hold the original listener.|
|Fault|Kill only the owned original. Return observed Death with stopped state, exit 137 and OOM flag.|
|Recovery|Await positive evidence that replay processing finished. Return false for expiry or throw for backend errors.|
|Trial.snapshot|Read independent business state. Reject advanced offsets at either pre-restart read when using Kafka.|

Use `Scenario.afterCommit(trial, witness).verify("name", invariant).execute()`. Inspect the returned Report or call its assertPassed method. Builders are single-use and single-caller. Configure before execution. Do not acquire resources until start. Callbacks may run on different virtual threads. Respect interruption and tolerate concurrent close after cancellation. If a callback exceeds the execution deadline, its return value is discarded. Cleanup has its own budget. A stalled backend can outlive the test process. See [cancellation ADR](adr/16.md).
