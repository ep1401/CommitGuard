package io.github.eventguard;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.Test;

class LocalDockerTest {
    @Test
    void onlyTheCurrentReaperMayBeRunningAtSetup() {
        LocalDocker.requireExclusive("owned", List.of("owned"));
        for (var ids : List.of(List.<String>of(), List.of("other"), List.of("owned", "other"))) {
            assertThrows(IllegalStateException.class, () -> LocalDocker.requireExclusive("owned", ids));
        }
    }

    @Test
    void remoteDaemonsAreRefusedWithoutOpeningAConnection() {
        LocalDocker.requireSocket(URI.create("unix:///var/run/docker.sock"));
        for (String target : new String[]{"tcp://example.invalid:2376", "ssh://example.invalid",
                "unix://example.invalid/socket", "npipe://example.invalid/pipe/docker_engine"}) {
            assertThrows(IllegalStateException.class, () -> LocalDocker.requireSocket(URI.create(target)));
        }
    }
}
