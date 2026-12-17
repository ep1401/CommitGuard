package io.github.eventguard;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.UUID;
import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.testcontainers.containers.Network;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/** Class-scoped JUnit extension for sequential, isolated Kafka/PostgreSQL trials. */
public final class EventGuard implements BeforeAllCallback, AfterAllCallback, ParameterResolver {
    private Network network;
    private PostgreSQLContainer db;
    private KafkaContainer kafka;
    private Broker broker;
    private Barrier barrier;
    private boolean active;
    private volatile boolean cleanupFailed;

    /** Supply database setup and a report-safe immutable observation. Connections are borrowed. */
    public interface Fixture<T> {
        void seed(Connection connection, String run, UUID event) throws Exception;
        T read(Connection connection, String run, UUID event) throws Exception;
    }

    @Override
    public void beforeAll(ExtensionContext context) throws Exception {
        LocalDocker.check();
        network = Network.newNetwork();
        barrier = new Barrier(LocalDocker.checkpointAddress(network));
        db = new PostgreSQLContainer("postgres@sha256:af0fdbc877fc571fd90e131fc083cd84b6ab35e2123a34192592c016cffb8428").withPassword(UUID.randomUUID().toString())
                .withCreateContainerCmdModifier(LocalDocker::loopback)
                .withNetwork(network).withNetworkAliases("db");
        kafka = new KafkaContainer("apache/kafka@sha256:833b867a9585a141da455dc2b57431c65cbccb27f11c91f694444cca9f777e0f")
                .withCreateContainerCmdModifier(LocalDocker::loopback)
                .withNetwork(network).withNetworkAliases("broker").withListener("broker:19092");
        db.start();
        kafka.start();
        broker = new Broker(kafka.getBootstrapServers());
    }

    @Override
    public void afterAll(ExtensionContext context) {
        try (var net = network; var server = barrier; var postgres = db; var container = kafka; var clients = broker) {
            // Reverse acquisition order also covers partial setup.
        }
    }

    @Override
    public boolean supportsParameter(ParameterContext parameter, ExtensionContext context) {
        return parameter.getParameter().getType() == EventGuard.class;
    }

    @Override
    public Object resolveParameter(ParameterContext parameter, ExtensionContext context) {
        return this;
    }

    /** Mode is a report-safe identifier passed to the application as MODE. */
    public <T> Plan<T> afterCommit(String mode, Path jar, String value, Fixture<T> fixture,
                                   Scenario.Invariant<T> witness) {
        return scenario(mode, TestApplication.explicit(jar, fixture)).publish(value).afterCommit(witness);
    }

    public <T> Publication<T> scenario(String name, TestApplication<T> application) {
        if (!name.matches("[A-Za-z0-9_-]+") || !Files.isRegularFile(application.jar())) {
            throw new IllegalArgumentException("Expected a scenario identifier and packaged jar " + application.jar());
        }
        return value -> (experiment, witness) -> {
            if (application.observation() == TestApplication.Observation.SPRING
                    && experiment != Scenario.Experiment.AFTER_COMMIT) {
                throw new IllegalArgumentException("Additional boundaries require the explicit test hook");
            }
            var trial = trial(name, application, value);
            trial.experiment = experiment;
            return new Plan<>(trial, witness);
        };
    }

    <T> DockerTrial<T> trial(String name, TestApplication<T> application, String value) {
        return new DockerTrial<>(this, network, db, broker, barrier,
                name, application, java.util.Objects.requireNonNull(value));
    }

    public interface Publication<T> {
        Boundary<T> publish(String value);
    }

    public interface Boundary<T> {
        EventGuard.Plan<T> at(Scenario.Experiment experiment, Scenario.Invariant<T> witness);

        default EventGuard.Plan<T> afterCommit(Scenario.Invariant<T> witness) {
            return at(Scenario.Experiment.AFTER_COMMIT, witness);
        }
    }

    Connection connect() throws SQLException {
        return DriverManager.getConnection(db.getJdbcUrl() + "?connectTimeout=5&socketTimeout=5",
                db.getUsername(), db.getPassword());
    }

    public final class Plan<T> {
        private final DockerTrial<T> trial;
        private final Scenario<T> engine;

        private Plan(DockerTrial<T> trial, Scenario.Invariant<T> witness) {
            this.trial = trial;
            engine = Scenario.run(trial, trial.experiment, witness);
        }

        public Plan<T> verify(String name, Scenario.Invariant<T> invariant) {
            engine.verify(name, invariant);
            return this;
        }

        /** Limit the wait for group progress after replay. All recovery checks remain mandatory. */
        public Plan<T> recoveryWithin(Duration limit) {
            trial.recoveryWithin(limit);
            return this;
        }

        public Plan<T> limits(Duration execution, Duration cleanup) {
            engine.limits(execution, cleanup);
            return this;
        }

        public Scenario.Report<T> assertPassed() throws Exception {
            return expect(Scenario.Outcome.PASSED);
        }

        /** Negative controls must explicitly declare their expected outcome. */
        public Scenario.Report<T> expect(Scenario.Outcome expected) throws Exception {
            synchronized (EventGuard.this) {
                if (cleanupFailed) throw new IllegalStateException("Previous trial failed cleanup");
                if (active) {
                    throw new IllegalStateException("Concurrent trials require separate environments");
                }
                active = true;
            }
            try {
                var report = engine.execute();
                cleanupFailed = report.cleanupFailure() != null;
                var data = new LinkedHashMap<String, Object>();
                data.put("scenario", trial.run);
                data.put("mode", trial.mode);
                data.put("observation", trial.observation);
                data.put("diagnostics", trial.diagnostics);
                data.put("fault", switch (trial.experiment) {
                    case AFTER_COMMIT -> "SIGKILL_AFTER_DATABASE_COMMIT";
                    case BEFORE_COMMIT -> "SIGKILL_BEFORE_DATABASE_COMMIT";
                    case AFTER_OFFSET -> "SIGKILL_AFTER_CONFIRMED_OFFSET";
                    case DUPLICATE -> "DUPLICATE_PUBLICATION";
                });
                data.put("result", report.result());
                data.put("timeline", report.timeline());
                data.put("evidence", report);
                data.put("offsets", trial.offsets);
                data.put("runnerJava", Runtime.version().toString());
                data.put("postgresImage", db.getDockerImageName());
                data.put("kafkaImage", kafka.getDockerImageName());
                data.put("appImage", DockerTrial.JAVA);
                data.put("kafkaClient", org.apache.kafka.common.utils.AppInfoParser.getVersion());
                data.put("testcontainers", KafkaContainer.class.getPackage().getImplementationVersion());
                var path = Files.createDirectories(Path.of("target/eventguard")).resolve(trial.run + ".json");
                Files.writeString(path, new JsonMapper().writerWithDefaultPrettyPrinter().writeValueAsString(data));
                System.out.println("EventGuard " + trial.mode + " " + report.result() + " " + path);
                if (report.cleanupFailure() != null) {
                    throw new AssertionError("Trial cleanup failed, see " + path);
                }
                if (report.result() != expected) {
                    throw new AssertionError("Expected " + expected + " got " + report.result()
                            + " at " + report.failedAt() + " " + report.failureClass()
                            + " checks " + report.checks() + " " + trial.diagnostics + " see " + path);
                }
                return report;
            } finally {
                synchronized (EventGuard.this) {
                    active = false;
                }
            }
        }
    }
}
