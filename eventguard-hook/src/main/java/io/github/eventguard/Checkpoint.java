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

    private static void send(String topic, int partition, long offset, String key, UUID attempt, String source, String boundary)
            throws Exception {
        String run = UUID.fromString(System.getenv("RUN_ID")).toString();
        String path = "/" + boundary + "/" + run + "/" + System.getenv("INCARNATION") + "/"
                + topic + "/" + partition + "/" + offset + "/" + key;
        HttpRequest request = HttpRequest.newBuilder(URI.create(System.getenv("CONTROL") + path))
                .timeout(Duration.ofSeconds(60))
                .header("Authorization", "Bearer " + System.getenv("TOKEN"))
                .header("Observation", source)
                .header("Attempt", attempt.toString())
                .header("Observed", Instant.now().toString())
                .POST(HttpRequest.BodyPublishers.noBody()).build();
        try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            int status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (!java.util.Set.of("replay", "progress").contains(System.getenv("ROLE")) || status != 204) {
                throw new IllegalStateException("Checkpoint rejected");
            }
        }
    }
}
