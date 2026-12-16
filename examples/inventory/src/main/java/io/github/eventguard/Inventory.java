package io.github.eventguard;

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

/** Disposable test application. Each run owns a SKU and a reservation. */
@SpringBootApplication
@Profile("eventguard")
public class Inventory {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final String run = UUID.fromString(System.getenv("RUN_ID")).toString();

    public Inventory(JdbcTemplate jdbc, PlatformTransactionManager manager) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(manager);
    }

    public static void main(String[] args) {
        SpringApplication.run(Inventory.class, args);
    }

    @KafkaListener(topics = "${RUN_ID}")
    public void reserve(ConsumerRecord<String, String> record, Acknowledgment ack) {
        try {
            UUID reservation = UUID.fromString(record.key());
            int units = Integer.parseInt(record.value());
            UUID attempt = UUID.randomUUID();
            transaction.executeWithoutResult(status -> {
                int created = jdbc.update("""
                        insert into reservations(sku, reservation_id, units) values (?,?,?)
                        on conflict (sku, reservation_id) do nothing
                        """, run, reservation, units);
                if (created == 1 && jdbc.update("""
                        update stock set available=available-? where sku=? and available>=?
                        """, units, run, units) != 1) {
                    throw new IllegalStateException("Insufficient stock");
                }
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
