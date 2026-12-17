package io.github.eventguard;

import com.github.dockerjava.api.command.CreateContainerCmd;
import com.github.dockerjava.api.model.Ports;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.NetworkInterface;
import java.net.URI;
import java.util.Collections;
import java.util.List;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.Network;
import org.testcontainers.utility.TestcontainersConfiguration;

/** Restrict managed trials to a local daemon and host-side loopback ports. */
final class LocalDocker {
    private LocalDocker() {}

    static void check() {
        String configured = System.getenv("DOCKER_HOST");
        if (configured != null && !configured.isBlank()) requireSocket(URI.create(configured));
        if (Boolean.parseBoolean(System.getenv("TESTCONTAINERS_RYUK_DISABLED"))
                || TestcontainersConfiguration.getInstance().isRyukPrivileged()
                || !ReaperPolicy.IMAGE.equals(TestcontainersConfiguration.getInstance().getRyukImage())) {
            throw new IllegalStateException("Require the pinned, enabled, non-privileged EventGuard Ryuk configuration");
        }
        requireSocket(DockerClientFactory.instance().getTransportConfig().getDockerHost());
        ReaperPolicy.enable();
        String host = DockerClientFactory.instance().dockerHostIpAddress();
        if (!"localhost".equals(host) && !"127.0.0.1".equals(host)) {
            throw new IllegalStateException("EventGuard requires a loopback Docker host");
        }
        var docker = DockerClientFactory.instance().client();
        var reaper = docker.inspectContainerCmd("testcontainers-ryuk-" + DockerClientFactory.SESSION_ID).exec();
        ReaperPolicy.verify(reaper);
        requireExclusive(reaper.getId(), docker.listContainersCmd().exec().stream().map(c -> c.getId()).toList());
    }

    static void requireExclusive(String reaper, List<String> running) {
        if (!List.of(reaper).equals(running)) {
            throw new IllegalStateException("EventGuard requires a dedicated Docker daemon with only its reaper running");
        }
    }

    // Desktop forwards host-gateway to loopback. Native Linux needs the owned bridge address.
    static String checkpointAddress(Network network) throws IOException {
        var factory = DockerClientFactory.instance();
        if ("Docker Desktop".equals(factory.getInfo().getOperatingSystem())) return "127.0.0.1";
        var bridge = factory.client().inspectNetworkCmd().withNetworkId(network.getId()).exec();
        var device = NetworkInterface.getByName("br-" + bridge.getId().substring(0, 12));
        if (device != null && "bridge".equals(bridge.getDriver())) {
            for (var address : Collections.list(device.getInetAddresses())) {
                if (address instanceof Inet4Address && address.isSiteLocalAddress()
                        && bridge.getIpam().getConfig().stream().anyMatch(c -> address.getHostAddress().equals(c.getGateway()))) {
                    return address.getHostAddress();
                }
            }
        }
        throw new IllegalStateException("Expected a local private IPv4 gateway on the managed Docker bridge");
    }

    static void requireSocket(URI uri) {
        if (!("unix".equals(uri.getScheme()) || "npipe".equals(uri.getScheme()))
                || uri.getAuthority() != null || uri.getPath() == null || !uri.getPath().startsWith("/")) {
            throw new IllegalStateException("EventGuard requires a local Docker socket");
        }
    }

    static void loopback(CreateContainerCmd cmd) {
        var bindings = new Ports();
        for (var port : cmd.getExposedPorts()) {
            bindings.bind(port, Ports.Binding.bindIp("127.0.0.1"));
        }
        cmd.getHostConfig().withPublishAllPorts(false).withPortBindings(bindings);
    }
}
