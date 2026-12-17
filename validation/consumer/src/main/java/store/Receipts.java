package store;

import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.transaction.annotation.Transactional;

@SpringBootApplication
public class Receipts {
    public static void main(String[] args) {
        SpringApplication.run(Receipts.class, args);
    }

    private final JdbcTemplate jdbc;
    private final boolean deduplicate;

    public Receipts(JdbcTemplate jdbc, @Value("${receipts.deduplicate:true}") boolean deduplicate) {
        this.jdbc = jdbc;
        this.deduplicate = deduplicate;
    }

    @KafkaListener(topics = "${receipts.topic}", groupId = "${receipts.group}")
    @Transactional
    public void record(ConsumerRecord<String, String> order) {
        UUID id = UUID.fromString(order.key());
        jdbc.update("insert into receipts(order_id, amount, dedup_key) values (?, ?, ?) on conflict do nothing",
                id, Integer.parseInt(order.value()), deduplicate ? id : null);
    }
}
