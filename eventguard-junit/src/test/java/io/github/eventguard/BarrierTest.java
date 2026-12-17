package io.github.eventguard;

import static org.junit.jupiter.api.Assertions.*;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;

class BarrierTest {
    private HttpRequest request(Barrier server, Barrier.Gate gate) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + gate.path))
                .header("Authorization", "Bearer " + gate.token)
                .header("Attempt", UUID.randomUUID().toString())
                .header("Observed", Instant.now().toString())
                .timeout(Duration.ofSeconds(5)).POST(HttpRequest.BodyPublishers.noBody()).build();
    }

    @Test
    void lateAuthenticatedDuplicateInvalidatesCompletedGate() throws Exception {
        try (var client = HttpClient.newHttpClient(); var server = new Barrier()) {
            var gate = server.arm("group", "event", true);
            var discard = HttpResponse.BodyHandlers.discarding();
            assertEquals(204, client.send(request(server, gate), discard).statusCode());
            gate.await(Duration.ofSeconds(1));
            assertEquals(409, client.send(request(server, gate), discard).statusCode());
            assertThrows(IllegalStateException.class, () -> server.retire(gate));
        }
    }

    @Test
    void applicationOutputCannotSupplyArbitraryDiagnostics() {
        assertNull(DockerTrial.diagnostic("EVENTGUARD_TOKEN secret"));
        assertEquals("EVENTGUARD_UNSUPPORTED", DockerTrial.diagnostic("EVENTGUARD_UNSUPPORTED secret"));
    }

    @Test
    void rejectsWrongCredentialAndIgnoresLateCleanup() throws Exception {
        try (var client = HttpClient.newHttpClient(); var server = new Barrier()) {
            var stale = server.arm("group", "event", false);
            var current = server.arm("group", "event", true);
            server.disarm(stale);
            var unauthorized = HttpRequest.newBuilder(request(server, current), (key, value) -> true)
                    .setHeader("Authorization", "Bearer " + stale.token).build();
            var discard = HttpResponse.BodyHandlers.discarding();
            assertEquals(409, client.send(unauthorized, discard).statusCode());
            assertThrows(TimeoutException.class, () -> current.await(Duration.ofMillis(10)));
            assertEquals(204, client.send(request(server, current), discard).statusCode());
        }
    }

    @Test
    void blocksFirstAndRejectsDuplicateAndStaleRequests() throws Exception {
        try (var client = HttpClient.newHttpClient(); var server = new Barrier()) {
            var first = server.arm("group", "payment", false);
            assertThrows(TimeoutException.class, () -> first.await(Duration.ofMillis(10)));
            var discard = HttpResponse.BodyHandlers.discarding();
            var waiting = client.sendAsync(request(server, first), discard);
            assertEquals(first.path, first.await(Duration.ofSeconds(3)).path());
            assertEquals(409, client.send(request(server, first), discard).statusCode());
            var next = server.arm("group", "payment", true);
            assertEquals(409, client.send(request(server, first), discard).statusCode());
            assertEquals(204, client.send(request(server, next), discard).statusCode());
            assertEquals(409, client.send(request(server, next), discard).statusCode());
            assertFalse(waiting.isDone());
        }
    }

    @Test
    void explicitHookCannotSatisfySpringGate() throws Exception {
        try (var client = HttpClient.newHttpClient(); var server = new Barrier()) {
            var gate = server.arm("group", "event", true, "spring");
            var explicit = HttpRequest.newBuilder(request(server, gate), (key, value) -> true)
                    .header("Observation", "explicit").build();
            assertEquals(409, client.send(explicit, HttpResponse.BodyHandlers.discarding()).statusCode());
            assertThrows(java.util.concurrent.ExecutionException.class, () -> gate.await(Duration.ofMillis(10)));
        }
    }

    @Test
    void authenticatedWrongOffsetInvalidatesTheProbe() throws Exception {
        try (var client = HttpClient.newHttpClient(); var server = new Barrier()) {
            var gate = server.arm("run", "probe", true, "explicit", Scenario.Experiment.AFTER_OFFSET);
            var actual = request(server, gate);
            var wrong = HttpRequest.newBuilder(actual, (key, value) -> true)
                    .uri(URI.create(actual.uri().toString().replace("/0/1/", "/0/0/"))).build();
            assertEquals(409, client.send(wrong, HttpResponse.BodyHandlers.discarding()).statusCode());
            assertTrue(gate.unexpected);
            assertThrows(java.util.concurrent.ExecutionException.class, () -> gate.await(Duration.ofSeconds(1)));
        }
    }
}
