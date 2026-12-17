package io.github.eventguard;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.DriverManager;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/** Hand-wired comparison. Shares only protocol, Kafka client helpers and the SQL oracle. */
class ManualIT {
    private static final Duration LIMIT = Duration.ofSeconds(45);
    private final String run = UUID.randomUUID().toString();
    private final UUID order = UUID.randomUUID();
    private final Points.Database fixture = new Points.Database();

    @Test
    @Timeout(240)
    void manualCrash() throws Exception {
        LocalDocker.check();
        try (var network = Network.newNetwork();
             var barrier = new Barrier(LocalDocker.checkpointAddress(network));
             var db = new PostgreSQLContainer("postgres@sha256:af0fdbc877fc571fd90e131fc083cd84b6ab35e2123a34192592c016cffb8428").withPassword(UUID.randomUUID().toString())
                     .withCreateContainerCmdModifier(LocalDocker::loopback)
                     .withNetwork(network).withNetworkAliases("db");
             var kafka = new KafkaContainer("apache/kafka@sha256:833b867a9585a141da455dc2b57431c65cbccb27f11c91f694444cca9f777e0f")
                     .withCreateContainerCmdModifier(LocalDocker::loopback)
                     .withNetwork(network).withNetworkAliases("broker").withListener("broker:19092")) {
            db.start();
            kafka.start();
            try (var broker = new Broker(kafka.getBootstrapServers())) {
                long start = System.nanoTime();
                try (var connection = connect(db)) {
                    fixture.seed(connection, run, order);
                }
                broker.create(run);
                var first = barrier.arm(run, order.toString(), false);
                String original;
                Barrier.Hit initial;
                try (var app = application(network, db, barrier, first)) {
                    app.start();
                    original = app.getContainerId();
                    until(() -> broker.assigned(run));
                    broker.publish(run, order, "7");
                    initial = first.await(LIMIT);
                    observe(db, broker);
                    var docker = app.getDockerClient();
                    var info = docker.inspectContainerCmd(original).exec();
                    assertEquals(run, info.getConfig().getLabels().get("io.github.eventguard.owner"));
                    assertTrue(info.getState().getRunning());
                    docker.killContainerCmd(original).withSignal("SIGKILL").exec();
                    until(() -> !app.isRunning());
                    var state = docker.inspectContainerCmd(original).exec().getState();
                    assertEquals(137L, state.getExitCodeLong());
                    assertFalse(state.getOOMKilled());
                    observe(db, broker);
                }
                var next = barrier.arm(run, order.toString(), true);
                try (var app = application(network, db, barrier, next)) {
                    app.start();
                    assertNotEquals(original, app.getContainerId());
                    var replay = next.await(LIMIT);
                    assertNotEquals(initial.attempt(), replay.attempt());
                    assertEquals(first.recordId, next.recordId);
                    until(() -> Long.valueOf(1).equals(broker.offset(run)));
                    assertTrue(app.isRunning());
                    assertTrue(read(db).creditedOnce());
                }
                System.out.println("Manual trial ms " + Duration.ofNanos(System.nanoTime() - start).toMillis());
            }
        }
    }

    private GenericContainer<?> application(Network network, PostgreSQLContainer db, Barrier barrier,
                                            Barrier.Gate gate) {
        return new GenericContainer<>("eclipse-temurin@sha256:db4cf61361c5cea7f09b6bbfecfc909f5be488e00f8fb03a17c4426df1e05a25").withNetwork(network)
                .withExtraHost("host.testcontainers.internal", barrier.gateway())
                .withLabel("io.github.eventguard.owner", run)
                .withCopyFileToContainer(MountableFile.forHostPath("../examples/rewards-test/target/rewards-test.jar"),
                        "/app.jar")
                .withEnv("SPRING_PROFILES_ACTIVE", "eventguard")
                .withEnv("SPRING_KAFKA_BOOTSTRAP_SERVERS", "broker:19092")
                .withEnv("SPRING_DATASOURCE_URL", "jdbc:postgresql://db:5432/" + db.getDatabaseName())
                .withEnv("SPRING_DATASOURCE_USERNAME", db.getUsername())
                .withEnv("SPRING_DATASOURCE_PASSWORD", db.getPassword())
                .withEnv("RUN_ID", run).withEnv("MODE", "MANUAL")
                .withEnv("CONTROL", "http://host.testcontainers.internal:" + barrier.port())
                .withEnv("TOKEN", gate.token).withEnv("INCARNATION", gate.incarnation)
                .withEnv("ROLE", gate.replay ? "replay" : "first")
                .withCreateContainerCmdModifier(cmd -> {
                    cmd.withEntrypoint("java", "-Xmx256m", "-jar", "/app.jar");
                    cmd.getHostConfig().withMemory(768L * 1024 * 1024);
                })
                .waitingFor(Wait.forLogMessage(".*Started .* in .*", 1).withStartupTimeout(LIMIT));
    }

    private java.sql.Connection connect(PostgreSQLContainer db) throws Exception {
        return DriverManager.getConnection(db.getJdbcUrl() + "?connectTimeout=5&socketTimeout=5",
                db.getUsername(), db.getPassword());
    }

    private Points read(PostgreSQLContainer db) throws Exception {
        try (var connection = connect(db)) {
            connection.setReadOnly(true);
            return fixture.read(connection, run, order);
        }
    }

    private void observe(PostgreSQLContainer db, Broker broker) throws Exception {
        assertTrue(read(db).creditedOnce());
        Long offset = broker.offset(run);
        assertTrue(offset == null || offset == 0);
    }

    private void until(Callable<Boolean> done) throws Exception {
        long end = System.nanoTime() + LIMIT.toNanos();
        while (System.nanoTime() < end) {
            if (done.call()) return;
            Thread.sleep(200);
        }
        throw new TimeoutException();
    }
}
