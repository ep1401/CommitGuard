package io.github.eventguard;

import com.github.dockerjava.api.command.CreateContainerCmd;
import com.github.dockerjava.api.command.InspectContainerResponse;
import com.github.dockerjava.api.model.ExposedPort;
import org.testcontainers.core.CreateContainerCmdModifier;

/** Testcontainers service provider. Active only for the managed test JVM's pinned reaper. */
public final class ReaperPolicy implements CreateContainerCmdModifier {
    static final String IMAGE = "testcontainers/ryuk@sha256:7c1a8a9a47c780ed0f983770a662f80deb115d95cce3e2daa3d12115b8cd28f0";
    private static final long MEMORY = 128L * 1024 * 1024;
    private static final long CPU = 500_000_000L;
    private static final long PIDS = 64;
    private static volatile boolean enabled;

    static void enable() {
        enabled = true;
    }

    @Override
    public CreateContainerCmd modify(CreateContainerCmd cmd) {
        if (enabled && IMAGE.equals(cmd.getImage())) {
            LocalDocker.loopback(cmd);
            cmd.getHostConfig().withMemory(MEMORY).withMemorySwap(MEMORY)
                    .withNanoCPUs(CPU).withPidsLimit(PIDS).withPrivileged(false);
        }
        return cmd;
    }

    static void verify(InspectContainerResponse reaper) {
        var host = reaper.getHostConfig();
        var ports = reaper.getNetworkSettings().getPorts().getBindings();
        var bindings = ports.get(ExposedPort.tcp(8080));
        if (!IMAGE.equals(reaper.getConfig().getImage()) || !Boolean.TRUE.equals(reaper.getState().getRunning())
                || !Boolean.FALSE.equals(host.getPrivileged()) || !Boolean.FALSE.equals(host.getPublishAllPorts())
                || !Long.valueOf(MEMORY).equals(host.getMemory()) || !Long.valueOf(MEMORY).equals(host.getMemorySwap())
                || !Long.valueOf(CPU).equals(host.getNanoCPUs()) || !Long.valueOf(PIDS).equals(host.getPidsLimit())
                || ports.size() != 1 || bindings == null || bindings.length != 1
                || !"127.0.0.1".equals(bindings[0].getHostIp())) {
            throw new IllegalStateException("Ryuk must run with the pinned image, loopback binding and resource limits");
        }
    }
}
