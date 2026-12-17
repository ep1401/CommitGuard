# Architecture

The [worker policy](alpha/isolation.md) covers the SSH-free gateway, reaper and platform limits. A JUnit extension owns a test network, broker, database, HTTP coordinator and clients per class. Trials run sequentially. Give each run its own group, topic, account or SKU and event UUID. A single synchronous listener carries record context directly from poll through TransactionTemplate return. A separate read confirms visibility. For pre-acknowledgement crashes the first exchange is held. For position-based experiments the first call must return before progress can be confirmed. See the [scenario matrix](compatibility.md).

```mermaid
flowchart LR
 J[JUnit and authenticated HTTP] -->|Admin and producer| K[Kafka]
 J -->|read only verification| P[Postgres]
 J -->|Docker kill and replace| A[Boot JVM]
 K --> A
 A --> P
 A -->|managed gateway| J
```

```mermaid
sequenceDiagram
 participant J as JUnit
 participant A as Listener
 participant P as PostgreSQL
 participant K as Kafka
 J->>K: publish
 K->>A: deliver
 A->>P: debit in transaction
 alt before commit
 J->>A: kill while uncommitted, verify rollback
 else normal
 P-->>A: commit returned
 A->>K: acknowledge
 else after commit
 P-->>A: commit returned
 A->>J: POST and wait
 J->>P: verify committed business state
 J->>K: check group position
 J->>A: SIGKILL, verify exit and repeat reads
 J->>A: replace with same group
 K->>A: redeliver
 A->>J: same coordinates, new identity
 J-->>A: allow acknowledgement
 A->>K: sync commit
 J->>K: await next offset
 J->>P: evaluate balance and counts
 else timeout or invalid evidence
 J->>J: fail and close resources
 end
```

## Phase 4 branches

[ADR 19](adr/19.md) separates position advancement from replay. The original path remains the default. The driver validates exact topic, partition, offset, key, per-incarnation identity, source, token and boundary. A bad authenticated coordinate invalidates the gate. A duplicate publication reuses the original process and token with a new expected offset. A post-offset replacement gets a new identity and a probe key. Each branch joins RECOVERING and VERIFYING only after its own evidence checks.

```mermaid
flowchart TD
  C[Initial checkpoint] -->|before or after database commit| K[Check state and kill]
  C -->|release original| F[Confirm position one]
  F -->|after offset| K
  F -->|duplicate| D[Same key at offset one]
  K --> S[Recheck state and restart]
  S -->|unadvanced| R[Replay offset zero]
  S -->|advanced| P[Probe at offset one]
  R --> O[Confirm position one]
  P --> T[Confirm position two]
  D --> T
  O --> V[Verify business state and cleanup]
  T --> V
```

The pending-write example reads its own insert at the last ordered beforeCommit synchronization and posts to /before-commit. Independent reads must see zero committed rows on both sides of death. Replay must then commit exactly one effect. The post-offset test is a kill after a confirmed next position, with no claim of zero latency between the two. A second delivery has its own report field and is never described as replay.

## Phase 3 observation paths

The [test-only Boot auto-configuration](../eventguard-spring/src/main/java/io/github/eventguard/spring/EventGuardAutoConfiguration.java) implements a SmartLifecycle with an early phase. Resolve the registry at start because injecting it as a lifecycle dependency starts it too early. Validate the actual container, consumer factory, transaction manager and discovered declarations before installing advice. Refuse an already running listener. [ADR 17](adr/17.md) covers ordering and [ADR 18](adr/18.md) covers isolation.

```mermaid
sequenceDiagram
    participant K as Kafka container
    participant A as Advice
    participant L as Order handler
    participant D as JDBC transaction
    participant J as Coordinator
    K->>A: onMessage(record)
    A->>L: invoke
    L->>D: begin
    D-->>A: afterBegin registers synchronization
    D-->>A: afterCommit and committed completion
    L-->>A: handler returns
    A->>J: authenticated Spring checkpoint
    alt original
        J->>J: independently read SQL and group, SIGKILL and recheck
    else replay
        J-->>A: release
        A-->>K: return
        K->>K: synchronous offset commit
    end
```

CommitObserver holds one attempt per invocation and clears the thread-local in a finally block. Only the first invocation per managed JVM is eligible. Savepoints, suspension, another begin, incomplete synchronization or exceptional listener return cannot report a valid checkpoint. For the explicit reference, the test listener invokes the same Orders.receive method and calls Checkpoint.afterCommit on return. The original payment and inventory manual acknowledgement fixtures are unchanged.

The observation header must match the expected source. The controller records observation mode and preflight diagnostics. A denied preflight is an INFRASTRUCTURE_FAILURE at STARTING, with EVENTGUARD_UNSUPPORTED detail. Warnings identify limits of static inspection. No Spring dependencies or changes to the core state machine were needed.

## Module responsibilities

* [Scenario](../eventguard-core/src/main/java/io/github/eventguard/Scenario.java) is Java-only. It enforces the order, budgets, failure mapping, replay identity and complete assertion evaluation.
* [EventGuard](../eventguard-junit/src/main/java/io/github/eventguard/EventGuard.java) provides JUnit 5 parameter resolution, resource ownership, outcome assertions and JSON. DockerTrial owns application lifecycle, fault execution, independent SQL observations, Kafka offset checks and a bounded recovery policy. Broker and Barrier encapsulate Kafka and HTTP.
* [Checkpoint](../eventguard-hook/src/main/java/io/github/eventguard/Checkpoint.java) is the shared HTTP client for both application-side paths. It uses the JDK HTTP client and has no Spring or Kafka dependency.
* The example jars contain business transactions. Ledger, Stock and Points in integration-tests define schemas, setup and observations. No application types cross into the framework.

```mermaid
stateDiagram-v2
    [*] --> CREATED
    CREATED --> STARTING
    STARTING --> PUBLISHING
    PUBLISHING --> CHECKPOINT
    CHECKPOINT --> BEFORE_KILL
    BEFORE_KILL --> INJECTING
    INJECTING --> AFTER_KILL
    AFTER_KILL --> RESTARTING
    RESTARTING --> REPLAY
    REPLAY --> RECOVERING
    RECOVERING --> VERIFYING
    VERIFYING --> CLEANING
    CLEANING --> COMPLETE
    CLEANING --> FAILED
```

Every active stage may exit early to CLEANING. COMPLETE means verification ran through cleanup, including a measured business violation. FAILED means the run could not establish a valid result. Only PASSED satisfies assertPassed. The terminal classification and stage are separate.

|Outcome|Evidence|
|---|---|
|PASSED|Experiment-specific fault and delivery evidence, positive recovery, all named checks true, successful close|
|INVARIANT_VIOLATION|Complete verification with at least one false check|
|CHECKPOINT_UNREACHED|Missing or invalid initial checkpoint|
|FAULT_NOT_EXECUTED|Injection failed or death evidence missing or mismatched|
|RESTART_FAILED|Replacement startup failed or reused original identity|
|RECOVERY_TIMEOUT|Replay or progress wait expired|
|INFRASTRUCTURE_FAILURE|Other invalid evidence, observer or verification exception, setup or cleanup error|

Shared setup exceptions fail JUnit directly before any trial report exists. A failed commit witness is an invalid precondition under INFRASTRUCTURE_FAILURE. The failed stage and snapshot identify this case. Outcome classification describes where evidence failed, and cannot diagnose every underlying cause.

[Spring acknowledgement semantics](https://docs.spring.io/spring-kafka/reference/kafka/receiving-messages/message-listener-container.html), [Kafka image](https://kafka.apache.org/42/getting-started/docker/), [Testcontainers listener](https://java.testcontainers.org/modules/kafka/), [Boot BOM](https://repo.maven.apache.org/maven2/org/springframework/boot/spring-boot-dependencies/4.1.3/spring-boot-dependencies-4.1.3.pom) and [JUnit releases](https://docs.junit.org/5.14.5/release-notes.html) inform the pins. Pin JUnit 5 in the reactor for the tests and extension because Boot manages Jupiter 6 and [3.5 ended OSS support](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/).

## Wire and lifecycle contract

The driver creates a fresh topic per case. The first produced record must have partition and offset zero. The topic and group share the run UUID. A separate UUID identifies the keyed record. The broker receipt must match the expected topic and position. HTTP POST uses the path below with no payload.

```text
/after-commit/{run}/{incarnation}/{topic}/{partition}/{offset}/{event}
```

Authorization carries a per-incarnation bearer token. Attempt is a fresh transaction attempt UUID and Observed is the fixture clock instant. Each armed gate accepts one hit. Duplicate publication re-arms the same incarnation for offset one. The pending-commit branch uses /before-commit for the original. The server validates the exact path and token. Duplicate or stale requests get 409. Original listeners can receive 204 only for position-based experiments. Replacement listeners can receive 204 for the expected replay or probe. The payment and inventory fixtures treat hook errors as fatal and exit with code 70, which cannot satisfy the kill check. Spring or other listener error handlers may behave differently. A blocking request remains open until death or timeout. The adapter retires the gate atomically after stopping its owner. An authenticated mismatch before retirement invalidates the result. Only the runner invokes Docker.

The app waits up to 60 seconds for the HTTP response with a five-second connect timeout. Blocked paths require confirmed death within 45 seconds of starting publication. The adapter uses 45-second observation windows, 500 ms checkpoint waits with liveness checks and 200 ms condition polling. The engine bounds callbacks to 180 seconds total plus 20 seconds for close by default. The example has a 420-second JUnit method limit and a 480-second Failsafe fork limit. Individual Admin RPCs may extend the polling window. Docker calls still rely on daemon timeouts. A Java process is the application container entry point. Successful Docker kill, stopped state, exit 137 and a negative OOM flag together provide death evidence in this trusted environment.

The safe path uses PostgreSQL conflict handling on the consumer and payment pair. Conflict returns from the transaction callback without mutating the account. The listener still reports the attempt and acknowledges the record. This verifies actual listener replay even when the ledger is unchanged. The unsafe path bypasses only the uniqueness gate.

## Proof boundaries

Reports cover per-trial stages after shared infrastructure startup. For earlier failures consult Maven and Failsafe. JSON includes a fixed set of application diagnostic codes and the supplied snapshots. Payment and inventory use explicit manual immediate acknowledgement with synchronous commits. Rewards uses RECORD acknowledgement. The poll thread runs the entire callback. A changed container factory or listener error policy requires renewed validation. In replay experiments the driver requires replay evidence before accepting the recovered position. It does not model a second independent consumer or a hostile coordinator client.
