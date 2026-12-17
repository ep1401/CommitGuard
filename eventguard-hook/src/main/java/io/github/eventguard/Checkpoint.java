package io.github.eventguard;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** Test profile only. Call synchronously after transaction return, before listener acknowledgement. */
public final class Checkpoint {
    private Checkpoint() {}

    public static void afterCommit(String topic, int partition, long offset, String key, UUID attempt) throws Exception {
        send(topic, partition, offset, key, attempt, "explicit", "after-commit");
    }

    public static void springCommit(String topic, int partition, long offset, String key, UUID attempt) throws Exception {
        send(topic, partition, offset, key, attempt, "spring", "after-commit");
    }

    /** Call only inside a test transaction, immediately before its commit. */
    public static void beforeCommit(String topic, int partition, long offset, String key, UUID attempt) throws Exception {
        send(topic, partition, offset, key, attempt, "explicit", "before-commit");
    }

    static URI endpoint(java.util.Map<String, String> env, String topic, int partition, long offset, String key) {
        String control = env.getOrDefault("CONTROL", "");
        if (!"eventguard".equals(env.get("SPRING_PROFILES_ACTIVE"))
                || !control.matches("http://host[.]testcontainers[.]internal:[1-9][0-9]{0,4}")
                || URI.create(control).getPort() > 65535
                || !java.util.Set.of("first", "replay", "progress").contains(env.getOrDefault("ROLE", ""))
                || !topic.equals(env.get("RUN_ID")) || partition != 0 || offset < 0 || offset > 1) {
            throw new IllegalStateException("Expected a managed test record and checkpoint endpoint");
        }
        for (String id : new String[]{topic, key, env.get("TOKEN"), env.get("INCARNATION")}) {
            if (id == null || !id.matches("[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}")) {
                throw new IllegalStateException("Invalid managed identity");
            }
        }
        return URI.create(control);
    }

    private static void send(String topic, int partition, long offset, String key, UUID attempt, String source, String boundary)
            throws Exception {
        URI base = endpoint(System.getenv(), topic, partition, offset, key);
        String run = topic;
        String path = "/" + boundary + "/" + run + "/" + System.getenv("INCARNATION") + "/"
                + topic + "/" + partition + "/" + offset + "/" + key;
        HttpRequest request = HttpRequest.newBuilder(base.resolve(path))
                .timeout(Duration.ofSeconds(60))
                .header("Authorization", "Bearer " + System.getenv("TOKEN"))
                .header("Observation", source)
                .header("Attempt", attempt.toString())
                .header("Observed", Instant.now().toString())
                .POST(HttpRequest.BodyPublishers.noBody()).build();
        try (HttpClient client = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).connectTimeout(Duration.ofSeconds(5)).build()) {
            int status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (!java.util.Set.of("replay", "progress").contains(System.getenv("ROLE")) || status != 204) {
                throw new IllegalStateException("Checkpoint rejected");
            }
        }
    }
}
