package io.github.eventguard.spring;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.transaction.TransactionDefinition.*;

import java.util.UUID;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.kafka.listener.MessageListener;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.Network;
import org.testcontainers.postgresql.PostgreSQLContainer;

class PostgresBoundaryIT {
    private static final Network NETWORK = Network.newNetwork();
    private static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres@sha256:af0fdbc877fc571fd90e131fc083cd84b6ab35e2123a34192592c016cffb8428")
            .withNetwork(NETWORK)
            .withPassword(UUID.randomUUID().toString())
            .withCreateContainerCmdModifier(io.github.eventguard.TestDocker::loopback);
    private static DriverManagerDataSource source;

    @BeforeAll
    static void initialize() {
        io.github.eventguard.TestDocker.check();
        DB.start();
        source = new DriverManagerDataSource(DB.getJdbcUrl() + "?connectTimeout=5&socketTimeout=5",
                DB.getUsername(), DB.getPassword());
        new JdbcTemplate(source).execute("create table effects (trial uuid, kind text)");
    }

    @AfterAll
    static void cleanup() {
        try (var network = NETWORK; var database = DB) {
            // Close the client container before its private bridge.
        }
    }

    @ParameterizedTest
    @Timeout(30)
    @CsvSource({"normal,1", "nested,1", "requiresNew,1", "suspended,2", "rollback,0", "multiple,2", "async,1"})
    @SuppressWarnings("unchecked")
    void onlyOneSynchronousCommitIsEligible(String path, int rows) {
        var id = UUID.randomUUID();
        var manager = new DataSourceTransactionManager(source);
        var hits = new AtomicInteger();
        var observer = new CommitObserver((record, attempt) -> hits.incrementAndGet());
        manager.addListener(observer);
        var outer = new TransactionTemplate(manager);
        var inner = new TransactionTemplate(manager);
        var jdbc = new JdbcTemplate(source);
        Runnable write = () -> jdbc.update("insert into effects values (?,?)", id, "outer");
        Runnable other = () -> jdbc.update("insert into effects values (?,?)", id, "other");
        MessageListener<String, String> target = record -> {
            if (path.equals("async")) {
                var task = new FutureTask<Void>(() -> outer.executeWithoutResult(tx -> write.run()), null);
                Thread.startVirtualThread(task);
                try {
                    task.get(10, TimeUnit.SECONDS);
                } catch (Exception error) {
                    throw new AssertionError(error);
                }
                return;
            }
            outer.executeWithoutResult(tx -> {
                write.run();
                switch (path) {
                    case "nested" -> {
                        inner.setPropagationBehavior(PROPAGATION_NESTED);
                        inner.executeWithoutResult(nested -> {
                            assertTrue(nested.hasSavepoint());
                            other.run();
                            nested.setRollbackOnly();
                        });
                    }
                    case "requiresNew" -> {
                        inner.setPropagationBehavior(PROPAGATION_REQUIRES_NEW);
                        inner.executeWithoutResult(fresh -> {
                            assertTrue(fresh.isNewTransaction());
                            other.run();
                        });
                        tx.setRollbackOnly();
                    }
                    case "suspended" -> {
                        inner.setPropagationBehavior(PROPAGATION_NOT_SUPPORTED);
                        inner.executeWithoutResult(nonTx -> {
                            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
                            other.run();
                        });
                    }
                    case "rollback" -> tx.setRollbackOnly();
                }
            });
            if (path.equals("multiple")) outer.executeWithoutResult(tx -> other.run());
        };
        var proxy = new ProxyFactory(target);
        proxy.addAdvice(observer);
        var listener = (MessageListener<String, String>) proxy.getProxy();
        var record = new ConsumerRecord<>("test", 0, 0, id.toString(), "value");
        if (path.equals("normal")) {
            listener.onMessage(record);
            assertEquals(1, hits.get());
        } else {
            var error = assertThrows(IllegalStateException.class, () -> listener.onMessage(record));
            assertTrue(error.getMessage().contains("exactly one synchronized JDBC commit"));
            assertEquals(0, hits.get());
        }
        assertEquals(rows, jdbc.queryForObject("select count(*) from effects where trial=?", Integer.class, id));
        if (path.equals("requiresNew") || path.equals("nested")) {
            assertEquals(path.equals("nested") ? "outer" : "other",
                    jdbc.queryForObject("select kind from effects where trial=?", String.class, id));
        }
    }
}
