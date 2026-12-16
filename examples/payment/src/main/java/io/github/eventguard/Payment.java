package io.github.eventguard;

import java.math.BigDecimal;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Disposable test application. Each run owns one account and one payment. */
@SpringBootApplication
@Profile("eventguard")
public class Payment {
    enum Mode { UNSAFE, IDEMPOTENT }

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final Mode mode = Mode.valueOf(System.getenv("MODE"));
    private final String run = UUID.fromString(System.getenv("RUN_ID")).toString();

    public Payment(JdbcTemplate jdbc, PlatformTransactionManager manager) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(manager);
    }

    public static void main(String[] args) {
        SpringApplication.run(Payment.class, args);
    }

    @KafkaListener(topics = "${RUN_ID}")
    public void debit(ConsumerRecord<String, String> record, Acknowledgment ack) {
        try {
            UUID payment = UUID.fromString(record.key());
            BigDecimal amount = new BigDecimal(record.value());
            UUID attempt = UUID.randomUUID();
            transaction.executeWithoutResult(status -> {
                if (mode == Mode.IDEMPOTENT && jdbc.update("""
                        insert into processed_events(consumer_id,event_id) values (?,?)
                        on conflict do nothing
                        """, run, payment) == 0) {
                    return;
                }
                if (jdbc.update("update accounts set balance=balance-? where account_id=?", amount, run) != 1) {
                    throw new IllegalStateException("Missing account");
                }
                jdbc.update("insert into ledger_entries(payment_id,account_id,amount) values (?,?,?)",
                        payment, run, amount);
            });
            Checkpoint.afterCommit(record.topic(), record.partition(), record.offset(), record.key(), attempt);
            ack.acknowledge();
        } catch (Exception failure) {
            // Never let listener error recovery skip the record or acknowledge a failed barrier.
            System.err.println("Fixture aborted " + failure.getClass().getName());
            Runtime.getRuntime().halt(70);
        }
    }
}
