package io.github.eventguard;

import static java.util.concurrent.TimeUnit.SECONDS;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.GroupIdNotFoundException;
import org.apache.kafka.common.serialization.StringSerializer;

final class Broker implements AutoCloseable {
    private final Admin admin;
    private final KafkaProducer<String, String> producer;

    Broker(String bootstrap) {
        Map<String, Object> config = Map.of("bootstrap.servers", bootstrap, "request.timeout.ms", 5000);
        admin = Admin.create(config);
        try {
            producer = new KafkaProducer<>(config, new StringSerializer(), new StringSerializer());
        } catch (RuntimeException failure) {
            admin.close(Duration.ofSeconds(5));
            throw failure;
        }
    }

    void create(String run) throws Exception {
        admin.createTopics(List.of(new NewTopic(run, 1, (short) 1))).all().get(20, SECONDS);
    }

    boolean assigned(String run) throws Exception {
        try {
            var group = admin.describeConsumerGroups(List.of(run)).describedGroups().get(run).get(10, SECONDS);
            return group.members().size() == 1 && group.members().iterator().next()
                    .assignment().topicPartitions().contains(new TopicPartition(run, 0));
        } catch (ExecutionException e) {
            if (e.getCause() instanceof GroupIdNotFoundException) {
                return false;
            }
            throw e;
        }
    }

    void publish(String run, UUID event, String value) throws Exception {
        publish(run, event, value, 0);
    }

    void publish(String run, UUID event, String value, long expected) throws Exception {
        var receipt = producer.send(new ProducerRecord<>(run, 0, event.toString(), value)).get(15, SECONDS);
        if (!run.equals(receipt.topic()) || receipt.offset() != expected || receipt.partition() != 0) {
            throw new IllegalStateException("Unexpected Kafka record position");
        }
    }

    // A missing group offset differs from an explicit next position of zero.
    Long offset(String run) throws Exception {
        var offsets = admin.listConsumerGroupOffsets(run).partitionsToOffsetAndMetadata().get(10, SECONDS);
        var value = offsets.get(new TopicPartition(run, 0));
        return value == null ? null : value.offset();
    }

    @Override
    public void close() {
        try {
            producer.close(Duration.ofSeconds(5));
        } finally {
            admin.close(Duration.ofSeconds(5));
        }
    }
}
