package io.github.eventguard;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeoutException;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/** Has no API accepting an external container ID, Docker command or service endpoint. */
final class DockerTrial<T> implements Scenario.Sequence<T> {
    static final String JAVA = "eclipse-temurin@sha256:db4cf61361c5cea7f09b6bbfecfc909f5be488e00f8fb03a17c4426df1e05a25";
    private static final String OWNER = "io.github.eventguard.owner";
    private static final Duration LIMIT = Duration.ofSeconds(45);
    final String run = UUID.randomUUID().toString();
    final String mode;
    final Map<String, Long> offsets = Collections.synchronizedMap(new LinkedHashMap<>());
    Scenario.Experiment experiment = Scenario.Experiment.AFTER_COMMIT;
    private final UUID probe = UUID.randomUUID();
    private final UUID event = UUID.randomUUID();
    private final EventGuard environment;
    private final Network network;
    private final PostgreSQLContainer db;
    private final Broker broker;
    private final Barrier barrier;
    final TestApplication.Observation observation;
    final java.util.List<String> diagnostics = new java.util.concurrent.CopyOnWriteArrayList<>();
    private Duration recoveryLimit = LIMIT;
    private final Path jar;
    private final String value;
    private final EventGuard.Fixture<T> fixture;
    private GenericContainer<?> app;
    private Barrier.Gate gate;
    private volatile boolean closed;
    private long publishedAt;
    private boolean killed;
    private boolean recovered;

    DockerTrial(EventGuard environment, Network network, PostgreSQLContainer db, Broker broker,
                Barrier barrier, String mode, TestApplication<T> application, String value) {
        this.environment = environment;
        this.network = network;
        this.db = db;
        this.broker = broker;
        this.barrier = barrier;
        this.mode = mode;
        this.jar = application.jar();
        this.observation = application.observation();
        this.value = value;
        this.fixture = application.fixture();
    }

    @Override
    public String start() throws Exception {
        try (var connection = environment.connect()) {
            fixture.seed(connection, run, event);
        }
        broker.create(run);
        String id = launch(false);
        until(() -> broker.assigned(run));
        return id;
    }

    private synchronized GenericContainer<?> prepare(boolean replay) {
        if (closed || replay != killed) {
            throw new IllegalStateException("Trial closed or invalid role");
        }
        boolean spring = observation == TestApplication.Observation.SPRING;
        UUID key = replay && experiment == Scenario.Experiment.AFTER_OFFSET ? probe : event;
        gate = barrier.arm(run, key.toString(), replay, spring ? "spring" : "explicit", experiment);
        app = new GenericContainer<>(JAVA).withNetwork(network)
                .withExtraHost("host.testcontainers.internal", barrier.gateway())
                .withLabel(OWNER, run)
                .withEnv("EVENTGUARD_ENABLED", Boolean.toString(spring))
                .withLogConsumer(frame -> {
                    String line = frame.getUtf8String().strip();
                    String diagnostic = diagnostic(line);
                    if (diagnostic != null && diagnostics.size() < 12) diagnostics.add(diagnostic);
                })
                .withCopyFileToContainer(MountableFile.forHostPath(jar.toAbsolutePath()), "/app.jar")
                .withEnv("SPRING_PROFILES_ACTIVE", "eventguard")
                .withEnv("SPRING_KAFKA_BOOTSTRAP_SERVERS", "broker:19092")
                .withEnv("SPRING_DATASOURCE_URL", "jdbc:postgresql://db:5432/" + db.getDatabaseName())
                .withEnv("SPRING_DATASOURCE_USERNAME", db.getUsername())
                .withEnv("SPRING_DATASOURCE_PASSWORD", db.getPassword())
                .withEnv("MODE", mode).withEnv("RUN_ID", run)
                .withEnv("CONTROL", "http://host.testcontainers.internal:" + barrier.port())
                .withEnv("TOKEN", gate.token).withEnv("INCARNATION", gate.incarnation)
                .withEnv("ROLE", replay ? "replay" : experiment.advancesFirst() ? "progress" : "first")
                .withEnv("EVENTGUARD_BOUNDARY", experiment.name())
                .withCreateContainerCmdModifier(cmd -> {
                    cmd.withEntrypoint("java", "-Xmx256m", "-jar", "/app.jar");
                    cmd.getHostConfig().withMemory(768L * 1024 * 1024);
                })
                .waitingFor(Wait.forLogMessage(".*(Started .* in |EVENTGUARD_UNSUPPORTED |Application run failed|Exception in thread).*", 1).withStartupTimeout(LIMIT));
        return app;
    }

    static String diagnostic(String line) {
        if (line.equals("EVENTGUARD_UNSUPPORTED Explicitly disable enable.auto.commit")) return line;
        if (line.startsWith("EVENTGUARD_UNSUPPORTED ")) return "EVENTGUARD_UNSUPPORTED";
        if (line.equals("EVENTGUARD_COMPATIBLE RECORD JDBC")) return line;
        if (line.startsWith("EVENTGUARD_WARNING ")) return "EVENTGUARD_WARNING";
        return null;
    }

    private String launch(boolean replay) {
        var owned = prepare(replay);
        try {
            owned.start();
            if (!owned.isRunning() || !owned.getLogs().matches("(?s).*Started .* in .*")) {
                throw new IllegalStateException("Application did not finish startup");
            }
            return owned.getContainerId();
        } finally {
            if (closed) {
                owned.close();
            }
        }
    }

    @Override
    public String publish() throws Exception {
        publishedAt = System.nanoTime();
        broker.publish(run, event, value);
        return recordId();
    }

    @Override
    public boolean firstProgress() throws Exception {
        until(() -> Long.valueOf(1).equals(broker.offset(run)));
        offsets.put("first", 1L);
        return !gate.unexpected && app.isRunning();
    }

    @Override
    public String publishNext() throws Exception {
        UUID key = experiment == Scenario.Experiment.DUPLICATE ? event : probe;
        if (experiment == Scenario.Experiment.DUPLICATE) {
            gate = barrier.duplicate(gate, run, event.toString());
        } else {
            until(() -> broker.assigned(run));
        }
        broker.publish(run, key, value, 1);
        return run + "/0/1/" + key;
    }

    private String recordId() {
        return run + "/0/0/" + event;
    }

    @Override
    public Scenario.Hit await() throws Exception {
        long end = System.nanoTime() + LIMIT.toNanos();
        while (System.nanoTime() < end) {
            try {
                var hit = gate.await(Duration.ofMillis(500));
                return new Scenario.Hit(app.getContainerId(), gate.recordId,
                        hit.attempt().toString(), hit.observed());
            } catch (TimeoutException waiting) {
                if (!app.isRunning()) {
                    throw new IllegalStateException("Application exited before checkpoint");
                }
            }
        }
        throw new TimeoutException("No matching checkpoint");
    }

    @Override
    public T snapshot() throws Exception {
        try (var connection = environment.connect()) {
            connection.setReadOnly(true);
            T observation = fixture.read(connection, run, event);
            if (gate.unexpected) throw new IllegalStateException("Unexpected checkpoint on this incarnation");
            if (!recovered) {
                Long offset = broker.offset(run);
                offsets.put(experiment == Scenario.Experiment.DUPLICATE ? "beforeDuplicate"
                        : killed ? "afterKill" : "beforeKill", offset);
                if (experiment.advancesFirst() ? !Long.valueOf(1).equals(offset) : offset != null && offset != 0) {
                    throw new IllegalStateException("Unexpected group position");
                }
            }
            return observation;
        }
    }

    // The hook has a 60 s HTTP budget. Bound the interval conservatively
    // from before publication through independently confirmed process death.
    private void requireWindow() {
        if (!experiment.advancesFirst() && System.nanoTime() - publishedAt >= LIMIT.toNanos()) {
            throw new IllegalStateException("Blocking checkpoint window expired");
        }
    }

    @Override
    public synchronized Scenario.Death kill() throws Exception {
        if (closed || killed || gate.replay || gate.unexpected || experiment == Scenario.Experiment.DUPLICATE) {
            throw new IllegalStateException("No live original application owned by this trial");
        }
        var docker = app.getDockerClient();
        String id = app.getContainerId();
        var info = docker.inspectContainerCmd(id).exec();
        if (closed || killed || gate.replay || gate.unexpected || !id.equals(info.getId())
                || !run.equals(info.getConfig().getLabels().get(OWNER))
                || !Boolean.TRUE.equals(info.getState().getRunning())) {
            throw new IllegalStateException("Refusing to kill unowned or stopped container");
        }
        requireWindow();
        docker.killContainerCmd(id).withSignal("SIGKILL").exec();
        until(() -> !app.isRunning());
        var state = docker.inspectContainerCmd(id).exec().getState();
        requireWindow();
        killed = true;
        return new Scenario.Death(id, state.getExitCodeLong(), !state.getRunning(), state.getOOMKilled());
    }

    @Override
    public String restart() {
        app.close();
        synchronized (this) {
            barrier.retire(gate);
            gate = null;
        }
        return launch(true);
    }

    @Override
    public boolean awaitRecovery() throws Exception {
        Long expected = experiment.advancesFirst() ? 2L : 1L;
        until(() -> expected.equals(broker.offset(run)), recoveryLimit);
        offsets.put("recovered", expected);
        if (!app.isRunning()) {
            throw new IllegalStateException("Replacement exited");
        }
        recovered = true;
        return true;
    }

    void recoveryWithin(Duration duration) {
        if (duration.isNegative() || duration.isZero() || duration.compareTo(LIMIT) > 0) {
            throw new IllegalArgumentException("Progress budget must be positive and at most " + LIMIT);
        }
        recoveryLimit = duration;
    }

    private void until(Callable<Boolean> ready) throws Exception {
        until(ready, LIMIT);
    }

    private void until(Callable<Boolean> ready, Duration limit) throws Exception {
        long end = System.nanoTime() + limit.toNanos();
        while (!closed && System.nanoTime() < end) {
            if (ready.call() && System.nanoTime() < end) {
                return;
            }
            java.util.concurrent.TimeUnit.NANOSECONDS.sleep(Math.min(200_000_000L, end - System.nanoTime()));
        }
        throw new TimeoutException("Condition not observed within " + limit);
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        try {
            if (app != null) {
                var docker = app.getDockerClient();
                app.close();
                var remaining = docker.listContainersCmd().withShowAll(true)
                        .withLabelFilter(Map.of(OWNER, run)).exec();
                if (!remaining.isEmpty()) {
                    throw new IllegalStateException("Owned container still present after cleanup");
                }
            }
        } finally {
            barrier.retire(gate);
        }
    }
}
