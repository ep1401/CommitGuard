package io.github.eventguard.spring;

import java.util.UUID;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.transaction.TransactionExecution;
import org.springframework.transaction.TransactionExecutionListener;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Correlation exists only during one synchronous onMessage invocation. */
final class CommitObserver implements TransactionExecutionListener, MethodInterceptor {
    interface Sink {
        void checkpoint(ConsumerRecord<?, ?> record, UUID attempt) throws Exception;
    }

    private static final class Attempt implements TransactionSynchronization {
        final UUID id = UUID.randomUUID();
        int begins;
        boolean committed;
        boolean completed;
        boolean invalid;

        @Override public void suspend() { invalid = true; }
        @Override public void savepoint(Object savepoint) { invalid = true; }
        @Override public void afterCommit() { committed = true; }
        @Override public void afterCompletion(int status) { completed = status == STATUS_COMMITTED; }
    }

    private final ThreadLocal<Attempt> current = new ThreadLocal<>();
    private final Sink sink;
    // One record per managed process. Never let a retry hide a failed first observation.
    private final java.util.concurrent.atomic.AtomicBoolean entered = new java.util.concurrent.atomic.AtomicBoolean();

    CommitObserver(Sink sink) {
        this.sink = sink;
    }

    @Override
    public void afterBegin(TransactionExecution tx, Throwable failure) {
        var attempt = current.get();
        if (attempt == null) {
            return;
        }
        if (++attempt.begins != 1 || failure != null || !tx.isNewTransaction() || tx.isNested()
                || !TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()) {
            attempt.invalid = true;
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(attempt);
    }

    @Override
    public Object invoke(MethodInvocation invocation) throws Throwable {
        if (!invocation.getMethod().getName().equals("onMessage")) {
            return invocation.proceed();
        }
        if (!(invocation.getArguments()[0] instanceof ConsumerRecord<?, ?> record)
                || !entered.compareAndSet(false, true) || TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException("EventGuard requires a single record outside any ambient transaction");
        }
        var attempt = new Attempt();
        current.set(attempt);
        try {
            Object result = invocation.proceed();
            if (attempt.invalid || attempt.begins != 1 || !attempt.committed || !attempt.completed
                    || TransactionSynchronizationManager.isActualTransactionActive()
                    || TransactionSynchronizationManager.isSynchronizationActive()) {
                throw new IllegalStateException("EventGuard needs exactly one synchronized JDBC commit on this thread");
            }
            sink.checkpoint(record, attempt.id);
            return result;
        } finally {
            current.remove();
        }
    }
}
