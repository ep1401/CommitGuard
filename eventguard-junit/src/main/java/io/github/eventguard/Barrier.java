package io.github.eventguard;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** One-shot authenticated checkpoints. The first exchange stays open until teardown. */
final class Barrier implements AutoCloseable {
    record Hit(String path, UUID attempt, Instant observed) {}

    final class Gate {
        final String token;
        final String incarnation;
        final boolean release;
        volatile boolean unexpected;
        final String path;
        final String recordId;
        final String source;
        final boolean replay;
        private final CompletableFuture<Hit> hit = new CompletableFuture<>();

        Gate(String run, String event, boolean replay, String source, Scenario.Experiment experiment, Gate previous) {
            token = previous == null ? UUID.randomUUID().toString() : previous.token;
            incarnation = previous == null ? UUID.randomUUID().toString() : previous.incarnation;
            release = replay || experiment.advancesFirst();
            boolean next = previous != null || (replay && experiment == Scenario.Experiment.AFTER_OFFSET);
            boolean before = !replay && experiment == Scenario.Experiment.BEFORE_COMMIT;
            this.source = source;
            this.replay = replay;
            recordId = run + (next ? "/0/1/" : "/0/0/") + event;
            path = (before ? "/before-commit/" : "/after-commit/") + run + "/" + incarnation + "/" + recordId;
        }

        Hit await(Duration timeout) throws Exception {
            return hit.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    private final HttpServer server;
    private HttpExchange pending;
    private Gate active;

    Barrier() throws IOException {
        this("127.0.0.1");
    }

    Barrier(String address) throws IOException {
        server = HttpServer.create(new InetSocketAddress(address, 0), 4);
        server.createContext("/", this::accept);
        server.start();
    }

    String gateway() {
        var address = server.getAddress().getAddress();
        return address.isLoopbackAddress() ? "host-gateway" : address.getHostAddress();
    }

    int port() {
        return server.getAddress().getPort();
    }

    synchronized Gate arm(String run, String event, boolean replay) {
        return arm(run, event, replay, "explicit");
    }

    synchronized Gate arm(String run, String event, boolean replay, String source) {
        return arm(run, event, replay, source, Scenario.Experiment.AFTER_COMMIT);
    }

    synchronized Gate arm(String run, String event, boolean replay, String source, Scenario.Experiment experiment) {
        active = new Gate(run, event, replay, source, experiment, null);
        return active;
    }

    synchronized Gate duplicate(Gate first, String run, String event) {
        if (active != first || first.unexpected || !first.hit.isDone()) {
            throw new IllegalStateException("First delivery incomplete");
        }
        active = new Gate(run, event, false, first.source, Scenario.Experiment.DUPLICATE, first);
        return active;
    }

    synchronized void disarm(Gate owner) {
        if (owner == null || active != owner) {
            return;
        }
        active = null;
        if (pending != null) {
            pending.close();
            pending = null;
        }
    }

    // The final check and retirement must be atomic with respect to accept().
    synchronized void retire(Gate owner) {
        if (owner == null) return;
        if (active != owner) throw new IllegalStateException("Checkpoint ownership changed");
        disarm(owner);
        if (owner.unexpected) throw new IllegalStateException("Unexpected authenticated checkpoint");
    }

    private synchronized void accept(HttpExchange exchange) throws IOException {
        var headers = exchange.getRequestHeaders();
        String source = headers.getFirst("Observation");
        if (active != null && active.source.equals(source == null ? "explicit" : source)
                && exchange.getRequestMethod().equals("POST")
                && exchange.getRequestURI().toString().equals(active.path)
                && ("Bearer " + active.token).equals(headers.getFirst("Authorization"))) {
            try {
                Hit hit = new Hit(active.path, UUID.fromString(headers.getFirst("Attempt")),
                        Instant.parse(headers.getFirst("Observed")));
                if (active.hit.complete(hit)) {
                    if (!active.release) {
                        pending = exchange;
                        return;
                    }
                    exchange.sendResponseHeaders(204, -1);
                    exchange.close();
                    return;
                }
            } catch (RuntimeException malformed) {
                active.hit.completeExceptionally(malformed);
            }
        }
        if (active != null && ("Bearer " + active.token).equals(headers.getFirst("Authorization"))) {
            active.unexpected = true;
            active.hit.completeExceptionally(new IllegalStateException("Unexpected authenticated checkpoint"));
        }
        exchange.sendResponseHeaders(409, -1);
        exchange.close();
    }

    @Override
    public void close() {
        server.stop(0);
        synchronized (this) {
            disarm(active);
        }
    }
}
