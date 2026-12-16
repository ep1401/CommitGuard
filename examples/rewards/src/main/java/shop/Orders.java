package shop;

import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class Orders {
    private final Awards awards;

    public Orders(Awards awards) {
        this.awards = awards;
    }

    @KafkaListener(topics = "${orders.topic}", groupId = "${orders.group}")
    public void receive(ConsumerRecord<String, String> order) {
        awards.credit(UUID.fromString(order.key()), Integer.parseInt(order.value()));
    }
}
