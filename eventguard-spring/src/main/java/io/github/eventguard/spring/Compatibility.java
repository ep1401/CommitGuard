package io.github.eventguard.spring;

import java.util.ArrayList;
import java.util.List;
import org.springframework.kafka.listener.ContainerProperties.AckMode;
import org.springframework.transaction.annotation.Propagation;

/** Static configuration evidence only. Runtime synchronization and SQL checks remain mandatory. */
public record Compatibility(List<String> unsupported, List<String> warnings) {
    public Compatibility {
        unsupported = List.copyOf(unsupported);
        warnings = List.copyOf(warnings);
    }

    public boolean compatible() {
        return unsupported.isEmpty();
    }

    public record Settings(boolean autoCommitDisabled, AckMode ack, boolean synchronousCommits,
                           boolean record, int concurrency, boolean async, int managers,
                           boolean localJdbc, boolean synchronization, boolean requiredOnly) {}

    public static Compatibility check(Settings s) {
        var errors = new ArrayList<String>();
        if (!s.autoCommitDisabled()) errors.add("Explicitly disable enable.auto.commit");
        if (s.ack() != AckMode.RECORD) errors.add("Use the explicit hook for non-RECORD acknowledgement");
        if (!s.synchronousCommits()) errors.add("Offset commits must be synchronous");
        if (!s.record()) errors.add("Only record listeners are supported");
        if (s.concurrency() != 1) errors.add("Listener concurrency must be one");
        if (s.async()) errors.add("Async handlers, replies and acknowledgements are unsupported");
        if (s.managers() != 1) errors.add("Exactly one transaction manager is required");
        if (!s.localJdbc()) errors.add("Select the sole local JDBC manager and matching DataSource");
        if (!s.synchronization()) errors.add("Enable transaction synchronization");
        if (!s.requiredOnly()) errors.add("Only " + Propagation.REQUIRED + " propagation is supported");
        return new Compatibility(errors, List.of("Background work and direct consumer commits cannot be excluded"));
    }
}
