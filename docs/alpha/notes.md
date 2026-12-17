# EventGuard 0.1.0-alpha

Would your Kafka consumer charge twice after PostgreSQL commits and the JVM dies before the offset advances? EventGuard runs that crash, starts a replacement and checks the database effect, record identity and group progress.

This first alpha includes a Java 21 scenario engine, JUnit integration, Spring JDBC observation and explicit checkpoints. Try the [receipts quick start](quick-start.md). A protected consumer records one receipt. The deliberately unsafe version records two, and the test requires EventGuard to detect the violation.

Use trusted synthetic data on a [dedicated, isolated native Linux worker](isolation.md). Validation covered Ubuntu ARM64, synchronous single-record delivery, one partition and one local JDBC transaction manager. Docker Desktop failed the cleanup-port isolation check. The API may change. These tests cannot establish general exactly-once delivery.

Before use, review the [security limitations](security.md). Share [integration feedback](feedback.md) about setup time, compatibility and the evidence you needed. Report suspected vulnerabilities [privately](../../SECURITY.md).
