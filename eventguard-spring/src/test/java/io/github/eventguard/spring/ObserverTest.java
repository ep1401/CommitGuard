package io.github.eventguard.spring;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.kafka.listener.ContainerProperties.AckMode;
import org.springframework.kafka.listener.MessageListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

class ObserverTest {
    static class Manager extends AbstractPlatformTransactionManager {
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object tx, TransactionDefinition definition) {}
        @Override protected void doCommit(DefaultTransactionStatus status) {}
        @Override protected void doRollback(DefaultTransactionStatus status) {}
    }

    private final Manager manager = new Manager();
    private final TransactionTemplate template = new TransactionTemplate(manager);
    private final AtomicInteger hits = new AtomicInteger();

    @SuppressWarnings("unchecked")
    private void invoke(Runnable action) {
        var observer = new CommitObserver((record, attempt) -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            hits.incrementAndGet();
        });
        manager.addListener(observer);
        var proxy = new ProxyFactory((MessageListener<String, String>) record -> action.run());
        proxy.addAdvice(observer);
        var listener = (MessageListener<String, String>) proxy.getProxy();
        listener.onMessage(new ConsumerRecord<>("test", 0, 0, "id", "value"));
    }

    @Test
    void rejectsAmbientSynchronizationWithoutTransaction() {
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThrows(IllegalStateException.class, () -> invoke(() -> fail("Should reject before dispatch")));
            assertEquals(0, hits.get());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void onlyAfterReturn() {
        invoke(() -> {
            template.executeWithoutResult(status -> assertEquals(0, hits.get()));
            assertEquals(0, hits.get());
        });
        assertEquals(1, hits.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "disabled", "rollback", "savepoint", "suspend", "multiple", "exception"})
    void rejectsFalseCheckpoints(String problem) {
        if (problem.equals("disabled")) {
            manager.setTransactionSynchronization(AbstractPlatformTransactionManager.SYNCHRONIZATION_NEVER);
        }
        assertThrows(IllegalStateException.class, () -> invoke(() -> {
            if (problem.equals("absent")) return;
            template.executeWithoutResult(status -> {
                if (problem.equals("rollback")) status.setRollbackOnly();
                if (problem.equals("savepoint")) TransactionSynchronizationManager.getSynchronizations()
                        .forEach(sync -> sync.savepoint(new Object()));
                if (problem.equals("suspend")) TransactionSynchronizationManager.getSynchronizations()
                        .forEach(sync -> sync.suspend());
            });
            if (problem.equals("multiple")) template.executeWithoutResult(status -> {});
            if (problem.equals("exception")) throw new IllegalStateException("after commit");
        }));
        assertEquals(0, hits.get());
    }

    @Service
    static class InvalidService {
        @Async
        @Transactional(transactionManager = "other", propagation = Propagation.REQUIRES_NEW)
        public void work() {}
    }

    @Test
    void detectsUnsupportedDeclarations() {
        var declarations = new EventGuardAutoConfiguration.Declarations();
        declarations.inspect(InvalidService.class, Set.of("jdbc"));
        assertTrue(declarations.async);
        assertTrue(declarations.wrongManager);
        assertFalse(declarations.required);
    }

    @Test
    void rejectsServiceOverridesBeforeListenerStartup() {
        String db = "jdbc:postgresql://db:5432/test";
        EventGuardAutoConfiguration.requireManagedServices(java.util.List.of("broker:19092"), db);
        assertThrows(IllegalStateException.class, () -> EventGuardAutoConfiguration.requireManagedServices(
                java.util.List.of("broker:19092", "external.invalid:9092"), db));
        assertThrows(IllegalStateException.class, () -> EventGuardAutoConfiguration.requireManagedServices(
                "broker:19092", db + "?service=other"));
    }

    @Test
    void refusesUnmanagedActivation() {
        assertThrows(IllegalStateException.class, () -> EventGuardAutoConfiguration.managedEnvironment(Map.of()));
    }

    @ParameterizedTest
    @ValueSource(ints = {0,1,2,3,4,5,6,7,8,9,10})
    void preflightChecksEverySetting(int bad) {
        var result = Compatibility.check(new Compatibility.Settings(bad != 1,
                bad == 2 ? AckMode.BATCH : AckMode.RECORD, bad != 3, bad != 4, bad == 5 ? 2 : 1,
                bad == 6, bad == 7 ? 2 : 1, bad != 8, bad != 9, bad != 10));
        assertEquals(bad == 0, result.compatible());
        assertEquals(bad == 0 ? 0 : 1, result.unsupported().size());
        assertFalse(result.warnings().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"default", "eventguard", "eventguard,prod", "eventguard,production"})
    void disabledUnlessTestProfileAndOptIn(String profiles) {
        try (var context = new org.springframework.context.annotation.AnnotationConfigApplicationContext()) {
            var environment = context.getEnvironment();
            environment.setActiveProfiles(profiles.split(","));
            var properties = Map.<String, Object>of("eventguard.enabled", !profiles.equals("eventguard"));
            environment.getPropertySources().addFirst(
                    new org.springframework.core.env.MapPropertySource("unit", properties));
            context.register(EventGuardAutoConfiguration.class);
            context.refresh();
            assertFalse(context.containsBean("eventGuardPreflight"));
        }
    }
}
