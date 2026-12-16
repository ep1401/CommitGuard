package harness;

import io.github.eventguard.Checkpoint;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import shop.Awards;
import shop.Orders;
import shop.Rewards;

/** The automatic path starts the ordinary application. Only controls use this alternate listener. */
@SpringBootApplication

public class TestHost {
    @Bean
    static Awards awards(JdbcTemplate jdbc) {
        return System.getenv("MODE").endsWith("_UNSAFE") ? new UnsafeAwards(jdbc) : new Awards(jdbc);
    }

    private final Orders orders;

    private final TransactionTemplate transaction;
    private final JdbcTemplate jdbc;

    public TestHost(Awards awards, PlatformTransactionManager manager, JdbcTemplate jdbc) {
        this.transaction = new TransactionTemplate(manager);
        this.jdbc = jdbc;
        this.orders = new Orders(awards);
    }

    public static void main(String[] args) {
        String mode = System.getenv("MODE");
        if ("RESTART_FAIL".equals(mode) && "replay".equals(System.getenv("ROLE"))) {
            throw new IllegalStateException("Deliberate replacement startup failure");
        }
        if ("BAD_CONFIG".equals(mode)) {
            SpringApplication.run(Rewards.class, "--spring.kafka.consumer.enable-auto-commit=true");
        } else if ("true".equals(System.getenv("EVENTGUARD_ENABLED")) && !mode.endsWith("_UNSAFE")) {
            Rewards.main(args);
        } else {
            SpringApplication.run(TestHost.class, args);
        }
    }

    @KafkaListener(topics = "${orders.topic}", groupId = "${orders.group}")
    public void reference(ConsumerRecord<String, String> record) throws Exception {
        if ("BEFORE_COMMIT".equals(System.getenv("EVENTGUARD_BOUNDARY")) && "first".equals(System.getenv("ROLE"))) {
            transaction.executeWithoutResult(status -> {
                orders.receive(record);
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public int getOrder() {
                        return Integer.MAX_VALUE;
                    }

                    @Override
                    public void beforeCommit(boolean readOnly) {
                        var points = jdbc.queryForObject("select points from awards where order_id=?",
                                Integer.class, UUID.fromString(record.key()));
                        if (!Integer.valueOf(record.value()).equals(points)) {
                            throw new IllegalStateException("Missing pending credit");
                        }
                        try {
                            Checkpoint.beforeCommit(record.topic(), record.partition(), record.offset(),
                                    record.key(), UUID.randomUUID());
                        } catch (Exception failure) {
                            throw new IllegalStateException("Before-commit barrier aborted", failure);
                        }
                        throw new IllegalStateException("Original barrier must never release");
                    }
                });
            });
            return;
        }
        orders.receive(record);
        if ("true".equals(System.getenv("EVENTGUARD_ENABLED"))) return;
        Checkpoint.afterCommit(record.topic(), record.partition(), record.offset(), record.key(), UUID.randomUUID());
        if ("NO_PROGRESS".equals(System.getenv("MODE"))) {
            // The replacement cannot return to the container within the progress budget.
            new CountDownLatch(1).await(30, TimeUnit.SECONDS);
            throw new IllegalStateException("Controller failed to stop stalled replay");
        }
    }
}
