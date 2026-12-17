package io.github.eventguard;

import static org.junit.jupiter.api.Assertions.*;

import com.github.dockerjava.api.model.ExposedPort;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;

/** Run only through check-cleanup.py in a disposable Linux worker and a fresh Failsafe fork. */
class ReaperProbeIT {
    @Test
    void ownedRunnerExit() throws Exception {
        var output = Path.of(System.getenv("EVENTGUARD_PROBE_IDS"));
        assertNotNull(System.getProperty("surefire.real.class.path"));
        LocalDocker.check();
        try (var network = Network.newNetwork();
             var barrier = new Barrier(LocalDocker.checkpointAddress(network));
             var app = new GenericContainer<>(DockerTrial.JAVA).withNetwork(network)
                     .withExtraHost("host.testcontainers.internal", barrier.gateway())
                     .withCommand("/bin/bash", "-c", "echo ready && exec tail -f /dev/null")
                     .waitingFor(Wait.forLogMessage(".*ready.*", 1))) {
            app.start();
            var reaper = app.getDockerClient().inspectContainerCmd(
                    "testcontainers-ryuk-" + DockerClientFactory.SESSION_ID).exec();
            var ip = reaper.getNetworkSettings().getNetworks().get("bridge").getIpAddress();
            var port = reaper.getNetworkSettings().getPorts().getBindings().get(ExposedPort.tcp(8080))[0];
            assertEquals(0, connect(app, "host.testcontainers.internal/" + barrier.port()));
            assertTrue(List.of(1, 124).contains(connect(app, ip + "/8080")));
            assertTrue(List.of(1, 124).contains(connect(app, "host.testcontainers.internal/" + port.getHostPortSpec())));
            // Reserved TEST-NET-1 address. The worker must drop outbound forwarding.
            assertEquals(124, connect(app, "192.0.2.1/443"));
            var refusal = assertThrows(IllegalStateException.class, LocalDocker::check);
            assertTrue(refusal.getMessage().contains("dedicated Docker daemon"));
            assertTrue(app.isRunning());
            Files.write(output, List.of(app.getContainerId(), network.getId(), reaper.getId()),
                    StandardOpenOption.CREATE_NEW);
            Runtime.getRuntime().halt(23);
        }
    }

    private int connect(GenericContainer<?> app, String endpoint) throws Exception {
        return app.execInContainer("timeout", "3", "bash", "-c", "exec 3<>/dev/tcp/" + endpoint).getExitCode();
    }
}
