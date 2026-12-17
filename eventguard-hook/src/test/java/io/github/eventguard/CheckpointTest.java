package io.github.eventguard;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CheckpointTest {
    @Test
    void rejectsUnexpectedProfileDestinationAndRecordBeforeSending() {
        var env = new HashMap<String, String>();
        for (String name : new String[]{"RUN_ID", "TOKEN", "INCARNATION"}) {
            env.put(name, UUID.randomUUID().toString());
        }
        String topic = env.get("RUN_ID");
        String key = UUID.randomUUID().toString();
        env.put("ROLE", "first");
        env.put("CONTROL", "http://host.testcontainers.internal:1234");
        env.put("SPRING_PROFILES_ACTIVE", "eventguard");
        assertEquals(1234, Checkpoint.endpoint(env, topic, 0, 0, key).getPort());
        assertThrows(IllegalStateException.class, () -> Checkpoint.endpoint(env, topic, 0, 0, "other/key"));
        assertThrows(IllegalStateException.class, () -> Checkpoint.endpoint(env, key, 0, 0, key));
        env.put("SPRING_PROFILES_ACTIVE", "prod,eventguard");
        assertThrows(IllegalStateException.class, () -> Checkpoint.endpoint(env, topic, 0, 0, key));
        env.put("SPRING_PROFILES_ACTIVE", "eventguard");
        env.put("CONTROL", "http://example.org:1234");
        assertThrows(IllegalStateException.class, () -> Checkpoint.endpoint(env, topic, 0, 0, key));
    }
}
