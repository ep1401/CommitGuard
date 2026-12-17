# Compatibility and evidence matrix

The Phase 4 reference stack uses Java 21, Maven 3.9, Boot 4.1.3, Spring Kafka 4.1.3, Spring transactions 7.0.11, JUnit Jupiter 5.14.5, Testcontainers 2.0.5, Kafka 4.2.2, PostgreSQL 17.6 and pgJDBC 42.7.14. The full suite ran on Apple silicon Docker Desktop and [GitHub Actions Ubuntu](phase-4-results.md#hosted-verification). Other versions and environments require separate verification.

The [isolated Linux candidate](alpha/isolation.md) uses the Kafka 4.4.0 broker, 4.2.2 client, PostgreSQL 17.12-alpine and Temurin 21 JRE Noble. The Docker adapter requires a local socket, loopback host and managed service addresses. Remote TCP and SSH daemons are rejected. See [candidate verification](alpha/verification.md) for local coverage. Hosted verification applies to Phase 4.

|Scenario|Supported observation|Independent PostgreSQL evidence|Kafka group position and delivery|Final oracle|
|---|---|---|---|---|
|BEFORE_COMMIT|Explicit beforeCommit callback in rewards|Write visible inside original transaction, zero committed rows on both sides of death|Absent or zero, same record in fresh process, then one|One award, seven total|
|AFTER_COMMIT|Automatic JDBC RECORD or explicit|One effect independently visible before and after death|Absent or zero, same record in fresh process, then one|One effect. Unsafe control must double it|
|DUPLICATE|Explicit, same application|One effect after first record|One before second send, same key and value at offset one, then two. No kill or replay|One effect, or two for unsafe control|
|AFTER_OFFSET|Explicit, fresh probe key|Original effect unchanged across death|One before and after death. Replacement must accept the new record at one and advance to two|Original award remains one|

Offsets are next positions. The post-offset experiment kills after independent Admin confirmation. The gap from acknowledgement to kill is unbounded within the configured scenario budget. It does not isolate the instant of a remote write. The probe is a real business input with a different UUID. Only the original key's effect is asserted. A mismatched authenticated callback invalidates the trial. Passing this experiment cannot exclude all future redeliveries.

|Application model|Status|
|---|---|
|One synchronous listener, one partition, UUID key and string value|Reference adapter contract|
|Manual immediate acknowledgement|Explicit hook before acknowledge only|
|Single Spring JDBC REQUIRED transaction with RECORD acknowledgement|Automatic after-commit observation|
|JPA and JSON|One [external explicit integration](external-validation.md), no general automatic support|
|Savepoint nesting, suspension, REQUIRES_NEW, rollback, multiple transactions or async handoff|Rejected by automatic observation in PostgreSQL tests|
|Batch listeners, external offsets, XA, async acknowledgements, concurrent partitions|Unsupported|

Preflight diagnostics describe inspected configuration. A runtime callback and independent evidence remain mandatory. See [Spring constraints](spring.md) and [trust boundary](guarantees-and-limitations.md).
