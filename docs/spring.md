# Spring integration

Use automatic observation for a single synchronous Spring Kafka RECORD listener backed by one Spring-managed JDBC transaction. Verify that the application already uses that model. Keep the [explicit checkpoint](api.md#application-hook) when the application acknowledges manually. Do not change transaction or acknowledgement semantics to satisfy preflight.

The automatic path checks that the configured JDBC URL is `jdbc:postgresql://db:5432/test` and the consumer bootstrap list contains only `broker:19092`. Do not add endpoint overrides. See [isolation limits](alpha/security.md#test-isolation), including migrations that can run before listener checks.

## Package a test executable

1. Put `io.github.ep1401.eventguard:eventguard-spring:0.1.0-alpha` on the classpath of a dedicated test executable. Keep the production module independent. Use the [standalone installation instructions](alpha/consumer.md) to install the provisional artifacts locally. The driver uses eventguard-junit in test scope.
2. Package the ordinary main class and test dependencies into an executable Boot jar. Configure the test profile to bind the application's topic and consumer group to `${RUN_ID}`. EventGuard supplies the broker, JDBC connection, per-process token and test settings. Use [the example configuration](../examples/rewards-test/src/main/resources/application-eventguard.properties) as a reference. Keep settings that determine commit ordering consistent with the real application.
3. Implement the [SQL fixture](../integration-tests/src/test/java/io/github/eventguard/Points.java). Seed only disposable state and use the supplied UUID key to identify the effect. Return a report-safe immutable observation.
4. Register the JUnit extension and use the same application descriptor across sequential scenarios. Invoke the test under Failsafe after the example jar has been packaged.

```java
@ExtendWith(EventGuard.class)
class RewardsIT {
    private static final TestApplication<Points> REWARDS = TestApplication.spring(
            Path.of("../examples/rewards-test/target/rewards-test.jar"), new Points.Database());

    @Test
    void creditOnce(EventGuard guard) throws Exception {
        guard.scenario("AUTO", REWARDS).publish("7")
                .afterCommit(Points::creditedOnce)
                .verify("single award", Points::creditedOnce)
                .assertPassed();
    }
}
```

The [rewards application](../examples/rewards/src/main/java/shop) starts normally for automatic trials. The [test launcher](../examples/rewards-test/src/main/java/harness/TestHost.java) also contains the explicit reference and deliberate startup and progress failures. A project using only the automatic path can point the Boot Maven plugin at its own main class and omit these controls. The test launcher uses the scenario name as MODE for those controls.

## Compatibility

|Check|Supported automatic path|Action for other configurations|
|---|---|---|
|Activation|Dedicated test jar, eventguard profile, explicit flag, managed checkpoint URL, role and UUID credentials|Disabled without profile or opt-in. Production profiles prod and production disable registration. Invalid managed environment fails startup.|
|Kafka|One stopped concurrent container and one factory, isolated group and topic, auto commit explicitly false|Inspect listener overrides and factory properties. Unknown values fail closed.|
|Acknowledgement|RECORD with synchronous commits|Use an explicit barrier before manual acknowledgement. Batch mode needs another proof.|
|Execution|One record adapter, concurrency one, no async acknowledgements, replies or detected async services|Move to a separately validated supported model. Arbitrary executor use is outside scope.|
|Transaction|One local JDBC manager and matching DataSource with synchronization enabled|Check qualifiers and manager selection. Multiple managers, other sources and container transactions are unsupported.|
|Propagation|REQUIRED on inspected listeners and services and managed templates|Nested declarations, suspension, savepoints and multiple physical transactions invalidate the model.|
|Runtime|One new transaction, active synchronization, afterCommit, committed completion and successful listener return|No valid checkpoint on rollback, missing callbacks, listener failure or retry.|

The startup messages EVENTGUARD_COMPATIBLE, EVENTGUARD_WARNING and EVENTGUARD_UNSUPPORTED appear in the trial diagnostics. Compatibility covers inspected settings. It cannot establish business correctness or discover every external side effect, non-bean transaction template, custom factory, direct Kafka call, programmatic transaction or async handoff. Detection of service annotations is conservative and may reject an unrelated service. Restrict use to the documented model.

## Evidence and timing

The coordinator accepts only the configured observation source for the active incarnation. The legacy headerless protocol counts as explicit. The source is a diagnostic guard against mixed instrumentation in trusted test code. A production deployment must exclude both observer and test launcher.

The automatic path registers a transaction synchronization when JDBC begins. It records commit and completion, then blocks in Kafka listener advice after the handler returns but before RECORD acknowledgement. The manual reference blocks just after the same handler returns inside a wrapper. These are different call sites in the same tested commit gap. A direct commit inside the listener or a modified error handler requires renewed ordering validation. Independent reads on either side of death, an unchanged group position, a distinct replacement, matched replay, progress and the final checks all remain mandatory.
