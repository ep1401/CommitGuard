# Acceptance contract

The original explicit fixtures use a Java 21 synchronous Spring Kafka record listener, one partition, one group member, auto commit off, MANUAL_IMMEDIATE sync on listener thread, one local JDBC transaction. Exclude retries as a success signal, batching, async effects, nested transactions, multiple managers, external offsets and rebalances beyond member replacement.

A commit invocation is a request. Normal transaction return indicates acknowledgement. A separate connection must see the debit before and after death. Lost responses remain unknown. Require offset absent or zero both times, SIGKILL exit 137 without OOM, fresh process reporting identical record, then offset one. Require unsafe 800 and two entries (violation), protected 900 and one entry and marker (pass). A different-offset business duplicate is a separate experiment. No finite observation establishes future correctness.

Trusted local Docker only. Use disposable data, random credentials, a gateway-scoped coordinator and ephemeral network. Kafka and PostgreSQL bind to host loopback. Ryuk also binds loopback. Desktop can route containers to that port. Require the [isolated Linux worker](alpha/isolation.md). Never supply production endpoints. The app has no Docker socket. Container admins can inspect environment variables. Treat logs as private. A stalled Docker daemon may require external CI timeout and resource reaper.

## Phase 2

The same contract now covers inventory. Three units reserved from ten must leave seven, with one reservation and three units recorded. A false commit witness invalidates the run even when a final-state predicate would have passed. Kafka and the application are trusted to use the supplied test profile. The hook establishes ordering only for the shown synchronous path.

* The adapter builds fresh containers and a private network. SIGKILL targets only its original application object after checking the random run label, role and running state. Deployment credentials, external endpoints and host PIDs are outside the API. The tested images use [digest references](alpha/images.txt). Helper overrides are test-scoped. Verify active substitutions on each Docker host.
* Every execution attempts close. The Docker adapter closes the application, queries containers with the run label and disarms its own gate. A close failure invalidates even an expected negative control. Shared services close after the class. Docker daemon loss or an uninterruptible callback may leave work behind until resource reaping. Run disposable trusted code only.
* The callback and shutdown budgets cover the core. Shared environment setup, Maven downloads, report serialization and class teardown are outside those budgets. Use the Failsafe and CI limits as outer safeguards. Very small budgets can prevent startup or verification.
* Reports serialize the application-provided snapshots and check names. Only provide report-safe records. Avoid raw payloads, tokens, credentials and customer identifiers. The bundled fixtures use synthetic UUIDs. Exception messages are omitted deliberately.
* The concurrency contract is sequential trials within one extension. The adapter assumes fresh topic partition zero and offset zero with a UUID key and string value. Business checks are only as strong as the supplied oracle. Arbitrary third-party adapters can lie about evidence. This is a test framework for trusted local fixtures.

## Phase 3 automatic path

Automatic observation supports the [documented Spring model](spring.md) with RECORD acknowledgement. The explicit fixtures continue to exercise MANUAL_IMMEDIATE. Both require synchronous commits. Static compatibility is a check of visible declarations and settings. Only runtime callbacks, an authenticated matching checkpoint and independent SQL and Kafka evidence can establish this experiment's result. Neither source labels nor log diagnostics authenticate untrusted Java code.

A callback only records completion. The barrier runs after listener return within the adapter advice. Work between commit and listener return therefore precedes the barrier. This cannot test an earlier crash within that work. A listener that acknowledges or commits directly, delegates work asynchronously or depends on multiple transaction managers needs a different validated boundary. The adapter accepts only one attempt per application process. It does not model retry success after an invalid first attempt.

Automatic activation requires separate test packaging, an explicit environment opt-in, an active eventguard profile without prod or production, a managed checkpoint URL and fresh credentials. Do not include the test launcher in production or use real broker or database overrides. All hook calls require the SPRING_PROFILES_ACTIVE environment variable to equal eventguard. The driver narrows application diagnostics to fixed codes and safe messages. Treat complete logs and reports as sensitive.

## Phase 4 boundaries

The [matrix](compatibility.md) defines which experiments require replay. Only the original database-gap scenarios demand it. A successful retry at another offset cannot stand in for replay. The producer validates both broker receipts and the coordinator authenticates the expected record and attempt. UUIDs, source headers and labels provide correlation inside a trusted disposable environment. They do not attest arbitrary third-party instrumentation.

The explicit beforeCommit test checks a write from the transaction's own connection, independent invisibility before and after death, and one committed effect after replay. It cannot locate an exact network packet or infer an ambiguous remote commit result. The offset-confirmed experiment uses a bounded probe. It does not detect arbitrary duplicates that occur later. The duplicate experiment deliberately injects no process failure. It requires both distinct record deliveries and both independent progress observations.

The real JDBC suite exercises a nested savepoint rollback, an independently committed inner transaction with outer rollback, suspension and nontransactional work, rollback, sequential commits and off-thread execution. These are observer rejection tests, not evidence that arbitrary application topologies can be classified statically. Rejection at runtime cannot undo effects that already committed.
